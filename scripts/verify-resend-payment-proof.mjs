import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { PGlite } from '@electric-sql/pglite';
const db = new PGlite();
const id = n => '00000000-0000-0000-0000-'+String(n).padStart(12,'0');
const t=id(1),other=id(2),person=id(3),paidNoProof=id(4),smsPaid=id(5),wrong=id(6),waafi=id(7),otherOrder=id(8),sandbox=id(9);
await db.exec(`
create role anon; create role authenticated; create role service_role;
create schema auth; create schema ids_security;
create function auth.uid() returns uuid language sql stable as $$select nullif(current_setting('test.actor',true),'')::uuid$$;
create function public.effective_tenant_id() returns uuid language sql stable as $$select nullif(current_setting('test.tenant',true),'')::uuid$$;
create function ids_security.staff_has_grants(uuid,text[]) returns boolean language sql stable as $$ select coalesce(current_setting('test.permission',true),'')='yes' $$;
create table public.orders (id uuid primary key, tenant_id uuid, status text, selling_price numeric, tx_id text, delivery_notes text);
create table public.payment_receipts (tenant_id uuid,matched_order_id uuid,status text,amount numeric,tx_id text);
create table public.waafipay_transactions (tenant_id uuid,order_id uuid,status text,environment text,approved_at timestamptz,currency text,waafi_transaction_id text,amount numeric);
create table public.delivery_queue (tenant_id uuid,order_id uuid,status text);
grant select,update on public.orders to authenticated; grant insert on public.delivery_queue to authenticated;
`);
await db.exec(readFileSync('supabase/migrations/20261210153500_verified_payment_for_resend.sql','utf8'));
await db.exec(readFileSync('supabase/migrations/20261210154000_separate_first_dispatch_from_resend_guard.sql','utf8'));
await db.exec('grant insert on public.delivery_queue to service_role; grant select,update on public.orders to service_role');
for(const [o,tenant,tx] of [[paidNoProof,t,null],[smsPaid,t,'sms-proof'],[wrong,t,'wrong-proof'],[waafi,t,'waafi-proof'],[otherOrder,other,'other-proof'],[sandbox,t,'sandbox-proof']]) {
  await db.query("insert into orders values ($1,$2,'paid',.45,$3,'Dib loo diray test')",[o,tenant,tx]);
}
for(const [tenant,o,amount,proof] of [[t,smsPaid,.45,'sms-proof'],[t,wrong,.44,'wrong-proof'],[other,otherOrder,.45,'other-proof']])
  await db.query("insert into payment_receipts values ($1,$2,'matched',$3,$4)",[tenant,o,amount,proof]);
for(const [o,tx,env] of [[waafi,'waafi-proof','production'],[sandbox,'sandbox-proof','sandbox']])
  await db.query("insert into waafipay_transactions values ($1,$2,'approved',$3,now(),'USD',$4,.45)",[t,o,env,tx]);
await db.exec(`set test.tenant='${t}'; set test.actor='${person}'; set test.permission='yes'; set role authenticated`);
const can = async o => (await db.query('select public.can_resend_verified_order($1) permitted',[o])).rows[0].permitted;
const dispatch = o => db.query("insert into public.delivery_queue values ($1,$2,'pending')",[t,o]);
for(const o of [paidNoProof,wrong,sandbox,otherOrder]) assert.equal(await can(o),false);
assert.equal(await can(smsPaid),true);
assert.equal(await can(waafi),true);
await assert.rejects(dispatch(paidNoProof),/requires a verified payment/);
const update = o => db.query("update public.orders set status='paid',delivery_notes='Dib loo diray another attempt' where id=$1",[o]);
await assert.rejects(update(paidNoProof),/requires a verified payment/);
await update(smsPaid);
await dispatch(smsPaid);
await dispatch(waafi);
await db.exec("set test.permission='no'");
assert.equal(await can(smsPaid),false);
await assert.rejects(dispatch(smsPaid),/requires a verified payment/);
await db.exec("set test.permission='yes'; set test.actor=''");
assert.equal(await can(smsPaid),false);
await db.exec("reset role; set role service_role");
await assert.rejects(db.query('select public.can_resend_verified_order($1)',[smsPaid]),/permission denied/);
await dispatch(smsPaid);
await db.query("update public.orders set delivery_notes='Dib loo diray worker attempt' where id=$1",[smsPaid]);
await db.close();
console.log('PASS: Paid without proof blocked; valid SMS and WaafiPay allowed; wrong amount, cross tenant, sandbox, missing permission and legacy retry blocked');
