import { useEffect, useState } from 'react';
import { getTenantId, supabase } from '@/integrations/supabase/client';
import { useTenant } from '@/contexts/TenantContext';
import { useConnectivity } from '@/contexts/ConnectivityContext';
import { flushOfflineRegistrationQueue } from '@/lib/iftinOfflineApi';
import { unpaidOfflineIntent, offlineIntentSignature } from '@/lib/offlineOrderSafety';

interface QueuedOrder {
  id: string;
  data: any;
  timestamp: number;
}

// Do not replay the old unscoped 'najax_queued_orders' queue into whichever
// tenant happens to be open. Preserve it locally for review, not delivery.
const QUEUE_KEY = 'najax_queued_orders:tenant:';
const inFlight = new Set<string>();
function readQueue(key: string): QueuedOrder[] {
  try {
    const value = JSON.parse(localStorage.getItem(key) || '[]');
    return Array.isArray(value) ? value : [];
  } catch { return []; }
}

export const useOfflineSync = () => {
  const { isReallyOnline } = useConnectivity();
  const { tenant } = useTenant();
  const tenantId = tenant?.id ?? null;
  const key = tenantId ? QUEUE_KEY + tenantId : null;
  const [queuedOrders, setQueuedOrders] = useState<QueuedOrder[]>([]);
  useEffect(() => {
    setQueuedOrders(key ? readQueue(key) : []);
  }, [key]);

  useEffect(() => {
    if (!isReallyOnline || !key) return;
    void syncQueuedOrders();
  }, [isReallyOnline, key]);

  useEffect(() => {
    if (!isReallyOnline) return;
    void flushOfflineRegistrationQueue().catch(() => undefined);
  }, [isReallyOnline]);

  const queueOrder = (orderData: any) => {
    if (!key || !tenantId || getTenantId() !== tenantId) throw new Error('Tenant not ready');
    const id = crypto.randomUUID();
    const data = unpaidOfflineIntent(orderData, tenantId, id);
    if (!data) throw new Error('Invalid offline payment intent');
    const queue = readQueue(key);
    const signature = offlineIntentSignature(data);
    const now = Date.now();
    const recentKey = key + ':last';
    let recent: any = null;
    try { recent = JSON.parse(localStorage.getItem(recentKey) || 'null'); } catch {}
    // Same short-window guard as Iftin Internet; later purchases still allowed.
    if (recent?.signature === signature && now - Number(recent.timestamp) < 3000 &&
        now >= Number(recent.timestamp)) return String(recent.id);
    const entry = { id, data, timestamp: now };
    const next = [...queue, entry];
    localStorage.setItem(key, JSON.stringify(next));
    localStorage.setItem(recentKey, JSON.stringify({ id, signature, timestamp: now }));
    setQueuedOrders(next);
    if (isReallyOnline) void syncQueuedOrders();
    return id;
  };

  async function syncQueuedOrders() {
    if (!tenantId || !key || !isReallyOnline || getTenantId() !== tenantId || inFlight.has(key)) return;
    inFlight.add(key);
    try {
      for (const entry of readQueue(key)) {
        if (getTenantId() !== tenantId) break;
        const data = unpaidOfflineIntent(entry.data, tenantId, entry.id);
        if (!data || entry.data?.tenant_id !== tenantId) continue;
        const { error } = await supabase.from('orders').insert(data);
        // A lost response may leave a successfully inserted row. Retry using
        // the original UUID; only a duplicate primary key is a known replay.
        if (error && !(error.code === '23505' && error.message?.includes('orders_pkey'))) break;
        const remaining = readQueue(key).filter(item => item.id !== entry.id);
        localStorage.setItem(key, JSON.stringify(remaining));
      }
    } catch { /* retain queue for next connectivity recovery */ }
    finally {
      inFlight.delete(key);
      if (getTenantId() === tenantId) setQueuedOrders(readQueue(key));
    }
  }
  return { isOnline: isReallyOnline, queuedOrders, queueOrder, syncQueuedOrders };
};
