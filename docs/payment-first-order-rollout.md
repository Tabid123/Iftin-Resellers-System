# Tenant-wide payment-first order rollout (draft; not deployed)

Incident: duplicate checkout writes created real tenant order rows before receipt verification. For orders created 2026-12-07 through 2026-12-10 14:00 UTC, 83 rows in 6 tenants still had pending_payment, 68 of them marked delivered. Delivery status is not evidence of an actual carrier charge.

## Invariant
A checkout attempt is not an order. The order list and delivery queue must have zero entries for an unpaid checkout. Keep non-order attempts separately (including offline sync) and retain existing records for reconciliation. For rewards, credit or staff-approved adjustments, only an audited, verified eligible settlement can take the place of a cash receipt; if the business allows no such exceptions, block those routes at cutover.

## Implementation sequence
1. Inventory current web/native/app, SMS, wallet, bank, partner and admin write paths. Migrate the offline intent writer away from orders. Use a stable attempt ID and a tenant-scoped deduplication key across retries. Preserve the original purchase time. Verify checkout still works if a receipt arrives before the device reconnects.
2. Authorize creation server-side from a verified receipt (or approved settlement). Verify tenant, receiving account, amount/currency and originating checkout; atomically claim the immutable receipt identifier and create at most one order plus a uniquely keyed dispatch claim. Never trust a client-supplied paid flag. Separately audit the historic unmatched/manual paths and do not let a retry record payment.
3. Ship compatible readers and writers before enabling the database invariant. Old app clients that still insert orders directly need an update or a supported compatibility route. Validate each provider in staging. Enable a staged tenant rollout, then tighten database enforcement; do not delete historic rows or replay delivery.
4. Regression checks: no receipt = no order/queue; late receipt matched once; duplicate callback/repeated taps/reconnect = one paid order; wrong tenant/amount = no order; two distinct valid receipts = two orders; no paid-state mutation on retry; legacy unpaid cannot be queued after cutover. Validate both browser and Android, with no live payment for test.

This draft branch moves offline app sync and compatible legacy unpaid inserts to payment attempts, blocks anonymous direct orders and pending-order dispatch, and checks the matched offline payer, receiving line and receipt reference before applying a payment. It deliberately does not alter historical order rows.

Remaining before release: validate all paid providers with their webhook/device staging fixtures, confirm authorized manual/credit flows use a verifiable settlement path (the present authenticated admin write path is separate), and validate receipt-before-sync recovery. It currently leaves early/unprovable receipts for review rather than guessing a match. Roll out database/RPC and Edge compatibility before the new web/Android bundle; use a canary rather than changing all tenants blindly.
