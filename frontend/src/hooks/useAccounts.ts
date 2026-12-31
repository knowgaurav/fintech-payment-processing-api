import { useCallback, useEffect, useRef, useState } from 'react';
import { ApiError, paymentApi, type PaymentApi } from '../api/paymentApi';
import { demoCodes, prepareDemoAccounts } from '../api/demoAccounts';
import type { AccountResponse } from '../types/payment';

async function customerAccounts(code: string, api: PaymentApi) {
  try {
    return (await api.getCustomer(code)).data.accounts;
  } catch (error) {
    // A fresh database may have none of the example customers yet.
    if (error instanceof ApiError && error.status === 404) return [];
    throw error;
  }
}

export function useAccounts() {
  const [backendStatus, setBackendStatus] = useState<'checking' | 'up' | 'down'>('checking');
  const [customerCodes, setCustomerCodes] = useState(['CUST-001', 'MERCH-001', ...demoCodes]);
  const [accounts, setAccounts] = useState<AccountResponse[]>([]);
  const [refreshError, setRefreshError] = useState(false);
  const version = useRef(0);

  const refreshAccounts = useCallback(async (api = paymentApi) => {
    const request = ++version.current;
    try {
      const results = (await Promise.all(customerCodes.map(code => customerAccounts(code, api)))).flat();
      if (request === version.current) {
        setAccounts(results);
        setRefreshError(false);
      }
      return results;
    } catch (error) {
      if (request === version.current) setRefreshError(true);
      throw error;
    }
  }, [customerCodes]);

  useEffect(() => {
    let stopped = false;
    let connected = false;
    async function check() {
      const up = await paymentApi.checkHealth().then(res => res.data.status === 'UP', () => false);
      if (stopped) return;
      setBackendStatus(up ? 'up' : 'down');
      if (up && !connected) {
        try {
          await refreshAccounts();
        } catch {
          // Retry stale balances at the next health check.
          return;
        }
      }
      connected = up;
    }
    void check();
    const interval = setInterval(check, 10000);
    return () => { stopped = true; clearInterval(interval); };
  }, [refreshAccounts]);

  function addCustomer(code: string) {
    setCustomerCodes(prev => prev.includes(code) ? prev : [...prev, code]);
  }

  function addAccount(account: AccountResponse) {
    version.current++;
    addCustomer(account.customerCode);
    setAccounts(prev => [...prev.filter(a => a.accountNumber !== account.accountNumber), account]);
  }

  const ensureDemoAccounts = (api = paymentApi) => prepareDemoAccounts(api, () => refreshAccounts(api));
  return { accounts, customerCodes, backendStatus, refreshError, refreshAccounts, ensureDemoAccounts, addCustomer, addAccount };
}
