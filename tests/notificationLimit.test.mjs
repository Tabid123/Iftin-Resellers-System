import { readFileSync } from "node:fs";
import assert from "node:assert/strict";

const migration = readFileSync(
  new URL("../supabase/migrations/20261228110000_notification_limits.sql", import.meta.url),
  "utf8",
);
const edge = readFileSync(
  new URL("../supabase/functions/send-tenant-notification/index.ts", import.meta.url),
  "utf8",
);
const ui = readFileSync(
  new URL("../src/components/admin/SendNotification.tsx", import.meta.url),
  "utf8",
);

// Plan 2 defaults: 1/day, 4/week, 6h cooldown.
assert.match(migration, /daily_limit int not null default 1/);
assert.match(migration, /weekly_limit int not null default 4/);
assert.match(migration, /cooldown_hours numeric not null default 6/);
// Mogadishu day/week, super-admin sends logged but not counted.
assert.match(migration, /Africa\/Mogadishu/);
assert.match(migration, /not is_super_admin/);
// Atomic claim + undeletable log for tenants.
assert.match(migration, /pg_advisory_xact_lock/);
assert.match(migration, /revoke all on public\.notification_send_log from anon, authenticated/);
// Direct-write bypass closed.
assert.match(migration, /revoke insert, update, delete on public\.notifications from anon, authenticated/);
assert.match(migration, /drop policy if exists tenant_isolation on public\.notifications/);
// Edge enforces with Somali 429, in-app and push share one claim.
assert.match(edge, /claim_notification_send/);
assert.match(edge, /429/);
assert.match(edge, /Xadka maanta waa buuxaa/);
assert.match(edge, /channel === 'in_app'/);
// UI routes both modes through edge, shows quota, disables when blocked.
assert.doesNotMatch(ui, /from\("notifications"\)\.insert/);
assert.doesNotMatch(ui, /\.delete\(\)\s*\.eq\("id"/);
assert.match(ui, /get_notification_quota/);
assert.match(ui, /quotaBlocked/);
assert.match(ui, /Maanta:/);


// Tenant sees remaining, super admin edits per-tenant limits (RLS already
// super-admin-write in migration above, so no new migration needed).
const limitSettings = readFileSync(
  new URL("../src/components/platform/NotificationLimitSettings.tsx", import.meta.url),
  "utf8",
);
const resellerDetail = readFileSync(
  new URL("../src/components/pages/platform/ResellerDetailPage.tsx", import.meta.url),
  "utf8",
);
assert.match(ui, /Maanta u dhiman/);
assert.match(ui, /Toddobaadka u dhiman/);
assert.match(ui, /daily_limit - quota\.daily_used/);
assert.match(ui, /weekly_limit - quota\.weekly_used/);
assert.match(migration, /notification limits super admin update/);
assert.match(limitSettings, /tenant_notification_limits/);
assert.match(limitSettings, /daily_limit: dailyNum/);
assert.match(limitSettings, /weekly_limit: weeklyNum/);
assert.match(limitSettings, /cooldown_hours: cooldownNum/);
assert.match(resellerDetail, /NotificationLimitSettings/);

console.log("notificationLimit: all assertions passed");

// Regression 2026-12-29: make_interval(hours => double) does not exist in
// Postgres; quota RPCs errored and every send failed. Fix uses secs.
const quotaFix = readFileSync(
  new URL("../supabase/migrations/20261229141000_fix_notification_quota_interval.sql", import.meta.url),
  "utf8",
);
assert.doesNotMatch(quotaFix, /make_interval\(hours =>/);
assert.match(quotaFix, /make_interval\(secs => \(v_cooldown \* 3600\)::double precision\)/);
console.log("notification quota interval fix ok");
