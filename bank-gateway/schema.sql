-- Gateway inbox only. No live payment delivery is enabled by this schema.
begin;
create table public.iftin_bank_routes (
  id uuid primary key default gen_random_uuid(),
  bank_code text not null check (bank_code='salaam'),
  account_no text not null check (account_no ~ '^[0-9A-Za-z-]{1,80}$'),
  app_name text not null check (length(trim(app_name)) between 1 and 100),
  destination_type text not null check (destination_type in ('standalone','reseller_tenant')),
  tenant_id uuid references public.tenants(id) on delete restrict,
  standalone_key text,
  enabled boolean not null default false,
  created_at timestamptz not null default now(),
  unique(bank_code,account_no),
  check ((destination_type='reseller_tenant' and tenant_id is not null and standalone_key is null)
      or (destination_type='standalone' and tenant_id is null and standalone_key is not null and standalone_key in ('najax','awdheegle')))
);
create table public.iftin_bank_inbox (
  id uuid primary key default gen_random_uuid(),
  bank_code text not null,
  account_no text not null,
  tran_no text not null,
  payload jsonb not null,
  route_id uuid references public.iftin_bank_routes(id) on delete restrict,
  tenant_id uuid references public.tenants(id) on delete restrict,
  standalone_key text,
  state text not null check (state in ('queued','unmapped','ignored','delivered','failed')),
  received_at timestamptz not null default now(),
  unique(bank_code,account_no,tran_no)
);
create index iftin_bank_inbox_state_idx on public.iftin_bank_inbox(state,received_at);
alter table public.iftin_bank_routes enable row level security;
alter table public.iftin_bank_inbox enable row level security;
revoke all on public.iftin_bank_routes,public.iftin_bank_inbox from public,anon,authenticated;
grant select,insert,update on public.iftin_bank_routes,public.iftin_bank_inbox to service_role;
create function public.iftin_bank_ingest(p_account text,p_tran text,p_payload jsonb)
returns jsonb language plpgsql security invoker set search_path='' as $$
declare
  r public.iftin_bank_routes%rowtype;
  event_id uuid;
  previous public.iftin_bank_inbox%rowtype;
  event_state text;
begin
  if p_payload->>'AccNo' is distinct from p_account or p_payload->>'TranNo' is distinct from p_tran
    or coalesce(p_payload->>'DrCr','') not in ('CR','DR')
    or p_payload->>'CurrencyCode' is distinct from 'USD' then
    raise exception 'Invalid transaction contract';
  end if;
  select * into r from public.iftin_bank_routes where bank_code='salaam' and account_no=p_account and enabled;
  event_state := case when r.id is null then 'unmapped' when p_payload->>'DrCr'='DR' then 'ignored' else 'queued' end;
  insert into public.iftin_bank_inbox(bank_code,account_no,tran_no,payload,route_id,tenant_id,standalone_key,state)
    values('salaam',p_account,p_tran,p_payload,r.id,r.tenant_id,r.standalone_key,event_state)
    on conflict(bank_code,account_no,tran_no) do nothing returning id into event_id;
  if event_id is null then
    select * into previous from public.iftin_bank_inbox where bank_code='salaam' and account_no=p_account and tran_no=p_tran;
    if previous.payload is distinct from p_payload then
      return jsonb_build_object('state','conflict','duplicate',true);
    end if;
    return jsonb_build_object('state',previous.state,'duplicate',true);
  end if;
  return jsonb_build_object('state',event_state,'duplicate',false);
end;
$$;
revoke all on function public.iftin_bank_ingest(text,text,jsonb) from public,anon,authenticated;
grant execute on function public.iftin_bank_ingest(text,text,jsonb) to service_role;
-- The platform console may inspect routes and redacted inbox metadata and create disabled drafts.
grant select on public.iftin_bank_routes to authenticated;
grant insert(bank_code,account_no,app_name,destination_type,tenant_id,standalone_key) on public.iftin_bank_routes to authenticated;
grant select(id,bank_code,account_no,tran_no,route_id,tenant_id,standalone_key,state,received_at) on public.iftin_bank_inbox to authenticated;
create policy iftin_bank_routes_super_read on public.iftin_bank_routes for select to authenticated using ((select public.is_super_admin()));
create policy iftin_bank_routes_super_draft on public.iftin_bank_routes for insert to authenticated with check ((select public.is_super_admin()) and not enabled);
create policy iftin_bank_inbox_super_read on public.iftin_bank_inbox for select to authenticated using ((select public.is_super_admin()));
commit;
