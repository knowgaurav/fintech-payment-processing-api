# ClearLedger frontend

Use Node 22 or newer. From this directory run `npm ci`, then `npm run dev`. Vite serves the UI on port 5173 and proxies API requests to Spring Boot on port 8080. Set `VITE_BACKEND_URL` to use another backend.

Run `npm test` for the component and scenario tests. They use Node’s test runner, jsdom and an in-memory API. No ports, database or Kafka broker are required. Run `npm run build` for the TypeScript checks and production bundle.

## Try it locally

1. Start the backend, then open the simulator. Select a scenario to preview the steps. Only **Run scenario** starts the requests that change data.
2. Run **Payment settlement** with a development database. Guided tests use CUST-SIM-01 and MERCH-SIM-01 in USD. They can create and fund demo accounts. Rerunning settlement moves another $125.
3. Open **Payment record** to inspect attempts, consumed events and ledger entries. Use **HTTP trace** for the last 60 captured requests. Health checks and background audit polls are omitted.
4. Choose **Manual** to change a payment one step at a time. **Mark succeeded** changes status only. **Settle payment** moves funds. Completed settlements can be reversed from the payment record.
5. Use **Accounts & ledger** to review the statement and **Event audit** to search by payment reference. A pending audit means event delivery has not been confirmed.

## Where to make changes

| Change | File |
| --- | --- |
| Navigation and connection status | src/App.tsx and src/hooks/useAccounts.ts |
| Demo wallets | src/api/demoAccounts.ts |
| Scenario names, step descriptions and explanations | src/simulator/scenarios.ts |
| API calls and checks for each guided run | src/simulator/runScenario.ts |
| Manual lifecycle and settlement | src/simulator/usePayment.ts and PaymentControls.tsx |
| Account tools | src/ledger/ |
| Request and response handling | src/api/paymentApi.ts |
| Design and breakpoints | src/styles/ |
| UI regression tests and sample API | tests/app.test.mjs and tests/fixture.mjs |

When adding a scenario, define its steps, add its runner and map its illustration symbol. Call completeStep once per confirmed step. Add a passing test and a failure case that would catch a false positive.

## Technical view

Choose **Technical** to preview the selected scenario or inspect a guided or manual run. The preview describes the service methods and expected table effects. Expand a step for the transaction boundaries, locking and idempotency rules. Use **Database changes**, **Kafka events** and **HTTP calls** to inspect results. **Refresh data** reads the payment and audit again. **Run again** starts a new simulation and can change balances.

The simulator records its own requests, including background audit polls, in memory. Clearing the global HTTP drawer leaves this sequence intact. A new scenario or a new payment replaces the current trace. Parallel transfers are shown in send order, which cannot establish database commit order.

Use **Inspect saved payment** with a payment reference from Event audit for a read-only lookup. The API exposes the payment, attempts, linked transactions, ledger entries and consumed events. The view labels balances reconstructed from one signed ledger entry and its balance_after value. When a balance cannot be established the view shows a dash. Original HTTP traffic, SQL execution, lock timings and outbox lease state cannot be retrieved from these endpoints. The outbox path describes backend behavior, with delivery confirmed independently through the audit API.
