import { useEffect, useState } from 'react'
import { useNavigate } from "@/lib/router-compat"
import { platformSupabase as supabase } from '@/integrations/supabase/client'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { toast } from '@/hooks/use-toast'
import { Loader2 } from 'lucide-react'

export default function ResellerNewPage() {
  const navigate = useNavigate()
  const [plans, setPlans] = useState<any[]>([])
  const [loading, setLoading] = useState(false)
  const [seedFull, setSeedFull] = useState(true)
  const [sourceTenants, setSourceTenants] = useState<any[]>([])
  const [sourceId, setSourceId] = useState('')
  const [market, setMarket] = useState<'' | 'muqdisho' | 'hargeisa'>('')
  const hargeisaTemplate = sourceTenants.find(tenant => tenant.slug === 'kaafiye-market')
  const muqdishoTemplates = sourceTenants.filter(tenant => tenant.market !== 'hargeisa' && tenant.slug !== 'kaafiye-market')
  const seedSourceId = market === 'hargeisa' ? hargeisaTemplate?.id : sourceId
  const [form, setForm] = useState({
    name: '', slug: '', owner_email: '', owner_password: '',
    plan_id: '', primary_color: '276 100% 20%',
    is_trial: false,
    billing_cycle: 'yearly' as 'yearly' | 'monthly',
    period_days: 365,
    first_year_price: 50,
    renewal_yearly_price: 150,
    support_phone: '',
    delivery_mode: 'android_device',
    iftin_api_key: '',
    iftin_callback_secret: '',
    prepare_data: false,
    template_key: '',
    show_iftin_banner: true,

  })

  useEffect(() => {
    supabase.from('subscription_plans').select('id, name, price_monthly')
      .eq('is_active', true).then(({ data }) => {
        const list = data ?? []
        setPlans(list)
        const yearly = list.find(p => p.name === 'Yearly')
        if (yearly) setForm(f => ({ ...f, plan_id: yearly.id }))
      })
    const tenantsQuery = (supabase.from('tenants') as any).select('id, name, slug, market').order('name')
    tenantsQuery.then(({ data }: { data: { id: string; name: string; slug: string; market?: string }[] | null }) => {
      const list = data ?? []
      setSourceTenants(list)
      const demo = list.find(tenant => tenant.slug === 'demo')
      setSourceId((demo ?? list.find(tenant => tenant.market !== 'hargeisa' && tenant.slug !== 'kaafiye-market'))?.id ?? '')
    })
  }, [])


  const submit = async (e: React.FormEvent) => {
    e.preventDefault(); setLoading(true)
    try {
      if (!market) throw new Error('Dooro Muqdisho ama Hargeisa')
      if (seedFull && !seedSourceId) throw new Error('Template-ka suuqa la doortay lama helin')
      // Slug waa subdomain kaliya (tusaale "marwan"), ma aha domain buuxa
      const slug = form.slug.toLowerCase().trim().split('.')[0].replace(/[^a-z0-9-]/g, '')
      if (slug.length < 2) throw new Error('Slug waa inuu noqdaa ugu yaraan 2 xaraf (tusaale: marwan)')
      if (!form.is_trial && form.billing_cycle === 'yearly') {
        if (!Number.isFinite(form.first_year_price) || form.first_year_price < 0) {
          throw new Error('Qiimaha sanadka 1aad geli')
        }
        if (!Number.isFinite(form.renewal_yearly_price) || form.renewal_yearly_price < 150 || form.renewal_yearly_price > 200) {
          throw new Error('Qiimaha sanadaha xiga waa inuu u dhexeeyaa $150 iyo $200')
        }
      }

      const selectedPlan = plans.find(p => p.id === form.plan_id)
      const expectedPlan = form.is_trial || form.billing_cycle === 'yearly' ? 'Yearly' : 'Monthly $15'
      if (!selectedPlan || selectedPlan.name !== expectedPlan) {
        throw new Error('Plan-ka ' + expectedPlan + ' lama helin. Dib u fur bogga.')
      }
      const { data, error } = await supabase.functions.invoke('platform-create-tenant', {
        body: { ...form, slug, market },
      })
      if (error) {
        // Edge function non-2xx: soo saar farriinta dhabta ah
        let msg = error.message
        try {
          const res = (error as any)?.context
          if (res && typeof res.json === 'function') {
            const j = await res.json()
            msg = j?.error ?? msg
          }
        } catch { /* ignore */ }
        throw new Error(msg)
      }
      if ((data as any)?.error) throw new Error((data as any).error)
      const tenantId = (data as any).tenant.id

      // Iftin logo banner toggle chosen at creation (default ON). Column
      // default is true, so only an explicit OFF needs writing here.
      if (!form.show_iftin_banner) {
        const { data: bd, error: be } = await (supabase.from('tenants') as any)
          .update({ show_iftin_banner: false }).eq('id', tenantId).select('id')
        if (be || !bd?.length) toast({ title: 'Reseller la sameeyay, banner toggle ma keydsamin', description: be?.message || '0 rows updated', variant: 'destructive' })
      }


      // api_partner: key-ga Iftin isla markiiba waa la keydiyaa (server-side kaliya)
      if (form.delivery_mode === 'api_partner' && form.iftin_api_key.trim()) {
        const { data: cd, error: ce } = await supabase.functions.invoke('iftin-credential', {
          body: {
            tenant_id: tenantId,
            action: 'save',
            api_key: form.iftin_api_key.trim(),
            callback_secret: form.iftin_callback_secret.trim() || null,
          },
        })
        if (ce || (cd as any)?.error) {
          toast({
            title: 'Reseller la sameeyay, laakiin key-ga ma keydsamin',
            description: (cd as any)?.error ?? ce?.message,
            variant: 'destructive',
          })
        } else {
          toast({ title: '✅ Key-ga Iftin waa la keydiyay' })
        }
      }

      if (seedFull && seedSourceId) {
        const { data: sd, error: se } = await (supabase as any).rpc('seed_tenant_from_template', {
          p_target: tenantId, p_source: seedSourceId,
        })
        if (se) {
          toast({ title: 'Reseller la sameeyay, xogta ma buuxsamin', description: se.message, variant: 'destructive' })
        } else {
          const r = (sd ?? {}) as any
          toast({
            title: '✅ Xog dhameystiran waa la buuxiyay',
            description: `Shirkado ${r.providers ?? 0} · Categories ${r.categories ?? 0} · Packages ${r.packages ?? 0}`,
          })
        }
      }

      toast({ title: '✅ Reseller la sameeyay', description: form.name })
      navigate(`/admin/resellers/${tenantId}`)
    } catch (e: any) {
      toast({ title: 'Khalad', description: e.message, variant: 'destructive' })
    } finally { setLoading(false) }
  }

  return (
    <div className="mx-auto w-full max-w-[900px] p-5 sm:p-8">
      <h1 className="mb-6 text-[30px] font-bold tracking-tight">Reseller Cusub</h1>
      <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
        <CardHeader><CardTitle>Faahfaahin</CardTitle></CardHeader>
        <CardContent>
          <form onSubmit={submit} className="space-y-5">
            <div>
              <Label htmlFor="tenant-market">Suuqa app-ka</Label>
              <select id="tenant-market" required value={market}
                className="mt-1 h-10 w-full rounded-md border bg-background px-3"
                onChange={e => {
                  const next = e.target.value === 'hargeisa' ? 'hargeisa' : 'muqdisho'
                  setMarket(next)
                  setSeedFull(next === 'muqdisho')
                  setForm(current => ({ ...current, prepare_data: false, template_key: '' }))
                }}>
                <option value="" disabled>Dooro suuqa app-ka</option>
                <option value="muqdisho">Muqdisho</option>
                <option value="hargeisa">Hargeisa</option>
              </select>
              {market === 'hargeisa' && (
                <p className="mt-1 text-xs text-muted-foreground">
                  Xogta diyaarsan waxaa laga soo qaadan karaa Kaafiye Market. Qiimaha xirmooyinka wuxuu ku muuqdaa Sh. Lacag-bixinta Hargeisa weli lama furin.
                </p>
              )}
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <Label>Magaca</Label>
                <Input required value={form.name}
                  onChange={e => setForm({ ...form, name: e.target.value })} />
              </div>
              <div>
                <Label>Subdomain (slug)</Label>
                <Input required
                  placeholder="marwan" value={form.slug}
                  onChange={e => setForm({ ...form, slug: e.target.value.toLowerCase() })} />
                <p className="text-xs text-muted-foreground mt-1">
                  Subdomain kaliya (tusaale: <b>marwan</b>) — ha ku darin ".iftinagents.com"
                </p>
              </div>

            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <Label>Owner email</Label>
                <Input type="email" required value={form.owner_email}
                  onChange={e => setForm({ ...form, owner_email: e.target.value })} />
              </div>
              <div>
                <Label>Owner password (min 8)</Label>
                <Input type="text" required minLength={8} value={form.owner_password}
                  onChange={e => setForm({ ...form, owner_password: e.target.value })} />
              </div>
            </div>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <div>
                <Label>Plan</Label>
                <div className="flex h-10 items-center rounded-md border bg-slate-50 px-3 text-sm font-semibold">
                  {form.is_trial ? 'Trial — 3 maalmood' : form.billing_cycle === 'monthly' ? 'Monthly — $15 / bishii' : 'Yearly — $50 sanadka koowaad'}
                </div>
                <p className="mt-1 text-xs text-muted-foreground">Qalabka iyo dalabyada xad ma laha.</p>
              </div>

              <div>
                <Label>Nooca lacag-bixinta</Label>
                <select
                  className="w-full h-10 rounded-md border bg-background px-3"
                  value={form.is_trial ? 'trial' : form.billing_cycle}
                  onChange={e => {
                    const trial = e.target.value === 'trial'
                    const monthly = e.target.value === 'monthly'
                    const nextPlan = plans.find(p => p.name === (monthly ? 'Monthly $15' : 'Yearly'))
                    setForm({
                      ...form,
                      is_trial: trial,
                      billing_cycle: monthly ? 'monthly' : 'yearly',
                      plan_id: nextPlan?.id ?? form.plan_id,
                      period_days: trial ? 3 : monthly ? 30 : 365,
                    })
                  }}
                >
                  <option value="yearly">Yearly — $50 sanadka koowaad</option>
                  <option value="monthly">Monthly — $15 / bishii</option>
                  <option value="trial">Trial — 3 maalmood</option>
                </select>
                <p className="text-xs text-muted-foreground mt-1">
                  Monthly: bil kalandar ah. Yearly: hal sano. Trial: 3 maalmood.
                </p>
              </div>
            </div>

            {!form.is_trial && form.billing_cycle === 'yearly' ? (
              <div className="rounded-lg border border-slate-200 bg-slate-50/70 p-4 space-y-3">
                <div>
                  <div className="text-sm font-semibold">Yearly Pricing</div>
                  <p className="text-xs text-muted-foreground mt-1">
                    Qiimahan reseller-kan ayuu gaar u yahay; lama isticmaalayo qiimihii legacy-ga ahaa ee $20/month.
                  </p>
                </div>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <div>
                    <Label>Qiimaha sanadka 1aad ($)</Label>
                    <Input
                      type="number"
                      min={0}
                      step="0.01"
                      required
                      value={form.first_year_price}
                      onChange={e => setForm({ ...form, first_year_price: +e.target.value })}
                    />
                    <p className="text-xs text-muted-foreground mt-1">Default: $50 / yearly</p>
                  </div>
                  <div>
                    <Label>Qiimaha sanadaha xiga ($ / yearly)</Label>
                    <Input
                      type="number"
                      min={150}
                      max={200}
                      step="0.01"
                      required
                      value={form.renewal_yearly_price}
                      onChange={e => setForm({ ...form, renewal_yearly_price: +e.target.value })}
                    />
                    <p className="text-xs text-muted-foreground mt-1">Qiimaha la oggol yahay: $150–$200 / yearly</p>
                  </div>
                </div>
              </div>
            ) : (
              <div className="rounded-lg border border-dashed p-4 text-sm text-muted-foreground">
                {form.is_trial ? 'Trial reseller — 3 maalmood bilaash ah.' : 'Monthly reseller — $15 bishii, wuxuu dhacayaa bisha xigta. Renewal-ku waa $15.'}
              </div>
            )}
            {market === 'muqdisho' && (
              <div className="rounded-lg border p-3 space-y-3 bg-muted/30">
                <div>
                  <Label>Ma rabtaa xogta shirkadaha iyo xirmooyinka in laguugu diyaariyo?</Label>
                  <select className="mt-1 w-full h-10 rounded-md border bg-background px-3"
                    value={form.prepare_data ? 'yes' : 'no'}
                    onChange={e => setForm({
                      ...form,
                      prepare_data: e.target.value === 'yes',
                      template_key: e.target.value === 'yes' ? 'xog-dhameystiran-iftin' : '',
                    })}>
                    <option value="no">Maya — tenant madhan</option>
                    <option value="yes">Haa — xog diyaarsan</option>
                  </select>
                </div>
                {form.prepare_data && (
                  <div>
                    <Label>Master Template</Label>
                    <select className="mt-1 w-full h-10 rounded-md border bg-background px-3"
                      value={form.template_key}
                      onChange={e => setForm({ ...form, template_key: e.target.value })}>
                      <option value="xog-dhameystiran-iftin">Xog Dhameystiran – Iftin Internet</option>
                    </select>
                    <p className="text-xs text-muted-foreground mt-1">
                      Providers, categories, packages, delivery instructions, Maamuus, Somlink iyo
                      payment methods ayaa tenant-kan loogu samaynayaa IDs cusub. Xogtu tenant kale lama wadaagayso.
                    </p>
                  </div>
                )}
              </div>
            )}

            <div>
              <Label>Delivery mode</Label>
              <select className="w-full h-10 rounded-md border bg-background px-3"
                value={form.delivery_mode}
                onChange={e => setForm({ ...form, delivery_mode: e.target.value })}>
                <option value="android_device">android_device — APK / SIM / USSD</option>
                <option value="api_partner">api_partner — Iftin API (X-API-Key)</option>
              </select>
              <p className="text-xs text-muted-foreground mt-1">
                api_partner: dalabyada Iftin Internet API-ga ayaa loo dirayaa.
                android_device: APK-ga reseller-ka (SIM/USSD).
              </p>
            </div>

            {form.delivery_mode === 'api_partner' && (
              <div className="rounded-lg border p-3 space-y-3 bg-muted/30">
                <div>
                  <div className="text-sm font-medium">Key-ga Iftin (partner)</div>
                  <p className="text-xs text-muted-foreground">
                    Key-ga Iftin Internet ayaa bixiya. Server-side kaliya ayuu kaydsan —
                    frontend-ka marnaba lama tuso.
                  </p>
                </div>
                <div>
                  <Label>Iftin API key</Label>
                  <Input type="password" autoComplete="off" placeholder="ift_live_…"
                    required minLength={20}
                    value={form.iftin_api_key}
                    onChange={e => setForm({ ...form, iftin_api_key: e.target.value })} />
                </div>
                <div>
                  <Label>Callback secret (webhook) — ikhtiyaari</Label>
                  <Input type="password" autoComplete="off" placeholder="whsec_…"
                    value={form.iftin_callback_secret}
                    onChange={e => setForm({ ...form, iftin_callback_secret: e.target.value })} />
                </div>
              </div>
            )}


            <div>
              <Label>Lambarka customer support (9 god)</Label>
              <Input type="tel" inputMode="numeric" maxLength={9} placeholder="615555495"
                value={form.support_phone}
                onChange={e => setForm({ ...form, support_phone: e.target.value.replace(/\D/g, '').slice(0, 9) })} />
              <p className="text-xs text-muted-foreground mt-1">
                Lambarkan ayaa ka muuqanaya app-ka reseller-kan marka customer-ku support raadinayo.
              </p>
            </div>

            <div>
              <Label>Primary color (HSL "H S% L%")</Label>
              <Input value={form.primary_color}
                onChange={e => setForm({ ...form, primary_color: e.target.value })} />
            </div>

            {market && <div className="rounded-lg border p-3 space-y-2 bg-muted/30">
              <label className="flex items-center gap-2 text-sm font-medium">
                <input type="checkbox" checked={seedFull} onChange={e => setSeedFull(e.target.checked)} />
                Xog dhameystiran ku buuxi (shirkado, categories, packages, USSD)
              </label>
              {seedFull && market === 'hargeisa' && (
                <p className="text-sm font-medium">
                  {hargeisaTemplate ? hargeisaTemplate.name : 'Template-ka Kaafiye Market lama helin'}
                </p>
              )}
              {seedFull && market === 'muqdisho' && (
                <select className="h-10 w-full rounded-md border bg-background px-3 text-sm"
                  value={sourceId} onChange={e => setSourceId(e.target.value)}>
                  {muqdishoTemplates.map(t => (
                    <option key={t.id} value={t.id}>{t.name} ({t.slug})</option>
                  ))}
                </select>
              )}
              <p className="text-xs text-muted-foreground">
                Lambarka lacag-bixinta wuu bannaanaanayaa — reseller-ku wuu gelinayaa. Dalabyada iyo macaamiisha lama koobiyeeyo.
              </p>
            </div>}

            <div className="rounded-lg border p-3 space-y-2 bg-muted/30">
              <label className="flex items-center gap-2 text-sm font-medium">
                <input type="checkbox" checked={form.show_iftin_banner}
                  onChange={e => setForm({ ...form, show_iftin_banner: e.target.checked })} />
                Banner-ka Iftin Digital Solutions ku dar app-kan
              </label>
              <p className="text-xs text-muted-foreground">
                Logo banner-ka Iftin ayaa banner-yada reseller-kan mid ka mid ah noqonaya,
                la taaban karo (iftindigital.com). Super Admin mar walba wuu ka saari karaa
                ama ku dari karaa bogga reseller-ka.
              </p>
            </div>

            <Button type="submit" disabled={loading || !market || (seedFull && !seedSourceId)}>
              {loading && <Loader2 className="h-4 w-4 mr-2 animate-spin" />}
              Samee Reseller
            </Button>
          </form>
        </CardContent>
      </Card>
    </div>
  )
}
