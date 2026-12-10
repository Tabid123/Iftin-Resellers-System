import type { TenantBranding } from './tenantBranding.server';

// Only public PWA branding, bounded by slug and lifetime. Never use this
// cache to authorize requests or resolve tenant membership.
export function createPwaBrandingCache(
  lookup: (slug: string) => Promise<TenantBranding | null>,
  now = Date.now,
) {
  const cache = new Map<string, { value: TenantBranding; at: number }>();
  const pending = new Map<string, Promise<TenantBranding | null>>();
  const freshMs = 60_000;
  const staleMs = 24 * 60 * 60_000;
  return async (slug: string): Promise<TenantBranding | null> => {
    if (!/^[a-z0-9-]{1,60}$/.test(slug)) return null;
    const previous = cache.get(slug);
    if (previous && now() - previous.at < freshMs) return previous.value;
    const existing = pending.get(slug);
    if (existing) return existing;
    const request = (async () => {
      try {
        const value = await lookup(slug);
        if (value?.slug === slug && value.name.trim()) {
          cache.delete(slug);
          cache.set(slug, { value, at: now() });
          if (cache.size > 128) cache.delete(cache.keys().next().value!);
          return value;
        }
      } catch { /* upstream failure: retain last known public branding */ }
      return previous && now() - previous.at <= staleMs ? previous.value : null;
    })();
    pending.set(slug, request);
    try { return await request; }
    finally { pending.delete(slug); }
  };
}

export function pwaBrandingUnavailable(): Response {
  return new Response(null, {
    status: 503,
    headers: { 'Cache-Control': 'no-store', 'Retry-After': '60', 'Access-Control-Allow-Origin': '*' },
  });
}
