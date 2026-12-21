import { createFileRoute } from '@tanstack/react-router';
import ProtectedRoute from '@/components/ProtectedRoute';
import SimCardConfirm from '@/components/sim/SimCardConfirm';
export const Route = createFileRoute('/sim-cards/confirm')({ component: () => <ProtectedRoute><SimCardConfirm /></ProtectedRoute> });
