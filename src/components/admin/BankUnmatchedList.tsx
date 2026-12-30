import { useCallback, useEffect, useState } from 'react';
import { Landmark, Loader2, RefreshCw } from 'lucide-react';
import { supabase, platformSupabase } from '@/integrations/supabase/client';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  bankUnmatchedReason,
  customerDetail,
  parseBankUnmatched,
  type BankUnmatchedReceipt,
} from '@/lib/bankUnmatched';

const PAGE_SIZE = 50;

/** Lacagaha bankiga ee aan dalab loo helin: faahfaahin maran ama lambar qaldan. */
export function BankUnmatchedList({ platform = false, start = null }: { platform?: boolean; start?: string | null }) {
  const [rows, setRows] = useState<BankUnmatchedReceipt[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    const client = platform ? platformSupabase : supabase;
    const args: { p_limit: number; p_offset: number; p_platform: boolean; p_start?: string } = {
      p_limit: PAGE_SIZE,
      p_offset: page * PAGE_SIZE,
      p_platform: platform,
    };
    if (start) args.p_start = start;
    const { data, error } = await client.rpc('list_unmatched_bank_receipts', args);
    if (error) {
      setFailed(true);
    } else {
      const parsed = parseBankUnmatched(data);
      setRows(parsed.receipts);
      setTotal(parsed.total);
      setFailed(false);
    }
    setLoading(false);
  }, [platform, start, page]);

  useEffect(() => { void load(); }, [load]);
  useEffect(() => { setPage(0); }, [start]);

  const pages = Math.ceil(total / PAGE_SIZE);

  return (
    <div className="rounded-xl border bg-card">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b p-4">
        <div className="flex min-w-0 items-center gap-2">
          <Landmark className="h-4 w-4 shrink-0 text-muted-foreground" />
          <h2 className="truncate text-base font-semibold">Bank · Unmatched ({failed ? '—' : total})</h2>
        </div>
        <Button size="sm" variant="outline" onClick={() => void load()} disabled={loading}>
          <RefreshCw className={`mr-1 h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
          Cusboonaysii
        </Button>
      </div>
      {failed ? (
        <p role="alert" className="p-4 text-sm text-destructive">Lacagaha bankiga lama soo qaadi karin. Mar kale isku day.</p>
      ) : loading && rows.length === 0 ? (
        <div className="flex justify-center p-6"><Loader2 className="h-6 w-6 animate-spin" /></div>
      ) : rows.length === 0 ? (
        <p className="p-6 text-center text-sm text-muted-foreground">Ma jiro lacag bank oo unmatched ah muddadan</p>
      ) : (
        <ul className="divide-y">
          {rows.map((r) => (
            <li key={r.id} className="space-y-1.5 p-4 text-sm">
              <div className="grid grid-cols-[minmax(0,1fr)_auto] items-start gap-2">
                <div className="flex min-w-0 flex-wrap items-center gap-2">
                  <Badge variant="outline">Bank</Badge>
                  {r.app && <span className="truncate font-medium">{r.app}</span>}
                  <span className="font-mono">{r.sender_phone ?? 'Diraha lama yaqaan'}</span>
                </div>
                <span className="shrink-0 font-semibold">${Number(r.amount ?? 0).toFixed(2)}</span>
              </div>
              <p className="break-words">
                <span className="text-muted-foreground">Faahfaahin: </span>
                {customerDetail(r.narration) || <em className="text-muted-foreground">waxba laguma qorin</em>}
              </p>
              <p className="text-xs font-medium text-destructive">{bankUnmatchedReason(r.reason)}</p>
              <p className="text-xs text-muted-foreground">
                Tix: <span className="font-mono">{r.tran_no}</span> · Koonto: <span className="font-mono">{r.account ?? '—'}</span> · {new Date(r.created_at).toLocaleString('en-GB', { timeZone: 'Africa/Mogadishu' })}
              </p>
            </li>
          ))}
        </ul>
      )}
      {pages > 1 && (
        <div className="flex items-center justify-between gap-2 border-t p-3 text-sm">
          <Button size="sm" variant="outline" disabled={page === 0 || loading} onClick={() => setPage(page - 1)}>Hore</Button>
          <span className="text-muted-foreground">{page + 1} / {pages}</span>
          <Button size="sm" variant="outline" disabled={page + 1 >= pages || loading} onClick={() => setPage(page + 1)}>Xiga</Button>
        </div>
      )}
    </div>
  );
}

export default BankUnmatchedList;
