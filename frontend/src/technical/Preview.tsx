import { scenarios, type Scenario } from '../simulator/scenarios';

const writes: Record<Scenario, string[][]> = {
  settlement: [
    ['payments', 'INSERT CREATED → UPDATE SUCCESS'],
    ['payment_attempts', 'Attempt 1 · INITIATED → SUCCESS'],
    ['accounts', 'Buyer −125.00 USD · Merchant +125.00 USD'],
    ['ledger_transactions', 'One completed settlement'],
    ['ledger_entries', 'One debit and one credit'],
    ['outbox_events', 'PAYMENT_CREATED and PAYMENT_SUCCEEDED'],
    ['consumed_payment_events', 'Two unique event IDs after delivery'],
  ],
  retry: [
    ['payments', 'CREATED → PROCESSING → FAILED → PROCESSING → SUCCESS'],
    ['payment_attempts', 'Attempt 1 fails. Attempt 2 succeeds.'],
    ['accounts', 'No settlement or balance change'],
    ['outbox_events', 'Five events, including PAYMENT_RETRIED'],
    ['consumed_payment_events', 'Five unique event IDs after delivery'],
  ],
  replay: [
    ['payments', 'One insert. One replay. One rejected conflict.'],
    ['payment_attempts', 'One initiated attempt'],
    ['outbox_events', 'Only PAYMENT_CREATED'],
    ['consumed_payment_events', 'One unique event ID after delivery'],
  ],
  rollback: [
    ['payments', 'Payment stays CREATED'],
    ['accounts', 'Both balances unchanged'],
    ['ledger_transactions', 'One FAILED row in a separate transaction'],
    ['ledger_entries', 'No debit or credit'],
    ['outbox_events', 'Creation only. No success event.'],
    ['consumed_payment_events', 'Only the creation event is expected'],
  ],
  burst: [
    ['accounts', 'Three $15 debits and credits per wallet. Net change $0.'],
    ['ledger_transactions', 'Six independently committed transfers'],
    ['ledger_entries', 'Six debits and six credits'],
    ['payments', 'Bypassed, with no payment events'],
  ],
};

export function Preview({ id }: { id: Scenario }) {
  return (
    <section className="panel db-preview">
      <h2>Expected database changes</h2>
      <p>{scenarios[id].explanation}</p>
      <dl>{writes[id].map(([name, effect]) => (
        <div key={name}><dt><code>{name}</code></dt><dd>{effect}</dd></div>
      ))}</dl>
      <small>Preview only. Running a scenario writes to the demo database and can create or fund wallets.</small>
    </section>
  );
}
