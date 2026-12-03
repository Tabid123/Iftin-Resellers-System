create or replace function public.amtel_virtual_device_status(p_tenant_id uuid) returns jsonb language plpgsql stable security definer set search_path='' as $$
declare r private.tenant_amtel_integrations%rowtype; v_role text; financial boolean;
begin
 if auth.uid() is null or p_tenant_id is null or p_tenant_id is distinct from public.current_request_tenant_id() or p_tenant_id is distinct from public.effective_tenant_id() then raise exception 'not_authorized_for_tenant' using errcode='42501';end if;
 select m.role into v_role from public.tenant_members m where m.user_id=auth.uid() and m.tenant_id=p_tenant_id order by case when m.role='owner' then 0 else 1 end limit 1;
 if v_role is null or v_role not in ('owner','admin') then raise exception 'tenant_admin_required' using errcode='42501';end if;
 financial:=v_role='owner' or exists(select 1 from public.admin_permissions where tenant_id=p_tenant_id and user_id=auth.uid() and permission_key='view_profit');
 select * into r from private.tenant_amtel_integrations where tenant_id=p_tenant_id;
 if not found then return jsonb_build_object('configured',false,'ready',false);end if;
 return jsonb_build_object('configured',true,'ready',r.is_active and r.connection_status='connected','connection_status',r.connection_status,'balance',case when financial then r.balance end,'balance_at',case when financial and r.balance is not null then r.last_tested_at end);
end;$$;
revoke all on function public.amtel_virtual_device_status(uuid) from public,anon,authenticated;
grant execute on function public.amtel_virtual_device_status(uuid) to authenticated;
