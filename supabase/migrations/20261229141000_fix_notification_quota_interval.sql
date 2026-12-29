-- Fix 2026-12-29: notification_quota_status used
-- make_interval with double hours, which does not exist in
-- Postgres (hours is int). The elsif expression failed to plan whenever
-- daily/weekly limits were not already exceeded, so get_notification_quota
-- and claim_notification_send both errored and every send returned
-- 'Xadka notification-ka lama hubin karo'. Use secs (double) instead.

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
  elsif v_last is not null and v_last + make_interval(secs => (v_cooldown * 3600)::double precision) > now() then
    v_reason := 'cooldown';
    v_next := v_last + make_interval(secs => (v_cooldown * 3600)::double precision);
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

