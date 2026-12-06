CREATE OR REPLACE FUNCTION public.encode_kaafiye_somtel_delivery()
 RETURNS trigger
 LANGUAGE plpgsql
 SET search_path TO ''
AS $function$
declare cost numeric; category text; parts text[]; prefix text;
begin
 if lower(new.provider_name) is distinct from 'somtel' then return new; end if;
 select o.cost_price,c.category_name into cost,category from public.orders o join public.tenants t on t.id=o.tenant_id join public.data_packages_config p on p.id=o.package_id and p.tenant_id=t.id join public.package_categories c on c.id=p.category_id and c.tenant_id=t.id where o.id=new.order_id and o.tenant_id=new.tenant_id and t.slug='kaafiye-market' and o.receiver_phone=new.receiver_phone;
 category := case lower(trim(category)) when 'unlimited data & voice' then 'Unlimited Data & Voice' when 'casri bundle' then 'Casri Bundle' when 'muraad' then 'Muraad' when 'vip bundle' then 'VIP bundle' end;
 if category is null then return new; end if;
 prefix := case category when 'Casri Bundle' then '134' when 'VIP bundle' then '135' else '137' end;
 parts:=regexp_match(new.ussd_code,'^\*'||prefix||'\*([0-9]+)\*[0-9]+(?:[.*][0-9]+)?\*([0-9]+)#(?:\|kaafiye:'||category||')?$');
 if parts is null or parts[1]<>new.receiver_phone or cost is null or cost<=0 or trunc(cost*100)<>cost*100 then raise exception 'Invalid Kaafiye Somtel delivery'; end if;
 new.ussd_code:='*'||prefix||'*'||parts[1]||'*'||trunc(cost*100)::text||'*'||parts[2]||'#|kaafiye:'||category;
 return new;
end $function$
