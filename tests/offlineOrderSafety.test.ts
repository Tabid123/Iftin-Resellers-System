import { describe,it,expect } from 'vitest';
import { unpaidOfflineOrder,offlineSignature,isOrderIdConflict } from '../src/lib/offlineOrderSafety';
describe('offline payment safety',()=>{
 it('never replays paid status or forged receipt fields',()=>{
  const data={status:'paid',delivery_status:'delivered',tx_id:'fake',is_manual:true,tenant_id:'foreign',selling_price:0.43};
  const row=unpaidOfflineOrder(data,'stable-id');
  expect(row).toMatchObject({id:'stable-id',status:'pending_payment',delivery_status:'pending',payment_source:'sms_offline'});
  for(const key of ['tx_id','is_manual','tenant_id']) expect(row).not.toHaveProperty(key);
 });
 it('uses same id on retries and distinguishes payment methods',()=>{
  const data={sender_phone:'a',receiver_phone:'b',package_id:'p',payment_provider_id:'x',selling_price:0.43};
  expect(unpaidOfflineOrder(data,'same')).toEqual(unpaidOfflineOrder(data,'same'));
  expect(offlineSignature(data)).not.toBe(offlineSignature({...data,payment_provider_id:'y'}));
  expect(isOrderIdConflict({code:'23505',message:'duplicate key violates unique constraint "orders_pkey"'})).toBe(true);
  expect(isOrderIdConflict({code:'23505',message:'orders_tx_id_key'})).toBe(false);
 });
});
