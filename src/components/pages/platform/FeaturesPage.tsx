import { useEffect, useState } from 'react'
import { Link, useLocation } from '@/lib/router-compat'
import { platformSupabase as supabase } from '@/integrations/supabase/client'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Badge } from '@/components/ui/badge'
import { toast } from '@/hooks/use-toast'
import { CreditCard, Gift, ShoppingBag, Store, Users } from 'lucide-react'

type Tenant = {
  id: string; name: string; slug: string; status: string; market?: string | null
  plan_id: string | null; billing_cycle: string | null
  current_period_end: string | null; trial_ends_at: string | null
  support_phone: string | null; delivery_mode: string | null
}
type Plan = { id: string; name: string; is_active: boolean }
type Feature = { waafipay_enabled?: boolean; whatsapp_number?: string | null; tenant_id: string; enabled: boolean; plan_id: string | null; activated_at: string | null; expires_at: string | null }
const termFields = 'tenant_id,enabled,plan_id,activated_at,expires_at'
const simFields = termFields + ',waafipay_enabled,whatsapp_number'
const termDate = (value?: string | null) => value ? new Date(value).toLocaleString('en-GB', { timeZone: 'Africa/Mogadishu', dateStyle: 'medium', timeStyle: 'short' }) : '—'
const termActive = (f?: Feature) => !!f?.enabled && !!f.expires_at && new Date(f.expires_at).getTime() > Date.now()

export function canActivateShop(t: Tenant) {
  if (!['active', 'trial'].includes(t.status)) return false
  const expiry = t.status === 'trial' ? (t.trial_ends_at ?? t.current_period_end) : t.current_period_end
  return !expiry || new Date(expiry).getTime() > Date.now()
}
const formattedDate = (value: string | null) =>
  value ? new Date(value).toLocaleDateString('en-GB') : '—'

export default function FeaturesPage() {
  const location = useLocation()
  const tenantParam = new URLSearchParams(location.search).get('tenant') ?? ''
  const [tenants, setTenants] = useState<Tenant[]>([])
  const [plans, setPlans] = useState<Plan[]>([])
  const [features, setFeatures] = useState<Feature[]>([])
  const [rewardFeatures, setRewardFeatures] = useState<Feature[]>([])
  const [rewardError, setRewardError] = useState('')
  const [simFeatures, setSimFeatures] = useState<Feature[]>([])
  const [simError, setSimError] = useState('')
  const [tab, setTab] = useState<'shop' | 'rewards' | 'sim'>('shop')
  const [filter, setFilter] = useState<'all' | 'on' | 'off'>('all')
  const [selectedId, setSelectedId] = useState(tenantParam)
  const [selectedPlan, setSelectedPlan] = useState('')
  const [search, setSearch] = useState('')
  const [loading, setLoading] = useState(true)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [, tick] = useState(0)
  useEffect(() => { const timer = window.setInterval(() => tick(n => n + 1), 1000); return () => window.clearInterval(timer) }, [])

  useEffect(() => {
    let live = true
    ;(async () => {
      const [t, p, f, rewards, sims] = await Promise.all([
        supabase.from('tenants')
          .select('id,name,slug,status,plan_id,billing_cycle,current_period_end,trial_ends_at,support_phone,delivery_mode,market')
          .order('name'),
        supabase.from('subscription_plans').select('id,name,is_active').order('display_order'),
        (supabase as any).from('tenant_shop_features').select(termFields),
        (supabase as any).from('tenant_reward_features').select(termFields),
        (supabase as any).from('tenant_sim_features').select(simFields),
      ])
      if (!live) return
      if (t.error || p.error || f.error) {
        setError(t.error?.message || p.error?.message || f.error?.message || 'Features lama soo akhrin karo')
      } else {
        setTenants((t.data ?? []) as Tenant[])
        setPlans((p.data ?? []) as Plan[])
        setFeatures((f.data ?? []) as Feature[])
      }
      if (rewards.error) setRewardError(rewards.error.message || 'Rewards lama soo akhrin karo')
      else setRewardFeatures(rewards.data ?? [])
      if (sims.error) setSimError(sims.error.message || 'SIM Cards lama soo akhrin karo')
      else setSimFeatures(sims.data ?? [])
      setLoading(false)
    })()
    return () => { live = false }
  }, [])

  const tenant = tenants.find(t => t.id === selectedId)
  const feature = features.find(f => f.tenant_id === selectedId)
  const isRewards = tab === 'rewards'
  const isSim = tab === 'sim'
  const activeFeatures = isSim ? simFeatures : isRewards ? rewardFeatures : features
  const featureLabel = isSim ? 'SIM Cards' : isRewards ? 'Rewards Points' : 'eCommerce'
  const selectedFeature = activeFeatures.find(f => f.tenant_id === selectedId)
  const [checkout, setCheckout] = useState<{ id: string; api: boolean; phone: string } | null>(null)
  const simConfig = checkout?.id === selectedId ? checkout : {
    id: selectedId, api: !!selectedFeature?.waafipay_enabled, phone: selectedFeature?.whatsapp_number ?? ''
  }
  const digits = simConfig.phone.replace(/[ +()-]/g, '')
  const whatsapp = /^0?[0-9]{9}$/.test(digits) ? '252' + digits.replace(/^0/, '') : digits
  const checkoutChanged = simConfig.api !== !!selectedFeature?.waafipay_enabled ||
    (!simConfig.api && whatsapp !== (selectedFeature?.whatsapp_number ?? ''))
  const isOn = isSim ? selectedFeature?.enabled === true : termActive(selectedFeature)
  const canEnableRewards = !!tenant && canActivateShop(tenant) && tenant.delivery_mode === 'android_device'
  const canEnableSim = !!tenant && canActivateShop(tenant)
  const pageError = error || (isSim ? simError : isRewards ? rewardError : '')
  const activePlans = plans.filter(p => p.is_active)
  const displayedPlans = plans.filter(p => p.is_active || p.id === selectedFeature?.plan_id)
  const enabledIds = new Set(activeFeatures.filter(f => isSim ? f.enabled : termActive(f)).map(f => f.tenant_id))
  const enabledCount = tenants.filter(t => enabledIds.has(t.id)).length
  const matches = tenants.filter(t => (t.name + ' ' + t.slug).toLowerCase().includes(search.toLowerCase().trim()))
    .filter(t => filter === 'all' || (filter === 'on' ? enabledIds.has(t.id) : !enabledIds.has(t.id)))
    .sort((a, b) => Number(enabledIds.has(b.id)) - Number(enabledIds.has(a.id)) || a.name.localeCompare(b.name))
  function selectTab(next: 'shop' | 'rewards' | 'sim') {
    if (busy) return
    setTab(next)
    setFilter('all')
    setSearch('')
  }

  useEffect(() => {
    const fromTenant = activePlans.some(p => p.id === tenant?.plan_id) ? tenant?.plan_id : undefined
    const defaultPlan = activePlans.find(p =>
      tenant?.billing_cycle === 'monthly' ? p.name === 'Monthly $15' : p.name === 'Yearly'
    )?.id
    setSelectedPlan(selectedFeature?.plan_id ?? fromTenant ?? defaultPlan ?? '')
  }, [selectedId, tenant?.plan_id, tenant?.billing_cycle, selectedFeature?.plan_id, tab, plans])

  async function save(nextEnabled: boolean) {
    if (busy || !tenant || !selectedPlan) return
    if (nextEnabled && !canActivateShop(tenant)) {
      toast({ title: 'Subscription-ka tenant-ka ma shaqaynayo', variant: 'destructive' })
      return
    }
    const plan = plans.find(p => p.id === selectedPlan)
    if (!plan?.is_active) {
      toast({ title: 'Dooro plan shaqaynaya', variant: 'destructive' })
      return
    }
    const action = nextEnabled ? 'ON' : 'OFF'
    if (!window.confirm('Ma hubtaa inaad eCommerce ' + action + ' uga dhigeyso ' + tenant.name +
      '?\nPlan: ' + plan.name + '\nBilling-kii tenant-ka lama beddelayo.')) return
    setBusy(true)
    try {
      const { data, error: saveError } = await (supabase as any)
        .from('tenant_shop_features')
        .upsert({ tenant_id: tenant.id, enabled: nextEnabled, plan_id: selectedPlan }, { onConflict: 'tenant_id' })
        .select(termFields)
        .single()
      if (saveError) throw saveError
      setFeatures(old => [...old.filter(f => f.tenant_id !== tenant.id), data as Feature])
      toast({ title: 'eCommerce ' + action + ' — ' + tenant.name, description: 'Plan: ' + plan.name })
    } catch (e: unknown) {
      toast({ title: 'Lama kaydin', description: e instanceof Error ? e.message : 'Hubi database-ka', variant: 'destructive' })
    } finally {
      setBusy(false)
    }
  }

  async function saveRewards(nextEnabled: boolean) {
    if (busy || !tenant || rewardError || (nextEnabled && (!canEnableRewards || !plans.some(p => p.id === selectedPlan && p.is_active)))) return
    const action = nextEnabled ? 'ON' : 'OFF'
    if (!window.confirm('Ma hubtaa inaad Rewards Points ' + action + ' uga dhigto ' + tenant.name + '?')) return
    setBusy(true)
    try {
      const { data, error: saveError } = await (supabase as any)
        .from('tenant_reward_features')
        .upsert({ tenant_id: tenant.id, enabled: nextEnabled, plan_id: selectedPlan || null }, { onConflict: 'tenant_id' })
        .select(termFields).single()
      if (saveError) throw saveError
      if (data?.tenant_id !== tenant.id || data.enabled !== nextEnabled) throw new Error('Rewards lama xaqiijin')
      setRewardFeatures(old => [...old.filter(f => f.tenant_id !== tenant.id), data])
      toast({ title: 'Rewards Points ' + action + ' — ' + tenant.name })
    } catch (e: unknown) {
      toast({ title: 'Lama kaydin', description: e instanceof Error ? e.message : 'Hubi database-ka', variant: 'destructive' })
    } finally {
      setBusy(false)
    }
  }

  async function saveSim(nextEnabled: boolean) {
    if (busy || !tenant || simError || (nextEnabled && (!canEnableSim || !plans.some(p => p.id === selectedPlan && p.is_active)))) return
    if (nextEnabled && !simConfig.api && !/^[1-9][0-9]{7,14}$/.test(whatsapp)) {
      toast({ title: 'Geli lambarka WhatsApp sax ah oo leh koodhka dalka', variant: 'destructive' })
      return
    }
    const action = nextEnabled ? (simConfig.api ? 'ON — WaafiPay API' : 'ON — WhatsApp +' + whatsapp) : 'OFF'
    if (!window.confirm('Ma hubtaa inaad SIM Cards ' + action + ' uga dhigto ' + tenant.name + '?')) return
    setBusy(true)
    try {
      const { data, error: saveError } = await (supabase as any)
        .from('tenant_sim_features')
        .upsert({ tenant_id: tenant.id, enabled: nextEnabled,
          waafipay_enabled: nextEnabled && simConfig.api,
          whatsapp_number: nextEnabled && !simConfig.api ? whatsapp : null,
          plan_id: selectedPlan || null,
          activated_at: nextEnabled ? selectedFeature?.activated_at ?? new Date().toISOString() : null }, { onConflict: 'tenant_id' })
        .select(simFields).single()
      if (saveError) throw saveError
      if (data?.tenant_id !== tenant.id || data.enabled !== nextEnabled) throw new Error('SIM Cards lama xaqiijin')
      setCheckout(null)
      setSimFeatures(old => [...old.filter(f => f.tenant_id !== tenant.id), data])
      toast({ title: 'SIM Cards ' + action + ' — ' + tenant.name })
    } catch (e: unknown) {
      toast({ title: 'Lama kaydin', description: e instanceof Error ? e.message : 'Hubi database-ka', variant: 'destructive' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="min-h-full px-4 py-6 sm:px-7 lg:px-8 lg:py-8">
      <div className="mx-auto max-w-[1300px] space-y-6">
        <div>
          <h1 className="text-[30px] font-bold tracking-tight text-[#0c1220]">Features</h1>
          <p className="mt-1 text-sm text-slate-500">Super Admin oo keliya ayaa feature tenant u furi kara ama ka xiri kara.</p>
        </div>

        <NativeRemoteConfig tenants={tenants} initialTenant={tenantParam} />
        <div className="grid gap-3 sm:grid-cols-3">
          <Card className="rounded-2xl border-slate-200 bg-white shadow-sm"><CardContent className="flex items-center gap-4 p-5"><span className="rounded-xl bg-blue-50 p-3 text-blue-600"><Users className="h-5 w-5" /></span>
            <div><p className="text-xs text-slate-500">Tenants</p><strong className="text-2xl">{tenants.length}</strong></div>
          </CardContent></Card>
          <Card className="rounded-2xl border-slate-200 bg-white shadow-sm"><CardContent className="flex items-center gap-3 p-4"><span className="rounded-xl bg-emerald-50 p-3 text-emerald-600"><Store className="h-5 w-5" /></span>
            <div><p className="text-xs text-slate-500">{featureLabel} ON</p><strong className="text-2xl">{loading || pageError ? "—" : enabledCount}</strong></div>
          </CardContent></Card>
          <Card className="rounded-2xl border-slate-200 bg-white shadow-sm"><CardContent className="flex items-center gap-3 p-4"><span className="rounded-xl bg-slate-100 p-3 text-slate-600"><ShoppingBag className="h-5 w-5" /></span>
            <div><p className="text-xs text-slate-500">{featureLabel} OFF</p><strong className="text-2xl">{loading || pageError ? "—" : tenants.length - enabledCount}</strong></div>
          </CardContent></Card>
        </div>
        <div role="group" aria-label="Features" className="flex gap-4 overflow-x-auto border-b">
          <button type="button" disabled={busy} aria-pressed={tab === 'shop'} onClick={() => selectTab('shop')} className={'inline-flex shrink-0 items-center gap-2 border-b-[3px] px-3 py-3 text-sm font-semibold ' + (tab === 'shop' ? 'border-blue-600 text-blue-700' : 'border-transparent text-slate-500')}><ShoppingBag className="h-4 w-4"/> eCommerce</button>
          <button type="button" disabled={busy} aria-pressed={isRewards} onClick={() => selectTab('rewards')} className={'inline-flex shrink-0 items-center gap-2 border-b-[3px] px-3 py-3 text-sm font-semibold ' + (isRewards ? 'border-blue-600 text-blue-700' : 'border-transparent text-slate-500')}><Gift className="h-4 w-4"/> Rewards Points</button>
          <button type="button" disabled={busy} aria-pressed={isSim} onClick={() => selectTab('sim')} className={'inline-flex shrink-0 items-center gap-2 border-b-[3px] px-3 py-3 text-sm font-semibold ' + (isSim ? 'border-blue-600 text-blue-700' : 'border-transparent text-slate-500')}><CreditCard className="h-4 w-4"/> SIM Cards</button>
        </div>

        {loading && <p className="py-6 text-sm text-slate-500">Features waa la soo akhrinayaa...</p>}
        {pageError && <p role="alert" className="rounded-lg bg-red-50 p-4 text-sm text-red-700">{pageError}</p>}

        {!loading && !pageError && (
          <div className="grid gap-5 lg:grid-cols-2">
            <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
              <CardHeader><CardTitle className="text-base">1. Dooro tenant-ka</CardTitle></CardHeader>
              <CardContent className="space-y-4">
                <label className="block space-y-1 text-sm font-medium">Tenant
                  <select
                    aria-label="Dooro tenant"
                    className="w-full rounded-md border bg-background p-3"
                    value={selectedId}
                    disabled={busy}
                    onChange={e => setSelectedId(e.target.value)}
                  >
                    <option value="">Dooro tenant...</option>
                    {tenants.map(t => <option key={t.id} value={t.id}>{t.name} — {t.slug}</option>)}
                  </select>
                </label>
                <Input aria-label="Raadi tenant" placeholder="Raadi tenant..." value={search} onChange={e => setSearch(e.target.value)} />
                <div className="flex flex-wrap gap-2" role="group" aria-label="Filter tenants">
                  {(['all', 'on', 'off'] as const).map(value => (
                    <Button key={value} type="button" size="sm" disabled={busy} variant={filter === value ? 'default' : 'outline'} aria-pressed={filter === value} onClick={() => setFilter(value)}>
                      {value === 'all' ? 'Dhammaan (' + tenants.length + ')' : value === 'on' ? 'ON (' + enabledCount + ')' : 'OFF (' + (tenants.length - enabledCount) + ')'}
                    </Button>
                  ))}
                </div>
                <p className="text-xs text-slate-500">{featureLabel} — tenant-yada ON ah ayaa ugu horreeya.</p>
                <div className="max-h-96 space-y-1 overflow-y-auto rounded-xl border border-slate-100 p-2">
                  {matches.map(t => {
                    const on = enabledIds.has(t.id)
                    return <button type="button" key={t.id} disabled={busy} onClick={() => setSelectedId(t.id)}
                      className={'flex w-full justify-between rounded-xl border px-4 py-3 text-left text-sm ' +
                        (selectedId === t.id ? 'border-blue-600 bg-blue-50' : 'border-transparent hover:bg-slate-50')}>
                      <span>{t.name}<span className="block text-xs text-slate-500">{(() => { const f = activeFeatures.find(x => x.tenant_id === t.id); return f?.expires_at ? (plans.find(p => p.id === f.plan_id)?.name ?? 'Plan') + ' · Expiry: ' + termDate(f.expires_at) : '—' })()}</span></span><span className={on ? 'font-bold text-emerald-700' : 'text-slate-400'}>{on ? 'ON' : 'OFF'}</span>
                    </button>
                  })}
                  {!matches.length && <p className="p-3 text-sm text-slate-500">Tenant lama helin.</p>}
                </div>
              </CardContent>
            </Card>

            <div className="space-y-5">
              <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
                <CardHeader><CardTitle className="text-base">2. Xogta tenant-ka</CardTitle></CardHeader>
                <CardContent>
                  {!tenant ? <p className="text-sm text-slate-500">Marka hore tenant dooro.</p> :
                    <div className="space-y-4">
                      <div className="flex items-center justify-between gap-3">
                        <div><strong className="block">{tenant.name}</strong><span className="text-xs text-slate-500">/{tenant.slug}</span></div>
                        <Badge variant={isOn ? 'default' : 'secondary'}>{featureLabel + (isOn ? ' ON' : ' OFF')}</Badge>
                      </div>
                      <div className="grid grid-cols-2 gap-3 text-sm">
                        <div><span className="block text-xs text-slate-500">Status</span><strong>{tenant.status}</strong></div>
                        <div><span className="block text-xs text-slate-500">Tenant plan</span>
                          <strong>{plans.find(p => p.id === tenant.plan_id)?.name ?? tenant.billing_cycle ?? '—'}</strong></div>
                        <div><span className="block text-xs text-slate-500">Billing cycle</span><strong>{tenant.billing_cycle ?? '—'}</strong></div>
                        <div><span className="block text-xs text-slate-500">Tenant subscription expiry</span>
                          <strong>{formattedDate(tenant.status === 'trial' ? tenant.trial_ends_at : tenant.current_period_end)}</strong></div>
                        <div><span className="block text-xs text-slate-500">Delivery</span><strong>{tenant.delivery_mode ?? '—'}</strong></div>
                        <div><span className="block text-xs text-slate-500">Support</span><strong>{tenant.support_phone ?? '—'}</strong></div>
                      </div>
                      <div className="grid grid-cols-2 gap-3 rounded-xl border p-3 text-sm">
                        <div><span className="block text-xs text-slate-500">Feature plan</span><strong>{plans.find(p => p.id === selectedFeature?.plan_id)?.name ?? '—'}</strong></div>
                        <div><span className="block text-xs text-slate-500">Feature status</span><strong>{isOn ? 'Active' : selectedFeature?.expires_at && new Date(selectedFeature.expires_at).getTime() <= Date.now() ? 'Expired' : 'OFF'}</strong></div>
                        <div><span className="block text-xs text-slate-500">Waqtiga la furay</span><strong>{termDate(selectedFeature?.activated_at)}</strong></div>
                        <div><span className="block text-xs text-slate-500">Feature expiry (EAT)</span><strong>{termDate(selectedFeature?.expires_at)}</strong></div>
                      </div>
                      <Link to={'/admin/resellers/' + tenant.id} className="text-sm font-medium text-blue-600 underline">
                        Faahfaahinta tenant-ka
                      </Link>
                    </div>}
                </CardContent>
              </Card>

              {isSim ? <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
                <CardHeader><CardTitle className="flex items-center gap-2 text-base"><CreditCard className="h-5 w-5 text-blue-600"/> 3. SIM Cards &amp; ON/OFF</CardTitle></CardHeader>
                <CardContent className="space-y-4">
                  <p className="text-sm text-slate-500">{!tenant ? 'Marka hore tenant dooro.' : 'Maamul SIM Cards iibinta ee ' + tenant.name + '. ON markuu yahay customer-kiisu SIM wuu iibsan karaa, admin-kiisuna catalog-ga wuu maamuli karaa.'}</p>
                  <label className="block space-y-1 text-sm font-medium">Habka iibka SIM Cards
                    <select disabled={!tenant || busy} value={simConfig.api ? 'api' : 'whatsapp'}
                      onChange={e => setCheckout({ ...simConfig, api: e.target.value === 'api' })}
                      className="w-full rounded-md border bg-background p-3">
                      <option value="whatsapp">WhatsApp</option>
                      <option value="api">WaafiPay API</option>
                    </select>
                  </label>
                  {simConfig.api ? <p className="text-sm text-slate-500">Waxaa la isticmaalayaa WaafiPay API-ga tenant-kan. Hubi inuu shaqaynayo.</p> :
                    <label className="block space-y-1 text-sm font-medium">Lambarka WhatsApp
                      <input type="tel" disabled={!tenant || busy} placeholder="+252 61 XXXXXXX"
                        className="w-full rounded-md border bg-background p-3" value={simConfig.phone}
                        onChange={e => setCheckout({ ...simConfig, phone: e.target.value })} />
                    </label>}
                  <label className="block space-y-1 text-sm font-medium">Dooro plan-ka SIM Cards
                    <select aria-label="Plan-ka SIM Cards" value={selectedPlan} disabled={!tenant || busy} onChange={e => setSelectedPlan(e.target.value)} className="w-full rounded-md border bg-background p-3">
                      <option value="">Dooro plan...</option>
                      {displayedPlans.map(p => <option key={p.id} value={p.id}>{p.name}{p.is_active ? '' : ' (inactive)'}</option>)}
                    </select>
                  </label>
                  {tenant && !canEnableSim && <p role="alert" className="rounded-lg bg-amber-50 p-3 text-sm text-amber-800">SIM Cards wuxuu u baahan yahay subscription active/trial ah.</p>}
                  <div className="grid grid-cols-2 gap-3">
                    <Button type="button" disabled={busy || !canEnableSim || !selectedPlan || (isOn && !checkoutChanged && selectedPlan === selectedFeature?.plan_id)} variant={isOn ? 'default' : 'outline'} onClick={() => void saveSim(true)}>{busy ? 'Kaydin...' : isOn ? 'Kaydi isbeddelka' : 'ON — Fur SIM Cards'}</Button>
                    <Button type="button" disabled={busy || !tenant || !isOn} variant={!isOn ? 'secondary' : 'outline'} onClick={() => void saveSim(false)}>{busy ? 'Kaydin...' : 'OFF — Xir SIM Cards'}</Button>
                  </div>
                  <p className="text-sm text-slate-500">OFF ma tirtiro catalog-ga iyo dalabyadii hore. Billing-ka tenant-ka lama beddelayo.</p>
                </CardContent>
              </Card> : isRewards ? <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
                <CardHeader><CardTitle className="flex items-center gap-2 text-base"><Gift className="h-5 w-5 text-amber-600"/> 3. Rewards Points &amp; ON/OFF</CardTitle></CardHeader>
                <CardContent className="space-y-4">
                  <p className="text-sm text-slate-500">{!tenant ? 'Marka hore tenant dooro.' : 'Maamul Rewards Points ee ' + tenant.name + '.'}</p>
                  <label className="block space-y-1 text-sm font-medium">Dooro plan-ka Rewards
                    <select aria-label="Plan-ka Rewards" value={selectedPlan} disabled={!tenant || busy} onChange={e => setSelectedPlan(e.target.value)} className="w-full rounded-md border bg-background p-3">
                      <option value="">Dooro plan...</option>
                      {displayedPlans.map(p => <option key={p.id} value={p.id}>{p.name}{p.is_active ? '' : ' (inactive)'}</option>)}
                    </select>
                  </label>
                  {tenant && !canEnableRewards && <p role="alert" className="rounded-lg bg-amber-50 p-3 text-sm text-amber-800">Rewards wuxuu u baahan yahay subscription active/trial ah iyo Android Device delivery.</p>}
                  <div className="grid grid-cols-2 gap-3">
                    <Button type="button" disabled={busy || !canEnableRewards || !selectedPlan || (isOn && selectedPlan === selectedFeature?.plan_id)} variant={isOn ? 'default' : 'outline'} onClick={() => void saveRewards(true)}>{busy ? 'Kaydin...' : 'ON — Fur Rewards'}</Button>
                    <Button type="button" disabled={busy || !tenant || !isOn} variant={!isOn ? 'secondary' : 'outline'} onClick={() => void saveRewards(false)}>{busy ? 'Kaydin...' : 'OFF — Xir Rewards'}</Button>
                  </div>
                  <p className="text-sm text-slate-500">OFF ma tirtiro points-ka iyo taariikhda rewards-ka. Billing-ka tenant-ka lama beddelayo.</p>
                </CardContent>
              </Card> : <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
                <CardHeader><CardTitle className="text-base">3. Plan-ka eCommerce & ON/OFF</CardTitle></CardHeader>
                <CardContent className="space-y-4">
                  <label className="block space-y-1 text-sm font-medium">Dooro plan-ka
                    <select aria-label="Plan-ka eCommerce" value={selectedPlan}
                      disabled={!tenant || busy}
                      onChange={e => setSelectedPlan(e.target.value)}
                      className="w-full rounded-md border bg-background p-3">
                      <option value="">Dooro plan...</option>
                      {displayedPlans.map(p => <option key={p.id} value={p.id}>{p.name}{p.is_active ? '' : ' (inactive)'}</option>)}
                    </select>
                  </label>
                  <p className="text-xs text-slate-500">
                    Doorashadani waa plan-ka eCommerce feature-ka; ma beddesho billing-ka iyo subscription-ka tenant-ka.
                  </p>
                  {tenant && !canActivateShop(tenant) &&
                    <p role="alert" className="rounded-lg bg-amber-50 p-3 text-sm text-amber-800">
                      Tenant-kan ma aha active/trial shaqaynaya. Sax subscription-ka ka hor ON.
                    </p>}
                  {tenant && selectedPlan !== feature?.plan_id &&
                    <p className="text-xs text-amber-700">Riix ON ama OFF si plan-ka aad dooratay loo kaydiyo.</p>}
                  <div className="grid grid-cols-2 gap-3">
                    <Button type="button" disabled={busy || !tenant || !selectedPlan || !canActivateShop(tenant)}
                      variant={isOn ? 'default' : 'outline'} onClick={() => void save(true)}>
                      {busy ? 'Kaydin...' : 'ON — Fur eCommerce'}
                    </Button>
                    <Button type="button" disabled={busy || !tenant || !selectedPlan}
                      variant={!isOn ? 'secondary' : 'outline'} onClick={() => void save(false)}>
                      {busy ? 'Kaydin...' : 'OFF — Xir eCommerce'}
                    </Button>
                  </div>
                  <p className="text-sm text-slate-500">
                    {isOn ? 'eCommerce wuu u furan yahay tenant-kan.' : 'eCommerce wuu ka xiran yahay tenant-kan.'}
                    {' '}OFF ma tirtiro categories, alaab, stock ama dalabyadii hore.
                  </p>
                </CardContent>
              </Card>}
            </div>
          </div>
        )}
      </div>
    </div>
  )
}

type NativeFeatureDefinition = { feature_key: string; label: string; default_enabled: boolean }
type NativeAppSettings = { promotion_text: string | null; privacy_url: string | null; maintenance: boolean; min_version_code: number; latest_version_code: number; currency_code: string | null; receiver_prefixes: string[] | null }
type NativePaymentProfile = { market: string; currency_code: string; receiver_routes: Record<string,string> }
const emptyNativeSettings: NativeAppSettings = { promotion_text: null, privacy_url: null, maintenance: false, min_version_code: 0, latest_version_code: 0, currency_code: null, receiver_prefixes: null }

function NativeRemoteConfig({tenants, initialTenant}: {tenants: Tenant[]; initialTenant: string}) {
  const [expanded, setExpanded] = useState(false)
  const [tenantId, setTenantId] = useState(initialTenant)
  const [catalog, setCatalog] = useState<NativeFeatureDefinition[]>([])
  const [flags, setFlags] = useState<Record<string, boolean>>({})
  const [profiles,setProfiles] = useState<NativePaymentProfile[]>([])
  const [settings, setSettings] = useState<NativeAppSettings>(emptyNativeSettings)
  const [loadedTenant, setLoadedTenant] = useState('')
  const [busy, setBusy] = useState(false)
  const [failure, setFailure] = useState('')
  const client = supabase as any
  const tenant = tenants.find(t => t.id === tenantId)
  const market = tenant?.market?.trim().toLowerCase() || (tenant?.slug === 'kaafiye-market' ? 'hargeisa' : 'muqdisho')
  const paymentProfile = profiles.find(p=>p.market===market)
  const routes = Object.entries(paymentProfile?.receiver_routes ?? {})
  useEffect(() => {
    if (!expanded || !tenantId) return
    let live = true
    setLoadedTenant('')
    setFailure('')
    Promise.all([
      client.from('native_app_feature_catalog').select('feature_key,label,default_enabled').order('label'),
      client.from('tenant_native_app_features').select('feature_key,enabled').eq('tenant_id',tenantId),
      client.from('tenant_native_app_config').select('promotion_text,privacy_url,maintenance,min_version_code,latest_version_code,currency_code,receiver_prefixes').eq('tenant_id',tenantId).maybeSingle(),
      client.from('native_market_payment_profiles').select('market,currency_code,receiver_routes'),
    ]).then(([c,f,s,p]) => {
      if (!live) return
      if (c.error || f.error || s.error || p.error) {setFailure(c.error?.message || f.error?.message || s.error?.message || p.error?.message);return}
      setProfiles(p.data ?? [])
      setCatalog(c.data ?? [])
      setFlags(Object.fromEntries((f.data ?? []).map((r: {feature_key: string; enabled: boolean}) => [r.feature_key,r.enabled])))
      setSettings(s.data ?? emptyNativeSettings)
      setLoadedTenant(tenantId)
    }).catch(() => {if(live)setFailure('Xogta lama soo akhrin karo')})
    return () => {live = false}
  },[expanded,tenantId])
  async function toggle(def: NativeFeatureDefinition) {
    if(busy || !tenant || loadedTenant !== tenantId) return
    const enabled = !(flags[def.feature_key] ?? def.default_enabled)
    if(!window.confirm(def.label + ' ' + (enabled?'ON':'OFF') + ' — ' + tenant.name + '?'))return
    setBusy(true)
    try {
      const {data,error} = await client.from('tenant_native_app_features').upsert({tenant_id:tenantId,feature_key:def.feature_key,enabled},{onConflict:'tenant_id,feature_key'}).select('enabled').single()
      if(error || data?.enabled !== enabled)throw new Error(error?.message || 'Lama xaqiijin')
      setFlags(old=>({...old,[def.feature_key]:enabled}))
      toast({title:def.label+' '+(enabled?'ON':'OFF')+' — '+tenant.name})
    } catch(e) {toast({title:'Lama kaydin',description:e instanceof Error?e.message:undefined,variant:'destructive'})}
    finally {setBusy(false)}
  }
  async function saveSettings() {
    if(busy || !tenant || loadedTenant!==tenantId)return
    if(!Number.isInteger(settings.min_version_code)||!Number.isInteger(settings.latest_version_code)||settings.min_version_code<0||settings.latest_version_code<settings.min_version_code||settings.latest_version_code>2100000000){toast({title:'Version codes sax ma aha',variant:'destructive'});return}
    if((settings.currency_code && settings.currency_code!==paymentProfile?.currency_code) || (settings.receiver_prefixes!==null && (!settings.receiver_prefixes.length || settings.receiver_prefixes.some(p=>!paymentProfile?.receiver_routes[p])))){toast({title:'Currency ama receiver prefixes kuma jiraan payment profile-ka la xaqiijiyay',variant:'destructive'});return}
    if((settings.min_version_code>0||settings.latest_version_code>0)&&!window.confirm('Xaqiiji in version-ka la cayimay Google Play ku jiro. Minimum version wuxuu xannibi karaa app duug ah.'))return
    if(settings.maintenance&&!window.confirm('Maintenance wuxuu joojinayaa isticmaalka app-ka tenant-kan. Ma hubtaa?'))return
    setBusy(true)
    try {
      const {error}=await client.from('tenant_native_app_config').upsert({tenant_id:tenantId,...settings,promotion_text:settings.promotion_text?.trim()||null,privacy_url:settings.privacy_url?.trim()||null},{onConflict:'tenant_id'})
      if(error)throw new Error(error.message)
      toast({title:'App settings la kaydiyay — '+tenant.name})
    }catch(e){toast({title:'Lama kaydin',description:e instanceof Error?e.message:undefined,variant:'destructive'})}finally{setBusy(false)}
  }
  return <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
    <CardHeader><CardTitle className="flex items-center justify-between gap-2 text-base">Native App Configuration <Button type="button" variant="outline" size="sm" disabled={busy} onClick={()=>setExpanded(v=>!v)}>{expanded?'Xir':'Maamul'}</Button></CardTitle></CardHeader>
    {expanded&&<CardContent className="space-y-4">
      <p className="text-sm text-slate-500">Feature kasta tenant gaar ah ayuu leeyahay. Features cusub waxay u baahan yihiin client taageera. eCommerce iyo Rewards ka maamul qaybaha hoose.</p>
      <select aria-label="Native app tenant" className="w-full rounded-md border p-3" value={tenantId} disabled={busy} onChange={e=>setTenantId(e.target.value)}>
        <option value="">Dooro tenant...</option>{tenants.map(t=><option key={t.id} value={t.id}>{t.name} — {t.slug}</option>)}
      </select>
      {failure&&<p role="alert" className="text-sm text-red-600">{failure}</p>}
      {tenantId&&!failure&&loadedTenant!==tenantId&&<p className="text-sm text-slate-500">Xogta waa la soo akhrinayaa...</p>}
      {tenantId&&loadedTenant===tenantId&&<>
        {catalog.map(def=>{const on=flags[def.feature_key]??def.default_enabled;return <div key={def.feature_key} className="flex items-center justify-between gap-3 rounded-md border p-3"><span>{def.label}</span><Button type="button" size="sm" variant={on?'default':'outline'} disabled={busy} onClick={()=>void toggle(def)}>{on?'ON':'OFF'}</Button></div>})}
        <div className="space-y-3 rounded-md border p-3">
          <p className="font-medium text-sm">Currency &amp; Receiver Prefixes</p>
          <p className="text-xs text-slate-500">Market: {market}. Qiimaha, USSD iyo delivery lama beddelayo. Currency-ga iyo prefixes-ka waa inay waafaqaan backend-ka la xaqiijiyay.</p>
          <label className="block text-sm">Currency
            <select className="w-full rounded-md border p-2" disabled={busy||!paymentProfile} value={settings.currency_code??''} onChange={e=>setSettings(s=>({...s,currency_code:e.target.value||null}))}>
              <option value="">Automatic ({paymentProfile?.currency_code??'—'})</option>
              {paymentProfile&&<option value={paymentProfile.currency_code}>{paymentProfile.currency_code}</option>}
            </select>
          </label>
          <p className="text-sm font-medium">Receiver prefixes</p>
          <label className="flex items-center gap-2 text-sm"><input type="checkbox" disabled={busy||!paymentProfile} checked={settings.receiver_prefixes===null} onChange={e=>setSettings(s=>({...s,receiver_prefixes:e.target.checked?null:routes.map(([p])=>p)}))}/> Automatic (verified routes)</label>
          {routes.map(([prefix,network])=><label key={prefix} className="flex items-center gap-2 text-sm"><input type="checkbox" disabled={busy||settings.receiver_prefixes===null} checked={settings.receiver_prefixes===null||settings.receiver_prefixes.includes(prefix)} onChange={e=>setSettings(s=>({...s,receiver_prefixes:e.target.checked?[...(s.receiver_prefixes??[]),prefix]:(s.receiver_prefixes??[]).filter(p=>p!==prefix)}))}/>{prefix} — {network}</label>)}
          {!paymentProfile&&<p className="text-xs text-amber-700">Payment profile lama xaqiijin. Automatic ha ahaado.</p>}
        </div>
        <label className="block text-sm">Promotion text<Input maxLength={400} value={settings.promotion_text??''} disabled={busy} onChange={e=>setSettings(s=>({...s,promotion_text:e.target.value}))}/></label>
        <label className="block text-sm">Privacy Policy HTTPS URL<Input maxLength={500} type="url" value={settings.privacy_url??''} disabled={busy} onChange={e=>setSettings(s=>({...s,privacy_url:e.target.value}))}/></label>
        <label className="flex items-center gap-2 text-sm"><input type="checkbox" checked={settings.maintenance} disabled={busy} onChange={e=>setSettings(s=>({...s,maintenance:e.target.checked}))}/> Maintenance mode</label>
        <div className="grid grid-cols-2 gap-3">
          <label className="text-sm">Minimum version code<Input type="number" min={0} max={2100000000} value={settings.min_version_code} disabled={busy} onChange={e=>setSettings(s=>({...s,min_version_code:Number(e.target.value)}))}/></label>
          <label className="text-sm">Latest version code<Input type="number" min={0} max={2100000000} value={settings.latest_version_code} disabled={busy} onChange={e=>setSettings(s=>({...s,latest_version_code:Number(e.target.value)}))}/></label>
        </div><p className="text-xs text-slate-500">0 = disabled. Isticmaal versionCode, ma aha versionName. Kaliya geli version Play Store ku jira.</p>
        <Button type="button" disabled={busy} onClick={()=>void saveSettings()}>Save app settings</Button>
      </>}
    </CardContent>}
  </Card>
}
