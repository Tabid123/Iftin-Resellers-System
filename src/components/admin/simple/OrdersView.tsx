import { useSaleAmount } from '@/hooks/useSaleAmount';
import { useState, useEffect, useCallback } from 'react';
import { supabase, getTenantId } from '@/integrations/supabase/client';
import { useRealtimeRefresh } from '@/hooks/useRealtimeRefresh';
import { LazyFallback, EmptyState, SearchInput, formatPhone, formatDate, formatTime } from './shared';
import { CheckCircle, XCircle, RotateCcw, Clock, ChevronDown, CalendarDays } from 'lucide-react';
import { toast } from 'sonner';
import { ResendOrderPrompt } from './ResendOrderPrompt';
import { CompleteOrderPrompt } from './CompleteOrderPrompt';
import { calculateOrderProfit, effectiveOrderCost, isDirectFlowCode } from '@/lib/iftinProfit';
import { AdminPagination, ADMIN_PAGE_SIZE } from './AdminPagination';
import { useAdminPermissions } from '@/hooks/useAdminPermissions';
import { formatSomlinkResponse } from '@/lib/somlinkReceipt';
import { Button } from '@/components/ui/button';
import { Calendar } from '@/components/ui/calendar';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover';
import { format, isSameDay, startOfDay, subDays } from 'date-fns';
import { orderDayBounds } from '@/lib/orderDayBounds';

interface DeliveryQueueItem {
  id: string;
  order_id: string;
  ussd_code: string;
  provider_response: string | null;
  sim_slot: number | null;
  android_device_id: string | null;
  status: string;
  created_at: string;
}

interface OrderDetail {
  id: string;
  sender_phone: string;
  receiver_phone: string;
  customer_phone: string;
  package_name: string;
  data_amount: string;
  selling_price: number;
  cost_price: number | null;
  status: string;
  delivery_status: string;
  delivery_notes: string | null;
  created_at: string;
  delivered_at: string | null;
  provider_id: string;
  package_id: string;
  provider_name?: string;
  evoucher_rate?: number;
  is_direct_flow?: boolean;
  bundle_profit?: number | null;
  // All delivery queue entries for this order
  deliveries: DeliveryQueueItem[];
  device_name?: string;
  sim_number?: string;
}

const DetailRow = ({ label, value, bold }: { label: string; value: string; bold?: boolean }) => (
  <div className="flex items-start justify-between py-2 border-b border-gray-100 dark:border-gray-700 last:border-0">
    <span className="text-[11px] font-bold text-gray-600 dark:text-gray-400 min-w-[100px]">{label}</span>
    <span className={`text-[11px] text-right flex-1 ml-2 ${bold ? 'font-bold text-gray-900 dark:text-white' : 'text-gray-700 dark:text-gray-300'}`}>{value}</span>
  </div>
);

const StatusBadge = ({ status }: { status: string }) => {
  const colors = status === 'delivered' ? 'bg-green-500 text-white' :
    status === 'failed' || status === 'timeout' ? 'bg-red-500 text-white' :
    status === 'pending' ? 'bg-yellow-400 text-yellow-900' :
    status === 'processing' ? 'bg-blue-500 text-white' : 'bg-gray-400 text-white';
  const label = status === 'delivered' ? 'Successfully' : status === 'failed' ? 'Failed' :
    status === 'timeout' ? 'Timeout' : status === 'pending' ? 'Pending' :
    status === 'processing' ? 'Processing' : status;
  return <span className={`px-2 py-0.5 rounded text-[10px] font-bold ${colors}`}>{label}</span>;
};

export const OrdersView = ({ isSo }: { isSo: boolean }) => {
  const saleAmount = useSaleAmount();
  const { can, fullAccess, loadingPermissions, permissionsError } = useAdminPermissions();
  const canReadOrders = can('manage_orders');
  const canViewProfit = can('view_profit');
  const readTable = fullAccess ? 'orders' : 'admin_order_read';
  const [orders, setOrders] = useState<OrderDetail[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [selectedDate, setSelectedDate] = useState<Date>(() => startOfDay(new Date()));
  const [calendarOpen, setCalendarOpen] = useState(false);
  const [filter, setFilter] = useState<'all' | 'pending' | 'delivered' | 'failed'>('all');
  const [expandedId, setExpandedId] = useState<string | null>(null);
  const [resendItem, setResendItem] = useState<any | null>(null);
  const [completeItem, setCompleteItem] = useState<any | null>(null);
  const [page, setPage] = useState(0);
  const [totalRows, setTotalRows] = useState(0);
  const [summary, setSummary] = useState({ total: 0, pending: 0, delivered: 0, failed: 0 });

  const loadOrders = useCallback(async () => {
    if (loadingPermissions) return;
    if (permissionsError || !canReadOrders) { setOrders([]); setLoading(false); return; }
    setLoading(true);
    try {
      // Match the selected local day, not just today's orders.
      // Use these exact bounds for the page and all four summary cards.
      const { from: dayStartIso, toExclusive: dayEndIso } = orderDayBounds(selectedDate);
      const tid = getTenantId();
      const scoped = (q: any) => (tid ? q.eq('tenant_id', tid) : q);
      const from = page * ADMIN_PAGE_SIZE;
      const to = from + ADMIN_PAGE_SIZE - 1;

      let ordersQuery = scoped(
        supabase.from(readTable).select(
          'id,sender_phone,receiver_phone,customer_phone,package_name,data_amount,selling_price,cost_price,status,delivery_status,delivery_notes,created_at,delivered_at,provider_id,package_id,tenant_id' + (fullAccess ? '' : ',provider_name'),
          { count: 'exact' },
        )
      ).gte('created_at', dayStartIso).lt('created_at', dayEndIso)
       .order('created_at', { ascending: false })
       .range(from, to);

      if (filter === 'pending') ordersQuery = ordersQuery.in('delivery_status', ['pending', 'processing', 'awaiting_sms', 'verification_required']);
      else if (filter === 'delivered') ordersQuery = ordersQuery.eq('delivery_status', 'delivered');
      else if (filter === 'failed') ordersQuery = ordersQuery.in('delivery_status', ['failed', 'timeout']);

      if (search.trim()) {
        const q = search.trim();
        ordersQuery = ordersQuery.or(
          `receiver_phone.ilike.%${q}%,sender_phone.ilike.%${q}%,customer_phone.ilike.%${q}%,package_name.ilike.%${q}%`
        );
      }

      const [ordersRes, providersRes, devicesRes, packagesRes, instructionsRes, bundleRulesRes, totalRes, pendingRes, deliveredRes, failedRes] = await Promise.all([
        ordersQuery,
        scoped(supabase.from('providers_config').select('id, provider_name, evoucher_rate')),
        scoped(supabase.from('android_devices').select('device_id, device_name, sim_number, sim2_number')),
        scoped(supabase.from('data_packages_config').select('id, selling_price, cost_price, provider_id, category_id, ussd_code, is_discovery_root')),
        scoped(supabase.from('delivery_instructions').select('package_id, category_id, provider_id, code_template')),
        scoped(supabase.from('package_delivery_rules').select('source_package_id, target_package_id, delivery_count, is_active').eq('is_active', true)),
        scoped(supabase.from(readTable).select('id', { count: 'exact', head: true }).gte('created_at', dayStartIso).lt('created_at', dayEndIso)),
        scoped(supabase.from(readTable).select('id', { count: 'exact', head: true }).gte('created_at', dayStartIso).lt('created_at', dayEndIso).in('delivery_status', ['pending', 'processing', 'awaiting_sms', 'verification_required'])),
        scoped(supabase.from(readTable).select('id', { count: 'exact', head: true }).gte('created_at', dayStartIso).lt('created_at', dayEndIso).eq('delivery_status', 'delivered')),
        scoped(supabase.from(readTable).select('id', { count: 'exact', head: true }).gte('created_at', dayStartIso).lt('created_at', dayEndIso).in('delivery_status', ['failed', 'timeout'])),
      ]);

      if (ordersRes.error) throw ordersRes.error;
      setTotalRows(ordersRes.count ?? 0);
      setSummary({
        total: totalRes.count ?? 0,
        pending: pendingRes.count ?? 0,
        delivered: deliveredRes.count ?? 0,
        failed: failedRes.count ?? 0,
      });

      const orderIds = (ordersRes.data || []).map((o: any) => o.id);
      const deliveryRes = orderIds.length
        ? await scoped(
            supabase.from('delivery_queue')
              .select('id,order_id,ussd_code,provider_response,sim_slot,android_device_id,status,created_at')
              .in('order_id', orderIds)
          )
        : { data: [], error: null };

      const deliveries = (deliveryRes.data || []) as DeliveryQueueItem[];
      const providers = providersRes.data || [];
      const devices = devicesRes.data || [];
      const packages = packagesRes.data || [];
      const instructions = instructionsRes.data || [];
      const packageMap = new Map(packages.map((p: any) => [p.id, p]));
      const bundleProfitBySource = new Map<string, number>();

      for (const rule of (bundleRulesRes.data || []) as any[]) {
        const target: any = packageMap.get(rule.target_package_id);
        if (!target) continue;
        const count = Math.max(1, Number(rule.delivery_count || 1));
        const perDeliveryProfit = Number(target.selling_price || 0) - Number(target.cost_price || 0);
        bundleProfitBySource.set(
          rule.source_package_id,
          (bundleProfitBySource.get(rule.source_package_id) || 0) + (perDeliveryProfit * count),
        );
      }

      const enriched: OrderDetail[] = (ordersRes.data || []).map((o: any) => {
        const orderDeliveries = deliveries.filter(d => d.order_id === o.id);
        const firstDq = orderDeliveries[0];
        const prov = providers.find(p => p.id === o.provider_id);
        const dev = firstDq ? devices.find(d => d.device_id === firstDq.android_device_id) : null;
        const pkg: any = packageMap.get(o.package_id);
        const costPrice = canViewProfit ? effectiveOrderCost(o.cost_price, pkg?.cost_price) : null;
        const isDirectFlow = Boolean(
          pkg && (
            pkg.is_discovery_root ||
            isDirectFlowCode(pkg.ussd_code) ||
            instructions.some((ins: any) =>
              isDirectFlowCode(ins.code_template) && (
                ins.package_id ? ins.package_id === pkg.id
                  : ins.category_id ? ins.category_id === pkg.category_id
                  : ins.provider_id ? ins.provider_id === pkg.provider_id
                  : false
              ))
          )
        );
        return {
          ...o,
          cost_price: costPrice,
          provider_name: o.provider_name || prov?.provider_name || 'Unknown',
          evoucher_rate: prov?.evoucher_rate || 0,
          is_direct_flow: isDirectFlow,
          bundle_profit: bundleProfitBySource.has(o.package_id) ? bundleProfitBySource.get(o.package_id)! : null,
          deliveries: orderDeliveries,
          device_name: dev?.device_name,
          sim_number: firstDq?.sim_slot === 2 ? dev?.sim2_number : dev?.sim_number,
        };
      });

      setOrders(enriched);
    } catch (err) {
      console.error('OrdersView load error:', err);
    } finally {
      setLoading(false);
    }
  }, [filter, page, search, selectedDate, loadingPermissions, permissionsError, canReadOrders, canViewProfit, fullAccess, readTable]);
  useEffect(() => { loadOrders(); }, [loadOrders]);
  useRealtimeRefresh(loadingPermissions || !canReadOrders ? [] : ['orders', 'delivery_queue'], loadOrders, 800, { notify: true, lang: isSo ? 'so' : 'en' });
  useEffect(() => {
    if (loadingPermissions || !canReadOrders || fullAccess) return;
    const timer = setInterval(() => { void loadOrders(); }, 15000);
    return () => clearInterval(timer);
  }, [loadingPermissions, canReadOrders, fullAccess, loadOrders]);

  const filtered = orders;
  useEffect(() => { setPage(0); setExpandedId(null); }, [filter, search, selectedDate]);

  const markDelivered = async (id: string) => {
    const { data, error } = await supabase.from('orders').update({ delivery_status: 'delivered', delivered_at: new Date().toISOString(), delivery_notes: 'Manually verified - OrdersView' }).eq('id', id).select('id').maybeSingle();
    if (error || !data) { toast.error(error?.message || (isSo ? 'Dalabka lama beddelin' : 'Order was not updated')); return; }
    toast.success(isSo ? 'Waa la dhameeyay' : 'Marked as delivered');
    loadOrders();
  };

  const retryOrder = async (id: string) => {
    const order = orders.find(o => o.id === id);
    if (!order) return;
    const { data, error } = await supabase.from('orders').update({ delivery_status: 'pending', status: 'paid' }).eq('id', id).select('id').maybeSingle();
    if (error || !data) { toast.error(error?.message || (isSo ? 'Dalabka lama beddelin' : 'Order was not updated')); return; }
    toast.success(isSo ? 'Dib loo diray' : 'Retrying...');
    loadOrders();
  };

  const pendingCount = summary.pending;
  const deliveredCount = summary.delivered;
  const failedCount = summary.failed;

  return (
    <div className="space-y-3">
      {/* Summary */}
      <div className="grid grid-cols-4 gap-2">
        <button onClick={() => setFilter('all')} className={`p-2 rounded-lg text-center text-[10px] font-bold border ${filter === 'all' ? 'bg-blue-500 text-white border-blue-500' : 'bg-white dark:bg-gray-800 text-gray-600 dark:text-gray-300 border-gray-200 dark:border-gray-700'}`}>
          <div className="text-lg">{summary.total}</div>
          Wadarta
        </button>
        <button onClick={() => setFilter('pending')} className={`p-2 rounded-lg text-center text-[10px] font-bold border ${filter === 'pending' ? 'bg-yellow-500 text-white border-yellow-500' : 'bg-white dark:bg-gray-800 text-gray-600 dark:text-gray-300 border-gray-200 dark:border-gray-700'}`}>
          <div className="text-lg">{pendingCount}</div>
          Sugaya
        </button>
        <button onClick={() => setFilter('delivered')} className={`p-2 rounded-lg text-center text-[10px] font-bold border ${filter === 'delivered' ? 'bg-green-500 text-white border-green-500' : 'bg-white dark:bg-gray-800 text-gray-600 dark:text-gray-300 border-gray-200 dark:border-gray-700'}`}>
          <div className="text-lg">{deliveredCount}</div>
          Guul
        </button>
        <button onClick={() => setFilter('failed')} className={`p-2 rounded-lg text-center text-[10px] font-bold border ${filter === 'failed' ? 'bg-red-500 text-white border-red-500' : 'bg-white dark:bg-gray-800 text-gray-600 dark:text-gray-300 border-gray-200 dark:border-gray-700'}`}>
          <div className="text-lg">{failedCount}</div>
          Fashil
        </button>
      </div>

      <SearchInput value={search} onChange={setSearch} placeholder={isSo ? 'Raadi lambarka...' : 'Search phone...'} />

      {/* Date picker filters both results and counts; defaults to today's orders. */}
      <div className="flex items-center gap-2 flex-wrap" role="group" aria-label={isSo ? 'Taariikhda dalabyada' : 'Order date filter'}>
        <Popover open={calendarOpen} onOpenChange={setCalendarOpen}>
          <PopoverTrigger asChild>
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="h-9 gap-2 rounded-lg bg-white dark:bg-gray-800 text-xs font-medium"
              aria-label={isSo ? 'Dooro taariikhda dalabyada' : 'Choose order date'}
            >
              <CalendarDays className="h-4 w-4 text-blue-500" />
              {format(selectedDate, 'dd MMM yyyy')}
              <ChevronDown className="h-3.5 w-3.5 text-muted-foreground" />
            </Button>
          </PopoverTrigger>
          <PopoverContent
            align="start"
            side="bottom"
            className="z-[60] w-auto max-w-[calc(100vw-2rem)] p-2 bg-background"
          >
            <Calendar
              mode="single"
              selected={selectedDate}
              onSelect={(date) => {
                if (date) {
                  setSelectedDate(startOfDay(date));
                  setPage(0);
                  setExpandedId(null);
                  setCalendarOpen(false);
                }
              }}
              disabled={{ after: new Date() }}
              initialFocus
              className="pointer-events-auto"
            />
          </PopoverContent>
        </Popover>
        <Button
          type="button"
          variant={isSameDay(selectedDate, new Date()) ? 'default' : 'outline'}
          size="sm"
          className="h-9 rounded-lg px-3 text-xs"
          onClick={() => { setSelectedDate(startOfDay(new Date())); setPage(0); setExpandedId(null); }}
        >
          {isSo ? 'Maanta' : 'Today'}
        </Button>
        <Button
          type="button"
          variant={isSameDay(selectedDate, subDays(new Date(), 1)) ? 'default' : 'outline'}
          size="sm"
          className="h-9 rounded-lg px-3 text-xs"
          onClick={() => { setSelectedDate(startOfDay(subDays(new Date(), 1))); setPage(0); setExpandedId(null); }}
        >
          {isSo ? 'Shalay' : 'Yesterday'}
        </Button>
      </div>

      {loading ? <LazyFallback /> : filtered.length === 0 ? <EmptyState message={isSo ? 'Wax dalab ah lama helin' : 'No orders found'} /> : (
        <div className="space-y-3">
          {/* Table header - Dire System style */}
          <div className="bg-blue-500 text-white px-3 py-2 rounded-t-lg grid grid-cols-3 text-[10px] font-bold">
            <span>Sender</span>
            <span className="text-center">Recharge</span>
            <span className="text-right">Price</span>
          </div>

          {filtered.map((order, idx) => {
            const profit = order.bundle_profit != null
              ? Number(order.bundle_profit)
              : calculateOrderProfit(order.selling_price, Number(order.cost_price ?? 0), order.evoucher_rate || 0, Boolean(order.is_direct_flow));
            const displayStatus = order.delivery_status || order.status;
            const isExpanded = expandedId === order.id;
            
            return (
              <div key={order.id} className="bg-white dark:bg-gray-800 rounded-lg shadow-sm border border-gray-200 dark:border-gray-700 overflow-hidden">
                {/* Collapsed row - tap to expand */}
                <button
                  onClick={() => setExpandedId(isExpanded ? null : order.id)}
                  className="w-full grid grid-cols-3 items-center px-3 py-2.5 text-left active:bg-gray-50 dark:active:bg-gray-750"
                >
                  <div className="flex items-center gap-1">
                    <span className={`w-2 h-2 rounded-full flex-shrink-0 ${displayStatus === 'delivered' ? 'bg-green-500' : displayStatus === 'failed' || displayStatus === 'timeout' ? 'bg-red-500' : 'bg-yellow-400'}`} />
                    <span className="text-[11px] font-medium text-gray-800 dark:text-white truncate">{formatPhone(order.sender_phone || order.customer_phone)}</span>
                  </div>
                  <span className="text-[11px] text-center font-medium text-gray-800 dark:text-white">{formatPhone(order.receiver_phone)}</span>
                  <div className="flex items-center justify-end gap-1">
                    <span className="text-[11px] font-bold text-blue-600 dark:text-blue-400">{saleAmount(order.selling_price)}</span>
                    <ChevronDown className={`w-3.5 h-3.5 text-gray-400 transition-transform ${isExpanded ? 'rotate-180' : ''}`} />
                  </div>
                </button>

                {/* Expanded details */}
                {isExpanded && (
                  <>
                    <div className="px-3 border-t border-gray-100 dark:border-gray-700">
                      <DetailRow label="Business" value={order.provider_name || 'N/A'} />
                      {order.sim_number && <DetailRow label="AccNo" value={`SIM_${order.sim_number}`} />}
                      {can('view_profit') && <DetailRow label="Data" value={`${Number(order.cost_price || 0).toFixed(2)}`} />}
                      <DetailRow label="Network" value={order.package_name} bold />
                      {can('view_profit') && <DetailRow label="Profit" value={`${profit < 0.01 && profit > 0 ? profit.toFixed(3) : profit.toFixed(2)}`} bold />}
                      {order.device_name && <DetailRow label="Device" value={order.device_name} />}
                      {order.sim_number && <DetailRow label="SimNO" value={order.sim_number} />}
                      <div className="flex items-start justify-between py-2 border-b border-gray-100 dark:border-gray-700">
                        <span className="text-[11px] font-bold text-gray-600 dark:text-gray-400">Status</span>
                        <StatusBadge status={displayStatus} />
                      </div>
                      <DetailRow label="Process Time" value={order.delivered_at ? `${formatTime(order.delivered_at)} ${formatDate(order.delivered_at)}` : '—'} />
                      
                      {/* Show ALL delivery SMS responses */}
                      {order.deliveries.length > 0 && (
                        <div className="py-2 border-b border-gray-100 dark:border-gray-700">
                          <span className="text-[11px] font-bold text-gray-600 dark:text-gray-400">
                            📩 SMS ({order.deliveries.length})
                          </span>
                          <div className="space-y-1.5 mt-1">
                            {order.deliveries.map((dq) => (
                              <div key={dq.id} className={`p-2 rounded border text-[10px] whitespace-pre-wrap ${
                                dq.status === 'completed' ? 'bg-green-50 dark:bg-green-900/20 border-green-200 dark:border-green-800 text-gray-700 dark:text-gray-300' :
                                dq.status === 'failed' || dq.status === 'timeout' ? 'bg-red-50 dark:bg-red-900/20 border-red-200 dark:border-red-800 text-gray-700 dark:text-gray-300' :
                                'bg-yellow-50 dark:bg-yellow-900/20 border-yellow-200 dark:border-yellow-800 text-gray-700 dark:text-gray-300'
                              }`}>
                                <div className="flex justify-between items-center mb-1">
                                  <span className="font-bold text-gray-500">USSD: {dq.ussd_code}</span>
                                  <span className={`px-1.5 py-0.5 rounded text-[8px] font-bold ${
                                    dq.status === 'completed' ? 'bg-green-500 text-white' :
                                    dq.status === 'failed' || dq.status === 'timeout' ? 'bg-red-500 text-white' :
                                    'bg-yellow-400 text-yellow-900'
                                  }`}>{dq.status}</span>
                                </div>
                                {dq.ussd_code?.startsWith('API:SOMLINK:') ? (
                                  <span>{formatSomlinkResponse(
                                    dq.provider_response,
                                    dq.status,
                                    formatPhone(order.receiver_phone),
                                    can('view_profit'),
                                    isSo,
                                  )}</span>
                                ) : dq.provider_response ? (
                                  <span>"{dq.provider_response}"</span>
                                ) : (
                                  <span className="italic text-gray-400">Jawaab lama helin</span>
                                )}
                              </div>
                            ))}
                          </div>
                        </div>
                      )}

                      <DetailRow label="Create Time" value={`${formatTime(order.created_at)} ${formatDate(order.created_at)}`} />
                      <DetailRow label="ID" value={order.id.slice(0, 8)} />
                    </div>

                    <div className="px-3 py-2 border-t border-gray-100 dark:border-gray-700 flex gap-2 flex-wrap">
                      {displayStatus === 'pending' && (
                        <button onClick={() => markDelivered(order.id)} className="flex items-center gap-1 px-2 py-1 bg-green-500 text-white rounded text-[10px] font-bold">
                          <CheckCircle className="w-3 h-3" /> Dhamee
                        </button>
                      )}
                      {['awaiting_sms', 'verification_required'].includes(displayStatus) && (
                        <button onClick={() => setCompleteItem(order)} className="flex items-center gap-1 px-2 py-1 bg-green-600 text-white rounded text-[10px] font-bold">
                          <CheckCircle className="w-3 h-3" /> Dhammee
                        </button>
                      )}
                      <button onClick={() => setResendItem(order)} className="flex items-center gap-1 px-2 py-1 bg-purple-600 text-white rounded text-[10px] font-bold">
                        <RotateCcw className="w-3 h-3" /> {isSo ? 'Dib u dir' : 'Resend'}
                      </button>
                      {(displayStatus === 'failed' || displayStatus === 'timeout') && (
                        <button onClick={() => retryOrder(order.id)} className="flex items-center gap-1 px-2 py-1 bg-orange-500 text-white rounded text-[10px] font-bold">
                          <RotateCcw className="w-3 h-3" /> {isSo ? 'Isku day mar kale' : 'Retry'}
                        </button>
                      )}
                    </div>
                  </>
                )}
              </div>
            );
          })}
        </div>
      )}

      <AdminPagination page={page} total={totalRows} pageSize={ADMIN_PAGE_SIZE} onPageChange={setPage} isSo={isSo} />

      {resendItem && (
        <ResendOrderPrompt
          order={resendItem}
          isSo={isSo}
          onClose={() => setResendItem(null)}
          onDone={loadOrders}
        />
      )}

      {completeItem && (
        <CompleteOrderPrompt
          order={completeItem}
          isSo={isSo}
          onClose={() => setCompleteItem(null)}
          onDone={loadOrders}
        />
      )}
    </div>
  );
};
