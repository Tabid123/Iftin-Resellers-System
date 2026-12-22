import { useNavigate, useLocation } from "@/lib/router-compat";
import { Home, History, Bell, User } from "lucide-react";
import { useLanguage } from "@/contexts/LanguageContext";

interface BottomNavigationProps {
  onNotificationsClick?: () => void;
  visible?: boolean;
}

export function BottomNavigation({ onNotificationsClick, visible = true }: BottomNavigationProps = {}) {
  const navigate = useNavigate();
  const location = useLocation();
  const { language } = useLanguage();

  const isCatalogHome =
    location.pathname === "/providers" ||
    location.pathname.startsWith("/categories/") ||
    location.pathname.startsWith("/packages/");

  const isActive = (path: string) =>
    path === "/providers" ? isCatalogHome : location.pathname === path;

  const go = (path: string) => {
    if (path === "/notifications" && onNotificationsClick) {
      onNotificationsClick();
      return;
    }
    if (isActive(path) && !(path === "/providers" && location.pathname !== "/providers")) return;
    navigate(path);
  };

  const navItems = [
    { icon: Home, label: language === "so" ? "Hoyga" : "Home", path: "/providers" },
    { icon: History, label: language === "so" ? "Dalabyada" : "History", path: "/history" },
    { icon: Bell, label: language === "so" ? "Ogeysiis" : "Notifications", path: "/notifications" },
    { icon: User, label: "Profile", path: "/profile" },
  ];

  return (
    <div
      aria-hidden={visible ? undefined : true}
      className={`iftin-bottom-nav fixed bottom-0 left-0 right-0 z-50 ${visible ? "" : "pointer-events-none invisible"}`}
      style={{
        paddingBottom: "env(safe-area-inset-bottom, 0px)",
        contain: "layout",
      }}
    >
      <div className="shadow-[0_-4px_16px_rgba(0,0,0,0.12)]" style={{ background: 'hsl(var(--primary))' }}>
        <div className="flex items-center justify-around px-2 pb-1.5 pt-2">
          {navItems.map(({ icon: Icon, label, path }) => {
            const active = isActive(path);
            return (
              <button
                key={path}
                type="button"
                onClick={() => go(path)}
                className={`relative flex min-w-[64px] touch-manipulation flex-col items-center justify-center gap-1 rounded-2xl px-3 py-1 ${active ? "bg-white/20" : ""}`}
                style={{
                  WebkitTapHighlightColor: "transparent",
                  touchAction: "manipulation",
                }}
                aria-current={active ? "page" : undefined}
              >
                <Icon
                  className="h-6 w-6"
                  style={{ color: active ? "#ffffff" : "rgba(255,255,255,0.75)" }}
                  strokeWidth={active ? 2.4 : 2}
                />
                <span
                  className="text-[11px] font-semibold tracking-tight"
                  style={{ color: active ? "#ffffff" : "rgba(255,255,255,0.75)" }}
                >
                  {label}
                </span>
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}
