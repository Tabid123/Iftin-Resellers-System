import { createFileRoute } from '@tanstack/react-router';
import ProtectedRoute from '@/components/ProtectedRoute';
import SimCardRegistration from '@/components/sim/SimCardRegistration';
export const Route = createFileRoute('/t/$slug/sim-cards/register')({ component: () => <ProtectedRoute><SimCardRegistration /></ProtectedRoute> });
