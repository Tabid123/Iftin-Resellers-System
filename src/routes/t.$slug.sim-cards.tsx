import { createFileRoute, Outlet, useLocation } from '@tanstack/react-router';
import ProtectedRoute from '@/components/ProtectedRoute';
import SimCards from '@/components/sim/SimCards';
export const Route = createFileRoute('/t/$slug/sim-cards')({ component: SimCardsRoute });

function SimCardsRoute() {
  const path = useLocation({ select: location => location.pathname });
  // Nested register and confirm routes supply their own ProtectedRoute.
  if (/\/sim-cards\/(register|confirm)\/?$/.test(path)) return <Outlet />;
  return <ProtectedRoute><SimCards /></ProtectedRoute>;
}
