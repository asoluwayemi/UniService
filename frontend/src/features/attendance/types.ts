export interface AttendanceRecord {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  workDate: string;
  clockIn: string;
  clockOut: string | null;
  late: boolean;
  manualEntry: boolean;
  note: string | null;
}

export interface StaffAttendanceSummary {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  workingDays: number;
  presentDays: number;
  lateDays: number;
  leaveDays: number;
  absentDays: number;
  hoursWorked: number;
}

export interface AttendanceReport {
  month: string;
  workingDays: number;
  staff: StaffAttendanceSummary[];
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

export function formatTime(iso: string | null): string {
  return iso ? new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : '—';
}

export function currentMonth(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}
