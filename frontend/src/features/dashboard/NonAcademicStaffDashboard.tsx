import type { ReactNode } from 'react';
import { StaffDashboard } from './StaffDashboard';

export function NonAcademicStaffDashboard({ top }: { top?: ReactNode }) {
  return <StaffDashboard audienceLabel="Non-Academic Staff" top={top} />;
}
