import { useEffect } from 'react';
import { useConnectivity } from '@/contexts/ConnectivityContext';
import { flushOfflineRegistrationQueue } from '@/lib/iftinOfflineApi';

// Offline purchases are processed by SMS on the server. Never replay local
// purchase intents as orders, including legacy queues from older app versions.
// Retain existing local data without dispatching or deleting it.
export const useOfflineSync = () => {
  const { isReallyOnline } = useConnectivity();
  useEffect(() => {
    if (isReallyOnline) void flushOfflineRegistrationQueue().catch(() => undefined);
  }, [isReallyOnline]);
  return { isOnline: isReallyOnline, queuedOrders: [], queueOrder: (_data: unknown) => '', syncQueuedOrders: async () => {} };
};
