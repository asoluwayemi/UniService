import { Stack } from '@mui/material';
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

  let dashboard;
  if (isManagement) {
    dashboard = <AdminDashboardHome />;
  } else if (hasRole('NON_ACADEMIC_STAFF')) {
    dashboard = <NonAcademicStaffDashboard />;
  } else {
    dashboard = <AcademicStaffDashboard />;
  }

  return (
    <Stack spacing={3}>
      <PendingActionsCard />
      {dashboard}
    </Stack>
  );
}
