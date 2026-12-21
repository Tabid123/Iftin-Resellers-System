import { createFileRoute } from '@tanstack/react-router';
import ProtectedRoute from '@/components/ProtectedRoute';
import SimCards from '@/components/sim/SimCards';
export const Route = createFileRoute('/sim-cards')({ component: () => <ProtectedRoute><SimCards /></ProtectedRoute> });
