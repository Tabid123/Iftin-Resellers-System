export const AYAAN_NOTICE_MS = 10_000;
const DAY = 86_400_000;
const HOUR = 3_600_000;

export function ecommerceExpiryNotice(slug: string | undefined, remainingMs: number, enabled: boolean) {
  if (!enabled || !Number.isFinite(remainingMs) || remainingMs <= 0 ||
      remainingMs > (slug === 'ayaan' ? 5 : 3) * DAY) return null;
  const days = Math.floor(remainingMs / DAY);
  const hours = Math.floor((remainingMs % DAY) / HOUR);
  const parts: string[] = [];
  if (days) parts.push(`${days} ${days === 1 ? 'maalin' : 'maalmood'}`);
  if (hours) parts.push(`${hours} ${hours === 1 ? 'saac' : 'saacadood'}`);
  return { days: Math.ceil(remainingMs / DAY), remainingLabel: parts.join(' iyo ') || 'wax ka yar hal saac' };
}
