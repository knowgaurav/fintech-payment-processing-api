import { ArrowLeftRight, CopyCheck, CreditCard, RotateCcw, ShieldAlert } from 'lucide-react';

export const scenarios = {
  settlement: {
    explanation: "MySQL commits the debit, credit and payment status together. The same transaction writes an outbox event. A background worker sends it to Kafka, and a consumer records its unique ID in the audit log.",
    title: 'Payment settlement', hint: 'Buyer to merchant', icon: CreditCard,
    description: 'Move $125 from a buyer to a merchant and verify both sides of the payment.',
    steps: [
      ['Prepare accounts', 'Find or create the demo buyer and merchant wallets.'],
      ['Create payment', 'Request a $125.00 UPI payment.'],
      ['Settle funds', 'Record a debit and a matching credit in one transaction.'],
      ['Verify events', 'Check that Kafka delivered both payment events.'],
    ],
  },
  retry: {
    explanation: "A failed attempt stays in the history. The API rejects a direct change to processing with HTTP 409. The retry endpoint starts a separate attempt and publishes a new event.",
    title: 'Failure and retry', hint: 'Recover a failed payment', icon: RotateCcw,
    description: 'Simulate a bank timeout and recover the $85 card payment on a second attempt.',
    steps: [
      ['Create payment', 'Start an $85.00 card payment.'],
      ['Simulate a timeout', 'Fail the first attempt during processing.'],
      ['Check the retry rule', 'Confirm that a direct status change is blocked.'],
      ['Retry payment', 'Complete the second attempt and check the event log.'],
    ],
  },
  replay: {
    explanation: "The API stores a fingerprint of the request with its idempotency key. Matching requests reuse the payment. A different amount with the same key returns HTTP 409.",
    title: 'Duplicate request', hint: 'Test idempotency', icon: CopyCheck,
    description: 'Send a payment twice with the same key, then change the amount to test conflict handling.',
    steps: [
      ['Create payment', 'Use a unique key for a $210.00 payment.'],
      ['Repeat the request', 'Expect the original payment reference back.'],
      ['Change the amount', 'Check that the API rejects the same key with a different amount.'],
      ['Verify events', 'Look for one payment creation event.'],
    ],
  },
  rollback: {
    explanation: "Insufficient funds roll back the settlement. The backend records the failure in a separate transaction, so the failed attempt remains visible in the ledger.",
    title: 'Insufficient funds', hint: 'Verify rollback', icon: ShieldAlert,
    description: 'Try to spend more than the wallet holds and check that no money moves.',
    steps: [
      ['Create payment', 'Request $5,000 more than the buyer’s balance.'],
      ['Attempt settlement', 'Expect an insufficient funds response.'],
      ['Compare balances', 'Check that both account balances stayed the same.'],
      ['Check the ledger', 'Confirm the failed transaction is recorded separately.'],
    ],
  },
  burst: {
    explanation: "Each transfer locks the two accounts in the same order, regardless of direction. The test checks all six responses and both final balances. No payment events are needed.",
    title: 'Concurrent transfers', hint: 'Test account locking', icon: ArrowLeftRight,
    description: 'Send six $15 transfers in opposite directions at once and compare the balances.',
    steps: [
      ['Prepare accounts', 'Fund both demo wallets if needed.'],
      ['Read balances', 'Record the starting balance of each wallet.'],
      ['Send six transfers', 'Run three transfers in each direction at the same time.'],
      ['Compare balances', 'Check each wallet against its starting balance.'],
    ],
  },
};

export type Scenario = keyof typeof scenarios;
export const scenarioIds = Object.keys(scenarios) as Scenario[];
