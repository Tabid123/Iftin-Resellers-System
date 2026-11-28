import { useState } from 'react';
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { invokeEdgeFunction, supabase } from '@/integrations/supabase/client';
import { useLanguage } from '@/contexts/LanguageContext';
import { useTenant } from '@/contexts/TenantContext';
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from '@/components/ui/card';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogFooter } from '@/components/ui/dialog';
import { Loader2, Shield, UserPlus, Trash2, Mail, User, Lock, Eye, EyeOff } from 'lucide-react';
import { toast } from '@/hooks/use-toast';
import { format } from 'date-fns';
import { ADMIN_PERMISSION_KEYS, NO_ACCESS_KEY, RESTRICTED_ACCESS_KEY, serializeAdminPermissions } from '@/hooks/useAdminPermissions';

const PERMISSION_KEYS = ADMIN_PERMISSION_KEYS;
const STAFF_ACTION_KEYS = new Set(['view_unmatched', 'unmatched_resend', 'offline_registration', 'offline_manage']);
const INVITE_PERMISSION_KEYS = [
  ...PERMISSION_KEYS.filter(permission => STAFF_ACTION_KEYS.has(permission.key)),
  ...PERMISSION_KEYS.filter(permission => !STAFF_ACTION_KEYS.has(permission.key)),
];

interface AdminUser {
  user_id: string;
  role: string;
  created_at: string;
  permissions: string[];
  email?: string;
  full_name?: string;
}

export function AdminManagement() {
  const { language } = useLanguage();
  const queryClient = useQueryClient();
  const [showInvite, setShowInvite] = useState(false);
  const [inviteEmail, setInviteEmail] = useState('');
  const [invitePassword, setInvitePassword] = useState('');
  const [inviteFullName, setInviteFullName] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [invitePermissions, setInvitePermissions] = useState<string[]>([]);
  const [editingUser, setEditingUser] = useState<AdminUser | null>(null);
  const [editPermissions, setEditPermissions] = useState<string[]>([]);
  const tenantState = useTenant();
  const tenantId = tenantState.tenant?.id ?? null;

  const { data: admins, isLoading } = useQuery({
    queryKey: ['admin-users', tenantId],
    enabled: Boolean(tenantId),
    queryFn: async () => {
      if (!tenantId) throw new Error('Tenant lama helin');
      const { data: roles, error } = await supabase
        .from('tenant_members')
        .select('*')
        .eq('tenant_id', tenantId)
        .in('role', ['owner', 'admin']);
      if (error) throw error;

      // Get admin emails and names via edge function
      const adminUsers: AdminUser[] = [];
      for (const role of roles || []) {
        const { data: perms } = await supabase
          .from('admin_permissions')
          .select('permission_key')
          .eq('user_id', role.user_id)
          .eq('tenant_id', tenantId);
        
        adminUsers.push({
          user_id: role.user_id,
          role: role.role,
          created_at: role.created_at || '',
          permissions: perms?.map(p => p.permission_key) || [],
        });
      }

      // Fetch user details
      const response = await invokeEdgeFunction<{ users?: Array<{ id: string; email?: string; full_name?: string }> }>(
        'get-admin-details',
        { user_ids: adminUsers.map(a => a.user_id), tenant_id: tenantId },
      );

      if (response.error) throw response.error;
      if (response.data?.users) {
        for (const admin of adminUsers) {
          const userDetail = response.data.users.find((u: any) => u.id === admin.user_id);
          if (userDetail) {
            admin.email = userDetail.email;
            admin.full_name = userDetail.full_name;
          }
        }
      }

      return adminUsers;
    },
  });

  const inviteAdmin = useMutation({
    mutationFn: async ({ email, password, full_name, permissions }: { email: string; password: string; full_name: string; permissions: string[] }) => {
      const response = await invokeEdgeFunction<{
        error?: string;
        full_name?: string;
        email?: string;
      }>('add-admin-user', { email, password, full_name, permissions: serializeAdminPermissions(permissions), tenant_id: tenantId });

      if (response.error) throw new Error(response.error.message);
      if (response.data?.error) throw new Error(response.data.error);
      if (!response.data) throw new Error(language === 'so' ? 'Jawaabta server-ka lama helin' : 'No response from server');
      return response.data;
    },
    onSuccess: (data) => {
      queryClient.invalidateQueries({ queryKey: ['admin-users', tenantId] });
      setShowInvite(false);
      setInviteEmail('');
      setInvitePassword('');
      setInviteFullName('');
      setInvitePermissions([]);
      toast({
        title: language === 'so' ? 'Guul' : 'Success',
        description: language === 'so' 
          ? `Admin cusub lagu daray: ${data.full_name || data.email}` 
          : `New admin added: ${data.full_name || data.email}`,
      });
    },
    onError: (err: any) => {
      toast({ title: language === 'so' ? 'Khalad' : 'Error', description: err.message, variant: 'destructive' });
    },
  });

  const savePermissions = useMutation({
    mutationFn: async ({ userId, permissions }: { userId: string; permissions: string[] }) => {
      if (!tenantId) throw new Error('Tenant lama helin');
      if (!tenantId) throw new Error('Tenant lama helin');
      const { error } = await supabase.rpc('replace_tenant_staff_permissions', {
        p_tenant: tenantId, p_user: userId, p_keys: serializeAdminPermissions(permissions),
      });
      if (error) throw error;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['admin-users', tenantId] });
      setEditingUser(null);
      toast({ title: language === 'so' ? 'Guul' : 'Success', description: language === 'so' ? 'Permissions waa la kaydiyay' : 'Permissions saved' });
    },
    onError: (err: any) => {
      toast({ title: language === 'so' ? 'Khalad' : 'Error', description: err.message, variant: 'destructive' });
    },
  });

  const removeAdmin = useMutation({
    mutationFn: async (userId: string) => {
      const { error: permError } = await supabase.from('admin_permissions').delete()
        .eq('user_id', userId).eq('tenant_id', tenantId);
      if (permError) throw permError;
      const { error } = await supabase.from('tenant_members').delete()
        .eq('tenant_id', tenantId)
        .eq('user_id', userId)
        .eq('role', 'admin');
      if (error) throw error;
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['admin-users', tenantId] });
      toast({ title: language === 'so' ? 'Guul' : 'Success', description: language === 'so' ? 'Admin waa la saaray' : 'Admin removed' });
    },
  });

  const openEditPermissions = (admin: AdminUser) => {
    setEditingUser(admin);
    setEditPermissions(admin.permissions.length === 0
      ? PERMISSION_KEYS.map(p => p.key)
      : admin.permissions.filter(key => key !== NO_ACCESS_KEY && key !== RESTRICTED_ACCESS_KEY));
  };

  const togglePermission = (key: string, list: string[], setter: (v: string[]) => void) => {
    const next = new Set(list);
    if (next.delete(key)) {
      if (key === 'view_unmatched' && !next.has('manage_orders')) next.delete('unmatched_resend');
    } else {
      next.add(key);
      if (key === 'unmatched_resend' && !next.has('manage_orders')) next.add('view_unmatched');
      if (key === 'offline_manage') next.add('offline_registration');
    }
    setter([...next]);
  };

  return (
    <div className="space-y-4">
      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <div>
              <CardTitle className="flex items-center gap-2">
                <Shield className="h-5 w-5" />
                {language === 'so' ? 'Maamulka Admins' : 'Admin Management'}
              </CardTitle>
              <CardDescription>
                {language === 'so' ? 'Maaree admin-yada iyo permissions-kooda' : 'Manage admin users and their permissions'}
              </CardDescription>
            </div>
            <Button onClick={() => { setInvitePermissions([]); setShowInvite(true); }} className="gap-2">
              <UserPlus className="h-4 w-4" />
              {language === 'so' ? 'Admin Cusub' : 'Add Admin'}
            </Button>
          </div>
        </CardHeader>
        <CardContent>
          {isLoading ? (
            <div className="flex justify-center p-8"><Loader2 className="h-8 w-8 animate-spin" /></div>
          ) : (
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{language === 'so' ? 'Magaca' : 'Name'}</TableHead>
                  <TableHead>Email</TableHead>
                  <TableHead>Permissions</TableHead>
                  <TableHead>{language === 'so' ? 'Taariikhda' : 'Created'}</TableHead>
                  <TableHead></TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {admins?.map((admin, idx) => (
                  <TableRow key={admin.user_id}>
                    <TableCell className="font-medium">
                      <div className="flex items-center gap-2">
                        <div className="h-8 w-8 rounded-full bg-primary/10 flex items-center justify-center">
                          <User className="h-4 w-4 text-primary" />
                        </div>
                        <div>
                          <div className="font-medium">{admin.full_name || admin.user_id.slice(0, 8) + '...'}</div>
                          {idx === 0 && <Badge className="bg-amber-500/20 text-amber-700 text-[10px]">Super Admin</Badge>}
                        </div>
                      </div>
                    </TableCell>
                    <TableCell className="text-sm text-muted-foreground">
                      {admin.email || '-'}
                    </TableCell>
                    <TableCell>
                      <div className="flex flex-wrap gap-1">
                        {admin.permissions.length === 0 ? (
                          <Badge variant="outline" className="text-xs">
                            {language === 'so' ? 'Dhamaan (Full)' : 'Full Access'}
                          </Badge>
                        ) : admin.permissions.includes(NO_ACCESS_KEY) ? (
                          <Badge variant="destructive" className="text-xs">
                            {language === 'so' ? 'Fasax Ma Leh' : 'No Access'}
                          </Badge>
                        ) : (
                          admin.permissions.filter(p => p !== RESTRICTED_ACCESS_KEY).slice(0, 3).map(p => (
                            <Badge key={p} variant="secondary" className="text-xs">{p.replace('manage_', '').replace('view_', '')}</Badge>
                          ))
                        )}
                        {admin.permissions.filter(p => p !== RESTRICTED_ACCESS_KEY).length > 3 && (
                          <Badge variant="outline" className="text-xs">+{admin.permissions.filter(p => p !== RESTRICTED_ACCESS_KEY).length - 3}</Badge>
                        )}
                      </div>
                    </TableCell>
                    <TableCell className="text-xs text-muted-foreground">
                      {admin.created_at ? format(new Date(admin.created_at), 'dd MMM yyyy') : '-'}
                    </TableCell>
                    <TableCell>
                      <div className="flex gap-1">
                        <Button variant="ghost" size="sm" disabled={admin.role === 'owner'} onClick={() => openEditPermissions(admin)}>
                          <Shield className="h-4 w-4" />
                        </Button>
                        {admin.role !== 'owner' && (
                          <Button variant="ghost" size="sm" className="text-destructive" onClick={() => removeAdmin.mutate(admin.user_id)}>
                            <Trash2 className="h-4 w-4" />
                          </Button>
                        )}
                      </div>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </CardContent>
      </Card>

      {/* Add Admin Dialog */}
      <Dialog open={showInvite} onOpenChange={setShowInvite}>
        <DialogContent className="max-w-md max-h-[90dvh] overflow-y-auto">
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2">
              <UserPlus className="h-5 w-5" />
              {language === 'so' ? 'Shaqaale Cusub Ku Dar' : 'Add Staff Member'}
            </DialogTitle>
          </DialogHeader>
          <div className="space-y-4 py-4">
            <div className="space-y-2">
              <Label className="flex items-center gap-2">
                <User className="h-4 w-4" />
                {language === 'so' ? 'Magaca buuxa' : 'Full name'}
              </Label>
              <Input
                placeholder={language === 'so' ? 'Magaca admin-ka' : 'Admin full name'}
                value={inviteFullName}
                onChange={(e) => setInviteFullName(e.target.value)}
              />
            </div>
            <div className="space-y-2">
              <Label className="flex items-center gap-2">
                <Mail className="h-4 w-4" />
                Email
              </Label>
              <Input
                type="email"
                placeholder="admin@najax.com"
                value={inviteEmail}
                onChange={(e) => setInviteEmail(e.target.value)}
                className={inviteEmail && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(inviteEmail) ? 'border-destructive' : ''}
              />
              {inviteEmail && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(inviteEmail) && (
                <p className="text-xs text-destructive">
                  {language === 'so' ? 'Fadlan email sax ah geli (tusaale: admin@najax.com)' : 'Please enter a valid email (e.g., admin@najax.com)'}
                </p>
              )}
            </div>
            <div className="space-y-2">
              <Label className="flex items-center gap-2">
                <Lock className="h-4 w-4" />
                {language === 'so' ? 'Password' : 'Password'}
              </Label>
              <div className="relative">
                <Input
                  type={showPassword ? 'text' : 'password'}
                  placeholder={language === 'so' ? 'Ugu yaraan 6 xaraf' : 'At least 6 characters'}
                  value={invitePassword}
                  onChange={(e) => setInvitePassword(e.target.value)}
                />
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  className="absolute right-1 top-1/2 -translate-y-1/2 h-7 w-7 p-0"
                  onClick={() => setShowPassword(!showPassword)}
                >
                  {showPassword ? <EyeOff className="h-4 w-4" /> : <Eye className="h-4 w-4" />}
                </Button>
              </div>
            </div>
            <fieldset className="space-y-2 rounded-lg border p-3">
              <legend className="px-1 text-sm font-semibold">
                {language === 'so' ? 'Oggolaanshaha shaqaalaha' : 'Staff permissions'}
              </legend>
              <p className="text-xs text-muted-foreground">
                {language === 'so'
                  ? 'Dooro waxa shaqaaluhu qaban karo.'
                  : 'Choose what this staff member can access.'}
              </p>
              <div className="divide-y">
                {INVITE_PERMISSION_KEYS.map(permission => (
                  <div key={permission.key} className="flex items-center justify-between gap-3 py-2">
                    <Label htmlFor={`invite-${permission.key}`} className="text-sm">
                      {language === 'so' ? permission.labelSo : permission.label}
                    </Label>
                    <Switch
                      id={`invite-${permission.key}`}
                      checked={invitePermissions.includes(permission.key)}
                      onCheckedChange={() => togglePermission(permission.key, invitePermissions, setInvitePermissions)}
                    />
                  </div>
                ))}
              </div>
            </fieldset>
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setShowInvite(false)}>
              {language === 'so' ? 'Ka noqo' : 'Cancel'}
            </Button>
            <Button 
              onClick={() => inviteAdmin.mutate({ email: inviteEmail, password: invitePassword, full_name: inviteFullName, permissions: invitePermissions })}
              disabled={!inviteEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(inviteEmail) || !invitePassword || invitePassword.length < 6 || !inviteFullName || inviteAdmin.isPending}
            >
              {inviteAdmin.isPending && <Loader2 className="h-4 w-4 animate-spin mr-2" />}
              {language === 'so' ? 'Ku Dar' : 'Add Admin'}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* Edit Permissions Dialog */}
      <Dialog open={!!editingUser} onOpenChange={(open) => !open && setEditingUser(null)}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2">
              <Shield className="h-5 w-5" />
              {language === 'so' ? 'Permissions Badal' : 'Edit Permissions'}
              {editingUser?.full_name && <span className="text-muted-foreground font-normal">— {editingUser.full_name}</span>}
            </DialogTitle>
          </DialogHeader>
          <div className="space-y-3 py-4">
            {PERMISSION_KEYS.map(perm => (
              <div key={perm.key} className="flex items-center justify-between">
                <Label>{language === 'so' ? perm.labelSo : perm.label}</Label>
                <Switch
                  checked={editPermissions.includes(perm.key)}
                  onCheckedChange={() => togglePermission(perm.key, editPermissions, setEditPermissions)}
                />
              </div>
            ))}
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setEditingUser(null)}>
              {language === 'so' ? 'Ka noqo' : 'Cancel'}
            </Button>
            <Button onClick={() => editingUser && savePermissions.mutate({ userId: editingUser.user_id, permissions: editPermissions })}>
              {language === 'so' ? 'Kaydi' : 'Save'}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}
