import type { ReactNode } from 'react';
import { StaffDashboard } from './StaffDashboard';

export function AcademicStaffDashboard({ top }: { top?: ReactNode }) {
  return <StaffDashboard audienceLabel="Academic Staff" top={top} />;
}
