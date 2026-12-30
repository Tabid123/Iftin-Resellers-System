export type BankUnmatchedReceipt = {
  id: string;
  app: string | null;
  account: string | null;
  tran_no: string;
  created_at: string;
  sender_phone: string | null;
  receiver_phone: string | null;
  amount: string | null;
  narration: string | null;
  reason: string | null;
};

/** Qoraalka uu bankigu ku duubo faahfaahinta macmiilka: "#EX:1#<faahfaahin>#By: <diraha> #REF:<tix>". */
export function customerDetail(narration: string | null): string {
  const text = String(narration ?? '');
  const inner = text.match(/^#EX:[^#]*#(.*)#\s*By\s*:/i);
  return (inner?.[1] ?? text).trim();
}

export function bankUnmatchedReason(reason: string | null): string {
  if (!reason) return 'Dalab la mid ah lama helin';
  if (reason.includes('ambiguous_or_missing_receiver')) {
    return 'Faahfaahinta waa maran tahay ama kuma jiro hal lambar oo sax ah';
  }
  if (reason.includes('invalid_narration')) return 'Faahfaahinta bankiga lama akhriyi karo';
  if (reason.startsWith('Gateway receipt')) return 'Lacagta waa la helay, dalab la mid ah lama helin';
  return reason;
}

export function parseBankUnmatched(data: unknown): { total: number; receipts: BankUnmatchedReceipt[] } {
  const body = (data ?? {}) as { total?: unknown; receipts?: unknown };
  return {
    total: Number(body.total ?? 0) || 0,
    receipts: Array.isArray(body.receipts) ? (body.receipts as BankUnmatchedReceipt[]) : [],
  };
}
