import { useAuth } from '../../app/AuthContext';
import { AdminDashboardHome } from './AdminDashboardHome';
import { AcademicStaffDashboard } from './AcademicStaffDashboard';
import { NonAcademicStaffDashboard } from './NonAcademicStaffDashboard';
import { PendingActionsCard } from './PendingActionsCard';

export function DashboardHome() {
  const { user, hasRole, hasPermission } = useAuth();

  if (!user) return null;

  const isManagement =
    hasPermission('STAFF_READ') ||
    hasPermission('STAFF_READ_SUBTREE') ||
    hasPermission('ORG_READ') ||
    hasPermission('ORG_READ_SUBTREE') ||
    hasPermission('USER_MANAGE') ||
    hasPermission('HR_USER_MANAGE');

  const top = <PendingActionsCard />;
  if (isManagement) return <AdminDashboardHome top={top} />;
  if (hasRole('NON_ACADEMIC_STAFF')) return <NonAcademicStaffDashboard top={top} />;
  return <AcademicStaffDashboard top={top} />;
}
