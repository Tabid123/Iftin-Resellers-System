-- Test telemetry: startup/scroll/crash only, no personal data.
create table if not exists public.native_telemetry_events (
  id bigint generated always as identity primary key,
  tenant_slug text not null default '',
  event text not null check (event in ('startup','scroll','crash')),
  startup_ms bigint,
  total_frames int,
  jank_frames int,
  crash_class text,
  android_sdk int,
  app_version text,
  created_at timestamptz not null default now()
);
alter table public.native_telemetry_events enable row level security;
drop policy if exists "anon insert telemetry" on public.native_telemetry_events;
create policy "anon insert telemetry" on public.native_telemetry_events
  for insert to anon, authenticated with check (true);
-- No select policy for anon: only service role / dashboard can read.
