// A small in-memory API for UI tests. Nothing here is imported by the app.
export function fixture() {
  const accounts = [
    { customerCode: 'CUST-SIM-01', customerName: 'Aarav Mehta', accountType: 'CUSTOMER_WALLET', balance: 2500 },
    { customerCode: 'MERCH-SIM-01', customerName: 'ClearLedger Merchant', accountType: 'MERCHANT_SETTLEMENT', balance: 500 },
  ].map((a, i) => ({ ...a, accountNumber: 'ACC-00' + (i + 1), status: 'ACTIVE', currency: 'USD' }));
  const customers = new Map(accounts.map(a => [a.customerCode, a.customerName]));
  const payments = new Map();
  const keys = new Map();
  const transactions = [];
  const events = [];
  const calls = [];
  const reply = (data, status = 200, headers = {}) => Response.json(data, { status, headers });
  const conflict = errorCode => reply({ errorCode, detail: errorCode.replaceAll('_', ' ') }, 409);
  const missing = () => reply({ detail: 'Record not found' }, 404);

  function update(record, status, type, reason = null) {
    const p = record.payment;
    p.status = status;
    p.failureReason = reason;
    record.attempts[p.attemptCount - 1] = {
      id: p.attemptCount, attemptNumber: p.attemptCount, status, failureReason: reason,
    };
    events.unshift({ ...p, eventType: 'PAYMENT_' + type, eventId: crypto.randomUUID(),
      paymentStatus: status, attemptNumber: p.attemptCount, topic: 'payment-events',
      kafkaPartition: 0, kafkaOffset: events.length });
  }

  function move(kind, body, record) {
    const amount = record?.payment.amount ?? body.amount;
    const from = accounts.find(a => a.accountNumber === (body.sourceAccountNumber ?? body.accountNumber));
    const to = accounts.find(a => a.accountNumber === body.destinationAccountNumber);
    if (!from) return missing();
    const tx = { ...body, amount, transactionReference: 'TXN-' + (transactions.length + 1),
      transactionType: kind, status: 'COMPLETED', currency: from.currency, entries: [] };
    transactions.unshift(tx);
    record?.ledgerTransactions.push(tx);
    if (kind !== 'DEPOSIT' && amount > from.balance) {
      tx.status = 'FAILED';
      tx.failureReason = 'Insufficient funds';
      return conflict('INSUFFICIENT_FUNDS');
    }
    function entry(account, sign) {
      account.balance = Number((account.balance + sign * amount).toFixed(2));
      tx.entries.push({ entryType: sign === 1 ? 'CREDIT' : 'DEBIT', accountNumber: account.accountNumber,
        amount, currency: account.currency, balanceAfter: account.balance });
    }
    entry(from, kind === 'DEPOSIT' ? 1 : -1);
    if (to) entry(to, 1);
    if (kind === 'PAYMENT_SETTLEMENT') update(record, 'SUCCESS', 'SUCCEEDED');
    return reply(tx, 201);
  }

  async function fetch(path, options = {}) {
    const body = options.body && JSON.parse(options.body);
    const key = options.headers?.['Idempotency-Key'];
    calls.push({ path, body, key });
    if (path === '/actuator/health') return reply({ status: 'UP' });
    const [resource, id, ref, action] = path.split('?')[0].split('/').slice(3);
    if (resource === 'customers') {
      if (!id) {
        if (customers.has(body.customerCode)) return conflict('CUSTOMER_ALREADY_EXISTS');
        customers.set(body.customerCode, body.fullName);
        return reply(body, 201);
      }
      if (!customers.has(id)) return missing();
      const owned = accounts.filter(a => a.customerCode === id);
      if (ref === 'summary') {
        const rows = [...payments.values()].map(r => r.payment).filter(p => p.customerId === id);
        const settled = rows.filter(p => p.status === 'SUCCESS');
        return reply({ fullName: customers.get(id), balancesByCurrency: [...new Set(owned.map(a => a.currency))].map(currency => {
          const group = owned.filter(a => a.currency === currency);
          return { currency, accountCount: group.length, totalBalance: group.reduce((n, a) => n + a.balance, 0) };
        }), paymentSummary: { totalPayments: rows.length, totalSettledAmount: settled.reduce((n, p) => n + p.amount, 0) } });
      }
      return reply({ accounts: owned });
    }
    if (resource === 'accounts') {
      if (ref === 'statement') return reply({ content: transactions.flatMap(tx =>
        tx.entries.filter(e => e.accountNumber === id).map(e => ({ ...e, entryId: tx.transactionReference,
          transactionType: tx.transactionType, counterpartyAccountNumber: tx.entries.find(x => x !== e)?.accountNumber }))) });
      if (!customers.has(body.customerCode)) return missing();
      const account = { ...body, customerName: customers.get(body.customerCode), status: 'ACTIVE',
        balance: body.initialBalance, accountNumber: 'ACC-00' + (accounts.length + 1) };
      accounts.push(account);
      return reply(account, 201);
    }
    if (resource === 'payment-events') {
      return reply(ref ? events.filter(e => e.paymentReference === ref) : { content: events, totalElements: events.length });
    }
    if (resource === 'transactions') {
      if (id === 'settle-payment') return move('PAYMENT_SETTLEMENT', body, payments.get(ref));
      if (ref === 'reverse') {
        const tx = transactions.find(t => t.transactionReference === id);
        const record = [...payments.values()].find(r => r.ledgerTransactions.includes(tx));
        if (!tx || tx.status !== 'COMPLETED') return conflict('NOT_REVERSIBLE');
        const result = move('REFUND', { sourceAccountNumber: tx.destinationAccountNumber,
          destinationAccountNumber: tx.sourceAccountNumber, amount: tx.amount }, record);
        if (result.ok) tx.status = 'REVERSED';
        return result;
      }
      return move(id.toUpperCase(), body);
    }
    if (resource !== 'payments') return missing();
    if (!id) {
      const previous = key && keys.get(key);
      if (previous) {
        if (previous.body !== options.body) return conflict('IDEMPOTENCY_KEY_CONFLICT');
        return reply(previous.payment, 200, { 'Idempotency-Replayed': 'true' });
      }
      const payment = { ...body, paymentReference: 'PAY-00' + (payments.size + 1), attemptCount: 1 };
      const record = { payment, attempts: [], ledgerTransactions: [] };
      payments.set(payment.paymentReference, record);
      if (key) keys.set(key, { payment, body: options.body });
      update(record, 'CREATED', 'CREATED');
      return reply(payment, 201);
    }
    const record = payments.get(ref);
    if (!record) return missing();
    if (action === 'details') return reply(record);
    if (action === 'retry') {
      record.payment.attemptCount++;
      update(record, 'PROCESSING', 'RETRIED');
    } else {
      if (record.payment.status === 'FAILED') return conflict('INVALID_PAYMENT_STATE_TRANSITION');
      update(record, body.status, body.status === 'SUCCESS' ? 'SUCCEEDED' : body.status, body.failureReason);
    }
    return reply(record.payment);
  }

  return { calls, accounts, events, fetch, transactions };
}
