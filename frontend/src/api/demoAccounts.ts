import { ApiError, type PaymentApi } from './paymentApi';
import type { AccountResponse } from '../types/payment';

type DemoAccount = {
  code: string;
  name: string;
  email: string;
  type: AccountResponse['accountType'];
  initialBalance: number;
};

const buyer: DemoAccount = {
  code: 'CUST-SIM-01', name: 'Aarav Mehta', email: 'aarav.sim@clearledger.dev',
  type: 'CUSTOMER_WALLET', initialBalance: 2500,
};
const merchant: DemoAccount = {
  code: 'MERCH-SIM-01', name: 'ClearLedger Merchant', email: 'merchant.sim@clearledger.dev',
  type: 'MERCHANT_SETTLEMENT', initialBalance: 500,
};

export const demoCodes = [buyer.code, merchant.code];

async function prepare(api: PaymentApi, profile: DemoAccount, accounts: AccountResponse[]) {
  const existing = accounts.find(a => a.customerCode === profile.code &&
    a.accountType === profile.type && a.currency === 'USD');
  if (existing) return existing;

  if (!accounts.some(a => a.customerCode === profile.code)) {
    try {
      await api.createCustomer({
        customerCode: profile.code, fullName: profile.name, email: profile.email, kycStatus: 'VERIFIED',
      });
    } catch (error) {
      // A customer can already exist without a wallet.
      if (!(error instanceof ApiError && error.status === 409 && error.problem.errorCode === 'CUSTOMER_ALREADY_EXISTS')) throw error;
    }
  }
  const result = await api.createAccount({
    customerCode: profile.code, accountType: profile.type, currency: 'USD', initialBalance: profile.initialBalance,
  });
  return result.data;
}

export async function prepareDemoAccounts(api: PaymentApi, refresh: () => Promise<AccountResponse[]>) {
  const accounts = await refresh();
  const from = await prepare(api, buyer, accounts);
  const to = await prepare(api, merchant, accounts);
  if (from.balance < 300) {
    await api.deposit(
      { accountNumber: from.accountNumber, amount: 1500, description: 'Simulator auto top-up' },
      `topup-${crypto.randomUUID()}`
    );
  } else if (accounts.includes(from) && accounts.includes(to)) {
    return { buyer: from, merchant: to };
  }

  const fresh = await refresh();
  const current = (target: AccountResponse) => {
    const account = fresh.find(a => a.accountNumber === target.accountNumber);
    if (!account) throw new Error(`Could not load the demo account for ${target.customerCode}.`);
    return account;
  };
  return { buyer: current(from), merchant: current(to) };
}
