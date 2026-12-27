import { useState } from 'react';
import { useAuth } from '../../app/AuthContext';
import { useIsPhone } from '../../components/useIsPhone';
import { MobileHome } from '../mobile/MobileHome';
import { AdminDashboardHome } from './AdminDashboardHome';
import { AcademicStaffDashboard } from './AcademicStaffDashboard';
import { NonAcademicStaffDashboard } from './NonAcademicStaffDashboard';
import { PendingActionsCard } from './PendingActionsCard';

const FULL_DASHBOARD_KEY = 'uniservice:phone-full-dashboard';

function readFullDashboard(): boolean {
  try {
    return window.sessionStorage.getItem(FULL_DASHBOARD_KEY) === '1';
  } catch {
    return false;
  }
}

export function DashboardHome() {
  const { user, hasRole, hasPermission } = useAuth();
  const phone = useIsPhone();
  const [full, setFull] = useState(readFullDashboard);

  if (!user) return null;

  // Phones get the self-service home; anyone can still open the full dashboard for this visit.
  if (phone && !full) {
    return (
      <MobileHome
        onShowFullDashboard={() => {
          try {
            window.sessionStorage.setItem(FULL_DASHBOARD_KEY, '1');
          } catch {
            // private mode: just for now
          }
          setFull(true);
        }}
      />
    );
  }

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
