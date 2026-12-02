-- Discover bank-enrolled accounts on authenticated, validated receipt insertion.
-- Discovery is not authorization to route funds.
create table public.iftin_bank_discovered_accounts (
  bank_code text not null check(bank_code='salaam'),
  account_no text not null check(account_no ~ '^[0-9A-Za-z-]{1,80}$'),
  reported_account_name text,
  name_conflict boolean not null default false,
  first_seen_at timestamptz not null,
  last_seen_at timestamptz not null,
  receipt_count bigint not null default 1 check(receipt_count>0),
  primary key(bank_code,account_no)
);
alter table public.iftin_bank_discovered_accounts enable row level security;
revoke all on public.iftin_bank_discovered_accounts from public,anon,authenticated;
grant select on public.iftin_bank_discovered_accounts to authenticated;
grant select,insert,update on public.iftin_bank_discovered_accounts to service_role;
create policy iftin_bank_discovered_super_read on public.iftin_bank_discovered_accounts
  for select to authenticated using ((select public.is_super_admin()));
create function public.iftin_bank_discover_receipt()
returns trigger language plpgsql security invoker set search_path='' as $$
declare n1 text; n2 text; n text; conflict boolean;
begin
  -- These two candidate field spellings are provisional until the bank supplies
  -- its actual JSON contract. CustomerName is NOT assumed to be beneficiary name.
  n1:=nullif(btrim(left(new.payload->>'AccName',200)),'');
  n2:=nullif(btrim(left(new.payload->>'AccountName',200)),'');
  conflict:=n1 is not null and n2 is not null and n1<>n2;
  n:=case when conflict then null else coalesce(n1,n2) end;
  insert into public.iftin_bank_discovered_accounts as a
    (bank_code,account_no,reported_account_name,name_conflict,first_seen_at,last_seen_at)
  values(new.bank_code,new.account_no,n,conflict,new.received_at,new.received_at)
  on conflict(bank_code,account_no) do update set
    last_seen_at=greatest(a.last_seen_at,excluded.last_seen_at),
    receipt_count=a.receipt_count+1,
    reported_account_name=coalesce(a.reported_account_name,excluded.reported_account_name),
    name_conflict=a.name_conflict or excluded.name_conflict or
      coalesce(a.reported_account_name<>excluded.reported_account_name,false);
  return new;
end; $$;
revoke all on function public.iftin_bank_discover_receipt() from public,anon,authenticated;
grant execute on function public.iftin_bank_discover_receipt() to service_role;
create trigger iftin_bank_discover_receipt after insert on public.iftin_bank_inbox
  for each row execute function public.iftin_bank_discover_receipt();
