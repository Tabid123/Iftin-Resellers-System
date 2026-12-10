import { useEffect } from 'react';
import { supabase } from '@/integrations/supabase/client';
import { useConnectivity } from '@/contexts/ConnectivityContext';
import { flushOfflineRegistrationQueue } from '@/lib/iftinOfflineApi';
import {
  addOfflineCheckoutAttempt, checkoutRpcArgs, offlineCheckoutKey,
  type OfflineCheckoutAttempt, type OfflineCheckoutInput,
} from '@/lib/offlineCheckoutAttempt';

const syncing = new Set<string>();
function readQueue(key: string): OfflineCheckoutAttempt[] {
  const raw = localStorage.getItem(key);
  if (!raw) return [];
  const data = JSON.parse(raw);
  if (!Array.isArray(data)) throw new Error('Safkii lacagta lama akhrin karo.');
  return data;
}

export function useOfflineSync(tenantId?: string | null, autoSync = true) {
  const { isReallyOnline } = useConnectivity();
  function queueOrder(data: OfflineCheckoutInput) {
    const key = offlineCheckoutKey(tenantId ?? '');
    const result = addOfflineCheckoutAttempt(readQueue(key), data, Date.now(), () => crypto.randomUUID());
    if (result.created) localStorage.setItem(key, JSON.stringify(result.queue));
    return { id: result.attempt.id, created: result.created };
  }

  useEffect(() => {
    if (!autoSync || !isReallyOnline || !tenantId) return;
    const tid = tenantId;
    void flushOfflineRegistrationQueue().catch(() => undefined);
    async function sync() {
      const key = offlineCheckoutKey(tid);
      if (syncing.has(key)) return;
      syncing.add(key);
      try {
        for (const attempt of readQueue(key)) {
          const { error, data } = await (supabase as any).rpc(
            'record_offline_checkout_attempt', checkoutRpcArgs(tid, attempt),
          );
          if (!error && data === attempt.id) {
            // Re-read storage so attempts added during the request are not lost.
            localStorage.setItem(key, JSON.stringify(readQueue(key).filter(row => row.id !== attempt.id)));
          }
        }
      } catch (error) {
        console.warn('[checkout] Offline payment attempts could not be synced', error);
      } finally {
        syncing.delete(key);
      }
    }
    void sync();
    const timer = window.setInterval(() => void sync(), 15000);
    return () => window.clearInterval(timer);
  }, [autoSync, isReallyOnline, tenantId]);

  return { isOnline: isReallyOnline, queueOrder };
}
