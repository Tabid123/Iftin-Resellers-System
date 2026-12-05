import { createFileRoute } from '@tanstack/react-router';
import ProtectedRoute from '@/components/ProtectedRoute';
import { RewardsPage } from '@/components/rewards/CustomerRewards';
export const Route=createFileRoute('/t/$slug/rewards')({component:()=> <ProtectedRoute><RewardsPage/></ProtectedRoute>});
