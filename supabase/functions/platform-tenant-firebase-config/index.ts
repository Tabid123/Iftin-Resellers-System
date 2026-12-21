import { createClient } from 'https://esm.sh/@supabase/supabase-js@2.57.4'
import { normalizeConfig, PROJECT_ID } from './validate.mjs'

const corsHeaders = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type, x-tenant-id',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i
const fields = 'package_id,public_push_enabled,updated_at'
function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { ...corsHeaders, 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } })
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: corsHeaders })
  if (req.method !== 'POST') return json({ error: 'method_not_allowed' }, 405)
  try {
    const url = Deno.env.get('SUPABASE_URL') || ''
    const anonKey = Deno.env.get('SUPABASE_ANON_KEY') || ''
    const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') || ''
    const authHeader = req.headers.get('Authorization') || ''
    if (!url || !anonKey || !serviceKey || !authHeader.startsWith('Bearer ')) return json({ error: 'unauthorized' }, 401)
    const opts = { auth: { persistSession: false, autoRefreshToken: false } }
    const userClient = createClient(url, anonKey, opts)
    const { data: userData, error: userError } = await userClient.auth.getUser(authHeader.slice(7).trim())
    if (userError || !userData.user) return json({ error: 'unauthorized' }, 401)
    const admin = createClient(url, serviceKey, opts)
    const { data: role, error: roleError } = await admin.from('user_roles').select('role')
      .eq('user_id', userData.user.id).eq('role', 'super_admin').maybeSingle()
    if (roleError || !role) return json({ error: 'super_admin_only' }, 403)

    const raw = await req.text()
    if (raw.length > 256000) return json({ error: 'config_too_large' }, 413)
    let body
    try { body = JSON.parse(raw) } catch { return json({ error: 'invalid_json' }, 400) }
    if (!body || typeof body !== 'object' || Array.isArray(body)) return json({ error: 'invalid_json' }, 400)
    const tenantId = String(body.tenant_id || '')
    if (!UUID.test(tenantId)) return json({ error: 'invalid_tenant' }, 400)
    const { data: tenant, error: tenantError } = await admin.from('tenants')
      .select('id,slug').eq('id', tenantId).maybeSingle()
    if (tenantError) return json({ error: 'tenant_lookup_failed' }, 500)
    if (!tenant) return json({ error: 'tenant_not_found' }, 404)
    const { data: existing, error: existingError } = await admin.from('native_firebase_configs')
      .select(fields).eq('tenant_id', tenantId).maybeSingle()
    if (existingError) return json({ error: 'config_lookup_failed' }, 500)
    const status = (row: typeof existing) => ({
      configured: Boolean(row), package_id: row?.package_id ?? '',
      project_id: PROJECT_ID, enabled: row?.public_push_enabled === true,
      updated_at: row?.updated_at ?? null,
    })
    if (body.action === 'status') return json(status(existing))
    if (body.action !== 'save') return json({ error: 'unsupported_action' }, 400)
    if (typeof body.enabled !== 'boolean') return json({ error: 'invalid_enabled' }, 400)
    const packageId = String(body.package_id || '').trim()
    if (existing && existing.package_id !== packageId) return json({ error: 'existing_package_locked' }, 409)
    if (!existing && !body.client_config) return json({ error: 'google_services_required' }, 422)
    let config
    if (body.client_config !== undefined) {
      try { config = normalizeConfig(body.client_config, packageId, tenant.slug) }
      catch (error) { return json({ error: error instanceof Error ? error.message : 'invalid_config' }, 422) }
    }
    const updatedAt = new Date().toISOString()
    const { data: saved, error } = existing
      ? await admin.from('native_firebase_configs').update({
          public_push_enabled: body.enabled, updated_at: updatedAt,
          ...(config ? { client_config: config } : {}),
        }).eq('tenant_id', tenantId).eq('package_id', packageId).select(fields).single()
      : await admin.from('native_firebase_configs').insert({
          tenant_id: tenantId, package_id: packageId, client_config: config,
          public_push_enabled: body.enabled, updated_at: updatedAt,
        }).select(fields).single()
    if (error || !saved) return json({ error: error?.code === '23505' ? 'package_already_in_use' : 'config_save_failed' }, error?.code === '23505' ? 409 : 500)
    return json({ success: true, ...status(saved) })
  } catch {
    return json({ error: 'request_failed' }, 500)
  }
})
