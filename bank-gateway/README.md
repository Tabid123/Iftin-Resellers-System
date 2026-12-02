# Iftin Bank Gateway (staged foundation)

This module lives in Iftin Resellers System. It must not replace existing bank endpoints until integration tests and bank cutover approval.

- One bank contract: `AccNo`, `TranNo`, `TranAmt`, `DrCr`, `CurrencyCode`.
- Routing identity: bank + verified beneficiary account number (string; preserve leading zeroes).
- Tenant apps: map to an existing tenant UUID, never search payment requests across tenants.
- Independent apps: Najax and Awdheegle remain separate repositories and databases. Forward to fixed trusted server-side adapters using distinct credentials; never expose secrets to browsers.
- Disabled/unregistered accounts are not delivered. A debit never triggers a package.
- Inbox deduplication is atomic by bank/account/transaction; conflicting repeats require review.
- SQL is a reviewable schema draft, not an applied migration. No routes are pre-enabled. No actual account numbers are guessed.
- Gateway login/verification, verified route provisioning, worker/outbox retries, tenant-safe activation, standalone adapters, admin UI, negative tests and cutover are still required. Do not expose this module as a live bank integration before those gates pass.
- Current Najax, Awdheegle and reseller endpoints are intentionally unchanged. Bank must confirm that AccNo is the beneficiary account and the acknowledgement/retry semantics before rollout.
