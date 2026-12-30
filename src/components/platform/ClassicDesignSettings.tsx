import { useEffect, useState } from 'react'
import { platformSupabase } from '@/integrations/supabase/client'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/hooks/use-toast'
import { Loader2, Palette } from 'lucide-react'

// Super admin only: ON = Classic design, OFF = Xirmo design.
// Saved in tenant_native_app_features; app rebuild/update applies it.
export default function ClassicDesignSettings({ tenantId, client = platformSupabase }: {
  tenantId: string
  client?: typeof platformSupabase
}) {
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [classic, setClassic] = useState(false)
  const [loadError, setLoadError] = useState('')

  useEffect(() => {
    let active = true
    setLoading(true)
    Promise.resolve(client.from('tenant_native_app_features')
      .select('enabled')
      .eq('tenant_id', tenantId)
      .eq('feature_key', 'classic_storefront_20261221')
      .maybeSingle())
      .then(({ data, error }) => {
        if (!active) return
        if (error) { setLoadError('Design-ka lama soo qaadin.'); return }
        setClassic(Boolean(data?.enabled))
      })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [tenantId, client])

  async function toggle(enabled: boolean) {
    setSaving(true)
    const { error } = await client.from('tenant_native_app_features').upsert({
      tenant_id: tenantId,
      feature_key: 'classic_storefront_20261221',
      enabled,
    }, { onConflict: 'tenant_id,feature_key' })
    setSaving(false)
    if (error) {
      toast({ title: 'Design-ka lama keydin', description: 'Super admin kaliya ayaa beddeli kara.', variant: 'destructive' })
      return
    }
    setClassic(enabled)
    toast({ title: enabled ? 'Design-ka Classic waa ON' : 'Design-ka Xirmo waa ON' })
  }

  return (
    <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><Palette className="h-5 w-5" /> Design-ka App-ka</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {loading ? (
          <div className="flex items-center gap-2 text-sm text-muted-foreground"><Loader2 className="h-4 w-4 animate-spin" /> Design-ka waa la soo qaadayaa...</div>
        ) : loadError ? (
          <p role="alert" className="text-sm text-destructive">{loadError}</p>
        ) : (
          <div className="flex items-center justify-between gap-4">
            <div>
              <p className="font-medium">{classic ? 'Classic' : 'Xirmo'}</p>
              <p className="text-sm text-muted-foreground">
                ON = Classic, OFF = Xirmo. Beddelka ka dib app update cusub dhis oo Play Store u dir.
              </p>
            </div>
            <Switch checked={classic} disabled={saving} onCheckedChange={toggle} aria-label="Design-ka App-ka Classic ama Xirmo" />
          </div>
        )}
      </CardContent>
    </Card>
  )
}
