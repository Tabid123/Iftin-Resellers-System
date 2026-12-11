import { useEffect, useState } from 'react';
import { supabase, getTenantId } from '@/integrations/supabase/client';
import { useConnectivity } from '@/contexts/ConnectivityContext';
import { useTenant } from '@/contexts/TenantContext';
import { flushOfflineRegistrationQueue } from '@/lib/iftinOfflineApi';
import { unpaidOfflineOrder, offlineSignature, isOrderIdConflict } from '@/lib/offlineOrderSafety';

interface QueuedOrder {
  id: string;
  data: any;
  timestamp: number;
  slug?: string;
}
const QUEUE_KEY = 'najax_queued_orders';
const running = new Set<string>();
function readQueue(): QueuedOrder[] {
  try { const value = JSON.parse(localStorage.getItem(QUEUE_KEY) || '[]'); return Array.isArray(value) ? value : []; }
  catch { return []; }
}
function writeQueue(queue: QueuedOrder[]) {
  localStorage.setItem(QUEUE_KEY, JSON.stringify(queue));
}
export const useOfflineSync = () => {
  const { isReallyOnline } = useConnectivity();
  const { tenant } = useTenant();
  const slug = tenant?.slug;
  const [queuedOrders, setQueuedOrders] = useState<QueuedOrder[]>([]);
  const refresh = () => setQueuedOrders(readQueue().filter(q => q.slug === slug || (!q.slug && !!tenant?.id && q.data?.tenant_id === tenant.id)));
  useEffect(() => { refresh(); }, [slug, tenant?.id]);
  useEffect(() => {
    if (isReallyOnline && tenant?.id && queuedOrders.length > 0) void syncQueuedOrders();
  }, [isReallyOnline, tenant?.id, queuedOrders.length]);
  useEffect(() => {
    if (isReallyOnline) void flushOfflineRegistrationQueue().catch(() => undefined);
  }, [isReallyOnline]);

  const queueOrder = (orderData: any) => {
    if (!slug) throw new Error('Workspace lama helin');
    const queue = readQueue();
    const sig = offlineSignature(orderData);
    const now = Date.now();
    const key = 'najax_last_queue_signature:' + slug;
    let last: any;
    try { last = JSON.parse(localStorage.getItem(key) || 'null'); } catch {}
    if (last?.sig === sig && now - last.ts >= 0 && now - last.ts < 3000) return last.id;
    const id = crypto.randomUUID();
    writeQueue([...queue, { id, data: unpaidOfflineOrder(orderData, id), timestamp: now, slug }]);
    localStorage.setItem(key, JSON.stringify({ sig, ts: now, id }));
    refresh();
    return id;
  };
  const syncQueuedOrders = async () => {
    const tid = tenant?.id;
    if (!slug || !tid || getTenantId() !== tid || running.has(slug)) return;
    running.add(slug);
    try {
      for (const q of readQueue()) {
        if (getTenantId() !== tid) break;
        // Old unscoped entries are retained, not replayed into a different tenant.
        if (q.slug !== slug && (q.slug || q.data?.tenant_id !== tid)) continue;
        if (q.data?.tenant_id && q.data.tenant_id !== tid) continue;
        try {
          const { error } = await supabase.from('orders').insert({
            ...unpaidOfflineOrder(q.data, q.id), tenant_id: tid,
          });
          if (!error || isOrderIdConflict(error)) writeQueue(readQueue().filter(item => item.id !== q.id));
        } catch { /* retain for retry */ }
      }
    } finally { running.delete(slug); refresh(); }
  };
  return { isOnline: isReallyOnline, queuedOrders, queueOrder, syncQueuedOrders };
};
