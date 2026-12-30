import { sendFcm, FcmError } from "../_shared/fcm.ts";
import { serve } from 'https://deno.land/std@0.168.0/http/server.ts';
import { createClient } from 'https://esm.sh/@supabase/supabase-js@2';

const corsHeaders = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type, x-tenant-id',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, 'Content-Type': 'application/json' },
  });
}

function cleanText(value: unknown, maxLength: number) {
  return String(value ?? '').replace(/\s+/g, ' ').trim().slice(0, maxLength);
}

function isUuid(value: string) {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

function safePath(value: unknown): string | null {
  const path = String(value ?? '').trim();
  if (!path || !path.startsWith('/') || path.startsWith('//')) return null;
  const allowed = ['/', '/providers', '/history', '/notifications', '/profile', '/categories/'];
  return allowed.some((prefix) => prefix.endsWith('/') ? path.startsWith(prefix) : path === prefix)
    ? path
    : null;
}

function safeImageUrl(value: unknown): string | null {
  const raw = String(value ?? '').trim();
  if (!raw) return null;
  try {
    const url = new URL(raw);
    return url.protocol === 'https:' || url.protocol === 'http:' ? url.toString() : null;
  } catch {
    return null;
  }
}

serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: corsHeaders });
  if (req.method !== 'POST') return json({ error: 'method_not_allowed' }, 405);

  const supabaseUrl = Deno.env.get('SUPABASE_URL') || '';
  const anonKey = Deno.env.get('SUPABASE_ANON_KEY') || '';
  const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') || '';
  const authHeader = req.headers.get('Authorization') || '';

  if (!supabaseUrl || !anonKey || !serviceKey || !authHeader.startsWith('Bearer ')) {
    return json({ error: 'unauthorized' }, 401);
  }

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const admin = createClient(supabaseUrl, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: userData, error: userError } = await userClient.auth.getUser();
  const user = userData?.user;
  if (userError || !user) return json({ error: 'unauthorized' }, 401);

  const body = await req.json().catch(() => ({}));
  const tenantId = String(body?.tenant_id ?? '').trim();
  const title = cleanText(body?.title, 100);
  const message = cleanText(body?.message, 500);
  const path = safePath(body?.path);
  const action = String(body?.action ?? 'send').trim();
  const channel = body?.channel === 'in_app' ? 'in_app' : 'push';

  if (!isUuid(tenantId)) return json({ error: 'invalid_tenant' }, 400);
  if (action === 'send' && (!title || !message)) return json({ error: 'title_and_message_required' }, 400);

  const [{ data: tenant }, { data: membership }, { data: role }] = await Promise.all([
    admin.from('tenants').select('id, owner_user_id, status, logo_url, primary_color').eq('id', tenantId).maybeSingle(),
    admin.from('tenant_members').select('id, role').eq('tenant_id', tenantId).eq('user_id', user.id).maybeSingle(),
    admin.from('user_roles').select('role').eq('user_id', user.id).eq('role', 'super_admin').maybeSingle(),
  ]);

  if (!tenant) return json({ error: 'tenant_not_found' }, 404);

  const membershipRole = String(membership?.role || '').toLowerCase();
  const isTenantAdmin = membershipRole === 'owner' || membershipRole === 'admin';
  const authorized = tenant.owner_user_id === user.id || isTenantAdmin || Boolean(role);
  if (!authorized) return json({ error: 'forbidden' }, 403);
  const isSuperAdmin = Boolean(role);

  // Delete goes through here too: direct table writes are closed by RLS so
  // the quota cannot be bypassed. Deleting never restores quota (log stays).
  if (action === 'delete') {
    const notificationId = String(body?.notification_id ?? '').trim();
    if (!isUuid(notificationId)) return json({ error: 'invalid_notification' }, 400);
    const { error: deleteError } = await admin.from('notifications')
      .delete().eq('id', notificationId).eq('tenant_id', tenantId);
    if (deleteError) return json({ error: 'notification_delete_failed' }, 500);
    return json({ success: true, deleted: true });
  }
  if (action !== 'send') return json({ error: 'invalid_action' }, 400);

  // Plan 2 quota: 1/day, 4/week, 6h cooldown (per-tenant settings in DB).
  // Super admin is unlimited but still logged. In-app and push share one
  // claim, so an announcement counts once however it is delivered.
  const { data: quota, error: quotaError } = await admin.rpc('claim_notification_send', {
    p_tenant_id: tenantId, p_sender_id: user.id, p_channel: channel,
    p_is_super_admin: isSuperAdmin,
  });
  if (quotaError || !quota) {
    console.error('notification quota claim failed', quotaError);
    return json({ error: 'Xadka notification-ka lama hubin karo, mar kale isku day' }, 500);
  }
  if (!quota.claimed) {
    const messages: Record<string, string> = {
      daily_limit: 'Xadka maanta waa buuxaa (1 maalin), berri ayuu furmayaa',
      weekly_limit: 'Xadka toddobaadka waa buuxaa (4 toddobaad), toddobaadka xiga ayuu furmayaa',
      cooldown: 'Fadlan sug, notification kale 6 saacadood ka dib ayaad diri kartaa',
    };
    return json({ error: messages[String(quota.reason)] || 'Xadka notification-ka waa buuxaa',
      quota }, 429);
  }

  const { data: notification, error: insertError } = await admin
    .from('notifications')
    .insert({ tenant_id: tenantId, title, message, is_active: true })
    .select('id, tenant_id, title, message, created_at')
    .single();

  if (insertError || !notification) {
    console.error('notification insert failed', insertError);
    // Announcement was never created, so give the claimed slot back.
    if (quota.log_id) await admin.from('notification_send_log').delete().eq('id', quota.log_id);
    return json({ error: 'notification_create_failed' }, 500);
  }
  if (quota.log_id) {
    await admin.from('notification_send_log')
      .update({ notification_id: notification.id }).eq('id', quota.log_id);
  }

  if (channel === 'in_app') {
    return json({ success: true, notification, push_configured: false,
      push_sent: false, in_app_only: true, quota });
  }

  // Only public admin announcements go to FCM topics. Never send personal
  // orders or account data this way. Explicitly enable tenants after testing.
  const { data: fcmConfig, error: fcmConfigError } = await admin
    .from('native_firebase_configs').select('public_push_enabled').eq('tenant_id', tenantId).maybeSingle();
  if (fcmConfigError) console.error('FCM configuration lookup failed', { code: fcmConfigError.code });
  if (fcmConfig?.public_push_enabled === true) {
    try {
      await sendFcm({
        topic: 'public_announcements_' + tenantId.toLowerCase(),
        notification: { title, body: message },
        data: { kind: 'public_announcement', tenant_id: tenantId.toLowerCase(), notification_id: notification.id, path: '/notifications' },
        android: { notification: { channel_id: 'tenant_service_updates', icon: 'ic_tenant_notification',
          ...(/^#[0-9a-f]{6}$/i.test(String(tenant.primary_color || '')) ? { color: String(tenant.primary_color) } : {}) } },
      }, false);
      return json({ success: true, notification, push_configured: true, push_sent: true,
        push_scope: 'fcm_public_tenant', push_accepted: true, recipients: null, quota });
    } catch (error) {
      console.error('FCM public announcement failed', { stage: error instanceof FcmError ? error.stage : 'internal_error',
        status: error instanceof FcmError ? error.status : null });
      return json({ success: true, notification, push_configured: true, push_sent: false,
        push_scope: 'fcm_public_tenant', push_error: 'provider_rejected', quota });
    }
  }

  const { data: tenantPushRows, error: tenantPushError } = await admin.rpc(
    'get_tenant_push_credentials',
    { p_tenant_id: tenantId },
  );
  if (tenantPushError) console.error('tenant push config lookup failed', tenantPushError);

  const tenantPush = Array.isArray(tenantPushRows) ? tenantPushRows[0] : tenantPushRows;
  const hasTenantPushRow = Boolean(tenantPush?.onesignal_app_id);
  const tenantPushEnabled = tenantPush?.enabled !== false;

  let oneSignalAppId = '';
  let oneSignalApiKey = '';
  let pushScope: 'tenant' | 'legacy-global' | 'disabled' = 'disabled';

  if (hasTenantPushRow) {
    if (tenantPushEnabled) {
      oneSignalAppId = String(tenantPush.onesignal_app_id || '').trim();
      oneSignalApiKey = String(tenantPush.rest_api_key || '').trim();
      pushScope = 'tenant';
    }
  } else {
    oneSignalAppId = String(Deno.env.get('ONESIGNAL_APP_ID') || '').trim();
    oneSignalApiKey = String(Deno.env.get('ONESIGNAL_REST_API_KEY') || '').trim();
    if (oneSignalAppId && oneSignalApiKey) pushScope = 'legacy-global';
  }

  if (!oneSignalAppId || !oneSignalApiKey) {
    return json({
      success: true,
      notification,
      push_configured: false,
      push_sent: false,
      push_scope: pushScope,
      quota,
    });
  }

  try {
    const tenantLogo = safeImageUrl(tenant.logo_url);
    const payload: Record<string, unknown> = {
      app_id: oneSignalAppId,
      headings: { en: title },
      contents: { en: message },
      filters: [{ field: 'tag', key: 'tenant_id', relation: '=', value: tenantId }],
      data: path ? { path } : {},

      // Android requires a local monochrome small icon. New tenant APKs bundle
      // this resource from that tenant's launcher artwork.
      small_icon: 'ic_stat_onesignal_default',

      // Existing APKs can show the tenant logo immediately from its public URL.
      // New APKs also bundle tenant_notification_logo as a no-network fallback.
      large_icon: tenantLogo || 'tenant_notification_logo',
    };

    const pushResponse = await fetch('https://api.onesignal.com/notifications', {
      method: 'POST',
      headers: {
        Authorization: `Key ${oneSignalApiKey}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(payload),
    });

    const pushBody = await pushResponse.json().catch(() => ({}));
    if (!pushResponse.ok) {
      console.error('OneSignal send failed', { status: pushResponse.status, scope: pushScope });
      return json({
        success: true,
        notification,
        push_configured: true,
        push_sent: false,
        push_error: 'provider_rejected',
        push_scope: pushScope, quota,
      });
    }

    return json({
      success: true,
      notification,
      push_configured: true,
      push_sent: true,
      push_scope: pushScope,
      push_id: typeof pushBody?.id === 'string' ? pushBody.id : null,
      recipients: Number.isFinite(Number(pushBody?.recipients)) ? Number(pushBody.recipients) : null, quota,
    });
  } catch (error) {
    console.error('OneSignal request failed', { error, scope: pushScope });
    return json({
      success: true,
      notification,
      push_configured: true,
      push_sent: false,
      push_error: 'provider_unreachable',
      push_scope: pushScope,
      quota,
    });
  }
});
