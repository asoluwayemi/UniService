export type OvertimeStatus = 'PENDING' | 'APPROVED' | 'PAID' | 'REJECTED' | 'WITHDRAWN';
export type DayType = 'WEEKDAY' | 'WEEKEND' | 'PUBLIC_HOLIDAY';

export const STATUS_LABEL: Record<OvertimeStatus, string> = {
  PENDING: 'Waiting for decision', APPROVED: 'Approved, awaiting payroll', PAID: 'Paid', REJECTED: 'Not approved', WITHDRAWN: 'Withdrawn',
};

export const STATUS_COLOR: Record<OvertimeStatus, 'default' | 'warning' | 'info' | 'success' | 'error'> = {
  PENDING: 'warning', APPROVED: 'info', PAID: 'success', REJECTED: 'error', WITHDRAWN: 'default',
};

export const DAY_LABEL: Record<DayType, string> = {
  WEEKDAY: 'Weekday', WEEKEND: 'Weekend', PUBLIC_HOLIDAY: 'Public holiday',
};

export interface Claim {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  workDate: string;
  startTime: string | null;
  endTime: string | null;
  hours: number;
  dayType: DayType;
  reason: string;
  status: OvertimeStatus;
  multiplier: number;
  /** What it would pay at today's rates and basic pay, for claims not yet paid. */
  estimatedAmount: number | null;
  decidedBy: string | null;
  decisionComment: string | null;
  decidedAt: string | null;
  paidAmount: number | null;
  /** Payroll month it was paid in, yyyy-MM. */
  paidPeriod: string | null;
  payslipId: number | null;
  createdAt: string | null;
}

export interface Settings {
  weekdayMultiplier: number;
  weekendMultiplier: number;
  holidayMultiplier: number;
  monthlyCapHours: number;
  standardMonthlyHours: number;
  updatedBy: string | null;
  updatedAt: string | null;
}

export interface MyOvertime {
  eligible: boolean;
  hourlyBasic: number | null;
  settings: Settings;
  hoursThisMonth: number;
  claims: Claim[];
}

export interface UnitTotal {
  unitId: number | null;
  unitName: string;
  claims: number;
  pendingHours: number;
  approvedHours: number;
  paidHours: number;
  paidAmount: number;
  approvedUnpaidEstimate: number;
}

export interface MonthlyTotals {
  period: string;
  units: UnitTotal[];
  totalHours: number;
  totalPaid: number;
}

export function naira(value: number): string {
  return `\u20A6${Number(value).toLocaleString('en-GB', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

export function hoursLabel(value: number): string {
  const n = Number(value);
  return `${Number.isInteger(n) ? n : n.toFixed(2).replace(/0$/, '')} h`;
}

/** "2026-12-16" -> "16 Dec 2026". */
export function dayLabel(date: string): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** "2027-01" -> "Jan 2027". */
export function monthLabel(period: string | null): string {
  if (!period) return '—';
  const [y, m] = period.split('-').map(Number);
  return new Date(y, m - 1, 1).toLocaleDateString('en-GB', { month: 'short', year: 'numeric' });
}

export function thisMonth(today = new Date()): string {
  return `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}`;
}

export function isoDate(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** "09:00:00" and "12:30:00" -> "09:00–12:30"; empty when the claim gave hours only. */
export function timeRange(c: Pick<Claim, 'startTime' | 'endTime'>): string {
  if (!c.startTime || !c.endTime) return '';
  return `${c.startTime.slice(0, 5)}–${c.endTime.slice(0, 5)}`;
}

/** Hours between two "HH:mm" times, past midnight when the end is earlier, as the server works it out. */
export function hoursBetween(start: string, end: string): number {
  if (!start || !end) return 0;
  const [sh, sm] = start.split(':').map(Number);
  const [eh, em] = end.split(':').map(Number);
  let minutes = eh * 60 + em - (sh * 60 + sm);
  if (minutes === 0) return 0;
  if (minutes < 0) minutes += 24 * 60;
  return Math.round((minutes / 60) * 100) / 100;
}

export function isWeekend(date: string): boolean {
  if (!date) return false;
  const [y, m, d] = date.split('-').map(Number);
  const day = new Date(y, m - 1, d).getDay();
  return day === 0 || day === 6;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}
