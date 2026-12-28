import { useEffect, useState } from 'react'
import { platformSupabase } from '@/integrations/supabase/client'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { toast } from '@/hooks/use-toast'
import { Bell, Loader2, Save } from 'lucide-react'

// Super admin only (RLS on tenant_notification_limits): give each tenant
// whatever notification limit he wants. No row = default 1/day, 4/week, 6h.
export default function NotificationLimitSettings({ tenantId, client = platformSupabase }: {
  tenantId: string
  client?: typeof platformSupabase
}) {
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [loadError, setLoadError] = useState('')
  const [daily, setDaily] = useState('1')
  const [weekly, setWeekly] = useState('4')
  const [cooldown, setCooldown] = useState('6')
  const [used, setUsed] = useState<{ daily_used: number; weekly_used: number } | null>(null)

  useEffect(() => {
    let active = true
    setLoading(true)
    setLoadError('')
    Promise.all([
      client.from('tenant_notification_limits')
        .select('daily_limit,weekly_limit,cooldown_hours')
        .eq('tenant_id', tenantId).maybeSingle(),
      client.rpc('get_notification_quota', { p_tenant_id: tenantId }),
    ]).then(([limit, quota]) => {
      if (!active) return
      if (limit.error) { setLoadError('Xadka lama soo qaadin.'); return }
      if (limit.data) {
        setDaily(String(limit.data.daily_limit))
        setWeekly(String(limit.data.weekly_limit))
        setCooldown(String(limit.data.cooldown_hours))
      }
      if (!quota.error && quota.data) setUsed(quota.data as { daily_used: number; weekly_used: number })
    }).finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [tenantId, client])

  const dailyNum = Number(daily)
  const weeklyNum = Number(weekly)
  const cooldownNum = Number(cooldown)
  const valid = Number.isInteger(dailyNum) && dailyNum >= 0
    && Number.isInteger(weeklyNum) && weeklyNum >= 0
    && Number.isFinite(cooldownNum) && cooldownNum >= 0

  async function save() {
    if (!valid) return
    setSaving(true)
    const { error } = await client.from('tenant_notification_limits').upsert({
      tenant_id: tenantId,
      daily_limit: dailyNum,
      weekly_limit: weeklyNum,
      cooldown_hours: cooldownNum,
      updated_at: new Date().toISOString(),
    }, { onConflict: 'tenant_id' })
    setSaving(false)
    if (error) {
      toast({ title: 'Xadka lama keydin', description: 'Super admin kaliya ayaa beddeli kara.', variant: 'destructive' })
      return
    }
    toast({ title: 'Xadka notification-ka waa la keydiyey' })
  }

  return (
    <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><Bell className="h-5 w-5" /> Xadka Notification-ka</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {loading ? (
          <div className="flex items-center gap-2 text-sm text-muted-foreground"><Loader2 className="h-4 w-4 animate-spin" /> Xadka waa la soo qaadayaa...</div>
        ) : loadError ? (
          <p role="alert" className="text-sm text-destructive">{loadError}</p>
        ) : (
          <>
            <p className="text-sm text-muted-foreground">
              Tenant-kan xad gaar ah sii. Default waa 1/maalin, 4/toddobaad, 6 saac sugitaan.
              {used && <> Hadda wuxuu isticmaalay maanta {used.daily_used}, toddobaadka {used.weekly_used}.</>}
            </p>
            <div className="grid gap-4 sm:grid-cols-3">
              <div className="space-y-1.5">
                <Label>Maalin kasta</Label>
                <Input type="number" min={0} step={1} value={daily} onChange={e => setDaily(e.target.value)} />
              </div>
              <div className="space-y-1.5">
                <Label>Toddobaad kasta</Label>
                <Input type="number" min={0} step={1} value={weekly} onChange={e => setWeekly(e.target.value)} />
              </div>
              <div className="space-y-1.5">
                <Label>Sugitaan (saacadood)</Label>
                <Input type="number" min={0} step="0.5" value={cooldown} onChange={e => setCooldown(e.target.value)} />
              </div>
            </div>
            {!valid && <p role="alert" className="text-xs text-destructive">Tiro 0 ama ka weyn geli.</p>}
            <Button onClick={save} disabled={saving || !valid} className="w-full sm:w-auto">
              {saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <Save className="mr-2 h-4 w-4" />} Keydi xadka
            </Button>
          </>
        )}
      </CardContent>
    </Card>
  )
}
