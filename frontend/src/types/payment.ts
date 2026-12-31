export type PaymentStatus = 'CREATED' | 'PROCESSING' | 'SUCCESS' | 'FAILED' | 'CANCELLED';
export type PaymentMethod = 'CARD' | 'UPI' | 'BANK_TRANSFER' | 'WALLET';
export type AttemptStatus = 'INITIATED' | 'PROCESSING' | 'SUCCESS' | 'FAILED' | 'CANCELLED';
export type PaymentEventType =
  | 'PAYMENT_CREATED'
  | 'PAYMENT_PROCESSING'
  | 'PAYMENT_SUCCEEDED'
  | 'PAYMENT_FAILED'
  | 'PAYMENT_CANCELLED'
  | 'PAYMENT_RETRIED';

export type KycStatus = 'PENDING' | 'VERIFIED' | 'SUSPENDED';
export type AccountType = 'CUSTOMER_WALLET' | 'MERCHANT_SETTLEMENT' | 'ESCROW' | 'FEE_REVENUE';
export type AccountStatus = 'ACTIVE' | 'FROZEN' | 'CLOSED';
export type LedgerTransactionType = 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER' | 'PAYMENT_SETTLEMENT' | 'REFUND';
export type LedgerTransactionStatus = 'COMPLETED' | 'FAILED' | 'REVERSED';
export type LedgerEntryType = 'DEBIT' | 'CREDIT';

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface PaymentResponse {
  id: number;
  paymentReference: string;
  orderReference: string;
  customerId: string;
  amount: number;
  currency: string;
  paymentMethod: PaymentMethod;
  status: PaymentStatus;
  failureReason: string | null;
  attemptCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface PaymentAttemptResponse {
  id: number;
  paymentReference: string;
  attemptNumber: number;
  status: AttemptStatus;
  failureReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface CustomerSummary {
  customerCode: string;
  fullName: string;
  email: string;
  kycStatus: KycStatus;
}

export interface PaymentDetailResponse {
  payment: PaymentResponse;
  customer: CustomerSummary | null;
  sourceAccountNumber: string | null;
  destinationAccountNumber: string | null;
  attempts: PaymentAttemptResponse[];
  ledgerTransactions: LedgerTransactionResponse[];
}

export interface AccountResponse {
  id: number;
  accountNumber: string;
  customerCode: string;
  customerName: string;
  accountType: AccountType;
  currency: string;
  balance: number;
  status: AccountStatus;
  createdAt: string;
  updatedAt: string;
}

export interface CustomerResponse {
  id: number;
  customerCode: string;
  fullName: string;
  email: string;
  kycStatus: KycStatus;
  accounts: AccountResponse[];
  createdAt: string;
  updatedAt: string;
}

export interface CurrencyBalanceSummary {
  currency: string;
  accountCount: number;
  totalBalance: number;
}

export interface CustomerPaymentSummary {
  totalPayments: number;
  successfulPayments: number;
  totalSettledAmount: number;
}

export interface CustomerFinancialSummaryResponse {
  customerCode: string;
  fullName: string;
  email: string;
  kycStatus: KycStatus;
  balancesByCurrency: CurrencyBalanceSummary[];
  paymentSummary: CustomerPaymentSummary;
}

export interface AccountStatementEntryResponse {
  entryId: number;
  transactionReference: string;
  transactionType: LedgerTransactionType;
  transactionStatus: LedgerTransactionStatus;
  entryType: LedgerEntryType;
  amount: number;
  currency: string;
  balanceAfter: number;
  counterpartyAccountNumber: string | null;
  paymentReference: string | null;
  description: string | null;
  createdAt: string;
}

export interface LedgerEntryResponse {
  id: number;
  accountNumber: string;
  customerCode: string;
  entryType: LedgerEntryType;
  amount: number;
  currency: string;
  balanceAfter: number;
  createdAt: string;
}

export interface LedgerTransactionResponse {
  id: number;
  transactionReference: string;
  transactionType: LedgerTransactionType;
  status: LedgerTransactionStatus;
  paymentReference: string | null;
  sourceAccountNumber: string | null;
  destinationAccountNumber: string | null;
  amount: number;
  currency: string;
  description: string | null;
  failureReason: string | null;
  entries: LedgerEntryResponse[];
  createdAt: string;
}

export interface ConsumedPaymentEventResponse {
  id: number;
  eventId: string;
  eventType: PaymentEventType;
  paymentReference: string;
  orderReference: string;
  paymentStatus: PaymentStatus;
  amount: number;
  currency: string;
  attemptNumber: number;
  schemaVersion: number;
  topic: string;
  kafkaPartition: number | null;
  kafkaOffset: number | null;
  eventOccurredAt: string;
  consumedAt: string;
}

export interface ProblemDetailError {
  type?: string;
  title?: string;
  status: number;
  detail?: string;
  instance?: string;
  errorCode?: string;
  timestamp?: string;
  violations?: { field: string; message: string }[];
}

export interface WireTraceEntry {
  index?: number;
  sentAt?: string;
  id: string;
  timestamp: string;
  method: string;
  path: string;
  status: number;
  durationMs: number;
  requestId: string | null;
  idempotencyKey: string | null;
  idempotencyReplayed: boolean;
  errorCode: string | null;
  requestBody?: unknown;
  responseBody?: unknown;
}
