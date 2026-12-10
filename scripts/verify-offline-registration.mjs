import assert from 'node:assert/strict';
import fs from 'node:fs';
import ts from 'typescript';

const original = fs.readFileSync('supabase/functions/process-payment-receipt/index.ts', 'utf8');
const program = ts.transpileModule(original.replace(/^import .*;$/gm, ''), {
  compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2022 }
}).outputText;
const payer = '610000011', registeredRecipient = '610000012', merchant = '610000013';
const tenant = 'synthetic-tenant';
function fixture() {
  let handler;
  let id = 0;
  const r = {
    android_devices: [{ id: 'device-1', device_id: 'test-device', tenant_id: tenant, is_active: true, archived_at: null }],
    offline_registrations: [{ id: 'registered', tenant_id: tenant, sender_phone: payer, receiver_phone: registeredRecipient, is_active: true, package_id: 'bound-package', provider_id: 'carrier-id', provider_name: 'Hormuud' }],
    payment_providers_config: [{ id: 'merchant', payment_number: merchant, tenant_id: tenant, provider_name: 'Evc Plus', is_active: true }],
    data_packages_config: [{ id: 'bound-package', provider_id: 'carrier-id', tenant_id: tenant, package_name: 'Synthetic package', selling_price: .45, cost_price: .3, category_id: 'category-id', is_active: true }],
    delivery_instructions: [{ id: 'instruction', tenant_id: tenant, provider_id: 'carrier-id', package_id: 'bound-package', code_template: '*000*{receiver_phone}#' }],
    pending_online_payments: [], payment_receipts: [], delivery_queue: [], orders: [],
  };
  const db = {
    rpc: async () => ({data: null, error: null}),
    from(table) {
      const data = r[table] ?? [];
      let type = 'select', value, filters = [], max = Infinity;
      function run(single = false) {
        const found = data.filter(row => filters.every(f => f(row))).slice(0,max);
        if (type === 'insert') {
          const rows = (Array.isArray(value) ? value : [value]).map(v => ({id: v.id ?? 'row-' + (++id), ...v}));
          data.push(...rows);
          return { data: single ? rows[0] : rows, error: null };
        }
        if (type === 'update') for (const row of found) Object.assign(row,value);
        return { data: single ? found[0] ?? null : found, error: null };
      }
      const qb = {
        select:()=>qb,
        eq:(k,v)=>(filters.push(row=>row[k]===v),qb),
        neq:(k,v)=>(filters.push(row=>row[k]!==v),qb),
        is:(k,v)=>(filters.push(row=>(row[k]??null)===v),qb),
        in:(k,v)=>(filters.push(row=>v.includes(row[k])),qb),
        ilike:(k,v)=>(filters.push(row=>String(row[k]).toLowerCase()===v.toLowerCase()),qb),
        gte:(k,v)=>(filters.push(row=>row[k]>=v),qb),
        lte:(k,v)=>(filters.push(row=>row[k]<=v),qb),
        contains:(k,v)=>(filters.push(row=>v.every(x=>row[k]?.includes(x))),qb),
        not:()=>qb, or:()=>qb, order:()=>qb, limit:n=>(max=n,qb),
        insert:v=>(type='insert',value=v,qb),
        update:v=>(type='update',value=v,qb),
        single:async()=>run(true), maybeSingle:async()=>run(true),
        then:(resolve,reject)=>Promise.resolve().then(()=>run()).then(resolve,reject),
      };
      return qb;
    },
  };
  Function('serve','createClient','Deno','console',program)(
    cb=>handler=cb,()=>db,{env:{get:()=>''}},{log(){},warn(){},error(...args){ console.error(args.map(a=>a?.message??a).join(' ')); }},
  );
  async function receipt(amount,ref) {
    const body = {device_id:'test-device',sender_phone:payer,receiver_sim:merchant,amount,sms_body:'Synthetic receipt Reference: '+ref};
    const res=await handler(new Request('https://fixture.invalid/receipt',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(body)}));
    return res.json();
  }
  return {r,receipt};
}

const f=fixture();
assert.equal(f.r.orders.length,0); // registration alone does not create an order
const ok=await f.receipt(.45,'OFFLINE-TEST-ONE');
assert.equal(ok.success,true,JSON.stringify(ok));
assert.equal(f.r.orders.length,1);
assert.equal(f.r.orders[0].payment_source,'sms_offline');
assert.equal(f.r.orders[0].receiver_phone,registeredRecipient);
assert.equal(f.r.orders[0].package_id,'bound-package');
assert.equal(f.r.delivery_queue.length,1);
assert.equal(f.r.delivery_queue[0].receiver_phone,registeredRecipient);
assert.equal((await f.receipt(.45,'OFFLINE-TEST-ONE')).duplicate,true);
assert.equal(f.r.orders.length,1);
assert.equal(f.r.delivery_queue.length,1);
assert.equal((await f.receipt(.44,'OFFLINE-WRONG-AMOUNT')).success,false);
assert.equal(f.r.orders.length,1);
assert.equal(f.r.delivery_queue.length,1);
assert.equal((await f.receipt(.45,'OFFLINE-SEPARATE-RECEIPT')).success,true);
assert.equal(f.r.orders.length,2);
assert.equal(f.r.delivery_queue.length,2);
console.log('PASS: registered customer without app connection; correct recipient and package; duplicate ignored; wrong amount rejected; distinct receipt delivered once');
