# Workspace isolation audit (production readiness)

- [x] Architecture + ownership inventory for every workspace-owned resource.
- [x] Bug A (banner leak): evidence chain captured (server returns only own rows; client workspace hint was authoritative).
- [x] Bug B (company flash): workspace-scoped cache/offline/startup fix.
- [x] Canonical helpers: workspaceQueryKey / workspaceStorageKey / requireWorkspace / workspace-aware upload.
- [x] Database, RLS, RPC and privileged-path authorization audit.
- [x] Realtime, storage and preloader scoping audit (storage write policies tightened).
- [x] Automated regression tests (cross-read, cross-write, offline, late response, realtime, generic-key ban).
- [x] Two-workspace verification matrix + production verdict.
- [ ] BLOCKER: visitor/public access is authorized by a client-supplied workspace header (awaiting decision).
- [x] Multi-workspace accounts: membership-validated selection (0 = denied, 1 = auto, 2+ = explicit picker) in DB (authorized_tenant_id) and client (workspaceMembership.ts).
- [ ] BLOCKER: packaged APK offline isolation — manual run required (docs/offline-apk-isolation-test.md).
- [ ] Offline-mode A/B isolation not verifiable in dev (no service worker); retest on a packaged build.

# Current work

- [x] Enforce stored package prices for pending checkouts across all tenants; preserve configured secret prices and validated discovery checkouts.
- [x] Correct existing mismatched pending checkouts without changing completed orders or manual delivery.
- [x] Verify the deployed trigger and zero incorrect pending fixed-price checkouts; 14 regression tests pass, including real PostgreSQL trigger execution in the local test database.

- [x] Remove the second component-chunk loading boundary from platform admin route shells; seven loading tests pass and public login entry opens without runtime errors.
- [ ] Verify reseller details with an authenticated super-admin session; external unmanaged authentication is unavailable to browser tooling.

- [ ] Handle existing owner emails as a safe conflict during tenant creation and verify the deployed response.

- [x] Restore returning tenant website visitors from their saved verified phone after the page hydrates; keep offline registration step when incomplete.
- [x] Keep the login form hidden until saved-phone restoration finishes, so returning visitors never see it flash.
- [x] Keep newly verified visitors on Offline Mode; prevent the departing login page from overriding OTP navigation with Providers.
- [x] Consolidate tenant APK startup into one native handoff; suppress its duplicate web splash and wait for a rendered app surface.
- [ ] Confirm the handoff on a newly built Android APK; blocked until an APK is rebuilt and tested on a phone.
- [ ] Verify installed Delivery APK version with device-side evidence; blocked until a phone is connected, so add server-visible version telemetry.
- [ ] Diagnose and fix ONLINE dispatch using fresh production data and current code paths.
- [ ] Diagnose and fix SMS receive/logging, including runtime permission and device identity handling.
- [ ] Diagnose and fix tenant PIN propagation through every USSD flow.
- [ ] Add focused automated tests and produce evidence without claiming phone-level success prematurely.
- [ ] Fix tenant Android/PWA bottom movement, covered phone/code fields, and the white bottom banner.
- [x] Play the supplied full voice prompt whenever the login phone-number field is tapped.
- [x] Play the supplied full OTP prompt when the code screen appears and whenever an OTP field is tapped.
- [x] Add a small APK test button on the providers page (to confirm new builds reach the APK).
- [x] Remove Najax logo/colours flash before tenant branding loads (admin login + app start).
- [ ] APK: bundle voice prompts locally, faster splash, payment status re-check on app resume.
- [x] Keep phone/OTP inputs above the Android keyboard and verify the APK live handoff that carries published web changes.

- [x] Bank gateway: classify empty/wrong faahfaahin as unmatched (single complete receiver only), list bank unmatched for super admin and tenant staff, include in dashboard count; 6 tests pass.
- [ ] Awdheegle and Najax: show bank unmatched in their own unmatched pages and add manual resend; must be done in those projects.
- [ ] Verify the Bank Gateway unmatched list in a signed-in super-admin session; sign-in is unavailable to browser tooling.
