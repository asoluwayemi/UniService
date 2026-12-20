export type CalendarScope = 'MY_UNIT' | 'TEAM' | 'UNIVERSITY';
export type LeaveStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED';

export const LEAVE_TYPES = ['ANNUAL', 'SICK', 'MATERNITY', 'PATERNITY', 'COMPASSIONATE', 'STUDY', 'UNPAID', 'OTHER'];

export interface UnitOption {
  id: number;
  name: string;
}

export interface CalendarEntry {
  leaveRequestId: number;
  staffProfileId: number;
  staffName: string;
  unitId: number;
  unitName: string;
  /** Left out (null) in the staff view of their own unit. */
  leaveType: string | null;
  startDate: string;
  endDate: string;
  status: LeaveStatus;
}

export interface ClashUnit {
  unitId: number;
  unitName: string;
  away: number;
  headcount: number;
}

export interface CalendarDay {
  date: string;
  awayCount: number;
  pendingCount: number;
  clash: boolean;
  clashUnits: ClashUnit[];
}

export interface CalendarView {
  scope: CalendarScope;
  from: string;
  to: string;
  unitId: number | null;
  unitName: string | null;
  staffCount: number;
  clashPercent: number;
  includePending: boolean;
  units: UnitOption[];
  entries: CalendarEntry[];
  days: CalendarDay[];
}

export interface Overlap {
  leaveRequestId: number;
  staffName: string;
  leaveType: string;
  startDate: string;
  endDate: string;
  status: LeaveStatus;
}

export interface OverlapCheck {
  leaveRequestId: number;
  unitName: string | null;
  unitHeadcount: number;
  peakAway: number;
  overlaps: Overlap[];
}

/** First and last day of a month as ISO dates; month is 0-based. */
export function monthRange(year: number, month: number): { from: string; to: string } {
  const pad = (n: number) => String(n).padStart(2, '0');
  const last = new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
  return { from: `${year}-${pad(month + 1)}-01`, to: `${year}-${pad(month + 1)}-${pad(last)}` };
}

/** Monday = 0 … Sunday = 6, for an ISO date. */
export function weekdayIndex(iso: string): number {
  const [y, m, d] = iso.split('-').map(Number);
  return (new Date(Date.UTC(y, m - 1, d)).getUTCDay() + 6) % 7;
}

export function covers(entry: { startDate: string; endDate: string }, iso: string): boolean {
  return entry.startDate <= iso && iso <= entry.endDate;
}

export function humanType(type: string): string {
  return type.charAt(0) + type.slice(1).toLowerCase();
}
