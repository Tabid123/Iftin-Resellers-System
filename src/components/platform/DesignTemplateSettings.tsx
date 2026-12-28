import { useEffect, useState } from 'react'
import { platformSupabase } from '@/integrations/supabase/client'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Label } from '@/components/ui/label'
import { toast } from '@/hooks/use-toast'
import { LayoutTemplate, Loader2, Save } from 'lucide-react'

// Super admin only (RLS on tenant_native_app_config): native app design per
// tenant. Default/missing row = xirmo. Website is never affected.
export default function DesignTemplateSettings({ tenantId, client = platformSupabase }: {
  tenantId: string
  client?: typeof platformSupabase
}) {
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [loadError, setLoadError] = useState('')
  const [design, setDesign] = useState<'xirmo' | 'kaafiye'>('xirmo')

  useEffect(() => {
    let active = true
    setLoading(true)
    setLoadError('')
    client.from('tenant_native_app_config')
      .select('design_template')
      .eq('tenant_id', tenantId).maybeSingle()
      .then(({ data, error }) => {
        if (!active) return
        if (error) { setLoadError('Design-ka lama soo qaadin. Migration-ka hubi.'); return }
        if (data?.design_template === 'kaafiye') setDesign('kaafiye')
      })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [tenantId, client])

  async function save() {
    setSaving(true)
    const { error } = await client.from('tenant_native_app_config').upsert({
      tenant_id: tenantId,
      design_template: design,
    }, { onConflict: 'tenant_id' })
    setSaving(false)
    if (error) {
      toast({ title: 'Design-ka lama keydin', description: 'Super admin kaliya ayaa beddeli kara.', variant: 'destructive' })
      return
    }
    toast({ title: 'Design-ka app-ka waa la keydiyey' })
  }

  return (
    <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><LayoutTemplate className="h-5 w-5" /> Design-ka App-ka (Native)</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {loading ? (
          <div className="flex items-center gap-2 text-sm text-muted-foreground"><Loader2 className="h-4 w-4 animate-spin" /> Design-ka waa la soo qaadayaa...</div>
        ) : loadError ? (
          <p role="alert" className="text-sm text-destructive">{loadError}</p>
        ) : (
          <>
            <p className="text-sm text-muted-foreground">
              Tenant-kan design-ka native app-kiisa dooro. Xirmo waa kan cusub, Kaafiye waa kii hore.
              Website-ka lama taabanayo. App update cusub ayaa loo baahan yahay si uu u gaaro.
            </p>
            <div className="space-y-1.5">
              <Label>Design</Label>
              <select className="h-10 w-full rounded-md border bg-background px-3 text-sm sm:w-64"
                value={design} onChange={e => setDesign(e.target.value as 'xirmo' | 'kaafiye')}>
                <option value="xirmo">Xirmo (cusub)</option>
                <option value="kaafiye">Kaafiye (hore)</option>
              </select>
            </div>
            <Button onClick={save} disabled={saving} className="w-full sm:w-auto">
              {saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <Save className="mr-2 h-4 w-4" />} Keydi design-ka
            </Button>
          </>
        )}
      </CardContent>
    </Card>
  )
}
