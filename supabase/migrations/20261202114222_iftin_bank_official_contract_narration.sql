-- Official Salaam contract: CustomerName identifies the credited account.
-- Parse only one unambiguous numeric reference before the By marker.
create function public.iftin_bank_parse_narration(p_narration text)
returns jsonb language plpgsql immutable security invoker set search_path='' as $$
declare parts text[]; candidate text; receiver text; sender text; n integer:=0; segment text;
begin
 if p_narration is null or length(p_narration)>4096 then return jsonb_build_object('receiver',null,'sender',null,'reason','invalid_narration'); end if;
 parts:=regexp_match(p_narration,'^(.*)#\s*By\s*:\s*(\+?[0-9]{8,15})\s*(#REF\s*:\s*[0-9]+\s*)?$','i');
 if parts is null then return jsonb_build_object('receiver',null,'sender',null,'reason','invalid_narration'); end if;
 sender:=parts[2];
 foreach segment in array string_to_array(parts[1],'#') loop
 candidate:=btrim(segment);
 if candidate ~ '^\+?[0-9]{8,15}$' then n:=n+1; receiver:=candidate; end if;
 end loop;
 if n<>1 then return jsonb_build_object('receiver',null,'sender',sender,'reason','ambiguous_or_missing_receiver'); end if;
 return jsonb_build_object('receiver',receiver,'sender',sender,'reason',null);
end; $$;
revoke all on function public.iftin_bank_parse_narration(text) from public,anon,authenticated;
grant execute on function public.iftin_bank_parse_narration(text) to service_role;
create or replace function public.iftin_bank_discover_receipt()
returns trigger language plpgsql security invoker set search_path='' as $$
declare n text;
begin
 n:=case when jsonb_typeof(new.payload->'CustomerName')='string' then nullif(btrim(left(new.payload->>'CustomerName',200)),'') else null end;
 insert into public.iftin_bank_discovered_accounts as a
 (bank_code,account_no,reported_account_name,name_conflict,first_seen_at,last_seen_at)
 values(new.bank_code,new.account_no,n,false,new.received_at,new.received_at)
 on conflict(bank_code,account_no) do update set
 last_seen_at=greatest(a.last_seen_at,excluded.last_seen_at),
 receipt_count=a.receipt_count+1,
 reported_account_name=coalesce(a.reported_account_name,excluded.reported_account_name),
 name_conflict=a.name_conflict or coalesce(a.reported_account_name<>excluded.reported_account_name,false);
 return new;
end; $$;
alter table public.iftin_bank_inbox add column parsed_receiver_phone text generated always as (public.iftin_bank_parse_narration(payload->>'Narration')->>'receiver') stored,
add column parsed_sender_phone text generated always as (public.iftin_bank_parse_narration(payload->>'Narration')->>'sender') stored,
add column narration_issue text generated always as (public.iftin_bank_parse_narration(payload->>'Narration')->>'reason') stored;
grant select(parsed_receiver_phone,parsed_sender_phone,narration_issue) on public.iftin_bank_inbox to authenticated;
