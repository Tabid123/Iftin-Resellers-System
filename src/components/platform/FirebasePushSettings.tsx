import { useEffect, useState } from 'react'
import { platformSupabase } from '@/integrations/supabase/client'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/hooks/use-toast'
import { Bell, FileJson, Loader2, Save } from 'lucide-react'

type Status = { configured: boolean; package_id: string; project_id: string; enabled: boolean; updated_at: string | null }
const errors: Record<string, string> = {
  firebase_project_mismatch: 'File-ku waa inuu ka yimid Firebase project-ka iftin-resellers-system.',
  firebase_package_mismatch: 'Package ID-ga iyo google-services.json iskuma mid aha.',
  invalid_package_id: 'Package ID sax ah geli.',
  package_tenant_mismatch: 'Package ID-kan waxaa leh tenant kale.',
  existing_package_locked: 'Package ID-ga app hore looma beddeli karo.',
  package_already_in_use: 'Package ID-kan waxaa isticmaalaya tenant kale.',
  only_google_services_json: 'Soo geli google-services.json, ha soo gelin service account key.',
  google_services_required: 'Soo geli google-services.json marka ugu horreysa.',
  missing_firebase_api_key: 'Firebase client API key-ga file-ka wuu ka maqan yahay.',
  invalid_firebase_app_id: 'Firebase App ID-ga file-ka ma saxna.',
  super_admin_only: 'Super Admin kaliya ayaa maamuli kara.',
}

export default function FirebasePushSettings({ tenantId, client = platformSupabase }: {
  tenantId: string
  client?: typeof platformSupabase
}) {
  // Key this component by tenantId at call sites so drafts never cross tenants.
  const [status, setStatus] = useState<Status | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState('')
  const [reload, setReload] = useState(0)
  const [saving, setSaving] = useState(false)
  const [reading, setReading] = useState(false)
  const [packageId, setPackageId] = useState('')
  const [enabled, setEnabled] = useState(false)
  const [config, setConfig] = useState<Record<string, unknown> | null>(null)
  const [fileName, setFileName] = useState('')
  const [packages, setPackages] = useState<string[]>([])
  const [fileError, setFileError] = useState('')
  const [fileVersion, setFileVersion] = useState(0)

  async function invoke(body: Record<string, unknown>) {
    const { data, error } = await client.functions.invoke<Status & { success?: boolean }>('platform-tenant-firebase-config', {
      body: { tenant_id: tenantId, ...body },
    })
    if (error) {
      const context = 'context' in error ? error.context : undefined
      const payload = context instanceof Response ? await context.json().catch(() => null) : null
      throw new Error(payload?.error || error.message)
    }
    if (!data) throw new Error('Firebase config unavailable')
    return data
  }

  useEffect(() => {
    let active = true
    setLoading(true)
    setLoadError('')
    setStatus(null)
    invoke({ action: 'status' }).then(data => {
      if (!active) return
      setStatus(data)
      setPackageId(data.package_id)
      setEnabled(data.enabled)
    }).catch(error => {
      if (active) setLoadError(errors[error.message] || 'Firebase xogtiisa lama soo qaadin.')
    }).finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [tenantId, client, reload])

  async function readConfig(file: File | undefined) {
    setConfig(null)
    setPackages([])
    setFileName('')
    setFileError('')
    if (!file) return
    setReading(true)
    try {
      if (file.size > 200000) throw new Error('File-ku aad buu u weyn yahay.')
      const parsed = JSON.parse(await file.text())
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed) || parsed.type === 'service_account' || 'private_key' in parsed) {
        throw new Error(errors.only_google_services_json)
      }
      if (parsed.project_info?.project_id !== 'iftin-resellers-system' || String(parsed.project_info?.project_number) !== '1016394540857') {
        throw new Error(errors.firebase_project_mismatch)
      }
      const ids: string[] = Array.isArray(parsed.client)
        ? parsed.client.map((c: any) => c?.client_info?.android_client_info?.package_name).filter((v: unknown) => typeof v === 'string' && v.length > 0)
        : []
      if (!ids.length) throw new Error('File-ka Android client kama muuqdo.')
      if (status?.configured && !ids.includes(status.package_id)) throw new Error(errors.firebase_package_mismatch)
      setPackages([...new Set(ids)])
      setConfig(parsed)
      setFileName(file.name)
      if (!status?.configured && ids.length === 1) setPackageId(ids[0])
    } catch (error) {
      setFileError(error instanceof SyntaxError ? 'JSON-ka file-ka ma saxna.' : error instanceof Error ? error.message : 'File-ka lama aqrin karo.')
    } finally {
      setReading(false)
    }
  }

  async function save() {
    if (!status || !packageId.trim() || (!status.configured && !config) || fileError) return
    setSaving(true)
    try {
      const data = await invoke({ action: 'save', package_id: packageId.trim(), enabled, ...(config ? { client_config: config } : {}) })
      if (!data.success) throw new Error('Save failed')
      setStatus(data)
      setEnabled(data.enabled)
      setPackageId(data.package_id)
      setConfig(null)
      setPackages([])
      setFileName('')
      setFileVersion(v => v + 1)
      toast({ title: 'Firebase waa la keydiyey' })
    } catch (error) {
      const code = error instanceof Error ? error.message : ''
      toast({ title: 'Firebase lama keydin', description: errors[code] || 'Mar kale isku day.', variant: 'destructive' })
    } finally {
      setSaving(false)
    }
  }

  const busy = loading || saving || reading
  const invalidPackage = Boolean(config && !packages.includes(packageId.trim()))
  return (
    <Card className="rounded-2xl border-slate-200 bg-white shadow-sm">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><Bell className="h-5 w-5" /> Firebase Notifications (FCM)</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {loading ? (
          <div className="flex items-center gap-2 text-sm text-muted-foreground"><Loader2 className="h-4 w-4 animate-spin" /> Firebase xogtiisa waa la soo qaadayaa...</div>
        ) : loadError ? (
          <div className="space-y-2"><p role="alert" className="text-sm text-destructive">{loadError}</p><Button variant="outline" onClick={() => setReload(v => v + 1)}>Mar kale isku day</Button></div>
        ) : status && (
          <>
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant={status.configured ? 'default' : 'secondary'}>{status.configured ? 'Configured' : 'Not configured'}</Badge>
              <Badge variant={status.enabled ? 'default' : 'secondary'}>FCM {status.enabled ? 'ON' : 'OFF'}</Badge>
              {status.updated_at && <span className="text-xs text-muted-foreground">Updated {new Date(status.updated_at).toLocaleString()}</span>}
            </div>
            <div className="space-y-1.5">
              <Label>Firebase project</Label>
              <Input readOnly value={status.project_id} />
            </div>
            <div className="space-y-1.5">
              <Label>Android Package ID</Label>
              <Input value={packageId} onChange={e => setPackageId(e.target.value)} disabled={busy || status.configured} placeholder="com.iftin.appname" autoComplete="off" />
              {packages.length > 1 && !status.configured && <div className="flex flex-wrap gap-2">{packages.map(id => <Button key={id} type="button" size="sm" variant={id === packageId ? 'default' : 'outline'} disabled={busy} onClick={() => setPackageId(id)}>{id}</Button>)}</div>}
              {invalidPackage && <p role="alert" className="text-xs text-destructive">{errors.firebase_package_mismatch}</p>}
              <p className="text-xs text-muted-foreground">Isticmaal Package ID-ga saxda ah ee APK/AAB ama Play Store.</p>
            </div>
            <div className="space-y-1.5">
              <Label className="flex items-center gap-2"><FileJson className="h-4 w-4" /> google-services.json</Label>
              <Input key={fileVersion} type="file" accept=".json,application/json" disabled={busy} onChange={e => void readConfig(e.target.files?.[0])} />
              {fileName && <p className="text-xs text-muted-foreground">{fileName}</p>}
              {fileError && <p role="alert" className="text-xs text-destructive">{fileError}</p>}
              {status.configured && !config && !fileError && <p className="text-xs text-muted-foreground">Config hore waa keydsan yahay. File cusub looma baahna marka ON/OFF la beddelayo.</p>}
              <p className="text-xs text-muted-foreground"><a href="https://console.firebase.google.com/project/iftin-resellers-system/settings/general" target="_blank" rel="noreferrer" className="text-primary underline">Firebase Console</a> — upload Android config-ka; service account key looma baahna.</p>
            </div>
            <div className="flex items-center justify-between gap-3 rounded-lg border p-3">
              <div className="space-y-1">
                <div className="text-sm font-medium">Admin announcements</div>
                <p className="text-xs text-muted-foreground">Firebase push kaliya. Dalab iibsasho notification ah ma dirayo.</p>
              </div>
              <Switch aria-label="Enable Firebase admin announcements" checked={enabled} onCheckedChange={setEnabled} disabled={busy || (!status.configured && !config)} />
            </div>
            <Button onClick={save} disabled={busy || !packageId.trim() || (!status.configured && !config) || invalidPackage || Boolean(fileError)} className="w-full sm:w-auto">
              {saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <Save className="mr-2 h-4 w-4" />} Keydi Firebase
            </Button>
            <p className="text-xs text-muted-foreground">Config-ku wuxuu app-ka galayaa marka APK/AAB cusub la dhiso. Tijaabi app-ka ka hor intaadan FCM shidin. OneSignal si gaar ah ayaa loo maamulaa.</p>
          </>
        )}
      </CardContent>
    </Card>
  )
}
