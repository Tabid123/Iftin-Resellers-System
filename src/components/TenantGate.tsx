import React from "react";
import { useLocation } from "@tanstack/react-router";
import { useTenant } from "@/contexts/TenantContext";
import { ResellerCodeGate } from "@/components/ResellerCodeGate";
import { AlertCircle, Lock, WifiOff } from "lucide-react";
import { isNativeApp } from "@/lib/nativeTenant";
import { TenantSplash } from "@/components/TenantSplash";



interface Props {
  children: React.ReactNode;
}

/**
 * Wraps the app and gates rendering on tenant resolution.
 * - loading  → spinner
 * - not_found → message
 * - suspended → minimal lock screen
 * - ready / platform → render children
 */
const WEB_SPLASH_MS = 1500;
const NATIVE_SPLASH_DONE_PREFIX = "iftin:native-tenant-splash-done:";
const NATIVE_SPLASH_SEEN_PREFIX = "iftin:native-tenant-splash-seen:";

type SplashWindow = typeof window & {
  __IFTIN_NATIVE_SPLASH_COMPLETE__?: boolean;
  __IFTIN_TENANT_SPLASH_COMPLETE__?: boolean;
};

function nativeLaunchSplashKey(): string | null {
  if (typeof window === "undefined") return null;
  try {
    const params = new URLSearchParams(window.location.search);
    if (params.get("nativeSplash") !== "1") return null;
    const startedAt = params.get("nativeSplashStartedAt");
    if (!startedAt) return null;
    const slug =
      window.location.pathname.match(/^\/t\/([^/]+)(?=\/|$)/)?.[1] ?? "tenant";
    return `${NATIVE_SPLASH_DONE_PREFIX}${slug}:${startedAt}`;
  } catch {
    return null;
  }
}

function currentTenantSlug(): string {
  if (typeof window === "undefined") return "tenant";
  return (
    window.location.pathname.match(/^\/t\/([^/]+)(?=\/|$)/)?.[1] ||
    "tenant"
  );
}

function persistentNativeSplashKey(): string {
  return `${NATIVE_SPLASH_SEEN_PREFIX}${currentTenantSlug()}`;
}

function splashAlreadyCompleted(): boolean {
  if (typeof window === "undefined") return false;
  const splashWindow = window as SplashWindow;
  if (splashWindow.__IFTIN_TENANT_SPLASH_COMPLETE__) return true;

  // Native tenant APKs only need the deliberate 1.5s web splash on the first
  // launch. On later launches the packaged tenant snapshot renders
  // immediately and network refreshes happen in the background.
  if (isNativeApp()) {
    try {
      if (localStorage.getItem(persistentNativeSplashKey()) === "1") return true;
    } catch {}
  }

  // The packaged native bootstrap is itself the single branded web-splash
  // stage. When it hands off to the live tenant document, do not replay the
  // same TenantGate splash a second time.
  try {
    const params = new URLSearchParams(window.location.search);
    if (params.get("tenantGateShown") === "1") return true;
  } catch {}

  const key = nativeLaunchSplashKey();
  if (!key) return false;
  try {
    return sessionStorage.getItem(key) === "1";
  } catch {
    return false;
  }
}

function markSplashCompleted() {
  if (typeof window === "undefined") return;
  const splashWindow = window as SplashWindow;
  splashWindow.__IFTIN_TENANT_SPLASH_COMPLETE__ = true;

  if (isNativeApp()) {
    try {
      localStorage.setItem(persistentNativeSplashKey(), "1");
    } catch {}
  }

  const key = nativeLaunchSplashKey();
  if (!key) return;
  try {
    sessionStorage.setItem(key, "1");
  } catch {
    // The in-memory window flag still prevents remounts from replaying splash.
  }
}

export const TenantGate: React.FC<Props> = ({ children }) => {
  const state = useTenant();
  const location = useLocation();
  const [showStartupSplash, setShowStartupSplash] = React.useState(
    () => !splashAlreadyCompleted(),
  );
  const startupSplashStartedRef = React.useRef(false);

  // Router location is available during SSR too. Reading only window.location
  // made /t/<slug> look like the generic app on the server, so the browser
  // briefly painted the default storefront before hydration resolved tenant.
  const routeTenantSlug =
    location.pathname.match(/^\/t\/([^/]+)(?=\/|$)/)?.[1] ?? null;

  const nativeParams =
    typeof window !== "undefined" ? new URLSearchParams(window.location.search) : null;
  const nativeBranding = nativeParams?.get("nativeSplash") === "1";
  const nativeHandoff = nativeBranding || isNativeApp();
  const nativeSplashLogo = nativeBranding ? nativeParams?.get("brandLogo") || null : null;
  const nativeSplashName = nativeBranding ? nativeParams?.get("brandName") || null : null;
  const nativeSplashColor = nativeBranding ? nativeParams?.get("brandColor") || null : null;

  const tenant =
    state.status === "ready" || state.status === "suspended" ? state.tenant : null;

  let cachedLogo: string | null = null;
  let cachedName: string | null = null;
  if (!tenant && routeTenantSlug && typeof window !== "undefined") {
    try {
      const raw = localStorage.getItem(`najax.tenant_cache.${routeTenantSlug}`);
      if (raw) {
        const cached = JSON.parse(raw);
        cachedLogo = cached?.logo_url || null;
        cachedName = cached?.name || null;
      }
    } catch {
      // Ignore invalid/blocked cache. Do not show a generic fallback splash.
    }
  }

  const buildLogo = (import.meta.env.VITE_TENANT_LOGO_URL as string | undefined) || null;
  const buildName = (import.meta.env.VITE_TENANT_NAME as string | undefined) || null;
  const splashLogo = tenant?.logo_url || cachedLogo || nativeSplashLogo || buildLogo;
  const splashName = tenant?.name || cachedName || nativeSplashName || buildName || routeTenantSlug || "";

  // A slug alone is not enough to paint a splash. Until the actual tenant
  // identity (or a safe cached/build/native identity) is available, painting
  // bg-primary would expose the platform's generic blue loading screen.
  const hasTenantIdentity = Boolean(
    tenant ||
    nativeSplashName ||
    nativeSplashLogo ||
    cachedName ||
    cachedLogo ||
    buildName ||
    buildLogo
  );

  // TenantGate is the second startup stage. Native Android explicitly signals
  // when its own 1.5s splash is finished; only then does this 1.5s timer start.
  React.useEffect(() => {
    if (!hasTenantIdentity) return;

    let timer: number | undefined;
    const startWebSplashTimer = () => {
      if (startupSplashStartedRef.current) return;
      startupSplashStartedRef.current = true;
      timer = window.setTimeout(() => {
        markSplashCompleted();
        setShowStartupSplash(false);
      }, WEB_SPLASH_MS);
    };

    if (!nativeHandoff) {
      startWebSplashTimer();
      return () => {
        if (timer) window.clearTimeout(timer);
      };
    }

    const nativeWindow = window as SplashWindow;

    if (nativeWindow.__IFTIN_NATIVE_SPLASH_COMPLETE__) {
      startWebSplashTimer();
      return () => {
        if (timer) window.clearTimeout(timer);
      };
    }

    const handleNativeSplashComplete = () => startWebSplashTimer();
    window.addEventListener("iftin-native-splash-complete", handleNativeSplashComplete);

    // Safety fallback only: the native activity normally signals immediately
    // after 1.5s, but never leave the customer trapped if a WebView event is lost.
    const fallback = window.setTimeout(startWebSplashTimer, 5000);

    return () => {
      window.removeEventListener("iftin-native-splash-complete", handleNativeSplashComplete);
      window.clearTimeout(fallback);
      if (timer) window.clearTimeout(timer);
    };
  }, [hasTenantIdentity, nativeHandoff]);

  // Wait for the real tenant identity. Android keeps its native artwork
  // visible until this branded web splash exists, so no placeholder precedes it.
  if (routeTenantSlug && state.status === "loading" && !hasTenantIdentity) {
    return null;
  }

  if (hasTenantIdentity && (state.status === "loading" || showStartupSplash)) {
    return (
      <TenantSplash
        logo={splashLogo}
        name={splashName}
        color={tenant?.primary_color || nativeSplashColor}
      />
    );
  }

  if (state.status === "needs_code") {
    return <ResellerCodeGate />;
  }

  if (state.status === "offline") {
    return (
      <div className="min-h-screen flex items-center justify-center bg-background p-6">
        <div className="max-w-md text-center space-y-4">
          <WifiOff className="h-12 w-12 mx-auto text-muted-foreground" />
          <h1 className="text-2xl font-bold">Xiriir ma jiro</h1>
          <p className="text-muted-foreground">
            App-ku ma gaari karo server-ka hadda. Hubi internet-kaaga — waan
            isku dayi doonnaa mar kale si toos ah.
          </p>
        </div>
      </div>
    );
  }

  if (state.status === "not_found") {

    return (
      <div className="min-h-screen flex items-center justify-center bg-background p-6">
        <div className="max-w-md text-center space-y-4">
          <div className="text-6xl font-bold text-muted-foreground">404</div>
          <AlertCircle className="h-12 w-12 mx-auto text-destructive" />
          <h1 className="text-2xl font-bold">Workspace lama helin</h1>
          <p className="text-muted-foreground">
            Subdomain-kani ma xidhna workspace shaqaynaya. Hubi URL-ka ama la
            xidhiidh maamulaha platform-ka.
          </p>
        </div>
      </div>
    );
  }

  if (state.status === "suspended") {
    return (
      <div
        id="tenant-app-ready"
        role="img"
        aria-label="Nidaamkaagu wuu xiran yahay"
        className="min-h-screen min-h-[100dvh] flex items-center justify-center"
        style={{ background: "#0D0E17" }}
      >
        <div
          aria-hidden="true"
          className="relative flex h-36 w-36 shrink-0 items-center justify-center"
        >
          <div className="absolute inset-1 rounded-full bg-[#ef4444]/[0.035]" />
          <div className="absolute inset-4 rounded-full bg-[#ef4444]/[0.06]" />
          <div
            className="relative flex h-[88px] w-[88px] items-center justify-center rounded-[26px]"
            style={{ background: "#191922", border: "1px solid #292832" }}
          >
            <Lock className="h-12 w-12 text-[#ef4444]" strokeWidth={2.2} />
          </div>
        </div>
      </div>
    );
  }

  // Android waits for this actual app surface, not merely WebView progress or
  // document.readyState, before lifting its single startup overlay.
  return <div id="tenant-app-ready" className="contents">{children}</div>;
};
