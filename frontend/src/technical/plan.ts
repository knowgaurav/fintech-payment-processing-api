import type { Scenario } from '../simulator/scenarios';

export const mechanics = {
  accounts: ['Prepare accounts', 'CustomerAccountService', 'Look up the demo wallets. A missing customer or account is created first. A positive opening balance also creates a deposit and a credit entry.'],
  create: ['Create payment', 'PaymentService', 'Check the idempotency key and request hash. One transaction inserts the payment in CREATED, attempt 1 in INITIATED and the PAYMENT_CREATED outbox event.'],
  settle: ['Settle funds', 'LedgerTransactionService', 'Lock the payment and both accounts in ascending account ID order. Check currencies and funds. Debit the buyer, credit the merchant, update the payment and attempt to SUCCESS, and write the ledger and PAYMENT_SUCCEEDED event in one commit.'],
  processing: ['Start processing', 'PaymentService', 'Lock the payment, validate CREATED → PROCESSING and update the latest attempt. Queue PAYMENT_PROCESSING in the same transaction.'],
  failed: ['Fail attempt', 'PaymentService', 'Store the failure reason on the payment and latest attempt. Queue PAYMENT_FAILED without moving funds.'],
  blocked: ['Reject status change', 'PaymentService', 'A failed payment cannot move directly to PROCESSING. The API returns HTTP 409 without opening another attempt.'],
  retry: ['Start retry', 'PaymentService', 'Lock the failed payment, check the retry limit, increment the attempt count and insert a new PROCESSING attempt. Queue PAYMENT_RETRIED.'],
  success: ['Mark successful', 'PaymentService', 'Update the payment and latest attempt to SUCCESS. This status-only operation creates an outbox event without writing a settlement.'],
  cancelled: ['Cancel payment', 'PaymentService', 'Cancel the open payment and its latest attempt. Queue PAYMENT_CANCELLED.'],
  replay: ['Replay original request', 'PaymentService', 'The same key and matching request hash return the original payment with HTTP 200. No extra payment, attempt or outbox row is created.'],
  conflict: ['Reject changed amount', 'PaymentService', 'The stored request hash differs for the same key. Return HTTP 409 and leave the original payment unchanged.'],
  rollback: ['Roll back settlement', 'LedgerTransactionService', 'Insufficient funds abort the settlement. Both balances and the payment keep their previous values. No success event is queued.'],
  failureAudit: ['Record failed transaction', 'TransactionFailureAuditService', 'After rollback, REQUIRES_NEW opens a separate transaction for a FAILED ledger row. Check the payment details for this row and zero ledger entries.'],
  transfer: ['Transfer funds', 'LedgerTransactionService', 'Each transfer locks both accounts in ascending ID order and commits its own debit and credit. Direct transfers bypass the payment outbox.'],
  burst: ['Send six transfers', 'LedgerTransactionService', 'Three transfers in each direction run concurrently. Each commits separately. Compare both wallet balances after all six responses. Request order does not imply commit order.'],
  deposit: ['Fund wallet', 'LedgerTransactionService', 'Credit the wallet and record a deposit transaction and ledger entry. This setup step is separate from payment settlement.'],
  reverse: ['Reverse transaction', 'LedgerTransactionService', 'Mark the original transaction REVERSED. Lock the accounts and post a compensating REFUND with opposite ledger entries. The original payment status is retained.'],
  relay: ['Publish outbox events', 'OutboxEventProcessor', 'After each payment commit, a worker selects the next eligible event per payment using FOR UPDATE SKIP LOCKED. It leases the row, publishes to Kafka using the payment reference as key, then marks it PUBLISHED after acknowledgement. Failed sends can retry.'],
  consume: ['Audit Kafka delivery', 'ConsumedPaymentEventService', 'The consumer uses INSERT IGNORE on the unique event_id. The audit API reports the topic, partition, offset and consumption time. Delivery can overlap later payment operations.'],
  read: ['Read back records', 'MySQL via REST', 'Compare the payment, attempt history, ledger rows and account balances returned by the API. Reads do not modify a payment.'],
  error: ['Request failed', 'HTTP response', 'Inspect the error and refresh the records before retrying. A network failure alone cannot establish whether the server committed a change.'],
} as const;
export type Phase = keyof typeof mechanics;

const paths: Record<Scenario, Phase[]> = {
  settlement: ['create', 'settle'],
  retry: ['create', 'processing', 'failed', 'blocked', 'retry', 'success'],
  replay: ['create', 'replay', 'conflict'],
  rollback: ['create', 'rollback', 'failureAudit'],
  burst: ['burst'],
};

export function plan(id: Scenario): Phase[] {
  return ['accounts', ...paths[id], 'read', ...(id === 'burst' ? [] : ['relay', 'consume'] as const)];
}
