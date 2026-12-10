import { serve } from "https://deno.land/std@0.168.0/http/server.ts";
import { createClient } from 'https://esm.sh/@supabase/supabase-js@2.57.4';
import { deliveryOutcome, needsLateEvidence, isFinalOrder } from './deliverySafety.ts';
import { isSomtelConfirmedGiftReceipt } from './somtelReceipt.ts';

const corsHeaders = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type, x-device-id',
};


// Server-side guard for legacy admin APKs that queue unexpanded USSD templates.
// Never allow an unresolved PIN, amount, or receiver placeholder to reach a SIM.
const legacyClaimNeedsRepair = (code: unknown): boolean => {
  const dial = String(code ?? '').split('|')[0];
  return /[{}]/.test(dial) || /\*\d+\.\d+(?=[*#])/.test(dial);
};

const legacyClaimAmount = (value: unknown): string | null => {
  const number = Number(value);
  if (!Number.isFinite(number) || number < 0) return null;
  if (Math.abs(number - Math.round(number)) < 0.000001) return String(Math.round(number));
  return number.toFixed(2).replace('.', number < 1 ? '' : '*');
};

async function prepareLegacyClaimedUssd(
  supabase: any,
  tenantId: string,
  claim: any,
  existingPin: string,
): Promise<{ ok: true; ussdCode: string; pinCode: string } | { ok: false; reason: string }> {
  const original = String(claim.ussd_code ?? '').trim();
  if (!original) return { ok: false, reason: 'Empty delivery USSD' };
  if (!legacyClaimNeedsRepair(original)) {
    return { ok: true, ussdCode: original, pinCode: existingPin };
  }

  // The order and its package must belong to the device's authoritative tenant.
  if (!claim.order_id) return { ok: false, reason: 'Missing order for USSD repair' };
  const { data: linkedOrder, error: orderError } = await supabase
    .from('orders')
    .select('provider_id,package_id,cost_price')
    .eq('id', claim.order_id)
    .eq('tenant_id', tenantId)
    .maybeSingle();
  if (orderError || !linkedOrder?.provider_id || !linkedOrder.package_id) {
    return { ok: false, reason: 'Delivery order or provider not found' };
  }

  const { data: pkg, error: pkgError } = await supabase
    .from('data_packages_config')
    .select('provider_id,category_id,cost_price,ussd_code')
    .eq('id', linkedOrder.package_id)
    .eq('tenant_id', tenantId)
    .maybeSingle();
  if (pkgError || !pkg || pkg.provider_id !== linkedOrder.provider_id) {
    return { ok: false, reason: 'Delivery package or provider mismatch' };
  }

  const providerId = linkedOrder.provider_id;
  const lookupRule = async (specific: 'package' | 'category' | 'provider') => {
    let query = supabase.from('delivery_instructions')
      .select('code_template,ussd_code,sim_password')
      .eq('tenant_id', tenantId)
      .eq('provider_id', providerId)
      .is('order_id', null);
    if (specific === 'package') {
      query = query.eq('package_id', linkedOrder.package_id);
    } else if (specific === 'category' && pkg.category_id) {
      query = query.eq('category_id', pkg.category_id).is('package_id', null);
    } else if (specific === 'provider') {
      query = query.is('category_id', null).is('package_id', null);
    } else {
      return null;
    }
    const { data, error } = await query.limit(1).maybeSingle();
    return error ? null : data;
  };

  let instruction: any = null;
  for (const scope of ['package', 'category', 'provider'] as const) {
    const candidate = await lookupRule(scope);
    if (candidate?.code_template?.trim() || candidate?.ussd_code?.trim()) {
      instruction = candidate;
      break;
    }
  }
  const template = String(instruction?.code_template?.trim() ||
    instruction?.ussd_code?.trim() || '');
  const pin = String(instruction?.sim_password || existingPin || '').trim();
  const phone = String(claim.receiver_phone ?? '').replace(/\D/g, '').slice(-9);
  const cost = legacyClaimAmount(pkg.cost_price ?? linkedOrder.cost_price);
  if (!template || !/^6\d{8}$/.test(phone) || !cost) {
    return { ok: false, reason: 'Missing valid delivery rule, phone, or cost' };
  }
  if (template.includes('{sim_password}') && !/^\d{3,12}$/.test(pin)) {
    return { ok: false, reason: 'Configured SIM PIN missing or invalid' };
  }
  if (template.includes('{package_code}') && !String(pkg.ussd_code || '').trim()) {
    return { ok: false, reason: 'Package USSD token unavailable' };
  }

  const [rawDial, ...pathParts] = template.split('|');
  const dial = rawDial
    .replace(/\{receiver_phone\}/g, phone)
    .replace(/\{cost_price\}/g, cost)
    .replace(/\{sim_password\}/g, () => pin)
    .replace(/\{package_code\}/g, () => String(pkg.ussd_code || '').trim())
    .replace(/\s+/g, '');
  // A placeholder, decimal dollar amount or non-dial character must NEVER be dispatched.
  if (/[{}]/.test(dial) || /\*\d+\.\d+(?=[*#])/.test(dial) ||
      !/^\*[0-9*#]+#$/.test(dial)) {
    return { ok: false, reason: 'Delivery USSD could not be safely completed' };
  }
  const finalUssd = pathParts.length ? dial + '|' + pathParts.join('|') : dial;

  // Claim is processing but has not been dialed; update it atomically.
  const { data: updated, error: updateError } = await supabase
    .from('delivery_queue')
    .update({ ussd_code: finalUssd })
    .eq('id', claim.id)
    .eq('tenant_id', tenantId)
    .eq('status', 'processing')
    .is('dispatched_at', null)
    .select('id')
    .maybeSingle();
  if (updateError || !updated?.id) {
    return { ok: false, reason: 'Delivery queue changed during USSD validation' };
  }
  return { ok: true, ussdCode: finalUssd, pinCode: pin };
}

async function quarantineMalformedClaim(
  supabase: any, tenantId: string, claim: any, reason: string,
): Promise<void> {
  // Only pre-dispatch rows are changed. Never retry or alter a dispatched USSD.
  const { error } = await supabase.from('delivery_queue')
    .update({ status: 'failed', error_message: 'Pre-dispatch USSD validation: ' + reason })
    .eq('id', claim.id)
    .eq('tenant_id', tenantId)
    .eq('status', 'processing')
    .is('dispatched_at', null);
  if (error) console.error('Unable to quarantine invalid delivery:', error.message);
}

async function resolveActiveDevice(supabase: any, deviceId?: string | null, columns = 'id, device_id, tenant_id, sim1_provider, sim2_provider') {
  const cleanDeviceId = String(deviceId || '').trim();
  if (!cleanDeviceId) return { device: null, errorResponse: json({ error: 'deviceId required' }, 400) };

  const { data: device, error } = await supabase
    .from('android_devices')
    .select(columns)
    .eq('device_id', cleanDeviceId)
    .eq('is_active', true)
    .is('archived_at', null)
    .maybeSingle();

  if (error) {
    console.error('Device lookup error:', error);
    return { device: null, errorResponse: json({ error: 'Device lookup failed' }, 500) };
  }
  if (!device?.tenant_id) {
    console.warn('Rejecting unregistered/tenantless Android device:', cleanDeviceId);
    return { device: null, errorResponse: json({ error: 'Device not registered to a reseller tenant', needsLogin: true }, 403) };
  }

  return { device, errorResponse: null };
}

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, 'Content-Type': 'application/json' },
  });
}

function normalizeSomaliPhone(value: unknown): string {
  const digits = String(value ?? '').replace(/\D/g, '');
  const last9 = digits.slice(-9);
  return /^6\d{8}$/.test(last9) ? last9 : '';
}

function extractSomaliPhoneCandidates(value: unknown): string[] {
  const text = String(value ?? '');
  const matches = text.match(/(?:\+?252[\s-]*)?6(?:[\s-]*\d){8}/g) ?? [];
  return [...new Set(matches.map(normalizeSomaliPhone).filter(Boolean))];
}

function isDeductionSms(body: string): boolean {
  const low = body.toLowerCase();
  return low.includes('ugu shubtay') ||
    low.includes('haraagaagu waa') ||
    low.includes('u wareejisay') ||
    low.includes('ku guulaysatay') ||
    low.includes('ku guuleysatay');
}

async function findMatchingDeductionSms(
  supabase: any,
  tenantId: string,
  deviceId: string,
  receiverPhone: unknown,
  sinceIso: string,
  expectedAmount?: number | null
): Promise<string | null> {
  const receiver = normalizeSomaliPhone(receiverPhone);
  if (!receiver) return null;

  const { data: recentSms, error } = await supabase
    .from('sms_logs')
    .select('sms_body, counterpart_phone, amount, received_at')
    .eq('tenant_id', tenantId)
    .eq('device_id', deviceId)
    .gte('received_at', sinceIso)
    .order('received_at', { ascending: false })
    .limit(100);

  if (error) {
    console.warn('SMS lookup failed:', error);
    return null;
  }

  for (const row of recentSms ?? []) {
    const body = String(row.sms_body || '');
    if (!isDeductionSms(body)) continue;
    const counterpart = normalizeSomaliPhone(row.counterpart_phone);
    const bodyPhones = extractSomaliPhoneCandidates(body);
    const receiverMatches = counterpart === receiver || bodyPhones.includes(receiver);
    const amountMatches = expectedAmount == null || Number(row.amount) === Number(expectedAmount);
    if (receiverMatches && amountMatches) {
      return body;
    }
  }
  return null;
}

async function maintainDeliveryQueue(supabase: any, tenantId: string) {
  const { error } = await supabase.rpc('expire_delivery_processing', { p_tenant_id: tenantId });
  if (error) console.warn('Delivery maintenance failed:', error);
}

async function completeOrderIfReady(supabase: any, tenantId: string, orderId: string | null, note: string) {
  if (!orderId) return;
  const { data: rows, error } = await supabase.from('delivery_queue')
    .select('status').eq('tenant_id', tenantId).eq('order_id', orderId);
  if (error) throw error;
  const outcome = deliveryOutcome((rows || []).map((row: any) => row.status));
  await supabase.from('orders').update({
    delivery_status: outcome,
    delivered_at: outcome === 'delivered' ? new Date().toISOString() : null,
    delivery_notes: note,
  }).eq('id', orderId).eq('tenant_id', tenantId)
    .neq('delivery_status', 'delivered').neq('delivery_status', 'cancelled').neq('status', 'cancelled');
}


 // Luubaan Somtel Reseller delivery receipts: product name is not hardcoded.
 // Only reconcile an exact recipient, cost, device, SIM and dispatch window; never resend.
async function findLubaanSomtelTimeoutReceipt(supabase: any, tenantId: string, deviceId: string, row: any): Promise<string | null> {
  const receiver = normalizeSomaliPhone(row.receiver_phone);
  const dispatched = new Date(row.dispatched_at).getTime();
  if (!receiver || !row.order_id || !row.dispatched_at || !Number.isFinite(dispatched) || Date.now() - dispatched > 10 * 60_000 || !row.sim_slot) return null;
  const end = new Date(dispatched + 3 * 60_000).toISOString();
  const { data: order, error: orderError } = await supabase.from('orders')
    .select('cost_price, status, delivery_status').eq('tenant_id', tenantId).eq('id', row.order_id).maybeSingle();
  if (orderError || !order || isFinalOrder(order) || order.cost_price == null || Number(order.cost_price) <= 0) return null;
  const { data: competing, error: competingError } = await supabase.from('delivery_queue')
    .select('id, receiver_phone').eq('tenant_id', tenantId).eq('android_device_id', deviceId)
    .eq('sim_slot', row.sim_slot).gte('dispatched_at', new Date(dispatched - 3 * 60_000).toISOString())
    .lte('dispatched_at', end).neq('id', row.id);
  if (competingError || (competing || []).some((candidate: any) => normalizeSomaliPhone(candidate.receiver_phone) === receiver)) return null;
  const { data: receipts, error: receiptError } = await supabase.from('sms_logs')
    .select('sms_body').eq('tenant_id', tenantId).eq('device_id', deviceId).eq('sim_slot', row.sim_slot)
    .eq('sms_sender', 'Reseller').gte('received_at', row.dispatched_at).lte('received_at', end);
  if (receiptError) return null;
  const matched = (receipts || []).filter((receipt: any) => {
    const match = String(receipt.sms_body || '').match(/\bku\s+guul[ae]ysatay\s+inaad\s+lambarkan\s+(\+?252\d{9}|0\d{9}|\d{9})\s+u\s+wareejiso\s+\$?\s*(\d+(?:\.\d+)?)\s+oo\s+[\p{L}\p{N}][\p{L}\p{N} \-]{0,80}\s+ah\b/iu);
    return !!match && normalizeSomaliPhone(match[1]) === receiver && Number(match[2]) === Number(order.cost_price);
  });
  return matched.length === 1 ? matched[0].sms_body : null;
}

async function reconcileLubaanSomtelReceipts(supabase: any, tenantId: string, deviceId: string): Promise<number> {
  if (tenantId !== '89221670-1db5-4eba-bcf9-7713c35944a1') return 0;
  const { data: rows, error } = await supabase.from('delivery_queue')
    .select('id, order_id, receiver_phone, dispatched_at, sim_slot, status, error_message')
    .eq('tenant_id', tenantId).eq('android_device_id', deviceId)
    .ilike('provider_name', 'somtel').in('status', ['processing', 'awaiting_sms', 'verification_required'])
    .gte('dispatched_at', new Date(Date.now() - 10 * 60_000).toISOString())
    .order('dispatched_at', { ascending: false }).limit(50);
  if (error) throw error;
  let reconciled = 0;
  for (const row of rows || []) {
    if (row.status === 'verification_required' &&
        !/^(?:No USSD response received|Processing exceeded 90s\.|Waiting for verified Somtel carrier SMS; do not resend\.|System dialog captured instead of carrier response)/i.test(String(row.error_message || ''))) continue;
    const smsBody = await findLubaanSomtelTimeoutReceipt(supabase, tenantId, deviceId, row);
    if (!smsBody) continue;
    const completedAt = new Date().toISOString();
    const { data: updated, error: updateError } = await supabase.from('delivery_queue')
      .update({ status: 'completed', provider_response: smsBody, error_message: null, completed_at: completedAt, last_attempt_at: completedAt })
      .eq('id', row.id).eq('tenant_id', tenantId).eq('android_device_id', deviceId)
      .eq('status', row.status).select('id, order_id').maybeSingle();
    if (updateError) throw updateError;
    if (!updated) continue;
    await completeOrderIfReady(supabase, tenantId, updated.order_id, 'Auto-confirmed from Somtel Reseller SMS. ' + smsBody.slice(0, 220));
    reconciled += 1;
  }
  return reconciled;
}

// Marwaan Hormuud: trust the actual carrier receipt, not Android's MMI dialog.
function isMarwaanHormuud(tenantId: string, provider: unknown): boolean {
  return tenantId === '65dac3eb-acdd-458b-a69a-a2b9a5a90551' && String(provider || '').trim().toLowerCase() === 'hormuud';
}

function matchesMarwaanHormuudReceipt(body: string, receiver: string, amount: number): boolean {
  const m = body.match(/\bWaxaad\s+\$\s*(\d+(?:\.\d+)?)\s+ugu\s+shubtay\s+(\+?252\d{9}|0\d{9}|\d{9})(?!\d)/i);
  return !!m && Number(m[1]) > 0 && Number.isFinite(amount) && amount > 0 &&
    Math.abs(Number(m[1]) - amount) < 0.000001 && normalizeSomaliPhone(m[2]) === receiver;
}

async function findMarwaanHormuudReceipt(supabase: any, tenantId: string, deviceId: string, row: any): Promise<string | null> {
  if (!isMarwaanHormuud(tenantId, row.provider_name) || !row.order_id || !row.sim_slot || !row.dispatched_at) return null;
  const receiver = normalizeSomaliPhone(row.receiver_phone);
  const dispatchMs = new Date(row.dispatched_at).getTime();
  if (!receiver || !Number.isFinite(dispatchMs) || Date.now() - dispatchMs > 600_000 || dispatchMs > Date.now()) return null;
  const start = new Date(dispatchMs).toISOString();
  const end = new Date(dispatchMs + 180_000).toISOString();
  const { data: order, error: orderError } = await supabase.from('orders')
    .select('cost_price,status,delivery_status').eq('tenant_id', tenantId).eq('id', row.order_id).maybeSingle();
  if (orderError || !order || isFinalOrder(order) || !Number.isFinite(Number(order.cost_price)) || Number(order.cost_price) <= 0) return null;
  // If another dispatch could own the same receipt, fail closed rather than credit twice.
  const { data: competing, error: competingError } = await supabase.from('delivery_queue')
    .select('id,receiver_phone').eq('tenant_id', tenantId).eq('android_device_id', deviceId)
    .eq('sim_slot', row.sim_slot).gte('dispatched_at', new Date(dispatchMs - 180_000).toISOString())
    .lte('dispatched_at', end).neq('id', row.id).limit(100);
  if (competingError || (competing || []).length >= 100 ||
      (competing || []).some((candidate: any) => normalizeSomaliPhone(candidate.receiver_phone) === receiver)) return null;
  const { data: sms, error: smsError } = await supabase.from('sms_logs')
    .select('sms_body').eq('tenant_id', tenantId).eq('device_id', deviceId).eq('sim_slot', row.sim_slot)
    .eq('sms_sender', '740').eq('sms_type', 'incoming').eq('tx_type', 'evoucher')
    .gte('received_at', start).lte('received_at', end).limit(100);
  if (smsError || (sms || []).length >= 100) return null;
  const matches = (sms || []).filter((s: any) => matchesMarwaanHormuudReceipt(String(s.sms_body || ''), receiver, Number(order.cost_price)));
  return matches.length === 1 ? String(matches[0].sms_body) : null;
}

async function reconcileAwaitingSms(
  supabase: any,
  tenantId: string,
  deviceId: string
): Promise<number> {
  const { data: rows, error } = await supabase
    .from('delivery_queue')
    .select('id, order_id, receiver_phone, dispatched_at, created_at, processing_started_at, status, error_message, provider_response, provider_name, sim_slot')
    .eq('tenant_id', tenantId)
    .eq('android_device_id', deviceId)
    .in('status', ['processing', 'awaiting_sms', 'verification_required'])
    .order('created_at', { ascending: true })
    .limit(20);

  if (error) {
    console.warn('Awaiting-SMS fetch failed:', error);
    return 0;
  }

  let reconciled = 0;
  reconciled += await reconcileLubaanSomtelReceipts(supabase, tenantId, deviceId);
  for (const row of rows ?? []) {
    // Reconcile only queues that are intentionally waiting for carrier SMS.
    // This includes old MMI holds created before the awaiting_sms fix.
    const strictMarwaan = isMarwaanHormuud(tenantId, row.provider_name);
    if (row.status === 'verification_required' && !strictMarwaan) {
      const verificationError = String(row.error_message || '');
      const verificationResponse = String(row.provider_response || '');
      const recoverableVerification =
        verificationError.startsWith('Processing exceeded 90s.') ||
        verificationError.startsWith('Waiting for verified carrier SMS') ||
        /\bmmi complete\b/i.test(verificationResponse);
      if (!recoverableVerification) continue;
    }
    const baseTs = row.processing_started_at || row.dispatched_at || row.created_at;
    if (Date.now() - new Date(baseTs).getTime() > 10 * 60_000) continue;
    const sinceIso = new Date(new Date(baseTs).getTime() - 5_000).toISOString();

    let expectedAmount: number | null = null;
    if (row.order_id) {
      const { data: evidenceOrder } = await supabase
        .from('orders')
        .select('cost_price')
        .eq('tenant_id', tenantId)
        .eq('id', row.order_id)
        .maybeSingle();
      expectedAmount = evidenceOrder?.cost_price == null ? null : Number(evidenceOrder.cost_price);
    }

    const smsBody = strictMarwaan
      ? await findMarwaanHormuudReceipt(supabase, tenantId, deviceId, row)
      : await findMatchingDeductionSms(supabase, tenantId, deviceId, row.receiver_phone, sinceIso, expectedAmount);
    if (!smsBody) continue;

    const completedAt = new Date().toISOString();
    const { data: updated, error: updateError } = await supabase
      .from('delivery_queue')
      .update({
        status: 'completed',
        provider_response: smsBody,
        error_message: null,
        completed_at: completedAt,
        last_attempt_at: completedAt,
      })
      .eq('id', row.id)
      .eq('tenant_id', tenantId)
      .eq('status', row.status)
      .select('id, order_id')
      .maybeSingle();

    if (updateError) {
      console.warn('Awaiting-SMS queue reconciliation failed:', updateError);
      continue;
    }
    if (!updated) continue;

    await completeOrderIfReady(supabase, tenantId, updated.order_id,
      `Auto-confirmed from SMS Logs for receiver ${normalizeSomaliPhone(row.receiver_phone)}. ${smsBody.slice(0, 220)}`);

    reconciled += 1;
    console.log(`✅ Awaiting-SMS delivery reconciled: ${row.id}`);
  }

  return reconciled;
}

serve(async (req) => {
  // Handle CORS preflight requests
  if (req.method === 'OPTIONS') {
    return new Response(null, { headers: corsHeaders });
  }

  try {
    const supabaseUrl = Deno.env.get('SUPABASE_URL')!;
    const supabaseServiceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')!;
    const supabase = createClient(supabaseUrl, supabaseServiceKey);

    const url = new URL(req.url);
    const path = url.pathname.split('/').pop();
    const action = url.searchParams.get('action');

    // Route: Get device SIM configuration (for dynamic SIM slot routing)
    if (req.method === 'GET' && (path === 'device-config' || action === 'device-config')) {
      const deviceId = url.searchParams.get('deviceId');
      const { device, errorResponse } = await resolveActiveDevice(supabase, deviceId, 'id, device_id, tenant_id, sim1_provider, sim2_provider');
      if (errorResponse) return errorResponse;
      
      console.log('📱 Fetching SIM config for device:', deviceId);
      
      const config = {
        sim1Provider: device?.sim1_provider || null,
        sim2Provider: device?.sim2_provider || null
      };
      
      console.log('📱 SIM config response:', config);
      
      return new Response(
        JSON.stringify(config),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // Route: Log an EVC / e-voucher SMS (tenant resolved from the reporting device)
    if (req.method === 'POST' && (path === 'log-sms' || action === 'log-sms')) {
      const body = await req.json();
      const { device, errorResponse } = await resolveActiveDevice(supabase, body?.device_id, 'id, device_id, tenant_id');
      if (errorResponse) return errorResponse;

      const tenantId = device.tenant_id;
      const smsBody = String(body?.sms_body || '').trim();
      if (!smsBody) {
        return new Response(
          JSON.stringify({ success: false, error: 'sms_body required' }),
          { status: 400, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      // Kaafiye shilling matching must run with the agent's authenticated JWT,
      // not the service-role client used to store SMS logs.
      const isKaafiyeZaad = tenantId === '25b025f2-f07c-4e61-b991-9ddfc6bfc57b' &&
        String(body?.sms_sender || '') === '222' && body?.sms_type === 'incoming' &&
        Number(body?.sim_slot) === 1 && /ZAAD SHILLING/i.test(smsBody);
      const matchKaafiye = async (id: string) => {
        if (!isKaafiyeZaad) return null;
        const auth = req.headers.get('Authorization') || '';
        const token = auth.replace(/^Bearer\s+/i, '');
        if (!token || token === auth) return 'authentication_required';
        const userClient = createClient(supabaseUrl, Deno.env.get('SUPABASE_ANON_KEY')!, {
          global: { headers: { Authorization: auth } },
          auth: { persistSession: false, autoRefreshToken: false },
        });
        const { data: userData, error: userError } = await userClient.auth.getUser(token);
        if (userError || !userData.user) return 'authentication_required';
        const { data: sms, error: lookupError } = await supabase.from('sms_logs')
          .select('tx_id,zaad_shilling_candidate').eq('tenant_id', tenantId)
          .eq('device_id', device.device_id).eq('id', id).single();
        if (lookupError) throw lookupError;
        if (!sms?.tx_id || !sms?.zaad_shilling_candidate) return 'not_a_receipt';
        const { data: result, error } = await userClient.rpc('fulfil_kaafiye_zaad', {
          p_device: device.device_id, p_body: smsBody, p_ref: sms.tx_id,
        });
        if (error) throw error;
        return result;
      };
      const matchingResponse = async (id: string, duplicate: boolean) => {
        try {
          const matching = await matchKaafiye(id);
          const retry = matching === 'authentication_required' || matching === 'awaiting_log';
          return new Response(JSON.stringify({ success: !retry, id, duplicate, matching }), {
            status: retry ? 503 : 200, headers: { ...corsHeaders, 'Content-Type': 'application/json' },
          });
        } catch (error) {
          console.warn('Kaafiye authenticated matching retry required', error);
          return new Response(JSON.stringify({ success: false, id, matching: 'retry' }), {
            status: 503, headers: { ...corsHeaders, 'Content-Type': 'application/json' },
          });
        }
      };

      // Dedup: same tenant + device + body within the last 5 minutes
      const since = new Date(Date.now() - 5 * 60 * 1000).toISOString();
      const { data: duplicate } = await supabase
        .from('sms_logs')
        .select('id')
        .eq('tenant_id', tenantId)
        .eq('device_id', device.device_id)
        .eq('sms_body', smsBody)
        .gte('created_at', since)
        .maybeSingle();

      if (duplicate) {
        console.log('⏭️ Duplicate SMS skipped:', duplicate.id);
        if (isKaafiyeZaad) return await matchingResponse(duplicate.id, true);
        if (tenantId === '89221670-1db5-4eba-bcf9-7713c35944a1' && String(body?.sms_sender || '') === 'Reseller') {
          try { await reconcileLubaanSomtelReceipts(supabase, tenantId, device.device_id); }
          catch (err) { console.warn('Somtel SMS reconciliation retry failed:', err); }
        }
        if (isDeductionSms(smsBody)) {
          try { await reconcileAwaitingSms(supabase, tenantId, device.device_id); }
          catch (err) { console.warn('Carrier SMS reconciliation retry failed:', err); }
        }
        return new Response(
          JSON.stringify({ success: true, duplicate: true, id: duplicate.id }),
          { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      const { data: inserted, error: smsErr } = await supabase
        .from('sms_logs')
        .insert({
          tenant_id: tenantId,
          device_id: device.device_id,
          sim_slot: body?.sim_slot ?? 1,
          sim_number: body?.sim_number ?? null,
          sms_type: body?.sms_type ?? 'incoming',
          sms_sender: body?.sms_sender ?? null,
          sms_body: smsBody,
          amount: body?.amount ?? null,
          tx_type: body?.tx_type ?? null,
          tx_id: body?.tx_id ?? null,
          counterpart_phone: body?.counterpart_phone ?? null,
          received_at: body?.received_at ?? new Date().toISOString(),
        })
        .select('id')
        .single();

      if (smsErr) {
        console.error('❌ sms_logs insert error:', smsErr);
        return new Response(
          JSON.stringify({ success: false, error: smsErr.message }),
          { status: 500, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      console.log('✅ SMS logged:', inserted.id, 'tenant:', tenantId);
      if (isKaafiyeZaad) return await matchingResponse(inserted.id, false);
      if (tenantId === '89221670-1db5-4eba-bcf9-7713c35944a1' && String(body?.sms_sender || '') === 'Reseller') {
        try { await reconcileLubaanSomtelReceipts(supabase, tenantId, device.device_id); }
        catch (err) { console.warn('Somtel SMS reconciliation failed:', err); }
      }
      if (isDeductionSms(smsBody)) {
        try { await reconcileAwaitingSms(supabase, tenantId, device.device_id); }
        catch (err) { console.warn('Carrier SMS reconciliation failed:', err); }
      }
      return new Response(
        JSON.stringify({ success: true, id: inserted.id }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }


    // Route: Queue activation request
    if (req.method === 'POST' && path === 'activate-package') {
      const requestBody = await req.json();
      let orderId = String(requestBody?.orderId || '').trim();
      let providerName = String(requestBody?.providerName || '').trim();
      let receiverPhone = String(requestBody?.receiverPhone || '').trim();
      const pendingPaymentId = String(requestBody?.pendingPaymentId || '').trim();

      // Bank payment paths identify the pending payment, not an existing order.
      // Resolve it idempotently into an order before using the normal queue path.
      if (!orderId && pendingPaymentId) {
        const { data: pendingPayment, error: pendingError } = await supabase
          .from('pending_online_payments')
          .select('id, tenant_id, verified_phone, sender_phone, receiver_phone, provider_id, package_id, payment_provider, expected_amount, status')
          .eq('id', pendingPaymentId)
          .maybeSingle();

        if (pendingError || !pendingPayment?.tenant_id || !pendingPayment.package_id || !pendingPayment.provider_id) {
          return json({ error: 'Pending online payment not found or incomplete' }, 404);
        }

        const externalRef = `pending-payment:${pendingPayment.id}`;
        const { data: existingOrder } = await supabase
          .from('orders')
          .select('id, receiver_phone, provider_id')
          .eq('tenant_id', pendingPayment.tenant_id)
          .eq('external_ref', externalRef)
          .maybeSingle();

        const { data: packageRow } = await supabase
          .from('data_packages_config')
          .select('package_name, data_amount, selling_price, cost_price')
          .eq('id', pendingPayment.package_id)
          .eq('tenant_id', pendingPayment.tenant_id)
          .maybeSingle();
        const { data: providerRow } = await supabase
          .from('providers_config')
          .select('provider_name')
          .eq('id', pendingPayment.provider_id)
          .eq('tenant_id', pendingPayment.tenant_id)
          .maybeSingle();

        if (!packageRow || !providerRow?.provider_name) {
          return json({ error: 'Pending payment package/provider not found' }, 404);
        }

        if (existingOrder) {
          orderId = existingOrder.id;
          receiverPhone = existingOrder.receiver_phone;
          providerName = providerRow.provider_name;
        } else {
          const { data: createdOrder, error: createError } = await supabase
            .from('orders')
            .insert({
              tenant_id: pendingPayment.tenant_id,
              customer_phone: pendingPayment.verified_phone || pendingPayment.sender_phone,
              sender_phone: pendingPayment.sender_phone,
              receiver_phone: pendingPayment.receiver_phone,
              provider_id: pendingPayment.provider_id,
              package_id: pendingPayment.package_id,
              package_name: packageRow.package_name,
              data_amount: packageRow.data_amount,
              selling_price: pendingPayment.expected_amount ?? packageRow.selling_price,
              cost_price: packageRow.cost_price,
              payment_source: requestBody?.source || pendingPayment.payment_provider || 'online',
              status: 'completed',
              delivery_status: 'pending',
              source: 'web',
              external_ref: externalRef,
            })
            .select('id, receiver_phone')
            .single();
          if (createError || !createdOrder) {
            console.error('Pending payment order creation failed:', createError);
            return json({ error: createError?.message || 'Could not create order' }, 500);
          }
          orderId = createdOrder.id;
          receiverPhone = createdOrder.receiver_phone;
          providerName = providerRow.provider_name;
        }
      }

      if (!orderId || !receiverPhone) {
        return json({ error: 'orderId/receiverPhone or pendingPaymentId required' }, 400);
      }

      console.log('Queueing activation:', { orderId, providerName, receiverPhone });

      // 1. Get order details first; all following Service Role queries must stay in this tenant.
      const { data: order, error: orderErr } = await supabase
        .from('orders')
        .select('package_id, provider_id, tenant_id')
        .eq('id', orderId)
        .single();

      if (orderErr || !order?.tenant_id) {
        console.error('Order not found:', orderErr);
        throw new Error('Order not found');
      }

      const tenantId = order.tenant_id;

      // Block check: reject if receiver phone is blocked
      const normalizedReceiver = receiverPhone?.replace(/\D/g, '').replace(/^252/, '').slice(-9) || '';
      const { data: blockInfo } = await supabase
        .from('blocked_users')
        .select('reason')
        .eq('tenant_id', tenantId)
        .eq('phone_number', normalizedReceiver)
        .eq('is_active', true)
        .limit(1)
        .maybeSingle();
      if (blockInfo) {
        console.log('🚫 Blocked user attempted activation:', receiverPhone);
        const blockReason = blockInfo?.reason || 'Phone number is blocked';
        // Update order with blocked status
        await supabase.from('orders').update({
          delivery_status: 'blocked',
          delivery_notes: `Blocked: ${blockReason}`
        }).eq('id', orderId).eq('tenant_id', tenantId);
        return new Response(
          JSON.stringify({ error: 'This phone number is blocked', blocked: true, reason: blockReason }),
          { status: 403, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      // 1b. api_partner tenants: Iftin ayaa lacagta qaadanaysa oo xirmada
      // gaarsiinaysa (Prepaid Intent). Waxba dhinaceena lama sameynayo —
      // delivery_queue maxalli lama gelinayo, partner-order lama wacayo.
      const { data: tenantRow } = await supabase
        .from('tenants')
        .select('delivery_mode')
        .eq('id', tenantId)
        .maybeSingle();

      if (tenantRow?.delivery_mode === 'api_partner') {
        console.log(`[iftin] api_partner tenant — Iftin delivers order ${orderId}; no local queue`);
        return new Response(
          JSON.stringify({ success: true, handled_by: 'iftin_intent' }),
          { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }


      // 2. Get package cost_price & category_id from database
      const { data: pkg, error: pkgErr } = await supabase
        .from('data_packages_config')
        .select('cost_price, category_id')
        .eq('id', order.package_id)
        .eq('tenant_id', tenantId)
        .single();

      if (pkgErr || !pkg) {
        console.error('Package not found:', pkgErr);
        throw new Error('Package not found');
      }

      console.log('Package from DB:', { 
        packageId: order.package_id,
        costPrice: pkg.cost_price,
        categoryId: pkg.category_id 
      });

      // 3. Get delivery instruction template with priority: Package > Category > Provider default
      let instruction: { code_template: string | null; sim_password: string | null } | null = null;

      // First: Try package-specific instruction
      const { data: packageInstr } = await supabase
        .from('delivery_instructions')
        .select('code_template, sim_password')
        .eq('tenant_id', tenantId)
        .eq('provider_id', order.provider_id)
        .eq('package_id', order.package_id)
        .maybeSingle();

      if (packageInstr?.code_template) {
        instruction = packageInstr;
        console.log('Using package-specific instruction for package:', order.package_id);
      } else if (pkg.category_id) {
        // Second: Try category-specific instruction (without package_id)
        const { data: categoryInstr } = await supabase
          .from('delivery_instructions')
          .select('code_template, sim_password')
          .eq('tenant_id', tenantId)
          .eq('provider_id', order.provider_id)
          .eq('category_id', pkg.category_id)
          .is('package_id', null)
          .maybeSingle();

        if (categoryInstr?.code_template) {
          instruction = categoryInstr;
          console.log('Using category-specific instruction for category:', pkg.category_id);
        }
      }

      // Third: Fall back to provider default (no category, no package)
      if (!instruction) {
        const { data: providerInstr } = await supabase
          .from('delivery_instructions')
          .select('code_template, sim_password')
          .eq('tenant_id', tenantId)
          .eq('provider_id', order.provider_id)
          .is('category_id', null)
          .is('package_id', null)
          .maybeSingle();

        if (providerInstr?.code_template) {
          instruction = providerInstr;
          console.log('Using provider default instruction');
        }
      }

      // A linked source package may intentionally have no direct instruction.
      // package_delivery_rules are resolved below before direct delivery is required.

      // 4. Build final USSD code using the same carrier format as manual delivery:
      // $4.25 -> "4*25", $0.10 -> "010", integers stay unchanged.
      const formatAmountForUssd = (amount: number) => {
        const numericAmount = Number(amount);
        if (!Number.isFinite(numericAmount)) return '0';
        // Pure integer: 4 -> "4", 20 -> "20"
        if (Math.abs(numericAmount - Math.round(numericAmount)) < 0.000001) {
          return String(Math.round(numericAmount));
        }
        const fixed = numericAmount.toFixed(2);
        if (numericAmount < 1) return fixed.replace('.', '');
        return fixed.replace('.', '*');
      };

      // No longer split amounts — send full amount in single USSD
      const splitMixedAmount = (amount: number): number[] => {
        return [Number(amount)];
      };

      const sanitizeUssdCode = (ussdCode: string) => {
        const [rawDial, ...metadataParts] = (ussdCode || '').split('|');
        let cleaned = (rawDial || '').replace(/\s+/g, '').trim();
        cleaned = cleaned.replace(/^(\*\d+?)(\d{9})(\*)/, '$1*$2$3');
        cleaned = cleaned.replace(/\*{2,}/g, '*');
        if (cleaned && !cleaned.endsWith('#')) {
          cleaned += '#';
        }
        const metadata = metadataParts.join('|').trim();
        return metadata ? `${cleaned}|${metadata}` : cleaned;
      };

      // Normalize phone to 9 digits - remove 252 prefix (ALL providers reject 252!)
      const normalizePhoneForUssd = (phone: string): string => {
        let p = (phone || '').replace(/^\+/, '').replace(/\D/g, '');
        // Ka saar 252 prefix - shirkadaha DHAN wey diidayaan!
        if (p.startsWith('252')) {
          p = p.substring(3);
        }
        return p.slice(-9);
      };

      const receiverForUssd = normalizePhoneForUssd(receiverPhone);
      const costParts = splitMixedAmount(Number(pkg.cost_price));
      
      // Build USSD for a specific amount part — uses GLOBAL replace to defend
      // against templates that contain the same placeholder more than once.
      const buildUssdFrom = (
        template: string,
        amountPart: number,
        simPassword = '',
        packageCode = '',
      ) => {
        const amountFormatted = formatAmountForUssd(amountPart);
        return sanitizeUssdCode(
          template
            .replace(/\{receiver_phone\}/g, receiverForUssd)
            .replace(/\{cost_price\}/g, amountFormatted)
            .replace(/\{sim_password\}/g, simPassword || '')
            .replace(/\{package_code\}/g, packageCode || '')
        );
      };

      const buildUssd = (amountPart: number) => {
        if (!instruction?.code_template) return '';
        return buildUssdFrom(
          instruction.code_template,
          amountPart,
          instruction.sim_password || '',
          '',
        );
      };

      // Guard: detect templates that still contain placeholder remnants
      // (e.g. malformed `(receiver_phone}` typo in DB). We must NOT send
      // such USSD to the carrier — mark order failed and stop here.
      const isUssdMalformed = (ussd: string): { bad: boolean; reason?: string } => {
        if (!ussd) return { bad: true, reason: 'empty USSD' };
        const l = ussd.toLowerCase();
        if (l.includes('{') || l.includes('}') || l.includes('(') || l.includes(')') ||
            l.includes('receiver_phone') || l.includes('cost_price') ||
            l.includes('sim_password') || l.includes('package_code')) {
          return { bad: true, reason: `Template malformed (placeholder remnant): ${ussd}` };
        }
        return { bad: false };
      };

      // Linked-package delivery: source packages such as "Internet 48 Saac"
      // are delivered by one or more target packages (e.g. 24 Saac x2).
      // Resolve these rules BEFORE requiring a direct source instruction.
      const { data: linkedRules, error: linkedRulesError } = await supabase
        .from('package_delivery_rules')
        .select('target_package_id, delivery_count, delay_minutes, execution_order')
        .eq('tenant_id', tenantId)
        .eq('source_package_id', order.package_id)
        .eq('is_active', true)
        .order('execution_order', { ascending: true });

      if (linkedRulesError) {
        console.error('Linked delivery rule lookup failed:', linkedRulesError);
        throw linkedRulesError;
      }

      if (linkedRules && linkedRules.length > 0) {
        const normalizeProviderSlug = (name: string) => {
          const lower = String(name || '').toLowerCase();
          if (lower.includes('hormuud')) return 'hormuud';
          if (lower.includes('somnet')) return 'somnet';
          if (lower.includes('somtel')) return 'somtel';
          if (lower.includes('amtel')) return 'amtel';
          if (lower.includes('somlink')) return 'somlink';
          return lower.split(' ')[0] || 'unknown';
        };
        const providerSlug = normalizeProviderSlug(providerName || '');
        const linkedQueueItems: any[] = [];

        for (const rule of linkedRules) {
          const { data: targetPkg, error: targetPkgError } = await supabase
            .from('data_packages_config')
            .select('id, provider_id, category_id, cost_price, ussd_code')
            .eq('tenant_id', tenantId)
            .eq('id', rule.target_package_id)
            .maybeSingle();

          if (targetPkgError || !targetPkg) {
            console.error('Linked target package missing:', rule.target_package_id, targetPkgError);
            continue;
          }

          let targetInstruction: { code_template: string | null; sim_password: string | null } | null = null;

          const { data: targetPackageInstr } = await supabase
            .from('delivery_instructions')
            .select('code_template, sim_password')
            .eq('tenant_id', tenantId)
            .eq('provider_id', targetPkg.provider_id)
            .eq('package_id', targetPkg.id)
            .order('created_at', { ascending: false })
            .limit(1)
            .maybeSingle();

          if (targetPackageInstr?.code_template) {
            targetInstruction = targetPackageInstr;
          } else if (targetPkg.category_id) {
            const { data: targetCategoryInstr } = await supabase
              .from('delivery_instructions')
              .select('code_template, sim_password')
              .eq('tenant_id', tenantId)
              .eq('provider_id', targetPkg.provider_id)
              .eq('category_id', targetPkg.category_id)
              .is('package_id', null)
              .order('created_at', { ascending: false })
              .limit(1)
              .maybeSingle();
            if (targetCategoryInstr?.code_template) targetInstruction = targetCategoryInstr;
          }

          if (!targetInstruction) {
            const { data: targetProviderInstr } = await supabase
              .from('delivery_instructions')
              .select('code_template, sim_password')
              .eq('tenant_id', tenantId)
              .eq('provider_id', targetPkg.provider_id)
              .is('category_id', null)
              .is('package_id', null)
              .order('created_at', { ascending: false })
              .limit(1)
              .maybeSingle();
            if (targetProviderInstr?.code_template) targetInstruction = targetProviderInstr;
          }

          const targetTemplate = targetInstruction?.code_template || targetPkg.ussd_code || '';
          if (!targetTemplate) {
            console.error('Linked target has no delivery configuration:', targetPkg.id);
            continue;
          }

          const targetUssd = buildUssdFrom(
            targetTemplate,
            Number(targetPkg.cost_price),
            targetInstruction?.sim_password || '',
            targetPkg.ussd_code || '',
          );
          const targetCheck = isUssdMalformed(targetUssd);
          if (targetCheck.bad) {
            console.error('Linked target USSD malformed:', targetCheck.reason);
            continue;
          }

          const count = Math.max(1, Number(rule.delivery_count) || 1);
          const configuredDelay = Math.max(0, Number(rule.delay_minutes) || 0);

          for (let i = 0; i < count; i++) {
            const delayMs = configuredDelay > 0
              ? configuredDelay * i * 60000
              : (count > 1 ? i * 60000 : 0);
            linkedQueueItems.push({
              tenant_id: tenantId,
              order_id: orderId,
              provider_name: providerSlug,
              ussd_code: targetUssd,
              receiver_phone: receiverPhone,
              package_code: targetPkg.ussd_code,
              status: delayMs === 0 ? 'pending' : 'scheduled',
              scheduled_at: new Date(Date.now() + delayMs).toISOString(),
            });
          }
        }

        if (linkedQueueItems.length === 0) {
          await supabase.from('orders').update({
            delivery_status: 'failed',
            delivery_notes: 'Linked delivery rules exist but no valid target delivery configuration was found',
          }).eq('id', orderId).eq('tenant_id', tenantId);
          return json({ error: 'Linked delivery target configuration missing' }, 422);
        }

        const { data: existingLinkedQueues } = await supabase
          .from('delivery_queue')
          .select('id, status')
          .eq('tenant_id', tenantId)
          .eq('order_id', orderId)
          .in('status', ['pending', 'scheduled', 'processing', 'completed'])
          .limit(1);

        let firstQueue = existingLinkedQueues?.[0] || null;
        if (!firstQueue) {
          const { data: insertedLinked, error: linkedInsertError } = await supabase
            .from('delivery_queue')
            .insert(linkedQueueItems)
            .select('id, status');

          if (linkedInsertError) {
            console.error('Linked delivery queue insert failed:', linkedInsertError);
            throw linkedInsertError;
          }
          firstQueue = insertedLinked?.[0] || null;
        }

        await supabase.from('orders').update({
          delivery_status: 'queued',
          delivery_notes: null,
        }).eq('id', orderId).eq('tenant_id', tenantId);

        return json({
          success: true,
          orderId,
          queueId: firstQueue?.id || null,
          linkedDeliveries: linkedQueueItems.length,
          estimatedTime: '10-90 seconds',
        });
      }

      if (!instruction?.code_template) {
        console.error('No direct or linked delivery instruction found for order:', orderId);
        throw new Error('Delivery instruction not configured for this package/category/provider');
      }

      const builtUssds = costParts.map((p) => buildUssd(p));
      console.log('💰 Cost split:', { originalCost: pkg.cost_price, parts: costParts, ussds: builtUssds });

      for (const u of builtUssds) {
        const check = isUssdMalformed(u);
        if (check.bad) {
          console.error('🛑 Refusing to queue malformed USSD:', check.reason);
          await supabase.from('orders').update({
            delivery_status: 'failed',
            delivery_notes: check.reason || 'Template malformed',
          }).eq('id', orderId).eq('tenant_id', tenantId);
          return new Response(
            JSON.stringify({ error: 'Template malformed — order marked as failed', reason: check.reason }),
            { status: 422, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
          );
        }
      }

      // 5. Idempotent insert into delivery_queue (avoid duplicates)
      let queueData: any = null;
      let queueError: any = null;

      const { data: existingQueues, error: existingErr } = await supabase
        .from('delivery_queue')
        .select('id, status')
        .eq('tenant_id', tenantId)
        .eq('order_id', orderId)
        .in('status', ['pending', 'processing', 'completed'])
        .order('created_at', { ascending: false })
        .limit(1);

      if (existingErr) {
        console.warn('Existing queue fetch error:', existingErr);
      }

      const existingQueue = existingQueues && existingQueues.length > 0 ? existingQueues[0] : null;
      if (existingQueue) {
        console.log(`⚠️ Idempotency: delivery_queue already has active entry for order ${orderId} (status: ${existingQueue.status}). Skipping insert.`);
        queueData = existingQueue;
      } else {
        // Normalize provider name to slug format
        const normalizeProviderSlug = (name: string) => {
          const lower = name.toLowerCase();
          if (lower.includes('hormuud')) return 'hormuud';
          if (lower.includes('somnet')) return 'somnet';
          if (lower.includes('somtel')) return 'somtel';
          if (lower.includes('amtel')) return 'amtel';
          if (lower.includes('somlink')) return 'somlink';
          return lower.split(' ')[0];
        };

        const providerSlug = normalizeProviderSlug(providerName || '');

        // Find device with this provider and determine correct sim_slot
        const { data: deviceWithProvider } = await supabase
          .from('android_devices')
          .select('device_id, sim1_provider, sim2_provider')
          .eq('tenant_id', tenantId)
          .is('archived_at', null)
          .or(`sim1_provider.ilike.%${providerSlug}%,sim2_provider.ilike.%${providerSlug}%`)
          .limit(1)
          .maybeSingle();

        // Calculate sim_slot: 0 = SIM1, 1 = SIM2
        let simSlot = 0;
        if (deviceWithProvider) {
          if (deviceWithProvider.sim1_provider?.toLowerCase().includes(providerSlug)) {
            simSlot = 0;
          } else if (deviceWithProvider.sim2_provider?.toLowerCase().includes(providerSlug)) {
            simSlot = 1;
          }
        }
        console.log('📱 Calculated sim_slot:', simSlot, 'for provider:', providerSlug);

        // Auto-split mixed amounts into separate delivery queue entries
        const queueItems = costParts.map((part, idx) => ({
          tenant_id: tenantId,
          order_id: orderId,
          provider_name: providerSlug,
          ussd_code: buildUssd(part),
          receiver_phone: receiverPhone,
          status: idx === 0 ? 'pending' : 'scheduled',
          sim_slot: simSlot,
          ...(idx > 0 ? { scheduled_at: new Date(Date.now() + idx * 15000).toISOString() } : {}),
        }));

        if (queueItems.length > 1) {
          console.log(`📦 Auto-splitting $${pkg.cost_price} into ${queueItems.length} separate USSD deliveries`);
        }

        const insertRes = await supabase
          .from('delivery_queue')
          .insert(queueItems.length === 1 ? queueItems[0] : queueItems)
          .select();
        
        queueData = Array.isArray(insertRes.data) ? insertRes.data[0] : insertRes.data;
        queueError = insertRes.error;
      }

      if (queueError) {
        console.error('Queue insertion error:', queueError);
        throw queueError;
      }

      // 6. Update order status
      const { error: orderError } = await supabase
        .from('orders')
        .update({ delivery_status: 'queued' })
        .eq('id', orderId)
        .eq('tenant_id', tenantId);

      if (orderError) {
        console.error('Order update error:', orderError);
      }

      return new Response(
        JSON.stringify({
          success: true,
          orderId,
          queueId: queueData.id,
          estimatedTime: '10-30 seconds',
        }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // Route: Get pending orders (Android app polls this)
    if (req.method === 'GET' && path === 'pending') {
      const deviceId = url.searchParams.get('deviceId');
      const batteryParam = url.searchParams.get('battery');
      const chargingParam = url.searchParams.get('charging');
      const appVersion = url.searchParams.get('appVersion') || 'unknown';
      const versionCode = url.searchParams.get('versionCode') || 'unknown';

      console.log('Fetching pending orders:', { deviceId, appVersion, versionCode });

      const { device, errorResponse } = await resolveActiveDevice(supabase, deviceId, 'id, device_id, tenant_id, sim1_provider, sim2_provider');
      if (errorResponse) return errorResponse;
      const tenantId = device.tenant_id;

      // Update last_ping_at ALWAYS when deviceId exists (battery is optional)
      if (deviceId) {
        const pingUpdate: Record<string, unknown> = {
          last_ping_at: new Date().toISOString(),
        };
        if (batteryParam) {
          pingUpdate.battery_level = parseInt(batteryParam);
          pingUpdate.is_charging = chargingParam === 'true';
        }
        await supabase
          .from('android_devices')
          .update(pingUpdate)
          .eq('device_id', deviceId)
          .eq('tenant_id', tenantId)
          .is('archived_at', null);
        console.log(`🔋 Ping merged: device=${deviceId} battery=${batteryParam || 'N/A'}% charging=${chargingParam}`);
      }

      // Build list of providers this device can handle
      const deviceProviders: string[] = [];
      if (device?.sim1_provider) {
        deviceProviders.push(device.sim1_provider.toLowerCase());
      }
      if (device?.sim2_provider) {
        deviceProviders.push(device.sim2_provider.toLowerCase());
      }

      console.log('Device providers:', deviceProviders);

      // If no device found or no providers configured, return empty
      if (deviceProviders.length === 0) {
        console.log('No providers configured for device:', deviceId);
        return new Response(
          JSON.stringify({ orders: [], nextPollMs: 20000 }),
          { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      // Promote scheduled deliveries whose time has arrived
      await supabase
        .from('delivery_queue')
        .update({ status: 'pending' })
        .eq('tenant_id', tenantId)
        .eq('status', 'scheduled')
        .lte('scheduled_at', new Date().toISOString());

      // ATOMIC CLAIM: Use RPC to claim one pending order (prevents race condition)
      const { data: claimed, error } = await supabase
        .rpc('claim_next_delivery', {
          p_device_id: deviceId,
          p_providers: deviceProviders
        });

      if (error) {
        console.error('Claim error:', error);
        throw error;
      }

      // claim_next_delivery returns a single JSON object (not array)
      if (claimed && typeof claimed === 'object' && claimed.id) {
        const order = claimed;

        // claim_next_delivery cannot return a PIN because delivery_queue has no PIN
        // column. Resolve the tenant's configured PIN from the claimed order instead.
        // This applies equally to online, offline, auto-top-up, and manual queue rows.
        let configuredPin = String(order.pin_code || '').trim();
        if (!configuredPin && order.order_id) {
          const { data: claimedOrder } = await supabase
            .from('orders')
            .select('provider_id, package_id')
            .eq('id', order.order_id)
            .eq('tenant_id', tenantId)
            .maybeSingle();

          if (claimedOrder?.provider_id) {
            let categoryId: string | null = null;
            if (claimedOrder.package_id) {
              const { data: claimedPackage } = await supabase
                .from('data_packages_config')
                .select('category_id')
                .eq('id', claimedOrder.package_id)
                .eq('tenant_id', tenantId)
                .maybeSingle();
              categoryId = claimedPackage?.category_id || null;
            }

            const instructionQueries = [
              claimedOrder.package_id
                ? supabase.from('delivery_instructions').select('sim_password').eq('tenant_id', tenantId).eq('provider_id', claimedOrder.provider_id).eq('package_id', claimedOrder.package_id).limit(1)
                : null,
              categoryId
                ? supabase.from('delivery_instructions').select('sim_password').eq('tenant_id', tenantId).eq('provider_id', claimedOrder.provider_id).eq('category_id', categoryId).is('package_id', null).limit(1)
                : null,
              supabase.from('delivery_instructions').select('sim_password').eq('tenant_id', tenantId).eq('provider_id', claimedOrder.provider_id).is('category_id', null).is('package_id', null).limit(1),
              // Fallback: a newly added package/category may not have its own PIN row
              // yet. The SIM PIN belongs to the tenant's SIM, so reuse any PIN already
              // configured for this provider, then any PIN configured for this tenant.
              supabase.from('delivery_instructions').select('sim_password').eq('tenant_id', tenantId).eq('provider_id', claimedOrder.provider_id).not('sim_password', 'is', null).neq('sim_password', '').limit(1),
              supabase.from('delivery_instructions').select('sim_password').eq('tenant_id', tenantId).not('sim_password', 'is', null).neq('sim_password', '').limit(1),
            ].filter(Boolean);


            for (const query of instructionQueries) {
              const { data: rows } = await query;
              const candidate = String(rows?.[0]?.sim_password || '').trim();
              if (candidate) {
                configuredPin = candidate;
                break;
              }
            }
          }
        }
        
        const prepared = await prepareLegacyClaimedUssd(supabase, tenantId, order, configuredPin);
        if (!prepared.ok) {
          await quarantineMalformedClaim(supabase, tenantId, order, prepared.reason);
          console.warn('Rejected malformed pre-dispatch USSD:', { queueId: order.id, reason: prepared.reason });
          return json({ orders: [], nextPollMs: 4000 });
        }

        console.log('✅ Claimed delivery:', {
          id: order.id,
          provider_name: order.provider_name,
          appVersion,
          versionCode,
          pinConfigured: configuredPin.length > 0,
        });

      return new Response(
          JSON.stringify({
            orders: [{
              id: order.id,
              orderId: order.order_id,
              ussdCode: prepared.ussdCode,
              receiverPhone: order.receiver_phone,
              packageCode: order.package_code,
              attempts: order.attempts,
              simSlot: order.sim_slot ?? 0,
              provider: order.provider_name,
              pinCode: prepared.pinCode || configuredPin,
            }],
            nextPollMs: 2000,
          }),
          { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      return new Response(
        JSON.stringify({ orders: [], nextPollMs: 4000 }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // Route: Mark delivery as dispatched (USSD actually dialed on device).
    // This is the one-send lock — once set, server must NEVER re-queue the row.
    if (req.method === 'POST' && path === 'dispatch') {
      const { queueId, deviceId } = await req.json();
      if (!queueId || !deviceId) {
        return new Response(
          JSON.stringify({ error: 'queueId and deviceId required' }),
          { status: 400, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }
      const { errorResponse } = await resolveActiveDevice(supabase, deviceId, 'id, device_id, tenant_id');
      if (errorResponse) return errorResponse;
      const { data: marked, error: markErr } = await supabase.rpc('mark_delivery_dispatched', {
        p_queue_id: queueId,
        p_device_id: deviceId,
      });
      if (markErr) {
        console.error('Dispatch mark error:', markErr);
        return new Response(
          JSON.stringify({ error: markErr.message }),
          { status: 500, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }
      console.log(`📤 Dispatched queueId=${queueId} byDevice=${deviceId} firstTime=${marked}`);
      return new Response(
        JSON.stringify({ success: true, firstTime: !!marked }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // Route: Update delivery status (Android app reports back)
    if (req.method === 'POST' && path === 'status') {
      const { queueId, deviceId, status, errorMessage, providerResponse } = await req.json();

      console.log('Updating delivery status:', { queueId, deviceId, status, errorMessage });

      const { device, errorResponse } = await resolveActiveDevice(supabase, deviceId, 'id, device_id, tenant_id');
      if (errorResponse) return errorResponse;
      const tenantId = device.tenant_id;

      // Idempotency: if this queue already finalized, ignore further updates
      const { data: existingQueue, error: existingQueueErr } = await supabase
        .from('delivery_queue')
        .select('id, status, order_id, dispatched_at, tenant_id, receiver_phone, provider_name, android_device_id, dispatch_device_id, processing_started_at, sim_slot')
        .eq('id', queueId)
        .eq('tenant_id', tenantId)
        .maybeSingle();
      if (existingQueueErr) {
        console.warn('Queue fetch error:', existingQueueErr);
      }
      if (!existingQueue) {
        return new Response(
          JSON.stringify({ success: false, message: 'Queue not found' }),
          { status: 404, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }
      if (['completed', 'failed', 'cancelled'].includes(existingQueue.status as string)) {
        return new Response(
          JSON.stringify({ success: true, message: 'Already finalized' }),
          { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      // A callback belongs to the device that claimed this exact queue item.
      if (existingQueue.android_device_id !== deviceId) return json({ error: 'Delivery belongs to another device' }, 403);
      if (existingQueue.order_id) {
        const { data: parentOrder, error: parentError } = await supabase.from('orders')
          .select('status, delivery_status').eq('id', existingQueue.order_id).eq('tenant_id', tenantId).maybeSingle();
        if (parentError) throw parentError;
        if (isFinalOrder(parentOrder)) return json({ success: true, message: 'Order already finalized' });
      }
      const requiresLateEvidence = needsLateEvidence(existingQueue.status) ||
        (!!existingQueue.processing_started_at &&
          Date.now() - new Date(existingQueue.processing_started_at).getTime() >= 90_000);
      const wasDispatched = !!existingQueue.dispatched_at;

      // Enhanced logging for debugging
      console.log('📊 Status update received:', { 
        queueId, 
        status, 
        errorMessage: errorMessage?.slice(0, 100),
        hasProviderResponse: !!providerResponse 
      });
      
      if (providerResponse) {
        console.log('🔍 Hormuud Response:', String(providerResponse).slice(0, 300));
      } else {
        console.log('⚠️  No provider response received from Android');
      }
      
      // Determine final status with provider response heuristics
      const text = String(providerResponse || '').toLowerCase();
      // Android's generic Phone/Telephony MMI dialog is NOT a carrier delivery receipt.
      // Never treat "MMI complete" as delivery success merely because it contains "complete".
      // Only a distinct carrier success SMS/response can prove that a package was sent.
      const hasExplicitCarrierReceipt = /ku guulaysatay|ku guuleysatay|ugu shubtay|u shubtay|u wareejiso|u wareejisay|transaction id|transcation id|successfully transferred|transfer successful/i.test(text);
      const androidMmiOnly = /\bmmi complete\b|\bconnection problem\b|\binvalid mmi\b/i.test(text) && !hasExplicitCarrierReceipt;
      const somtelAndroidMmiNoise = String(existingQueue.provider_name || '').toLowerCase() === 'somtel' && /\bmmi complete\b|\bconnection problem\b|\binvalid mmi\b/i.test(text) && !hasExplicitCarrierReceipt;
      if (somtelAndroidMmiNoise) {
        console.warn('Generic Android MMI response captured — await carrier SMS; never auto-complete', { queueId, wasDispatched });
      }

      const successKeywords = [
        'ugu shubtay', 'u shubtay', 'e-voucher', 'haraagaagu waa',
        'success', 'successful', 'complete', 'completed', 'approved',
        'confirm', 'confirmed', 'activated',
        'ku guulaysatay', 'ku guuleysatay', 'u wareejiso', 'u dirto', 'transcation id',
        'transaction id', 'jeeb', 'dhammays', 'abaal'
      ];
      const failureKeywords = [
        'khalad', 'fail', 'failed', 'error', 'reject', 'rejected',
        'insufficient', 'invalid', 'unknown', 'denied', 'declined',
        'cancelled', 'canceled',
        'service error', 'try again', 'please try again', 'internal',
        'temporarily', 'unavailable', 'not available', 'time out',
        'connection', 'network error', 'waxba kama dhicin',
        'already has', 'already subscribed', 'already active'
      ];

      // Carrier messages such as "lambarkani horey ayuu u haystaa adeegga Unlimited"
      // mean the requested activation was NOT performed. Treat all common Somali
      // spelling variants as a clear provider failure.
      const providerAlreadyHasService =
        /\b(?:horey|horay|hore)\s+(?:(?:ayuu|ayay|ay)\s+)?(?:u\s+)?(?:haystaa|leeyahay|furtay|furatay|furay|loo\s+furay)\b/i.test(text) &&
        /\b(?:adeeg\w*|data|internet|xirm\w*)\b/i.test(text);

      const providerIndicatesFailure =
        !androidMmiOnly && text.length > 0 && (providerAlreadyHasService || failureKeywords.some(k => text.includes(k)));
      const confirmedSomtelGift = String(existingQueue.provider_name || '').toLowerCase() === 'somtel' &&
        isSomtelConfirmedGiftReceipt(providerResponse, existingQueue.receiver_phone);
      const providerIndicatesSuccess = !androidMmiOnly && text.length > 0 &&
        (successKeywords.some(k => text.includes(k)) || confirmedSomtelGift);

      // STALE CALLBACK GUARD:
      // Some carriers can surface a very late success dialog from the previous USSD session
      // while the next queue item is already running. Never attach an explicit receiver number
      // from that late dialog to a different current receiver.
      const expectedReceiver = normalizeSomaliPhone(existingQueue.receiver_phone);
      const responsePhones = providerIndicatesSuccess
        ? extractSomaliPhoneCandidates(providerResponse)
        : [];
      const responseReceiverMismatch =
        providerIndicatesSuccess &&
        !!expectedReceiver &&
        responsePhones.length > 0 &&
        !responsePhones.includes(expectedReceiver);

      let mismatchError: string | null = null;
      let reassignedLateCallbackQueueId: string | null = null;

      if (responseReceiverMismatch) {
        mismatchError =
          `Carrier success response receiver mismatch: expected ${expectedReceiver}, response contains ${responsePhones.join(', ')}. Late/stale callback suspected.`;
        console.warn(`🛑 ${mismatchError} queueId=${queueId}`);

        // If the explicit response number matches one recent delivery from this SAME device
        // that is waiting for manual verification, safely reconcile the late callback there.
        const sinceLateWindow = new Date(Date.now() - 10 * 60_000).toISOString();
        const { data: priorCandidates, error: priorLookupError } = await supabase
          .from('delivery_queue')
          .select('id, order_id, receiver_phone, provider_name, dispatched_at')
          .eq('tenant_id', tenantId)
          .eq('android_device_id', deviceId)
          .in('status', ['verification_required', 'awaiting_sms'])
          .gte('dispatched_at', sinceLateWindow)
          .order('dispatched_at', { ascending: false })
          .limit(20);

        if (priorLookupError) {
          console.warn('Late callback reconciliation lookup failed:', priorLookupError);
        } else {
          const currentProvider = String(existingQueue.provider_name || '').trim().toLowerCase();
          const matchingPrior = (priorCandidates || []).find((row: any) => {
            const priorReceiver = normalizeSomaliPhone(row.receiver_phone);
            const priorProvider = String(row.provider_name || '').trim().toLowerCase();
            const providerMatches = !currentProvider || !priorProvider || currentProvider === priorProvider;
            return providerMatches && responsePhones.includes(priorReceiver);
          });

          if (matchingPrior) {
            const completedAt = new Date().toISOString();
            const { data: reconciledQueue, error: reconcileQueueError } = await supabase
              .from('delivery_queue')
              .update({
                status: 'completed',
                provider_response: providerResponse,
                error_message: null,
                completed_at: completedAt,
                last_attempt_at: completedAt,
              })
              .eq('id', matchingPrior.id)
              .eq('tenant_id', tenantId)
              .in('status', ['verification_required', 'awaiting_sms'])
              .select('id, order_id')
              .maybeSingle();

            if (reconcileQueueError) {
              console.warn('Late callback queue reconciliation failed:', reconcileQueueError);
            } else if (reconciledQueue) {
              reassignedLateCallbackQueueId = reconciledQueue.id;
              await completeOrderIfReady(supabase, tenantId, reconciledQueue.order_id,
                `Late carrier callback reconciled by receiver match. ${String(providerResponse).slice(0, 220)}`);
              console.log(`✅ Late callback reassigned to prior queue ${reconciledQueue.id}`);
            }
          }
        }
      }

      // Fetch current attempts for auto-retry logic
      const { data: existingAttempts, error: attemptsErr } = await supabase
        .from('delivery_queue')
        .select('attempts')
        .eq('id', queueId)
        .eq('tenant_id', tenantId)
        .maybeSingle();
      if (attemptsErr) {
        console.warn('Attempts fetch error:', attemptsErr);
      }
      const currentAttempts = ((existingAttempts?.attempts as number | null) ?? 0);

      // The installed agent may report a timeout well before Somtel sends its
      // actual receipt. Keep the existing processing lease (and one-send lock)
      // instead of exposing premature manual verification. The SMS route will
      // complete the queue immediately on matching evidence. The existing 90s
      // database lease still expires genuinely unanswered deliveries.
      const holdSomtelCallback = tenantId === '89221670-1db5-4eba-bcf9-7713c35944a1' &&
        String(existingQueue.provider_name || '').trim().toLowerCase() === 'somtel' &&
        wasDispatched && existingQueue.status === 'processing' &&
        !!existingQueue.processing_started_at && !requiresLateEvidence &&
        !providerIndicatesFailure && !providerIndicatesSuccess &&
        (status === 'timeout' || !text.trim() || somtelAndroidMmiNoise);
      if (holdSomtelCallback) {
        const { error: holdError } = await supabase.from('delivery_queue')
          .update({
            last_attempt_at: new Date().toISOString(),
            attempts: Math.max(currentAttempts, 1),
            error_message: 'Waiting for verified Somtel carrier SMS; do not resend.',
          })
          .eq('id', queueId).eq('tenant_id', tenantId).eq('android_device_id', deviceId)
          .eq('status', 'processing');
        if (holdError) throw holdError;
        // Close the race where the SMS was received just before the callback.
        await reconcileLubaanSomtelReceipts(supabase, tenantId, deviceId);
        const { data: current, error: currentError } = await supabase.from('delivery_queue')
          .select('status').eq('id', queueId).eq('tenant_id', tenantId).maybeSingle();
        if (currentError) throw currentError;
        return json({ success: true, normalizedStatus: current?.status || 'processing' });
      }

      // For Marwaan Hormuud, reconcile the exact 740 receipt immediately, even
      // if the installed agent returns MMI or an otherwise generic success.
      // Do not resubmit USSD, change routing, or trust unverified text.
      if (isMarwaanHormuud(tenantId, existingQueue.provider_name) && wasDispatched) {
        const verifiedReceipt = await findMarwaanHormuudReceipt(supabase, tenantId, deviceId, existingQueue);
        if (verifiedReceipt) {
          const completedAt = new Date().toISOString();
          const { data: confirmed, error: confirmationError } = await supabase.from('delivery_queue')
            .update({ status: 'completed', provider_response: verifiedReceipt, error_message: null,
              completed_at: completedAt, last_attempt_at: completedAt, attempts: Math.max(currentAttempts, 1) })
            .eq('id', queueId).eq('tenant_id', tenantId).eq('android_device_id', deviceId)
            .in('status', ['processing', 'awaiting_sms', 'verification_required']).select('id,order_id').maybeSingle();
          if (confirmationError) throw confirmationError;
          if (confirmed) await completeOrderIfReady(supabase, tenantId, confirmed.order_id, verifiedReceipt);
          return json({ success: true, normalizedStatus: 'completed' });
        }
        // Genuine, explicit rejection still goes through the normal failure
        // handling. Ambiguous or successful-looking Android callbacks await SMS.
        if (!providerIndicatesFailure || androidMmiOnly) {
          const { error: waitError } = await supabase.from('delivery_queue')
            .update({ provider_response: null, error_message: 'Waiting for verified carrier SMS; do not resend.',
              last_attempt_at: new Date().toISOString(), attempts: Math.max(currentAttempts, 1) })
            .eq('id', queueId).eq('tenant_id', tenantId).eq('android_device_id', deviceId)
            .in('status', ['processing', 'awaiting_sms', 'verification_required']);
          if (waitError) throw waitError;
          return json({ success: true, normalizedStatus: existingQueue.status });
        }
      }

      // ===== SMS DEDUCTION RECLASSIFICATION =====
      // If Android reports timeout with no provider response, check sms_logs for a recent
      // deduction SMS (e.g., "ugu shubtay 252...") matching the receiver phone.
      // The carrier deduction SMS is the strongest proof the USSD succeeded.
      let smsConfirmedTimeout = false;
      let smsConfirmedBody: string | null = null;
      if (!isMarwaanHormuud(tenantId, existingQueue.provider_name) && (
        responseReceiverMismatch ||
        requiresLateEvidence ||
        androidMmiOnly ||
        (status === 'timeout' && !providerIndicatesSuccess && !providerIndicatesFailure)
      )) {
        try {
          const evidenceStart = existingQueue.processing_started_at || existingQueue.dispatched_at;
          const sinceTs = evidenceStart
            ? new Date(new Date(evidenceStart).getTime() - 5_000).toISOString()
            : new Date(Date.now() - 10 * 60_000).toISOString();
          let expectedAmount: number | null = null;
          if (existingQueue.order_id) {
            const { data: evidenceOrder } = await supabase
              .from('orders')
              .select('cost_price')
              .eq('tenant_id', tenantId)
              .eq('id', existingQueue.order_id)
              .maybeSingle();
            expectedAmount = evidenceOrder?.cost_price == null ? null : Number(evidenceOrder.cost_price);
          }
          smsConfirmedBody = await findMatchingDeductionSms(
            supabase,
            tenantId,
            deviceId,
            existingQueue.receiver_phone,
            sinceTs,
            expectedAmount
          );
          smsConfirmedTimeout = !!smsConfirmedBody;
          if (smsConfirmedTimeout) {
            console.log(`✅ SMS Logs confirmed receiver ${expectedReceiver} for queue ${queueId}`);
          }
        } catch (lookupErr) {
          console.warn('SMS deduction lookup failed:', lookupErr);
        }
      }

      if (requiresLateEvidence) {
        const evidenceStart = existingQueue.processing_started_at || existingQueue.dispatched_at;
        const withinWindow = !!evidenceStart && Date.now() - new Date(evidenceStart).getTime() <= 10 * 60_000;
        const exactSuccess = withinWindow && providerIndicatesSuccess && !providerIndicatesFailure
          && !!expectedReceiver && responsePhones.includes(expectedReceiver);
        if (!withinWindow || (!smsConfirmedTimeout && !exactSuccess && !providerIndicatesFailure)) {
          return json({ success: true, message: 'Still requires carrier verification; no resend' });
        }
      }

      // Ambiguous error keywords mean: USSD was dispatched but we don't actually know if
      // the carrier accepted it. After dispatch we MUST NOT auto-retry these — operator must verify.
      const ambiguousKeywords = [
        'time out', 'timeout', 'connection', 'network error',
        'invalid mmi', 'mmi', 'try again', 'no response',
        'service error', 'temporarily', 'unavailable', 'not available'
      ];
      const isAmbiguous = (status === 'timeout') ||
        text.length === 0 ||
        ambiguousKeywords.some(k => text.includes(k));

      // Priority: failure keywords override Android status; success keywords override failure
      let normalizedStatus = 'failed';
      let isAutoRetry = false;

      if (smsConfirmedTimeout) {
        // Strongest proof: SMS Logs contains a deduction SMS for the exact current receiver.
        normalizedStatus = 'completed';
      } else if (responseReceiverMismatch) {
        // Wrong/stale carrier dialog. Do not verify manually and do not resend.
        // Hold until SMS Logs confirms the exact intended receiver.
        normalizedStatus = 'awaiting_sms';
      } else if (requiresLateEvidence && providerIndicatesFailure) {
        normalizedStatus = 'failed';
      } else if (providerIndicatesFailure) {
        // Explicit carrier rejection ALWAYS wins over Android's generic completed status.
        // A prior activation ("horey ayuu u furtay/haystaa") is a definitive rejection:
        // no new package was delivered; do not auto-retry or override to completed.
        const isSomtelRetry =
          !providerAlreadyHasService &&
          (text.includes('horey') || text.includes('horay')) &&
          text.includes('furtay');

        if (providerAlreadyHasService) {
          normalizedStatus = 'failed';
          console.log(`❌ Already active service: no activation occurred for queue ${queueId}; no auto-retry`);
        } else if (isSomtelRetry) {
          if (currentAttempts < 10) {
            normalizedStatus = 'pending';
            isAutoRetry = true;
            console.log(`🔄 Somtel retry: attempt ${currentAttempts + 1}/10 for queue ${queueId} - 60s cooldown`);
          } else {
            normalizedStatus = 'failed';
            console.log(`❌ Somtel: max retries (10) exceeded for queue ${queueId}`);
          }
        } else if (!wasDispatched && currentAttempts < 2) {
          // Only retry pre-dispatch technical failures. A clear carrier rejection
          // after dispatch must never be turned into Delivered or retried.
          normalizedStatus = 'pending';
          isAutoRetry = true;
          console.log(`🔄 Pre-dispatch retry: attempt ${currentAttempts + 1}/3 for queue ${queueId}`);
        } else {
          normalizedStatus = 'failed';
          console.log(`❌ Explicit provider failure (dispatched=${wasDispatched}) for queue ${queueId}`);
        }
      } else if (providerIndicatesSuccess) {
        // Duplicate delivery prevention: check if a NEW delivered delivery exists for same receiver + order
        const { data: existingDelivered } = await supabase
          .from('delivery_queue')
          .select('id')
          .eq('tenant_id', tenantId)
          .eq('order_id', existingQueue.order_id)
          .eq('status', 'completed')
          .neq('id', queueId)
          .limit(1)
          .maybeSingle();

        if (existingDelivered) {
          console.log(`⚠️ Duplicate delivery detected - another delivery already completed for order ${existingQueue.order_id}`);
        }

        normalizedStatus = 'completed';
        console.log('✅ Overriding status to COMPLETED based on provider message keywords');
      } else if (androidMmiOnly && wasDispatched) {
        // Android's generic "MMI complete" is not the provider response.
        // Keep the delivery in processing. The carrier SMS route will complete it
        // automatically using exact receiver + amount evidence.
        normalizedStatus = 'processing';
        console.log(`📩 Android MMI ignored — keeping queue processing until exact carrier SMS for ${queueId}`);
      } else if (wasDispatched && isAmbiguous) {
        // ONE-SEND LOCK: USSD already sent, response is ambiguous → manual verification.
        // NEVER auto-retry after dispatch on ambiguous errors.
        normalizedStatus = 'verification_required';
        console.log(`🛑 Dispatched + ambiguous response → verification_required for queue ${queueId} (no auto-retry)`);
      } else if (status === 'completed') {
        normalizedStatus = 'completed';
      } else if (status === 'failed') {
        // Generic Android-reported failure without keywords. If already dispatched → verify, not retry.
        normalizedStatus = wasDispatched ? 'verification_required' : 'failed';
      }

      // Prepare update data
      const updateData: any = {
        status: normalizedStatus,
        last_attempt_at: new Date().toISOString(),
        attempts: currentAttempts + 1,
      };

      // Save provider response (prefer SMS-confirmed body when applicable)
      const effectiveProviderResponse = smsConfirmedTimeout
        ? (smsConfirmedBody || providerResponse)
        : androidMmiOnly ? null
        : somtelAndroidMmiNoise ? null
        : providerResponse;
      if (effectiveProviderResponse) {
        updateData.provider_response = effectiveProviderResponse;
      }

      if (isAutoRetry) {
        // Somtel retry uses 60s cooldown, others use 15s
        const isSomtelRetry = text.includes('horey') && text.includes('furtay');
        const cooldownMs = isSomtelRetry ? 60000 : 15000;
        // Release device and schedule retry
        updateData.android_device_id = null;
        updateData.scheduled_at = new Date(Date.now() + cooldownMs).toISOString();
        updateData.error_message = isSomtelRetry 
          ? `Somtel auto-retry attempt ${currentAttempts + 1}/10 (60s cooldown)`
          : `Auto-retry attempt ${currentAttempts + 1}/3`;
        console.log(`⏰ Scheduled retry in ${cooldownMs/1000}s for queue ${queueId}`);
      } else if (normalizedStatus === 'completed') {
        updateData.completed_at = new Date().toISOString();
      } else if (mismatchError) {
        updateData.error_message = mismatchError;
      } else if (androidMmiOnly) {
        updateData.provider_response = null;
        updateData.error_message = null;
      } else if (somtelAndroidMmiNoise) {
        updateData.error_message = 'Waiting for verified Somtel carrier SMS; do not resend.';
      } else if (errorMessage) {
        updateData.error_message = errorMessage;
      }

      // Update delivery queue
      const { data: queueData, error: queueError } = await supabase
        .from('delivery_queue')
        .update(updateData)
        .eq('id', queueId)
        .eq('tenant_id', tenantId)
        .in('status', ['processing', 'verification_required', 'awaiting_sms'])
        .select()
        .maybeSingle();

      if (queueError) {
        console.error('Queue update error:', queueError);
        throw queueError;
      }

      if (!queueData || queueData.status === 'cancelled') return json({ success: true, message: 'Already finalized' });

      // Update order based on final delivery queue status
      // Skip order update for auto-retry (status='pending')
      const finalDeliveryStatus = queueData.status;
      
      if (finalDeliveryStatus !== 'pending' && finalDeliveryStatus !== 'processing') {
        const orderUpdate: any = {};
        
        if (finalDeliveryStatus === 'completed') {
          orderUpdate.delivery_status = 'delivered';
          orderUpdate.delivered_at = new Date().toISOString();
          orderUpdate.delivery_notes = smsConfirmedTimeout
            ? `Auto-confirmed by deduction SMS — late USSD callback. ${smsConfirmedBody?.slice(0, 200) || ''}`.trim()
            : (effectiveProviderResponse || 'Package activated successfully');
        } else if (finalDeliveryStatus === 'failed') {
          orderUpdate.delivery_status = 'failed';
          const isSomtelMaxRetries = text.includes('horey') && text.includes('furtay') && currentAttempts >= 10;
          orderUpdate.delivery_notes = isSomtelMaxRetries 
            ? `Somtel: max retries (10) exceeded - ${errorMessage || providerResponse || 'Activation failed'}`
            : (errorMessage || 'Activation failed');
        } else if (finalDeliveryStatus === 'verification_required') {
          orderUpdate.delivery_status = 'verification_required';
          orderUpdate.delivery_notes = somtelAndroidMmiNoise
            ? 'Somtel carrier response pending — waiting for verified carrier SMS; do not resend.'
            : `USSD dispatched but provider callback ambiguous (${(errorMessage || text || 'no response').slice(0, 160)}). MANUAL VERIFICATION REQUIRED — do not auto-resend.`;
        } else if (finalDeliveryStatus === 'awaiting_sms') {
          orderUpdate.delivery_status = 'awaiting_sms';
          orderUpdate.delivery_notes = androidMmiOnly
            ? 'Android MMI response ignored — waiting for the exact carrier SMS confirmation.'
            : `${mismatchError || 'Carrier response mismatch.'} Waiting for matching SMS Logs confirmation; no auto-resend.`;
        }

        if (finalDeliveryStatus === 'completed') {
          await completeOrderIfReady(supabase, tenantId, queueData.order_id, orderUpdate.delivery_notes);
        } else {
          await supabase.from('orders').update(orderUpdate)
            .eq('id', queueData.order_id).eq('tenant_id', tenantId)
            .neq('delivery_status', 'delivered').neq('delivery_status', 'cancelled').neq('status', 'cancelled');
        }
      }

      // SMS may have arrived between callback lookup and status write. Reconcile again immediately.
      if (tenantId === '89221670-1db5-4eba-bcf9-7713c35944a1' && String(existingQueue.provider_name || '').toLowerCase() === 'somtel' && ['verification_required', 'awaiting_sms'].includes(finalDeliveryStatus)) {
        try { await reconcileLubaanSomtelReceipts(supabase, tenantId, deviceId); }
        catch (err) { console.warn('Somtel callback reconciliation failed:', err); }
      }

      // Update device counters
      if (queueData.android_device_id) {
        const { data: device, error: devErr } = await supabase
          .from('android_devices')
          .select('id, total_deliveries, failed_deliveries, device_id')
          .eq('tenant_id', tenantId)
          .eq('device_id', queueData.android_device_id)
          .is('archived_at', null)
          .maybeSingle();
        if (devErr) {
          console.warn('Device fetch error:', devErr);
        } else if (device) {
          const updates: any = {};
          if (normalizedStatus === 'completed') {
            updates.total_deliveries = ((device.total_deliveries as number | null) ?? 0) + 1;
          } else if (['failed', 'verification_required'].includes(normalizedStatus)) {
            updates.failed_deliveries = ((device.failed_deliveries as number | null) ?? 0) + 1;
          }
          if (Object.keys(updates).length > 0) await supabase
            .from('android_devices')
            .update(updates)
            .eq('id', device.id)
            .eq('tenant_id', tenantId);
        }
      }

      return new Response(
        JSON.stringify({ success: true, normalizedStatus, responseReceiverMismatch, reassignedLateCallbackQueueId }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // Route: Device heartbeat
    if (req.method === 'POST' && path === 'ping') {
      const { deviceId, batteryLevel, isCharging, queueSize, presenceOnly } = await req.json();
      const { device, errorResponse } = await resolveActiveDevice(supabase, deviceId, 'id, device_id, tenant_id');
      if (errorResponse) return errorResponse;
      const tenantId = device.tenant_id;

      // Try to update existing device with battery level (only non-archived)
      const { error: updateErr, count: updateCount } = await supabase
        .from('android_devices')
        .update({ 
          last_ping_at: new Date().toISOString(),
          ...(typeof batteryLevel === 'number' && batteryLevel >= 0 ? { battery_level: batteryLevel } : {}),
          ...(typeof isCharging === 'boolean' ? { is_charging: isCharging } : {}),
        })
        .eq('device_id', deviceId)
        .eq('tenant_id', tenantId)
        .is('archived_at', null);

      if (updateErr) return json({ error: 'Heartbeat could not be saved' }, 500);

      // If no rows updated and no error, device doesn't exist. Do not auto-register here;
      // first login/register-device must bind it to a tenant.
      if ((updateCount === 0 || updateCount === null) && !updateErr) {
        // Double-check: device may exist but updateCount is null (no count header)
        const { data: existingDevice } = await supabase
          .from('android_devices')
          .select('id')
          .eq('device_id', deviceId)
          .eq('tenant_id', tenantId)
          .is('archived_at', null)
          .maybeSingle();

        if (!existingDevice) {
          return json({ error: 'Device must be registered with reseller login first', needsLogin: true }, 403);
        }
      }

      // Reconcile deliveries that are waiting specifically for SMS Logs confirmation.
      const smsReconciled = await reconcileAwaitingSms(supabase, tenantId, deviceId);

      await maintainDeliveryQueue(supabase, tenantId);
      if (presenceOnly === true) return json({ success: true, smsReconciled });

      return new Response(
        JSON.stringify({ success: true }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // ==================== OTP SMS ROUTES ====================
    
    // Route: Get pending OTP tasks for Android device (filtered by provider)
    if (req.method === 'GET' && path === 'otp-pending') {
      const deviceId = url.searchParams.get('deviceId');
      
      console.log('📱 Fetching pending OTP tasks for device:', deviceId);

      // Get device's configured providers (sim1_provider, sim2_provider)
      const { data: device, error: deviceError } = await supabase
        .from('android_devices')
        .select('sim1_provider, sim2_provider')
        .eq('device_id', deviceId)
        .is('archived_at', null)
        .maybeSingle();

      if (deviceError) {
        console.error('Device lookup error:', deviceError);
      }

      // Build list of providers this device can handle
      const deviceProviders: string[] = [];
      if (device?.sim1_provider) {
        deviceProviders.push(device.sim1_provider.toLowerCase());
      }
      if (device?.sim2_provider) {
        deviceProviders.push(device.sim2_provider.toLowerCase());
      }

      console.log('📱 Device providers for OTP:', deviceProviders);

      // If no providers configured, return empty
      if (deviceProviders.length === 0) {
        console.log('No providers configured for device:', deviceId);
        return new Response(
          JSON.stringify({ tasks: [] }),
          { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
        );
      }

      // Get pending OTP tasks matching device's providers (oldest first, limit 5)
      const { data: tasks, error } = await supabase
        .from('sms_otp_queue')
        .select('id, phone_number, otp_code, provider')
        .eq('status', 'pending')
        .in('provider', deviceProviders)
        .order('created_at', { ascending: true })
        .limit(5);

      if (error) {
        console.error('OTP fetch error:', error);
        throw error;
      }

      // Mark fetched tasks as processing
      if (tasks && tasks.length > 0) {
        const taskIds = tasks.map(t => t.id);
        await supabase
          .from('sms_otp_queue')
          .update({ 
            status: 'processing',
            device_id: deviceId 
          })
          .in('id', taskIds);
        
        console.log(`✅ Found ${tasks.length} pending OTP tasks for providers:`, deviceProviders);
      } else {
        console.log('📭 No pending OTP tasks for providers:', deviceProviders);
      }

      return new Response(
        JSON.stringify({ 
          tasks: tasks?.map(t => ({
            id: t.id,
            phoneNumber: t.phone_number,
            otpCode: t.otp_code,
            provider: t.provider
          })) || []
        }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // Route: Update OTP task status
    if (req.method === 'POST' && path === 'otp-status') {
      const { taskId, status, errorMessage } = await req.json();

      console.log('📱 Updating OTP status:', { taskId, status });

      const updateData: any = {
        status: status,
        processed_at: new Date().toISOString()
      };

      if (errorMessage) {
        updateData.error_message = errorMessage;
      }

      const { error } = await supabase
        .from('sms_otp_queue')
        .update(updateData)
        .eq('id', taskId);

      if (error) {
        console.error('OTP status update error:', error);
        throw error;
      }

      console.log(`✅ OTP task ${taskId} marked as ${status}`);

      return new Response(
        JSON.stringify({ success: true }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    // ==================== COMBINED POLL ROUTE ====================
    // Combines /pending + /ping + /otp-pending into a single call to reduce Edge Function invocations
    if (req.method === 'POST' && path === 'poll') {
      const { deviceId, batteryLevel } = await req.json();
      
      const { device: registeredDevice, errorResponse } = await resolveActiveDevice(supabase, deviceId, 'id, device_id, tenant_id, sim1_provider, sim2_provider');
      if (errorResponse) return errorResponse;
      const tenantId = registeredDevice.tenant_id;

      // 1. Ping / heartbeat
      const { data: updatedDevice } = await supabase
        .from('android_devices')
        .update({ 
          last_ping_at: new Date().toISOString(),
          battery_level: typeof batteryLevel === 'number' ? batteryLevel : null
        })
        .eq('device_id', deviceId)
        .eq('tenant_id', tenantId)
        .is('archived_at', null)
        .select('sim1_provider, sim2_provider')
        .maybeSingle();

      const smsReconciled = await reconcileAwaitingSms(supabase, tenantId, deviceId);

      const device = updatedDevice || registeredDevice;
      const deviceProviders: string[] = [];
      if (device.sim1_provider) deviceProviders.push(device.sim1_provider.toLowerCase());
      if (device.sim2_provider) deviceProviders.push(device.sim2_provider.toLowerCase());

      let deliveryOrder = null;
      let otpTasks: any[] = [];

      if (deviceProviders.length > 0) {
        // Promote scheduled deliveries whose time has arrived
        await supabase
          .from('delivery_queue')
          .update({ status: 'pending' })
          .eq('tenant_id', tenantId)
          .eq('status', 'scheduled')
          .lte('scheduled_at', new Date().toISOString());

        // 2. ATOMIC CLAIM: Pending delivery (prevents race condition)
        const { data: claimed } = await supabase
          .rpc('claim_next_delivery', {
            p_device_id: deviceId,
            p_providers: deviceProviders
          });

        // claim_next_delivery returns a single JSON object (not array)
        if (claimed && typeof claimed === 'object' && (claimed as any).id) {
          const order: any = claimed;
          const prepared = await prepareLegacyClaimedUssd(
            supabase, tenantId, order, String(order.pin_code || '').trim()
          );
          if (!prepared.ok) {
            await quarantineMalformedClaim(supabase, tenantId, order, prepared.reason);
            console.warn('Rejected malformed pre-dispatch USSD (poll):', {
              queueId: order.id, reason: prepared.reason,
            });
          } else {
            deliveryOrder = {
              id: order.id,
              orderId: order.order_id,
              ussdCode: prepared.ussdCode,
              receiverPhone: order.receiver_phone,
              packageCode: order.package_code,
              attempts: order.attempts,
              simSlot: order.sim_slot ?? 0,
              provider: order.provider_name,
              pinCode: prepared.pinCode,
            };
            console.log('✅ Claimed delivery (poll):', { id: order.id, provider_name: order.provider_name });
          }
        }

        // 3. OTP tasks removed - OTP is now shown on-screen, no SMS needed
      }

      // Dynamic poll interval: 2s when busy, 4s when idle (faster pickup)
      const hasPendingWork = deliveryOrder !== null;
      const nextPollMs = hasPendingWork ? 2000 : 4000;

      return new Response(
        JSON.stringify({
          success: true,
          orders: deliveryOrder ? [deliveryOrder] : [],
          tasks: [],
          nextPollMs,
        }),
        { headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
      );
    }

    return new Response(
      JSON.stringify({ error: 'Route not found' }),
      { status: 404, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
    );

  } catch (error) {
    console.error('Error:', error);
    return new Response(
      JSON.stringify({ error: error.message }),
      { status: 500, headers: { ...corsHeaders, 'Content-Type': 'application/json' } }
    );
  }
});

