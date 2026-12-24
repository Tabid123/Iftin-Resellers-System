import React, { useEffect, useRef, useState } from 'react';
import { supabase } from '@/integrations/supabase/client';
import { useTenant } from '@/contexts/TenantContext';
import { onStorefront } from '@/lib/storefrontEvents';
import { activeWorkspaceId, workspaceStorage } from '@/lib/workspaceKeys';
import { tenantOfflineBootstrap } from '@/generated/tenantOfflineBootstrap';
import { bannerCacheKey, cacheBannerImage, readCachedBannerImage } from '@/lib/bannerImageCache';
import { IFTIN_LOGO_BANNER_ID, IFTIN_LOGO_BANNER_IMAGE, IFTIN_LOGO_BANNER_URL } from '@/lib/iftinLogoBanner';

interface Banner {
  id: string;
  banner_image: string;
  alt_text: string | null;
  display_order: number;
  media_type?: string;
  video_duration?: number | null;
  rotation_interval?: number | null;
}

const IFTIN_BANNER: Banner = {
  id: IFTIN_LOGO_BANNER_ID,
  banner_image: IFTIN_LOGO_BANNER_IMAGE,
  alt_text: 'Iftin Digital Solutions',
  display_order: Number.MAX_SAFE_INTEGER,
  media_type: 'image',
  rotation_interval: 5,
};
// Every reseller gets the Iftin logo as one of their banners, injected here
// rather than stored per tenant, so new and existing resellers both see it.
// Super Admin per-tenant toggle (tenants.show_iftin_banner, default ON).
// showIftin is null until the RPC answer is known: the Iftin banner must
// NEVER render before that, otherwise a tenant with the toggle OFF sees it
// flash on screen and then disappear. Only a confirmed `true` adds it;
// unknown / OFF / RPC error all keep it hidden.
const withIftinBanner = (items: Banner[], showIftin: boolean | null = null): Banner[] =>
  showIftin !== true
    ? items.filter((b) => b.id !== IFTIN_LOGO_BANNER_ID)
    : items.some((b) => b.id === IFTIN_LOGO_BANNER_ID) ? items : [...items, IFTIN_BANNER];

const BANNER_RESOURCE = 'offline_banners';
const IFTIN_FLAG_RESOURCE = 'iftin_banner_flag';

// Last confirmed toggle for this workspace, persisted so a refresh knows
// OFF/ON on the very first frame instead of waiting for the RPC (during
// which an unresolved-tenant RPC used to answer true and flash the banner
// for OFF tenants). Unknown (never confirmed) stays hidden until the RPC.
function readCachedIftinFlag(workspaceId: string | null): boolean | null {
  if (!workspaceId) return null;
  const v = workspaceStorage.get(IFTIN_FLAG_RESOURCE, workspaceId);
  return v === '1' ? true : v === '0' ? false : null;
}
const BANNER_AT_RESOURCE = 'offline_banners_at';

function readBannerCache(workspaceId: string | null): Banner[] {
  if (!workspaceId) return [];
  const parsed = workspaceStorage.getJson<Banner[]>(BANNER_RESOURCE, [], workspaceId);
  return Array.isArray(parsed) ? parsed : [];
}


function packagedBannerFor(item: Banner | null | undefined): string | null {
  if (!item) return null;
  const packaged = (tenantOfflineBootstrap as any)?.banners;
  if (!Array.isArray(packaged)) return null;

  const exact = packaged.find((banner: any) => String(banner?.id || '') === String(item.id || ''));
  if (exact?.banner_image) return String(exact.banner_image);

  const byOrder = packaged.find(
    (banner: any) =>
      banner?.media_type !== 'video' &&
      Number(banner?.display_order ?? -1) === Number(item.display_order ?? -2),
  );
  return byOrder?.banner_image ? String(byOrder.banner_image) : null;
}

const RotatingBanner = () => {
  const tenantState = useTenant();
  const tenant = tenantState.status === 'ready' || tenantState.status === 'suspended'
    ? tenantState.tenant
    : null;
  const workspaceId = tenant?.id ?? null;

  const [showIftin, setShowIftin] = useState<boolean | null>(() => readCachedIftinFlag(workspaceId));
  const [banners, setBanners] = useState<Banner[]>(() =>
    withIftinBanner(readBannerCache(workspaceId), readCachedIftinFlag(workspaceId)));
  const [currentBanner, setCurrentBanner] = useState(0);
  const [isLoading, setIsLoading] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const initialCachedBanner = readBannerCache(workspaceId).find((banner) => banner.media_type !== 'video')?.banner_image ?? null;
  const [bannerReady, setBannerReady] = useState(Boolean(initialCachedBanner));
  const [lastGoodImage, setLastGoodImage] = useState<string | null>(initialCachedBanner);
  const [offlineImage, setOfflineImage] = useState<string | null>(null);
  const [cacheCheckedFor, setCacheCheckedFor] = useState<string | null>(null);
  const videoRef = useRef<HTMLVideoElement>(null);

  useEffect(() => onStorefront('banners-changed', () => setReloadKey((n) => n + 1)), []);

  // Known toggle for this mount: reloads (visibility/online) must not drop
  // a confirmed-ON banner and re-add it seconds later (visible flicker),
  // and a confirmed OFF must stay OFF. Only the first load is unknown.
  const showIftinRef = useRef<boolean | null>(readCachedIftinFlag(workspaceId));

  useEffect(() => {
    if (!workspaceId) return;

    const cached = readBannerCache(workspaceId);
    setBanners(withIftinBanner(cached, showIftinRef.current));
    setIsLoading(false);

    let cancelled = false;
    const applyFlag = (show: boolean) => {
      if (cancelled || activeWorkspaceId() !== workspaceId) return;
      const firstConfirm = showIftinRef.current === null;
      showIftinRef.current = show;
      workspaceStorage.set(IFTIN_FLAG_RESOURCE, show ? '1' : '0', workspaceId);
      setShowIftin(show);
      setBanners((prev) => {
        const next = withIftinBanner(prev, show);
        // ON must appear straight away, not after rotating through every
        // tenant banner first: jump to the Iftin banner on first confirm.
        if (show && firstConfirm) {
          const idx = next.findIndex((b) => b.id === IFTIN_LOGO_BANNER_ID);
          if (idx >= 0) setCurrentBanner(idx);
        }
        setCurrentBanner((prev) => Math.min(prev, Math.max(0, next.length - 1)));
        return next;
      });
      if (!show) {
        // Never keep the Iftin image as the placeholder behind another
        // banner: that is a flash of a banner the tenant switched OFF.
        setLastGoodImage((prev) => (prev === IFTIN_LOGO_BANNER_IMAGE ? null : prev));
      }
    };

    // Toggle RPC on its own, NOT Promise.all with the banners RPC: waiting
    // for both made an ON banner appear late. This one small RPC decides
    // visibility as soon as it returns; unknown/OFF/error stay hidden.
    // Pass the tenant id explicitly: the no-arg RPC resolves the tenant
    // from the x-tenant-id header, and when that header is not set yet
    // (packaged/cached identity, first frames) it used to coalesce to
    // true -- flashing the banner for tenants who switched it OFF.
    // On RPC error keep the last confirmed flag instead of flipping.
    void (supabase as any).rpc('iftin_banner_is_enabled', { p_tenant_id: workspaceId }).then(
      (r: any) => { if (!r?.error) applyFlag(r?.data === true); },
      () => { /* keep last confirmed flag */ },
    );

    const load = async () => {
      try {
        const { data, error } = await (supabase as any).rpc('get_tenant_banners');
        if (error || cancelled || activeWorkspaceId() !== workspaceId) return;
        const fresh = Array.isArray(data) ? (data as Banner[]) : [];
        setBanners(withIftinBanner(fresh, showIftinRef.current));
        workspaceStorage.setJson(BANNER_RESOURCE, fresh, workspaceId);
        workspaceStorage.set(BANNER_AT_RESOURCE, String(Date.now()), workspaceId);
      } finally {
        if (!cancelled) setIsLoading(false);
      }
    };

    void load();
    return () => { cancelled = true; };
  }, [workspaceId, reloadKey]);

  useEffect(() => {
    const handleVisible = () => {
      if (document.visibilityState === 'visible') setReloadKey((n) => n + 1);
    };
    window.addEventListener('online', handleVisible);
    document.addEventListener('visibilitychange', handleVisible);
    return () => {
      window.removeEventListener('online', handleVisible);
      document.removeEventListener('visibilitychange', handleVisible);
    };
  }, []);

  useEffect(() => {
    const next = banners[currentBanner];
    if (!next || next.media_type === 'video') return;
    if (next.banner_image === lastGoodImage) {
      setBannerReady(true);
      return;
    }
    setBannerReady(false);
  }, [currentBanner, banners, lastGoodImage]);

  // A URL change means the admin replaced this banner. Reuse the local blob
  // only if both the tenant/banner identity and remote source still match.
  const selectedBanner = banners[currentBanner];
  const selectedIdentity = workspaceId && selectedBanner && selectedBanner.media_type !== 'video'
    ? `${bannerCacheKey(workspaceId, selectedBanner)}:${selectedBanner.banner_image}`
    : null;

  useEffect(() => {
    if (!banners.length) return;
    const item = banners[currentBanner];
    if (!item || item.media_type === 'video') return;
    // Give the selected banner time to load and cache before rotating.
    if (cacheCheckedFor !== selectedIdentity) return;
    const delay = item.rotation_interval ? item.rotation_interval * 1000 : 4000;
    const timer = window.setTimeout(
      () => setCurrentBanner((prev) => (prev + 1) % banners.length),
      delay,
    );
    return () => window.clearTimeout(timer);
  }, [banners, currentBanner, cacheCheckedFor, selectedIdentity]);

  useEffect(() => {
    let cancelled = false;
    let objectUrl: string | null = null;
    setOfflineImage(null);
    setCacheCheckedFor(null);

    const item = banners[currentBanner];
    if (!workspaceId || !item || item.media_type === 'video') return;
    const key = bannerCacheKey(workspaceId, item);
    const identity = `${key}:${item.banner_image}`;

    // Fetch at most once per image and display the cached blob *even online*.
    // Previously an IndexedDB copy was downloaded in the background while
    // <img> separately downloaded the full banner from Supabase on every load.
    void (async () => {
      let url = await readCachedBannerImage(key, item.banner_image);
      if (!url && typeof navigator !== 'undefined' && navigator.onLine) {
        await cacheBannerImage(key, item.banner_image);
        url = await readCachedBannerImage(key, item.banner_image);
      }

      if (cancelled) {
        if (url) URL.revokeObjectURL(url);
        return;
      }
      objectUrl = url;
      setOfflineImage(url);
      setCacheCheckedFor(identity);
    })();

    return () => {
      cancelled = true;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [workspaceId, banners, currentBanner]);

  if (!banners.length) {
    if (!isLoading) return null;
    return (
      <div className="w-full space-y-2">
        <div className="w-full rounded-xl bg-muted" style={{ aspectRatio: '2.5/1', maxHeight: '320px' }} />
      </div>
    );
  }

  const item = banners[currentBanner];
  if (!item) return null;
  const isVideo = item.media_type === 'video';
  const displayedBannerImage = cacheCheckedFor === selectedIdentity
    ? (offlineImage || item.banner_image)
    : null;

  const isIftinBanner = item.id === IFTIN_LOGO_BANNER_ID;
  // Placeholder image behind a loading banner. The Iftin image may only
  // ever be that placeholder while the toggle is confirmed ON.
  const placeholderImage = !bannerReady && lastGoodImage && !lastGoodImage.startsWith('blob:')
    && (lastGoodImage !== IFTIN_LOGO_BANNER_IMAGE || showIftin === true)
    ? lastGoodImage : null;
  return (
    <div className="w-full space-y-2">
      <div
        className="relative w-full overflow-hidden rounded-xl shadow-elegant"
        style={{ aspectRatio: '2.5/1', maxHeight: '320px', cursor: isIftinBanner ? 'pointer' : undefined }}
        role={isIftinBanner ? 'link' : undefined}
        aria-label={isIftinBanner ? 'Iftin Digital Solutions' : undefined}
        onClick={isIftinBanner ? () => window.open(IFTIN_LOGO_BANNER_URL, '_blank', 'noopener,noreferrer') : undefined}
      >
        {isVideo ? (
          <video
            ref={videoRef}
            key={item.banner_image}
            src={item.banner_image}
            className="h-full w-full object-cover"
            autoPlay
            muted
            playsInline
            preload="metadata"
            onEnded={() => setCurrentBanner((prev) => (prev + 1) % banners.length)}
            aria-label={item.alt_text || 'Promotional video'}
          />
        ) : (
          <>
            {!displayedBannerImage && (
              <div className="absolute inset-0 bg-muted" aria-hidden="true" />
            )}
            {placeholderImage && (
              <img
                src={placeholderImage}
                alt=""
                aria-hidden="true"
                className="absolute inset-0 h-full w-full object-cover"
              />
            )}
            {displayedBannerImage && <img
              key={`${item.banner_image}:${offlineImage ? 'cached' : 'remote'}`}
              src={displayedBannerImage}
              alt={item.alt_text || 'Promotional banner'}
              className="relative h-full w-full object-cover"
              width={1200}
              height={400}
              sizes="(max-width: 768px) 100vw, 1200px"
              loading="eager"
              fetchPriority="high"
              decoding="async"
              onLoad={(event) => {
                setLastGoodImage(event.currentTarget.currentSrc || event.currentTarget.src || item.banner_image);
                setBannerReady(true);
              }}
              onError={(event) => {
                const packaged = packagedBannerFor(item);
                const target = event.currentTarget;

                if (offlineImage && target.src !== offlineImage) {
                  target.src = offlineImage;
                  return;
                }

                // Runtime sync stores the freshest remote URL. When the device
                // later goes offline that URL may be unreachable even though
                // this same banner was bundled into the tenant APK. Fall back
                // to the packaged copy instead of leaving an empty banner box.
                if (packaged && target.src !== new URL(packaged, window.location.href).href) {
                  target.src = packaged;
                  setLastGoodImage(packaged);
                  return;
                }

                setBannerReady(false);
                if (banners.length > 1) {
                  setCurrentBanner((prev) => (prev + 1) % banners.length);
                } else {
                  window.setTimeout(() => setReloadKey((n) => n + 1), 1500);
                }
              }}
            />}
          </>
        )}
      </div>
      {banners.length > 1 && (
        <div className="flex justify-center gap-1.5">
          {banners.map((_, index) => (
            <span
              key={index}
              className={index === currentBanner ? 'h-1.5 w-8 rounded-full bg-primary' : 'h-1.5 w-4 rounded-full bg-muted-foreground/30'}
            />
          ))}
        </div>
      )}
    </div>
  );
};

export default RotatingBanner;
