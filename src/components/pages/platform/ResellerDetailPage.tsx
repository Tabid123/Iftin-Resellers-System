import { useEffect, useRef, useState } from 'react'
import { useParams, Link, useNavigate } from "@/lib/router-compat"
import { platformSupabase as supabase } from '@/integrations/supabase/client'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Badge } from '@/components/ui/badge'
import { toast } from '@/hooks/use-toast'
import { ArrowLeft, Bell, Loader2, Upload, X, KeyRound, Copy, Check, UserCog, Printer, Trash2 } from 'lucide-react'
import FirebasePushSettings from '@/components/platform/FirebasePushSettings'
import NotificationLimitSettings from '@/components/platform/NotificationLimitSettings'
import ClassicDesignSettings from '@/components/platform/ClassicDesignSettings'
import ThemePreview from '@/components/platform/ThemePreview'
import PartnerApiTab from '@/components/platform/PartnerApiTab'
import WaafiPayIntegrationSettings from '@/components/admin/WaafiPayIntegrationSettings'
import SomlinkIntegrationSettings from '@/components/admin/SomlinkIntegrationSettings'
import AmtelIntegrationSettings from '@/components/admin/AmtelIntegrationSettings'
import CachedImage from '@/components/CachedImage'
import { billingPlanPatch, findBillingPlan, type BillingCycle } from '@/lib/billingPlan'


const mogadishu = 'Africa/Mogadishu'
function localDate(value?: string | null, time = false) {
  if (!value || !Number.isFinite(Date.parse(value))) return 'Lama cayimin'
  return new Intl.DateTimeFormat('en-GB', {
    timeZone: mogadishu, day: '2-digit', month: 'short', year: 'numeric',
    ...(time ? { hour: '2-digit', minute: '2-digit', hourCycle: 'h23' as const } : {}),
  }).format(new Date(value))
}

function periodSummary(t: { status: string; current_period_end?: string | null; trial_ends_at?: string | null }, now: number) {
  const end = t.status === 'active' ? t.current_period_end : t.trial_ends_at ?? t.current_period_end
  const remaining = Date.parse(end ?? '') - now
  const stopped = t.status === 'suspended' || t.status === 'cancelled'
  const status = !stopped && remaining <= 0 ? 'expired' : t.status
  const days = Math.ceil(remaining / 86400000)
  const note = stopped ? 'App-ku hadda wuu xiran yahay'
    : status === 'expired' ? 'Muddadu way dhammaatay'
    : !Number.isFinite(days) ? 'Waqtiga xiritaanka lama cayimin'
    : remaining < 86400000 ? 'Wax ka yar 24 saac ayaa haray'
    : days + (days === 1 ? ' maalin ayaa hartay' : ' maalmood ayaa haray')
  return { end, status, note, stopped, urgent: stopped || days <= 7 }
}

const toDateInput = (v: string | null | undefined) => (v ? new Date(v).toISOString().slice(0, 10) : '')

const slugFromTenantName = (value: string) =>
  value
    .trim()
    .toLowerCase()
    .replace(/\bdata\b/g, '')
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 30)

export default function ResellerDetailPage() {
  const { id } = useParams<{ id: string }>()
  const navigate = useNavigate()
  const [periodEnd, setPeriodEnd] = useState('')
  const [trialEnds, setTrialEnds] = useState('')
  const [deleteConfirm, setDeleteConfirm] = useState('')
  const [deleting, setDeleting] = useState(false)
  const [now, setNow] = useState(Date.now)
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 30000)
    return () => window.clearInterval(timer)
  }, [])
  const [storeStage, setStoreStage] = useState<string | null>(null)
  const [tenant, setTenant] = useState<any>(null)
  const [plans, setPlans] = useState<any[]>([])
  const [billingCycleDraft, setBillingCycleDraft] = useState<BillingCycle>('yearly')
  const [payments, setPayments] = useState<any[]>([])
  const [loading, setLoading] = useState(true)
  const [payForm, setPayForm] = useState({
    amount: 0, payment_method: 'EVC', period_days: 365, notes: '',
  })
  const [saving, setSaving] = useState(false)
  const [firstYearPrice, setFirstYearPrice] = useState('50')
  const [renewalYearlyPrice, setRenewalYearlyPrice] = useState('')

  const [applyingTemplate, setApplyingTemplate] = useState(false)
  const [sourceTenants, setSourceTenants] = useState<any[]>([])
  const [sourceId, setSourceId] = useState('')
  const [seeding, setSeeding] = useState(false)

  useEffect(() => {
    supabase.from('tenants').select('id, name, slug').order('name').then(({ data }) => {
      const list = (data ?? []).filter((t: any) => t.id !== id)
      setSourceTenants(list)
      const demo = list.find((t: any) => t.slug === 'demo')
      setSourceId((demo ?? list[0])?.id ?? '')
    })
  }, [id])

  const seedFromTenant = async () => {
    if (!sourceId) return
    const src = sourceTenants.find(t => t.id === sourceId)
    if (!confirm(`Xogta "${src?.name}" ma ku koobiyeeyaa tenant-kan? Waxa jira lama beddelayo.`)) return
    setSeeding(true)
    try {
      const { data, error } = await (supabase as any).rpc('seed_tenant_from_template', {
        p_target: id, p_source: sourceId,
      })
      if (error) throw error
      const r = (data ?? {}) as any
      toast({
        title: '✅ Xog dhameystiran waa la buuxiyay',
        description: `Shirkado ${r.providers ?? 0} · Categories ${r.categories ?? 0} · Packages ${r.packages ?? 0} · Lacag-bixin ${r.payment_providers ?? 0}`,
      })
    } catch (e: any) {
      toast({ title: 'Khalad', description: e.message, variant: 'destructive' })
    } finally { setSeeding(false) }
  }


  const applyMasterTemplate = async () => {
    if (!confirm('Xogta cusub ee Master Template-ka ma ugu dartaa tenant-kan? Xogta jirta lama overwrite-gareynayo.')) return
    setApplyingTemplate(true)
    try {
      const { data, error } = await supabase.functions.invoke('platform-apply-template', {
        body: { tenant_id: id, template_key: 'xog-dhameystiran-iftin' },
      })
      if (error || (data as any)?.error) throw new Error((data as any)?.error ?? error?.message)
      const inserted = (data as any)?.result?.inserted
      toast({
        title: '✅ Xogta cusub waa lagu daray',
        description: inserted
          ? `Providers ${inserted.providers}, Categories ${inserted.categories}, Packages ${inserted.packages}, Delivery ${inserted.delivery_instructions}`
          : undefined,
      })
    } catch (e: any) {
      toast({ title: 'Khalad', description: e.message, variant: 'destructive' })
    } finally { setApplyingTemplate(false) }
  }


  // Live preview state — controlled while typing
  const [name, setName] = useState('')
  const [primary, setPrimary] = useState('')
  const [accent, setAccent] = useState('')
  const [supportPhone, setSupportPhone] = useState('')
  const [logoUrl, setLogoUrl] = useState<string | null>(null)
  const [uploading, setUploading] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  // Reset password state
  const [resetting, setResetting] = useState(false)
  const [newCreds, setNewCreds] = useState<{ email: string | null; password: string } | null>(null)
  const [copied, setCopied] = useState(false)
  const [impersonating, setImpersonating] = useState(false)
  const [ownerEmail, setOwnerEmail] = useState<string | null>(null)

  // Per-tenant OneSignal config (super-admin only)
  const [pushAppId, setPushAppId] = useState('')
  const [pushRestApiKey, setPushRestApiKey] = useState('')
  const [pushEnabled, setPushEnabled] = useState(true)
  const [pushConfigured, setPushConfigured] = useState(false)
  const [pushHasRestKey, setPushHasRestKey] = useState(false)
  const [pushUpdatedAt, setPushUpdatedAt] = useState<string | null>(null)
  const [pushLoading, setPushLoading] = useState(false)
  const [pushSaving, setPushSaving] = useState(false)

  useEffect(() => {
    setOwnerEmail(null)
    setNewCreds(null)
    ;(async () => {
      const { data } = await supabase.rpc('get_tenant_owner_emails')
      const row = (data ?? []).find((r: any) => r.tenant_id === id)
      setOwnerEmail(row?.owner_email ?? null)
    })()
  }, [id])


  const loadPushConfig = async () => {
    setPushLoading(true)
    try {
      const { data, error } = await supabase.functions.invoke('platform-tenant-push-config', {
        body: { tenant_id: id, action: 'status' },
      })
      if (error || (data as any)?.error) throw new Error((data as any)?.error ?? error?.message)
      const status = (data ?? {}) as any
      setPushConfigured(Boolean(status.configured))
      setPushAppId(String(status.onesignal_app_id ?? ''))
      setPushEnabled(status.enabled !== false)
      setPushHasRestKey(Boolean(status.has_rest_api_key))
      setPushUpdatedAt(status.updated_at ?? null)
      setPushRestApiKey('')
    } catch (e: any) {
      toast({ title: 'OneSignal xogtiisa lama soo qaadin', description: e.message, variant: 'destructive' })
    } finally {
      setPushLoading(false)
    }
  }

  const savePushConfig = async () => {
    const appId = pushAppId.trim()
    const restKey = pushRestApiKey.trim()
    if (!appId) {
      toast({ title: 'OneSignal App ID geli', variant: 'destructive' })
      return
    }
    if (!pushHasRestKey && !restKey) {
      toast({ title: 'OneSignal REST API Key geli', variant: 'destructive' })
      return
    }

    setPushSaving(true)
    try {
      const { data, error } = await supabase.functions.invoke('platform-tenant-push-config', {
        body: {
          tenant_id: id,
          action: 'save',
          onesignal_app_id: appId,
          rest_api_key: restKey,
          enabled: pushEnabled,
        },
      })
      if (error || (data as any)?.error) throw new Error((data as any)?.error ?? error?.message)
      const saved = (data ?? {}) as any
      setPushConfigured(Boolean(saved.configured))
      setPushAppId(String(saved.onesignal_app_id ?? appId))
      setPushEnabled(saved.enabled !== false)
      setPushHasRestKey(Boolean(saved.has_rest_api_key))
      setPushUpdatedAt(saved.updated_at ?? new Date().toISOString())
      setPushRestApiKey('')
      toast({ title: '✅ OneSignal waa la keydiyey' })
    } catch (e: any) {
      toast({ title: 'OneSignal lama keydin', description: e.message, variant: 'destructive' })
    } finally {
      setPushSaving(false)
    }
  }

  useEffect(() => {
    if (id) void loadPushConfig()
  }, [id])

  const impersonate = async () => {
    setImpersonating(true)
    try {
      const { data, error } = await supabase.functions.invoke('platform-impersonate-tenant', {
        body: { tenant_id: id },
      })
      if (error || (data as any)?.error) throw new Error((data as any)?.error ?? error?.message)
      const link = (data as any).action_link
      if (!link) throw new Error('Link lama helin')
      window.open(link, '_blank', 'noopener')
      toast({ title: '✅ Impersonation link la furay', description: (data as any).owner_email })
    } catch (e: any) {
      toast({ title: 'Khalad', description: e.message, variant: 'destructive' })
    } finally { setImpersonating(false) }
  }

  const resetPassword = async () => {
    if (!ownerEmail) {
      toast({ title: 'Owner email lama helin', description: 'Hubi in tenant-kan leeyahay owner ka hor reset.', variant: 'destructive' })
      return
    }
    const confirmed = confirm(
      `Ma hubtaa inaad password cusub u sameyso OWNER-ka: ${ownerEmail}?\\n` +
      'Admin-yada kale lama beddelayo. Password-kii hore ee Owner-ka wuu shaqayn doonin.',
    )
    if (!confirmed) return
    setNewCreds(null)
    setResetting(true)
    try {
      const { data, error } = await supabase.functions.invoke('platform-reset-tenant-password', {
        body: { tenant_id: id, expected_owner_email: ownerEmail },
      })
      if (error || (data as any)?.error) throw new Error((data as any)?.error ?? error?.message)
      if (String(data?.email ?? '').toLowerCase() !== ownerEmail.toLowerCase()) {
        throw new Error('Account-ka la beddelay ma aha Owner-ka la filayay. Hubi backend-ka.')
      }
      setNewCreds({ email: data.email, password: data.password })
      setCopied(false)
      toast({ title: '✅ Owner password cusub waa la abuuray' })
    } catch (e: any) {
      toast({ title: 'Reset-ka Owner-ka waa fashilmay', description: e.message, variant: 'destructive' })
    } finally { setResetting(false) }
  }

  const copyCreds = async () => {
    if (!newCreds) return
    const text = `Email: ${newCreds.email}\nPassword: ${newCreds.password}`
    await navigator.clipboard.writeText(text)
    setCopied(true)
    setTimeout(() => setCopied(false), 2000)
  }

  const load = async () => {
    const [{ data: t }, { data: pl }, { data: ps, error: paymentError }, store] = await Promise.all([
      supabase.from('tenants').select('*').eq('id', id).single(),
      supabase.from('subscription_plans').select('*').eq('is_active', true),
      supabase.from('tenant_subscriptions').select('*')
        .eq('tenant_id', id).order('paid_at', { ascending: false }).limit(20),
      supabase.from('tenant_app_store_tracking').select('stage').eq('tenant_id', id).maybeSingle(),
    ])
    setNow(Date.now())
    setStoreStage(store.error ? null : store.data?.stage ?? 'unmarked')
    setTenant(t); setPlans(pl ?? []); setPayments(paymentError ? [] : ps ?? []); setLoading(false)
    if (t) {
      setName(t.name ?? '')
      setPrimary(t.primary_color ?? '')
      setAccent((t as any).accent_color ?? '')
      setSupportPhone(t.support_phone ?? '')
      setLogoUrl(t.logo_url ?? null)
      setBillingCycleDraft(t.billing_cycle === 'monthly' ? 'monthly' : 'yearly')
      setPeriodEnd(toDateInput(t.current_period_end))
      setTrialEnds(toDateInput((t as any).trial_ends_at))
      setFirstYearPrice((t as any).first_year_price != null ? String((t as any).first_year_price) : '50')
      setRenewalYearlyPrice((t as any).renewal_yearly_price != null ? String((t as any).renewal_yearly_price) : '')
      setPayForm(f => ({ ...f, amount: t.billing_cycle === 'monthly' ? Number(t.monthly_price ?? 15) : f.amount, period_days: t.billing_cycle === 'monthly' ? 30 : 365 }))
    }
  }
  useEffect(() => { load() }, [id])

  const update = async (patch: any) => {
    setSaving(true)
    const { data, error } = await supabase.from('tenants').update(patch).eq('id', id).select('id')
    setSaving(false)
    if (error) { toast({ title: 'Khalad', description: error.message, variant: 'destructive' }); return false }
    // RLS can silently match 0 rows with no error: never claim saved then.
    if (!data?.length) { toast({ title: 'Khalad', description: 'Isbeddelku ma keydsamin (0 rows). Fadlan mar kale isku day.', variant: 'destructive' }); load(); return false }
    toast({ title: 'La cusboonaysiiyay' })
    load()
    return true
  }

  const saveBillingPlan = async () => {
    try {
      const patch = billingPlanPatch(plans, billingCycleDraft)
      if (tenant.billing_cycle === patch.billing_cycle && tenant.plan_id === patch.plan_id &&
          tenant.monthly_price === patch.monthly_price) return
      const next = billingCycleDraft === 'monthly' ? 'Monthly — $15/bishii' : 'Yearly'
      if (!window.confirm('Ma hubtaa inaad u beddelayso ' + next + '? Muddada iyo taariikhda lacag-bixinta lama beddelayo.')) return
      if (await update(patch)) {
        setPayForm(f => ({ ...f, amount: patch.monthly_price ?? 0, period_days: patch.billing_cycle === 'monthly' ? 30 : 365 }))
      }
    } catch (e: any) {
      toast({ title: 'Khalad', description: e.message, variant: 'destructive' })
    }
  }

  const suspendWithReason = async () => {
    const reason = window.prompt(
      'Sababta xiritaanka (waxay ka muuqan doontaa app-ka macmiilka):',
      tenant?.suspension_reason ?? '',
    )
    if (reason === null) return
    const trimmed = reason.trim()
    if (!trimmed) {
      toast({ title: 'Fadlan sababta qor', variant: 'destructive' })
      return
    }
    await update({
      status: 'suspended',
      suspension_reason: trimmed,
      suspended_at: new Date().toISOString(),
    })
  }

  const saveDates = async () => {
    await update({
      current_period_end: periodEnd ? new Date(`${periodEnd}T23:59:59`).toISOString() : null,
      trial_ends_at: trialEnds ? new Date(`${trialEnds}T23:59:59`).toISOString() : null,
    })
  }

  const extendDays = async (days: number) => {
    const base = tenant?.current_period_end && new Date(tenant.current_period_end) > new Date()
      ? new Date(tenant.current_period_end)
      : new Date()
    base.setDate(base.getDate() + days)
    await update({ current_period_end: base.toISOString(), status: 'active' })
  }

  const giveTrial3 = async () => {
    if (!window.confirm('Sii 3 maalmood oo trial ah? Muddada subscription-ka hadda jirta waa la beddeli doonaa.')) return
    const end = new Date()
    end.setDate(end.getDate() + 3)
    await update({
      trial_ends_at: end.toISOString(),
      current_period_end: null,
      status: 'trial',
    })
  }

  const deleteTenant = async () => {
    if (!confirm('Ma hubtaa? Dhammaan xogta reseller-kan waa la tirtirayaa.')) return
    setDeleting(true)
    const { error } = await supabase.from('tenants').delete().eq('id', id)
    setDeleting(false)
    if (error) { toast({ title: 'Khalad', description: error.message, variant: 'destructive' }); return }
    toast({ title: '✅ Reseller-ka waa la tirtiray' })
    navigate('/admin/resellers')
  }

  const handleLogoFile = (file: File) => {
    if (file.size > 500 * 1024) {
      toast({ title: 'Sawirka aad buu u weyn yahay', description: 'Max 500KB', variant: 'destructive' })
      return
    }
    setUploading(true)
    const reader = new FileReader()
    reader.onload = () => {
      const dataUrl = reader.result as string
      setLogoUrl(dataUrl) // instant preview
      setUploading(false)
    }
    reader.readAsDataURL(file)
  }

  const recordPayment = async (e: React.FormEvent) => {
    e.preventDefault(); setSaving(true)
    try {
      const { data, error } = await supabase.functions.invoke('platform-record-payment', {
        body: { tenant_id: id, ...payForm },
      })
      if (error || (data as any)?.error) throw new Error((data as any)?.error ?? error?.message)
      toast({ title: '✅ Lacag waa la qoray' })
      setPayForm({ amount: tenant?.billing_cycle === 'monthly' ? Number(tenant.monthly_price ?? 15) : 0, payment_method: 'EVC', period_days: tenant?.billing_cycle === 'monthly' ? 30 : 365, notes: '' })
      load()
    } catch (e: any) {
      toast({ title: 'Khalad', description: e.message, variant: 'destructive' })
    } finally { setSaving(false) }
  }

  if (loading || !tenant) {
    return <div className="p-8 flex items-center gap-2"><Loader2 className="h-5 w-5 animate-spin" /> Loading…</div>
  }

  const period = periodSummary(tenant, now)
  const effectiveTenantStatus = period.status
  const monthly = tenant.billing_cycle === 'monthly'
  const draftPlan = findBillingPlan(plans, billingCycleDraft)
  const samePlan = tenant.billing_cycle === billingCycleDraft && tenant.plan_id === draftPlan?.id &&
    (billingCycleDraft === 'monthly' ? Number(tenant.monthly_price) === 15 : tenant.monthly_price == null)
  const price = monthly ? tenant.monthly_price : tenant.renewal_yearly_price
  const latest = payments.find(p => p.paid_at)
  const storeLabels: Record<string, string> = {
    unmarked: 'Lama calaamadin', paid: '$50 · Sugaya gelinta',
    submitted: '$50 · Apple loo gudbiyay', published: '$50 · La daabacay',
  }
  const details: string[][] = [
    ['Qorshaha', monthly ? 'Bille' : 'Sannadle'],
    [monthly ? 'Qiimaha bishii' : 'Cusboonaysiinta sannadka', price == null ? 'Lama cayimin' : '$' + Number(price)],
    ['Lacagtii ugu dambaysay ee rukumashada', latest ? '$' + latest.amount + ' · ' + localDate(latest.paid_at) : 'Xog lama hayo'],
    ['Taariikhda la sameeyay', localDate(tenant.created_at)],
    ['Telefoonka taageerada', tenant.support_phone || 'Lama cayimin'],
    ['App Store', storeLabels[storeStage ?? ''] ?? 'Xog lama hayo'],
    ...(period.stopped ? [['La hakiyay', localDate(tenant.suspended_at, true)], ['Sababta', tenant.suspension_reason || 'Lama cayimin']] : []),
  ]

  const brandingDirty =
    name !== (tenant.name ?? '') ||
    primary !== (tenant.primary_color ?? '') ||
    accent !== ((tenant as any).accent_color ?? '') ||
    supportPhone !== (tenant.support_phone ?? '') ||
    logoUrl !== (tenant.logo_url ?? null)

  const saveBranding = async () => {
    const nextName = name.trim() || tenant.name
    const patch: any = {
      name: nextName,
      primary_color: primary.trim() || null,
      accent_color: accent.trim() || null,
      support_phone: supportPhone.replace(/\D/g, '').slice(0, 9) || null,
      logo_url: logoUrl,
    }

    if (nextName !== tenant.name) {
      const nextSlug = slugFromTenantName(nextName)
      if (nextSlug.length < 2) {
        toast({ title: 'Magaca cusub slug sax ah kama samayn karo', variant: 'destructive' })
        return
      }

      const { data: slugOwner, error: slugCheckError } = await supabase
        .from('tenants')
        .select('id')
        .eq('slug', nextSlug)
        .neq('id', id)
        .maybeSingle()

      if (slugCheckError) {
        toast({ title: 'Slug lama hubin', description: slugCheckError.message, variant: 'destructive' })
        return
      }
      if (slugOwner) {
        toast({ title: 'Magacan link-giisa tenant kale ayaa isticmaalaya', description: `/${nextSlug}`, variant: 'destructive' })
        return
      }

      patch.slug = nextSlug
    }

    await update(patch)
  }

  const publicUrl = `https://iftinagents.com/t/${tenant.slug}`
  const adminUrl = `https://iftinagents.com/t/${tenant.slug}/dashboard/login`

  const copyText = async (text: string, label: string) => {
    await navigator.clipboard.writeText(text)
    toast({ title: `✅ ${label} waa la copy gareeyay` })
  }

  const copyAll = () =>
    copyText(
      `${tenant.name}\nEmail: ${ownerEmail ?? '—'}\nAdmin dashboard: ${adminUrl}\nApp-ka macaamiisha: ${publicUrl}`,
      'Xogta oo dhan',
    )

  const saveYearlyPricing = async () => {
    const year1 = Number(firstYearPrice)
    const renewal = renewalYearlyPrice.trim() ? Number(renewalYearlyPrice) : null
    if (!Number.isFinite(year1) || year1 < 0) {
      toast({ title: 'Qiimaha sanadka 1aad sax', variant: 'destructive' })
      return
    }
    if (renewal != null && (!Number.isFinite(renewal) || renewal < 150 || renewal > 200)) {
      toast({ title: 'Renewal yearly waa inuu u dhexeeyaa $150 iyo $200', variant: 'destructive' })
      return
    }
    await update({
      first_year_price: year1,
      renewal_yearly_price: renewal,
    })
  }

  const LinkRow = ({ label, value }: { label: string; value: string }) => (
    <div className="flex items-center justify-between gap-2 border rounded-md px-3 py-2">
      <div className="min-w-0">
        <div className="text-xs text-muted-foreground">{label}</div>
        <div className="text-sm font-mono truncate">{value}</div>
      </div>
      <Button variant="outline" size="sm" onClick={() => copyText(value, label)}>
        <Copy className="h-3.5 w-3.5 mr-1" /> Copy
      </Button>
    </div>
  )

  return (
    <div className="p-4 sm:p-6 space-y-6 max-w-6xl">
      <Button asChild variant="ghost" size="sm">
        <Link to="/admin/resellers"><ArrowLeft className="h-4 w-4 mr-1" /> Dib u noqo</Link>
      </Button>

      <div className="flex items-start justify-between gap-4 flex-wrap">
        <div>
          <h1 className="text-[28px] font-bold tracking-tight break-words">{tenant.name}</h1>
          <a
            href={`/t/${tenant.slug}/providers`}
            target="_blank"
            rel="noreferrer"
            className="text-xs text-primary underline mt-1 inline-block"
          >
            Fur app-ka reseller-kan →
          </a>
        </div>

        <Badge variant={effectiveTenantStatus === 'active' ? 'default' : 'destructive'}>{effectiveTenantStatus}</Badge>
      </div>

      <section id="reseller-sheet" className="overflow-hidden rounded-2xl border border-slate-200 bg-white text-slate-900 shadow-sm">
        <style>{`
          @media print {
            body:has(#reseller-sheet) *:not(:has(#reseller-sheet)):not(#reseller-sheet):not(#reseller-sheet *) { display:none !important }
            body:has(#reseller-sheet), body *:has(#reseller-sheet) { display:block !important; position:static !important; margin:0 !important; padding:0 !important; height:auto !important; overflow:visible !important }
            #reseller-sheet { break-inside:avoid; box-shadow:none; print-color-adjust:exact; -webkit-print-color-adjust:exact }
            #reseller-sheet button { display:none !important }
          }
        `}</style>
        <header className="flex flex-wrap items-center justify-between gap-3 bg-[#122848] px-5 py-4 text-white">
          <div className="min-w-0">
            <p className="text-[10px] font-semibold uppercase tracking-widest text-blue-200">Iftin Digital Solutions · Xogta app-ka</p>
            <h2 className="mt-1 break-words text-xl font-bold">{tenant.name} <span className="text-sm font-normal text-blue-100">/{tenant.slug}</span></h2>
          </div>
          <Button size="sm" variant="secondary" onClick={() => window.print()}>
            <Printer className="mr-2 h-4 w-4" /> Daabac
          </Button>
        </header>
        <div className="flex flex-wrap items-center justify-between gap-3 border-b bg-slate-50 px-5 py-4">
          <div>
            <p className="text-xs font-medium text-slate-600">{period.stopped ? 'Dhammaadka muddada' : tenant.status === 'trial' ? 'Dhammaadka tijaabada' : 'Waqtiga xiritaanka'} · Muqdisho</p>
            <p className="mt-1 text-xl font-bold tabular-nums">{localDate(period.end, true)}</p>
          </div>
          <div className={period.urgent ? 'text-rose-700' : 'text-blue-800'}>
            <p className="text-xs font-bold uppercase">{period.status}</p>
            <p className="text-sm font-semibold">{period.note}</p>
          </div>
        </div>
        <dl className="grid grid-cols-1 gap-5 p-5 sm:grid-cols-2 lg:grid-cols-3 print:grid-cols-3">
          {details.map(([label, value]) => <div key={label} className="min-w-0">
            <dt className="text-xs text-slate-500">{label}</dt>
            <dd className="mt-1 break-words text-sm font-semibold">{value}</dd>
          </div>)}
        </dl>
      </section>

      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between sm:space-y-0">
          <CardTitle className="text-base">Xogta gelitaanka & Links</CardTitle>
          <Button size="sm" variant="secondary" onClick={copyAll}>
            <Copy className="h-3.5 w-3.5 mr-1" /> Copy dhammaan
          </Button>
        </CardHeader>
        <CardContent className="space-y-2">
          <LinkRow label="Email (owner)" value={ownerEmail ?? 'Lama helin'} />
          <LinkRow label="Admin dashboard link" value={adminUrl} />
          <LinkRow label="Link-ga macaamiisha (public)" value={publicUrl} />
        </CardContent>
      </Card>

      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle className="text-base">Qorshaha Subscription-ka</CardTitle></CardHeader>
        <CardContent className="space-y-3">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
            <div className="flex-1">
              <Label htmlFor="billing-plan">Plan</Label>
              <select id="billing-plan" className="mt-1 h-10 w-full rounded-md border bg-background px-3"
                value={billingCycleDraft} disabled={saving}
                onChange={e => setBillingCycleDraft(e.target.value === 'monthly' ? 'monthly' : 'yearly')}>
                <option value="monthly">Monthly — $15 / bishii</option>
                <option value="yearly">Yearly — heshiiska sannadlaha</option>
              </select>
            </div>
            <Button size="sm" onClick={saveBillingPlan} disabled={saving || !draftPlan || samePlan}>
              {saving && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
              Keydi qorshaha
            </Button>
          </div>
          <p className="text-xs text-muted-foreground">Qorshaha oo keliya ayaa la beddelayaa. Waqtiga xiritaanka, trial-ka iyo taariikhda lacag-bixinta sidii hore ayay ahaanayaan.</p>
        </CardContent>
      </Card>

      {tenant.billing_cycle !== "monthly" ? <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader>
          <CardTitle className="text-base">Yearly Pricing</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <p className="text-sm text-muted-foreground">
            Qiimahan sannadlaha ah reseller-kan ayuu gaar u yahay.
          </p>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <Label>Sanadka 1aad ($ / yearly)</Label>
              <Input
                type="number"
                min={0}
                step="0.01"
                value={firstYearPrice}
                onChange={e => setFirstYearPrice(e.target.value)}
              />
            </div>
            <div>
              <Label>Sanadaha xiga ($ / yearly)</Label>
              <Input
                type="number"
                min={150}
                max={200}
                step="0.01"
                placeholder="150–200"
                value={renewalYearlyPrice}
                onChange={e => setRenewalYearlyPrice(e.target.value)}
              />
              <p className="mt-1 text-xs text-muted-foreground">
                Haddii aan exact price weli la go'aamin, madhan ka tag — liiska wuxuu muujinayaa $150–$200/yearly.
              </p>
            </div>
          </div>
          <Button size="sm" onClick={saveYearlyPricing} disabled={saving}>
            {saving && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
            Keydi yearly pricing
          </Button>
        </CardContent>
      </Card> : <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle className="text-base">Monthly — $15/bishii</CardTitle></CardHeader>
        <CardContent><p className="text-sm text-muted-foreground">Hal bil kalandar ah ayaa la siinayaa reseller-ka. Renewal kasta waa $15, waxaana maamulaha uu diiwaangeliyaa lacag-bixinta.</p></CardContent>
      </Card>}




      {/* Live theme preview */}
      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle className="text-base">Banner-ka Iftin Digital Solutions</CardTitle></CardHeader>
        <CardContent className="space-y-2">
          <label className="flex items-center gap-2 text-sm font-medium">
            <input type="checkbox" disabled={saving}
              checked={(tenant as any).show_iftin_banner !== false}
              onChange={e => update({ show_iftin_banner: e.target.checked })} />
            Logo banner-ka Iftin app-ka reseller-kan ha ka muuqdo
          </label>
          <p className="text-xs text-muted-foreground">
            ON: banner-yada mid ka mid ah waa logo Iftin, la taabto iftindigital.com furmayaa.
            OFF: banner-kaas waa ka baxayaa web iyo native APK labadaba.
          </p>
        </CardContent>
      </Card>

      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between sm:space-y-0">
          <CardTitle>Theme Preview (live)</CardTitle>
          {brandingDirty && (
            <Button size="sm" onClick={saveBranding} disabled={saving}>
              {saving && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
              Keydi isbeddelka
            </Button>
          )}
        </CardHeader>
        <CardContent>
          <ThemePreview name={name} logoUrl={logoUrl} primary={primary} accent={accent} />
        </CardContent>
      </Card>

      <div className="grid md:grid-cols-2 gap-4">
        <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
          <CardHeader><CardTitle>Branding</CardTitle></CardHeader>
          <CardContent className="space-y-4">
            <div>
              <Label>Magaca</Label>
              <Input value={name} onChange={e => setName(e.target.value)} />
            </div>

            <div>
              <Label>Logo</Label>
              <div className="flex items-center gap-3 mt-1">
                <div className="h-14 w-14 rounded-lg border bg-white grid place-items-center overflow-hidden">
                  {logoUrl ? (
                    <CachedImage src={logoUrl} alt={`${name || 'Reseller'} logo`} className="h-full w-full object-contain" />
                  ) : (
                    <span className="text-xs text-muted-foreground">none</span>
                  )}
                </div>
                <div className="flex gap-2">
                  <Button type="button" variant="outline" size="sm"
                    onClick={() => fileRef.current?.click()} disabled={uploading}>
                    {uploading
                      ? <Loader2 className="h-4 w-4 mr-1 animate-spin" />
                      : <Upload className="h-4 w-4 mr-1" />}
                    Upload
                  </Button>
                  {logoUrl && (
                    <Button type="button" variant="ghost" size="sm" onClick={() => setLogoUrl(null)}>
                      <X className="h-4 w-4" />
                    </Button>
                  )}
                </div>
                <input ref={fileRef} type="file" accept="image/*" className="hidden"
                  onChange={e => { const f = e.target.files?.[0]; if (f) handleLogoFile(f); e.target.value = '' }} />
              </div>
              <p className="text-xs text-muted-foreground mt-1">PNG/JPG/SVG · max 500KB</p>
              <Input className="mt-2" placeholder="Ama geli URL: https://..."
                value={logoUrl?.startsWith('data:') ? '' : (logoUrl ?? '')}
                onChange={e => setLogoUrl(e.target.value || null)} />
            </div>

            <ColorField label="Primary color" value={primary} onChange={setPrimary}
              placeholder="#3D0066 ama 276 100% 20%" />

            <ColorField label="Accent color" value={accent} onChange={setAccent}
              placeholder="#C5F82A ama 76 94% 57%" />

            <div>
              <Label>Lambarka customer support (9 god)</Label>
              <Input type="tel" inputMode="numeric" maxLength={9} placeholder="615555495"
                value={supportPhone}
                onChange={e => setSupportPhone(e.target.value.replace(/\D/g, '').slice(0, 9))} />
              <p className="text-xs text-muted-foreground mt-1">Lambarkan ayaa ka muuqanaya app-ka reseller-kan.</p>
            </div>

            <div className="flex gap-2 pt-2 border-t flex-wrap">
              {tenant.status !== 'active' && (
                <Button size="sm"
                  onClick={() => update({ status: 'active', suspension_reason: null, suspended_at: null })}
                  disabled={saving}>
                  Activate
                </Button>
              )}
              {tenant.status === 'active' && (
                <Button size="sm" variant="destructive"
                  onClick={suspendWithReason} disabled={saving}>
                  Suspend
                </Button>
              )}
              <Button size="sm" variant="outline" onClick={resetPassword} disabled={resetting || !ownerEmail}>
                {resetting
                  ? <Loader2 className="h-4 w-4 mr-1 animate-spin" />
                  : <KeyRound className="h-4 w-4 mr-1" />}
                Reset Owner Password
              </Button>
              <Button size="sm" variant="secondary" onClick={impersonate} disabled={impersonating}>
                {impersonating
                  ? <Loader2 className="h-4 w-4 mr-1 animate-spin" />
                  : <UserCog className="h-4 w-4 mr-1" />}
                Impersonate
              </Button>
              <div className="flex-1" />
              <div className="rounded-md border bg-slate-50 px-3 py-2 text-sm font-medium">
                {tenant.billing_cycle === 'monthly' ? 'Monthly — $15 / bishii' : 'Yearly — heshiiska sannadlaha'}
              </div>
            </div>

            {newCreds && (
              <div className="rounded-lg border bg-muted/40 p-3 space-y-2">
                <div className="text-xs font-medium text-muted-foreground uppercase">
                  Owner Password cusub — copy garee hadda
                </div>
                <div className="font-mono text-sm">
                  <div><span className="text-muted-foreground">Email:</span> {newCreds.email}</div>
                  <div><span className="text-muted-foreground">Password:</span> <span className="font-bold">{newCreds.password}</span></div>
                </div>
                <Button size="sm" variant="outline" onClick={copyCreds}>
                  {copied
                    ? <><Check className="h-4 w-4 mr-1" /> La copy gareeyay</>
                    : <><Copy className="h-4 w-4 mr-1" /> Copy</>}
                </Button>
                <p className="text-xs text-amber-600">
                  ⚠️ Markaad page-ka ka tagto password-kan mar dambe lama tusi doono.
                </p>
              </div>
            )}
          </CardContent>
        </Card>

        <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
          <CardHeader><CardTitle>Qor lacag-bixin</CardTitle></CardHeader>
          <CardContent>
            <form onSubmit={recordPayment} className="space-y-3">
              <div>
                <Label>Amount ($)</Label>
                <Input type="number" required min={0} step="0.01"
                  readOnly={tenant.billing_cycle === "monthly"}
                  value={payForm.amount}
                  onChange={e => setPayForm({ ...payForm, amount: +e.target.value })} />
              </div>
              <div>
                <Label>Habka bixinta</Label>
                <Input value={payForm.payment_method}
                  onChange={e => setPayForm({ ...payForm, payment_method: e.target.value })} />
              </div>
              <div>
                <Label>{tenant.billing_cycle === "monthly" ? "1 bil kalandar (30 maalmood la isticmaalayo kaliya bandhigga)" : "Period (maalmood)"}</Label>
                <Input type="number" min={1} readOnly={tenant.billing_cycle === "monthly"} value={payForm.period_days}
                  onChange={e => setPayForm({ ...payForm, period_days: +e.target.value })} />
              </div>
              <div>
                <Label>Notes</Label>
                <Input value={payForm.notes}
                  onChange={e => setPayForm({ ...payForm, notes: e.target.value })} />
              </div>
              <Button type="submit" disabled={saving}>
                {saving && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
                Qor & kordhi period
              </Button>
            </form>
          </CardContent>
        </Card>
      </div>

      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle>Taariikhda Lacagaha</CardTitle></CardHeader>
        <CardContent>
          {payments.length === 0
            ? <p className="text-sm text-muted-foreground">Wax lacag ah weli lama qorin.</p>
            : (
              <div className="w-full overflow-x-auto">
              <table className="w-full min-w-[520px] text-sm">
                <thead className="text-left text-xs uppercase text-muted-foreground">
                  <tr><th className="py-2">Paid</th><th>Amount</th><th>Method</th><th>Period</th><th>Notes</th></tr>
                </thead>
                <tbody>
                  {payments.map(p => (
                    <tr key={p.id} className="border-t">
                      <td className="py-2">{p.paid_at ? new Date(p.paid_at).toLocaleDateString() : '—'}</td>
                      <td>${p.amount}</td>
                      <td>{p.payment_method}</td>
                      <td className="text-xs">
                        {p.period_start && p.period_end
                          ? `${new Date(p.period_start).toLocaleDateString()} → ${new Date(p.period_end).toLocaleDateString()}`
                          : '—'}
                      </td>
                      <td className="text-xs">{p.notes ?? ''}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              </div>
            )}
        </CardContent>
      </Card>

      {/* Waqtiga isticmaalka */}
      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle>Waqtiga isticmaalka</CardTitle></CardHeader>
        <CardContent className="space-y-4">
          <div className="grid sm:grid-cols-2 gap-4">
            <div>
              <Label>Taariikhda dhammaadka (subscription)</Label>
              <Input type="date" value={periodEnd} onChange={e => setPeriodEnd(e.target.value)} />
            </div>
            <div>
              <Label>Taariikhda dhammaadka trial-ka</Label>
              <Input type="date" value={trialEnds} onChange={e => setTrialEnds(e.target.value)} />
            </div>
          </div>
          <div className="flex gap-2 flex-wrap">
            <Button size="sm" onClick={saveDates} disabled={saving}>
              {saving && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
              Keydi taariikhaha
            </Button>
            {tenant.billing_cycle !== "monthly" && <Button size="sm" variant="outline" onClick={() => extendDays(30)} disabled={saving}>+30 maalmood</Button>}
            {tenant.billing_cycle !== "monthly" && <Button size="sm" variant="outline" onClick={() => extendDays(7)} disabled={saving}>+7 maalmood</Button>}
            <Button size="sm" variant="secondary" onClick={giveTrial3} disabled={saving}>
              Sii 3 maalmood trial
            </Button>
          </div>
          <p className="text-xs text-muted-foreground">
            Hadda: {tenant.current_period_end ? new Date(tenant.current_period_end).toLocaleString() : '—'}
          </p>
        </CardContent>
      </Card>

      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle>Master Template</CardTitle></CardHeader>
        <CardContent className="space-y-3">
          <p className="text-sm text-muted-foreground">
            Xogta cusub ee “Xog Dhameystiran – Iftin Internet” ku dar tenant-kan.
            Xogta tenant-ka jirta lama beddelayo ama lama tirtirayo.
          </p>
          <Button variant="outline" onClick={applyMasterTemplate} disabled={applyingTemplate}>
            {applyingTemplate && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
            Ku dar xogta cusub
          </Button>

          <div className="pt-3 border-t space-y-2">
            <Label>Xog dhameystiran — ka koobi tenant kale</Label>
            <div className="flex flex-col sm:flex-row gap-2">
              <select className="h-10 rounded-md border bg-background px-3 text-sm flex-1 min-w-0"
                value={sourceId} onChange={e => setSourceId(e.target.value)}>
                {sourceTenants.map(t => (
                  <option key={t.id} value={t.id}>{t.name} ({t.slug})</option>
                ))}
              </select>
              <Button onClick={seedFromTenant} disabled={seeding || !sourceId} className="shrink-0">
                {seeding && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
                Xog dhameystiran
              </Button>
            </div>
            <p className="text-xs text-muted-foreground">
              Waxaa la koobiyeeyaa shirkadaha, categories, packages (USSD code-yada la socda),
              hab-lacag-bixinta iyo featured. Lambarka lacag-bixinta wuu bannaanaanayaa.
              Dalabyada iyo macaamiisha lama koobiyeeyo.
            </p>
          </div>

        </CardContent>
      </Card>

      {tenant && <FirebasePushSettings key={tenant.id} tenantId={tenant.id} client={supabase} />}

      {tenant && <ClassicDesignSettings key={`classic-${tenant.id}`} tenantId={tenant.id} client={supabase} />}
      {tenant && <NotificationLimitSettings key={`limit-${tenant.id}`} tenantId={tenant.id} client={supabase} />}

      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader>
          <CardTitle className="flex items-center gap-2">
            <Bell className="h-5 w-5" />
            OneSignal Notifications
          </CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          {pushLoading ? (
            <div className="flex items-center gap-2 text-sm text-muted-foreground">
              <Loader2 className="h-4 w-4 animate-spin" />
              OneSignal xogtiisa waa la soo qaadayaa...
            </div>
          ) : (
            <>
              <div className="flex flex-wrap items-center gap-2">
                <Badge variant={pushConfigured ? 'default' : 'secondary'}>
                  {pushConfigured ? 'Configured' : 'Not configured'}
                </Badge>
                <Badge variant={pushHasRestKey ? 'default' : 'secondary'}>
                  {pushHasRestKey ? 'REST key saved' : 'REST key missing'}
                </Badge>
                {pushUpdatedAt && (
                  <span className="text-xs text-muted-foreground">
                    Updated {new Date(pushUpdatedAt).toLocaleString()}
                  </span>
                )}
              </div>

              <div>
                <Label>OneSignal App ID</Label>
                <Input
                  value={pushAppId}
                  onChange={e => setPushAppId(e.target.value)}
                  placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
                  autoComplete="off"
                />
              </div>

              <div>
                <Label>OneSignal REST API Key</Label>
                <Input
                  type="password"
                  value={pushRestApiKey}
                  onChange={e => setPushRestApiKey(e.target.value)}
                  placeholder={pushHasRestKey
                    ? 'Key hore waa keydsan yahay — ka tag madhan si uusan isu beddelin'
                    : 'Geli REST API Key'}
                  autoComplete="new-password"
                />
                <p className="text-xs text-muted-foreground mt-1">
                  REST API Key-ga dib looma soo bandhigayo; Supabase Vault ayaa lagu keydiyaa.
                </p>
              </div>

              <div className="flex flex-col gap-2 rounded-lg border p-3 sm:flex-row sm:items-center sm:justify-between">
                <div>
                  <div className="font-medium">Notification status</div>
                  <div className="text-xs text-muted-foreground">
                    Tenant-kan u oggolow ama ka jooji OneSignal notification.
                  </div>
                </div>
                <Button
                  type="button"
                  variant={pushEnabled ? 'default' : 'outline'}
                  onClick={() => setPushEnabled(v => !v)}
                >
                  {pushEnabled ? 'Enabled' : 'Disabled'}
                </Button>
              </div>

              <Button onClick={savePushConfig} disabled={pushSaving}>
                {pushSaving && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
                Keydi OneSignal
              </Button>

              <p className="text-xs text-muted-foreground">
                App ID-ga wuxuu tenant APK-ga galayaa marka APK cusub la dhiso.
                REST API Key-ga server-ka kaliya ayuu joogayaa.
              </p>
            </>
          )}
        </CardContent>
      </Card>

      {tenant && <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle>eCommerce — Dukaanka</CardTitle></CardHeader>
        <CardContent>
          <p className="mb-3 text-sm text-muted-foreground">Features-ka tenant-kan waxaa laga furaa ama laga xiraa Super Admin → Features.</p>
          <Button asChild variant="outline"><Link to={'/admin/features?tenant=' + tenant.id}>Maamul eCommerce</Link></Button>
        </CardContent>
      </Card>}

      {tenant && <WaafiPayIntegrationSettings tenantId={tenant.id} client={supabase} />}

      {tenant && <SomlinkIntegrationSettings key={tenant.id} tenantId={tenant.id} client={supabase} />}
      {tenant && <AmtelIntegrationSettings key={'amtel-'+tenant.id} tenantId={tenant.id} client={supabase} />}

      {tenant && <PartnerApiTab tenant={tenant} onRefresh={load} client={supabase} />}

      {/* Halis — tirtir reseller-ka */}
      <Card className="border-destructive/40">
        <CardHeader><CardTitle className="text-destructive">Tirtir reseller-ka</CardTitle></CardHeader>
        <CardContent className="space-y-3">
          <p className="text-sm text-muted-foreground">
            Tirtiridda waxay baabi'inaysaa dhammaan xogta reseller-kan (dalabyada, macaamiisha,
            xirmooyinka, aaladaha, iwm). Tallaabadan dib looma celin karo.
          </p>
          <div className="max-w-xs">
            <Label>Ku qor <code>{tenant.slug}</code> si aad u xaqiijiso</Label>
            <Input value={deleteConfirm} onChange={e => setDeleteConfirm(e.target.value)} placeholder={tenant.slug} />
          </div>
          <Button
            variant="destructive"
            size="sm"
            disabled={deleteConfirm.trim() !== tenant.slug || deleting}
            onClick={deleteTenant}
          >
            {deleting ? <Loader2 className="h-4 w-4 mr-1 animate-spin" /> : <Trash2 className="h-4 w-4 mr-1" />}
            Tirtir gebi ahaanba
          </Button>
        </CardContent>
      </Card>

    </div>
  )
}

function ColorField({
  label, value, onChange, placeholder,
}: { label: string; value: string; onChange: (v: string) => void; placeholder?: string }) {
  // Show a live swatch as the user types
  const swatch = value.trim()
    ? (value.trim().startsWith('#') ? value.trim() : `hsl(${value.trim()})`)
    : 'transparent'
  const isHex = value.trim().startsWith('#')
  return (
    <div>
      <Label>{label}</Label>
      <div className="flex gap-2 items-center mt-1">
        <div className="h-10 w-10 rounded border shrink-0"
          style={{ background: swatch }} />
        {/* Native color picker for hex */}
        <input
          type="color"
          value={isHex && /^#[0-9a-f]{6}$/i.test(value.trim()) ? value.trim() : '#3d0066'}
          onChange={e => onChange(e.target.value)}
          className="h-10 w-10 rounded border cursor-pointer bg-transparent shrink-0"
          aria-label={`${label} picker`}
        />
        <Input value={value} placeholder={placeholder}
          onChange={e => onChange(e.target.value)} />
      </div>
      <p className="text-xs text-muted-foreground mt-1">
        Geli HEX (<code>#3D0066</code>) ama HSL (<code>276 100% 20%</code>).
      </p>
    </div>
  )
}
