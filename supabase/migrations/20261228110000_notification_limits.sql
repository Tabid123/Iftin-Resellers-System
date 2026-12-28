-- Notification limit Plan 2 (Saabir, 2026-12-28):
-- tenant announcement 1/day, 4/week, 6h cooldown. Super admin unlimited
-- but logged. In-app + push count together (one log row per announcement).
-- Order notifications never touch this log, so they are not counted.

create table if not exists public.tenant_notification_limits (
  tenant_id uuid primary key references public.tenants(id) on delete cascade,
  daily_limit int not null default 1 check (daily_limit >= 0),
  weekly_limit int not null default 4 check (weekly_limit >= 0),
  cooldown_hours numeric not null default 6 check (cooldown_hours >= 0),
  updated_at timestamptz not null default now()
);

create table if not exists public.notification_send_log (
  id uuid primary key default gen_random_uuid(),
  tenant_id uuid not null references public.tenants(id) on delete cascade,
  sender_id uuid not null,
  channel text not null check (channel in ('in_app', 'push')),
  is_super_admin boolean not null default false,
  notification_id uuid references public.notifications(id) on delete set null,
  created_at timestamptz not null default now()
);

create index if not exists notification_send_log_tenant_created_idx
  on public.notification_send_log (tenant_id, created_at desc);

alter table public.tenant_notification_limits enable row level security;
alter table public.notification_send_log enable row level security;

-- Who may see a tenant's quota: its owner, owner/admin members, super admin.
create or replace function public.can_manage_tenant_notifications(p_tenant_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select public.is_super_admin()
    or exists (select 1 from public.tenants t
                where t.id = p_tenant_id and t.owner_user_id = auth.uid())
    or exists (select 1 from public.tenant_members m
                where m.tenant_id = p_tenant_id and m.user_id = auth.uid()
                  and lower(m.role) in ('owner', 'admin'));
$$;

revoke all on public.tenant_notification_limits from anon, authenticated;
revoke all on public.notification_send_log from anon, authenticated;
grant select on public.tenant_notification_limits to authenticated;
grant select on public.notification_send_log to authenticated;
-- Super admin edits per-tenant limits; tenants cannot raise their own.
grant insert, update on public.tenant_notification_limits to authenticated;
grant all on public.tenant_notification_limits to service_role;
grant all on public.notification_send_log to service_role;
-- No insert/update/delete grant on the log for authenticated: deleting a
-- notification can never restore quota, and tenants cannot forge sends.

drop policy if exists "notification limits read" on public.tenant_notification_limits;
create policy "notification limits read" on public.tenant_notification_limits
  for select to authenticated
  using (public.can_manage_tenant_notifications(tenant_id));

drop policy if exists "notification limits super admin write" on public.tenant_notification_limits;
create policy "notification limits super admin write" on public.tenant_notification_limits
  for insert to authenticated with check (public.is_super_admin());
drop policy if exists "notification limits super admin update" on public.tenant_notification_limits;
create policy "notification limits super admin update" on public.tenant_notification_limits
  for update to authenticated
  using (public.is_super_admin()) with check (public.is_super_admin());

drop policy if exists "notification send log read" on public.notification_send_log;
create policy "notification send log read" on public.notification_send_log
  for select to authenticated
  using (public.can_manage_tenant_notifications(tenant_id));
-- Deliberately no write policies on the log for authenticated/anon.

-- Quota status in Africa/Mogadishu time. Week starts Monday (ISO).
create or replace function public.notification_quota_status(p_tenant_id uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
  v_daily int := 1;
  v_weekly int := 4;
  v_cooldown numeric := 6;
  v_daily_used int;
  v_weekly_used int;
  v_last timestamptz;
  v_now_local timestamp := now() at time zone 'Africa/Mogadishu';
  v_next timestamptz;
  v_reason text;
begin
  select daily_limit, weekly_limit, cooldown_hours
    into v_daily, v_weekly, v_cooldown
    from public.tenant_notification_limits where tenant_id = p_tenant_id;
  if not found then v_daily := 1; v_weekly := 4; v_cooldown := 6; end if;

  select count(*) filter (
           where (created_at at time zone 'Africa/Mogadishu')::date = v_now_local::date),
         count(*) filter (
           where created_at at time zone 'Africa/Mogadishu'
                 >= date_trunc('week', v_now_local)),
         max(created_at)
    into v_daily_used, v_weekly_used, v_last
    from public.notification_send_log
   where tenant_id = p_tenant_id and not is_super_admin;

  if v_daily_used >= v_daily then
    v_reason := 'daily_limit';
    v_next := ((v_now_local::date + 1)::timestamp at time zone 'Africa/Mogadishu');
  elsif v_weekly_used >= v_weekly then
    v_reason := 'weekly_limit';
    v_next := ((date_trunc('week', v_now_local) + interval '7 days')
               at time zone 'Africa/Mogadishu');
  elsif v_last is not null and v_last + make_interval(hours => v_cooldown::double precision) > now() then
    v_reason := 'cooldown';
    v_next := v_last + make_interval(hours => v_cooldown::double precision);
  end if;

  return jsonb_build_object(
    'daily_limit', v_daily, 'daily_used', coalesce(v_daily_used, 0),
    'weekly_limit', v_weekly, 'weekly_used', coalesce(v_weekly_used, 0),
    'cooldown_hours', v_cooldown,
    'allowed', v_reason is null,
    'reason', v_reason,
    'next_available_at', v_next
  );
end;
$$;

-- UI quota read (authorized tenant admins + super admin only).
create or replace function public.get_notification_quota(p_tenant_id uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
begin
  if not public.can_manage_tenant_notifications(p_tenant_id) then
    raise exception 'forbidden' using errcode = '42501';
  end if;
  return public.notification_quota_status(p_tenant_id)
         || jsonb_build_object('is_super_admin', public.is_super_admin());
end;
$$;

-- Atomic claim used by the send-tenant-notification edge function only.
-- Advisory lock per tenant stops two parallel sends both passing the count.
create or replace function public.claim_notification_send(
  p_tenant_id uuid, p_sender_id uuid, p_channel text, p_is_super_admin boolean
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_status jsonb;
  v_log_id uuid;
begin
  if p_channel not in ('in_app', 'push') then
    raise exception 'invalid_channel' using errcode = '22023';
  end if;
  perform pg_advisory_xact_lock(hashtext('notification_quota:' || p_tenant_id::text));

  v_status := public.notification_quota_status(p_tenant_id);
  if not p_is_super_admin and not (v_status ->> 'allowed')::boolean then
    return v_status || jsonb_build_object('claimed', false);
  end if;

  insert into public.notification_send_log (tenant_id, sender_id, channel, is_super_admin)
  values (p_tenant_id, p_sender_id, p_channel, p_is_super_admin)
  returning id into v_log_id;

  return public.notification_quota_status(p_tenant_id)
         || jsonb_build_object('claimed', true, 'log_id', v_log_id,
                               'is_super_admin', p_is_super_admin);
end;
$$;

revoke all on function public.notification_quota_status(uuid) from public, anon, authenticated;
revoke all on function public.claim_notification_send(uuid, uuid, text, boolean)
  from public, anon, authenticated;
grant execute on function public.claim_notification_send(uuid, uuid, text, boolean)
  to service_role;
grant execute on function public.get_notification_quota(uuid) to authenticated;

-- Close the direct-write bypass: announcements are created/deleted only via
-- the edge function (service role), which enforces the quota above.
drop policy if exists tenant_isolation on public.notifications;
drop policy if exists "notifications auth write" on public.notifications;
drop policy if exists "Admins can manage notifications" on public.notifications;
drop policy if exists "Only admins can manage notifications" on public.notifications;
drop policy if exists "Anyone can view active notifications" on public.notifications;
drop policy if exists "Anyone can read notifications" on public.notifications;
drop policy if exists "notifications read" on public.notifications;

revoke insert, update, delete on public.notifications from anon, authenticated;
grant select on public.notifications to anon, authenticated;
grant all on public.notifications to service_role;

drop policy if exists "notifications storefront read" on public.notifications;
create policy "notifications storefront read" on public.notifications
  for select to anon, authenticated
  using (is_active = true and tenant_id = public.effective_tenant_id());

drop policy if exists "notifications admin read" on public.notifications;
create policy "notifications admin read" on public.notifications
  for select to authenticated
  using (public.can_manage_tenant_notifications(tenant_id));
-- No insert/update/delete policies for anon/authenticated on notifications.
