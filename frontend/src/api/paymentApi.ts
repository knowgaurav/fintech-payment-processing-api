import type {
  AccountResponse,
  AccountStatementEntryResponse,
  AccountStatus,
  AccountType,
  ConsumedPaymentEventResponse,
  CustomerFinancialSummaryResponse,
  CustomerResponse,
  KycStatus,
  LedgerTransactionResponse,
  PageResponse,
  PaymentAttemptResponse,
  PaymentDetailResponse,
  PaymentMethod,
  PaymentResponse,
  PaymentStatus,
  ProblemDetailError,
  WireTraceEntry,
} from '../types/payment';

export class ApiError extends Error {
  readonly status: number;
  readonly problem: ProblemDetailError;

  constructor(status: number, problem: ProblemDetailError) {
    super(problem.detail || problem.title || `HTTP ${status}`);
    this.status = status;
    this.problem = problem;
  }
}

export interface ApiCallResult<T> {
  data: T;
  status: number;
  replayed: boolean;
  requestId: string | null;
}

type TraceListener = (entry: WireTraceEntry) => void;

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '';
let traceListener: TraceListener | null = null;

export function setWireTraceListener(listener: TraceListener | null): void {
  traceListener = listener;
}

export function createPaymentApi(observe?: TraceListener) {
  let sequence = 0;
  async function request<T>(
    method: string,
    path: string,
    options?: {
      body?: unknown;
      idempotencyKey?: string;
      silent?: boolean;
    }
  ): Promise<ApiCallResult<T>> {
    const started = performance.now();
    const index = ++sequence;
    const sentAt = new Date().toISOString();
    function report(entry: WireTraceEntry) {
      if (!options?.silent) traceListener?.(entry);
      observe?.({ ...entry, index, sentAt });
    }
    const headers: Record<string, string> = {
      Accept: 'application/json',
    };
    if (options?.body !== undefined) {
      headers['Content-Type'] = 'application/json';
    }
    if (options?.idempotencyKey && options.idempotencyKey.trim().length > 0) {
      headers['Idempotency-Key'] = options.idempotencyKey.trim();
    }

    let response: Response;
    try {
      response = await fetch(`${API_BASE}${path}`, {
        method,
        headers,
        body: options?.body !== undefined ? JSON.stringify(options.body) : undefined,
      });
    } catch (networkErr) {
      const durationMs = Math.round(performance.now() - started);
      if (observe || (!options?.silent && traceListener)) {
        report({
          id: crypto.randomUUID(),
          timestamp: new Date().toISOString(),
          method,
          path,
          status: 0,
          durationMs,
          requestId: null,
          idempotencyKey: options?.idempotencyKey ?? null,
          idempotencyReplayed: false,
          errorCode: 'NETWORK_UNREACHABLE',
          requestBody: options?.body,
          responseBody: { detail: 'Could not connect to Spring Boot backend on port 8080' },
        });
      }
      throw new ApiError(0, {
        status: 0,
        errorCode: 'NETWORK_UNREACHABLE',
        detail: 'Backend unreachable. Start Spring Boot on http://localhost:8080.',
      });
    }

    const durationMs = Math.round(performance.now() - started);
    const requestId = response.headers.get('X-Request-Id');
    const replayed = response.headers.get('Idempotency-Replayed') === 'true';

    const rawText = await response.text();
    let parsed: unknown = null;
    if (rawText) {
      try {
        parsed = JSON.parse(rawText);
      } catch {
        parsed = rawText;
      }
    }

    const errorCode =
      !response.ok && parsed && typeof parsed === 'object' && 'errorCode' in parsed
        ? String((parsed as ProblemDetailError).errorCode)
        : null;

    if (observe || (!options?.silent && traceListener)) {
      report({
        id: crypto.randomUUID(),
        timestamp: new Date().toISOString(),
        method,
        path,
        status: response.status,
        durationMs,
        requestId,
        idempotencyKey: options?.idempotencyKey ?? null,
        idempotencyReplayed: replayed,
        errorCode,
        requestBody: options?.body,
        responseBody: parsed,
      });
    }

    if (!response.ok) {
      const problem: ProblemDetailError =
        parsed && typeof parsed === 'object'
          ? { status: response.status, ...(parsed as Partial<ProblemDetailError>) }
          : { status: response.status, detail: rawText || response.statusText };
      throw new ApiError(response.status, problem);
    }

    return {
      data: parsed as T,
      status: response.status,
      replayed,
      requestId,
    };
  }

  return {
    checkHealth: () =>
      request<{ status: string }>('GET', '/actuator/health', { silent: true }),

    // Customers & Accounts
    createCustomer: (payload: {
      customerCode: string;
      fullName: string;
      email: string;
      kycStatus: KycStatus;
    }) => request<CustomerResponse>('POST', '/api/v1/customers', { body: payload }),

    getCustomer: (customerCode: string) =>
      request<CustomerResponse>('GET', `/api/v1/customers/${encodeURIComponent(customerCode)}`),

    getCustomerSummary: (customerCode: string) =>
      request<CustomerFinancialSummaryResponse>(
        'GET',
        `/api/v1/customers/${encodeURIComponent(customerCode)}/summary`
      ),

    createAccount: (payload: {
      customerCode: string;
      accountType: AccountType;
      currency: string;
      initialBalance: number;
    }) => request<AccountResponse>('POST', '/api/v1/accounts', { body: payload }),

    getAccount: (accountNumber: string) =>
      request<AccountResponse>('GET', `/api/v1/accounts/${encodeURIComponent(accountNumber)}`),

    getAccountStatement: (accountNumber: string, page = 0, size = 15) =>
      request<PageResponse<AccountStatementEntryResponse>>(
        'GET',
        `/api/v1/accounts/${encodeURIComponent(accountNumber)}/statement?page=${page}&size=${size}`
      ),

    updateAccountStatus: (accountNumber: string, status: AccountStatus) =>
      request<AccountResponse>(
        'PATCH',
        `/api/v1/accounts/${encodeURIComponent(accountNumber)}/status`,
        { body: { status } }
      ),

    // Payments
    createPayment: (
      payload: {
        orderReference: string;
        customerId: string;
        amount: number;
        currency: string;
        paymentMethod: PaymentMethod;
      },
      idempotencyKey?: string
    ) => request<PaymentResponse>('POST', '/api/v1/payments', { body: payload, idempotencyKey }),

    getPaymentByReference: (paymentReference: string) =>
      request<PaymentResponse>(
        'GET',
        `/api/v1/payments/reference/${encodeURIComponent(paymentReference)}`
      ),

    getPaymentDetails: (paymentReference: string) =>
      request<PaymentDetailResponse>(
        'GET',
        `/api/v1/payments/reference/${encodeURIComponent(paymentReference)}/details`
      ),

    updatePaymentStatus: (
      paymentReference: string,
      payload: { status: PaymentStatus; failureReason?: string }
    ) =>
      request<PaymentResponse>(
        'PATCH',
        `/api/v1/payments/reference/${encodeURIComponent(paymentReference)}/status`,
        { body: payload }
      ),

    getPaymentAttempts: (paymentReference: string) =>
      request<PaymentAttemptResponse[]>(
        'GET',
        `/api/v1/payments/reference/${encodeURIComponent(paymentReference)}/attempts`
      ),

    retryPayment: (paymentReference: string) =>
      request<PaymentResponse>(
        'POST',
        `/api/v1/payments/reference/${encodeURIComponent(paymentReference)}/retry`
      ),

    // ACID Ledger Transactions
    deposit: (
      payload: { accountNumber: string; amount: number; description?: string },
      idempotencyKey?: string
    ) =>
      request<LedgerTransactionResponse>('POST', '/api/v1/transactions/deposit', {
        body: payload,
        idempotencyKey,
      }),

    withdraw: (
      payload: { accountNumber: string; amount: number; description?: string },
      idempotencyKey?: string
    ) =>
      request<LedgerTransactionResponse>('POST', '/api/v1/transactions/withdraw', {
        body: payload,
        idempotencyKey,
      }),

    transfer: (
      payload: {
        sourceAccountNumber: string;
        destinationAccountNumber: string;
        amount: number;
        description?: string;
      },
      idempotencyKey?: string
    ) =>
      request<LedgerTransactionResponse>('POST', '/api/v1/transactions/transfer', {
        body: payload,
        idempotencyKey,
      }),

    settlePayment: (
      paymentReference: string,
      payload: {
        sourceAccountNumber: string;
        destinationAccountNumber: string;
        description?: string;
      },
      idempotencyKey?: string
    ) =>
      request<LedgerTransactionResponse>(
        'POST',
        `/api/v1/transactions/settle-payment/${encodeURIComponent(paymentReference)}`,
        { body: payload, idempotencyKey }
      ),

    reverseTransaction: (transactionReference: string, idempotencyKey?: string) =>
      request<LedgerTransactionResponse>(
        'POST',
        `/api/v1/transactions/${encodeURIComponent(transactionReference)}/reverse`,
        { idempotencyKey }
      ),

    getTransaction: (transactionReference: string) =>
      request<LedgerTransactionResponse>(
        'GET',
        `/api/v1/transactions/${encodeURIComponent(transactionReference)}`
      ),

    // Kafka Payment Event Audit
    getAllAuditEvents: (page = 0, size = 20, silent = false) =>
      request<PageResponse<ConsumedPaymentEventResponse>>(
        'GET',
        `/api/v1/payment-events?page=${page}&size=${size}`,
        { silent }
      ),

    getAuditEventsForPayment: (paymentReference: string, silent = false) =>
      request<ConsumedPaymentEventResponse[]>(
        'GET',
        `/api/v1/payment-events/payment/${encodeURIComponent(paymentReference)}`,
        { silent }
      ),
  };
}

export const paymentApi = createPaymentApi();
export type PaymentApi = typeof paymentApi;
