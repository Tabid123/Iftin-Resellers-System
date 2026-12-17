// Prefix-yada telefoonka ee shirkad kasta (network) iyo habka lacag bixinta.
// Waa isticmaalka keliya ee validation-ka lambarada — mid walba prefix-yadiisa.

const NETWORK_PREFIXES: Array<{ match: string[]; prefixes: string[] }> = [
  { match: ['hormuud', 'evc', 'evcplus', 'evc plus'], prefixes: ['61', '77'] },
  { match: ['somtel', 'edahab', 'e-dahab', 'e dahab'], prefixes: ['62'] },
  { match: ['somnet', 'jeeb'], prefixes: ['68'] },
  { match: ['somlink'], prefixes: ['64'] },
  { match: ['amtel'], prefixes: ['71'] },
  { match: ['telesom', 'zaad'], prefixes: ['63'] },
  { match: ['golis', 'sahal'], prefixes: ['90', '85'] },
  { match: ['nationlink', 'nation link'], prefixes: ['67', '69'] },
];

/** Prefix-yada la aqbalayo ee magaca la bixiyay. Madhan = lama garanayo. */
export function getAllowedPrefixes(name?: string | null, dbPrefix?: string | null): string[] {
  // Somlink receiver numbers start with 64 for every tenant. A stale tenant
  // prefix setting must not re-enable 63/65 when validating Somlink.
  if (String(name ?? '').toLowerCase().includes('somlink')) return ['64'];

  // 1) Prefix-ka admin-ka dejiyay (waxa laga yaabaa inuu badan yahay: "61,77")
  const fromDb = String(dbPrefix ?? '')
    .split(/[^0-9]+/)
    .map((p) => p.trim())
    .filter((p) => p.length >= 2);
  if (fromDb.length) return Array.from(new Set(fromDb));

  const lower = String(name ?? '').toLowerCase().trim();
  if (!lower) return [];
  for (const entry of NETWORK_PREFIXES) {
    if (entry.match.some((m) => lower.includes(m))) return entry.prefixes;
  }
  return [];
}

/** Ma bilaabmaa lambarku mid ka mid ah prefix-yada la aqbalayo? */
export function matchesAllowedPrefix(value: string, allowed: string[]): boolean {
  if (!allowed.length) return true; // lama garanayo → ha joojin
  return allowed.some((p) => value.startsWith(p));
}

/** Qoraalka la tusayo isticmaalaha: "61 ama 77" */
export function formatPrefixes(allowed: string[]): string {
  return allowed.join(' ama ');
}

/** Payment sender prefixes are tenant-specific, unlike fixed receiver network rules. */
export function getPaymentSenderPrefixes(name?: string | null, dbPrefix?: string | null): string[] {
  // EVC Plus supports both Hormuud ranges for every tenant. Older tenant
  // settings often contain just 61 (or 77); neither may narrow this wallet.
  // Do not modify the configured USSD prefix or other wallet rules.
  const providerKey = String(name ?? '').toLowerCase().replace(/[^a-z0-9]/g, '');
  if (['hormuud', 'evc', 'evcplus'].includes(providerKey)) return ['61', '77'];

  const raw = String(dbPrefix ?? '').trim();
  if (/^\d{2}(?:[\s,]+\d{2})*$/.test(raw)) return Array.from(new Set(raw.split(/[\s,]+/)));
  return getAllowedPrefixes(name);
}
