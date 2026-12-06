create or replace function public.encode_kaafiye_somtel_delivery() returns trigger language plpgsql set search_path='' as $$
declare cost numeric; category text; parts text[];
begin
 if lower(new.provider_name) is distinct from 'somtel' or split_part(new.ussd_code,'*',2) is distinct from '137' then return new; end if;
 select o.cost_price,c.category_name into cost,category from public.orders o join public.tenants t on t.id=o.tenant_id join public.data_packages_config p on p.id=o.package_id and p.tenant_id=t.id join public.package_categories c on c.id=p.category_id and c.tenant_id=t.id where o.id=new.order_id and o.tenant_id=new.tenant_id and t.slug='kaafiye-market' and o.receiver_phone=new.receiver_phone;
 if category is distinct from 'Unlimited Data & Voice' then return new; end if;
 parts:=regexp_match(new.ussd_code,'^\*137\*([0-9]+)\*[0-9]+(?:[.*][0-9]+)?\*([0-9]+)#(?:\|kaafiye:Unlimited Data & Voice)?$');
 if parts is null or parts[1]<>new.receiver_phone or cost is null or cost<=0 or trunc(cost*100)<>cost*100 then raise exception 'Invalid Kaafiye Somtel delivery'; end if;
 new.ussd_code:='*137*'||parts[1]||'*'||trunc(cost*100)::text||'*'||parts[2]||'#|kaafiye:Unlimited Data & Voice';
 return new;
end $$;
create trigger encode_kaafiye_somtel_delivery before insert or update of ussd_code on public.delivery_queue for each row execute function public.encode_kaafiye_somtel_delivery();