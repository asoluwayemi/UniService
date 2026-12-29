export type RosterStatus = 'DRAFT' | 'PUBLISHED';
export type SwapStatus = 'PENDING_COLLEAGUE' | 'PENDING_SUPERVISOR' | 'APPROVED' | 'DECLINED' | 'REJECTED' | 'CANCELLED';
export type AttendanceStatus = 'UPCOMING' | 'IN_PROGRESS' | 'ON_TIME' | 'LATE' | 'ABSENT' | 'ON_LEAVE';

type Tone = 'default' | 'warning' | 'info' | 'success' | 'error';

export const SWAP_LABEL: Record<SwapStatus, string> = {
  PENDING_COLLEAGUE: 'Waiting for colleague', PENDING_SUPERVISOR: 'Waiting for supervisor', APPROVED: 'Approved',
  DECLINED: 'Declined by colleague', REJECTED: 'Not approved', CANCELLED: 'Cancelled',
};
export const SWAP_COLOR: Record<SwapStatus, Tone> = {
  PENDING_COLLEAGUE: 'warning', PENDING_SUPERVISOR: 'info', APPROVED: 'success', DECLINED: 'default', REJECTED: 'error', CANCELLED: 'default',
};
export const ATTENDANCE_LABEL: Record<AttendanceStatus, string> = {
  UPCOMING: 'Upcoming', IN_PROGRESS: 'In progress', ON_TIME: 'On time', LATE: 'Late', ABSENT: 'No clock-in', ON_LEAVE: 'On leave',
};
export const ATTENDANCE_COLOR: Record<AttendanceStatus, Tone> = {
  UPCOMING: 'default', IN_PROGRESS: 'info', ON_TIME: 'success', LATE: 'warning', ABSENT: 'error', ON_LEAVE: 'default',
};

export interface UnitOption { id: number; name: string }
export interface StaffOption { id: number; name: string; staffNumber: string; designation: string | null; unitName: string | null }

export interface ShiftType {
  id: number; unitId: number; unitName: string; name: string; code: string;
  startTime: string; endTime: string; crossesMidnight: boolean; active: boolean; hours: number;
}

export interface RosterSummary {
  id: number; unitId: number; unitName: string; title: string; periodStart: string; periodEnd: string;
  status: RosterStatus; notes: string | null; shifts: number; publishedAt: string | null; publishedBy: string | null;
}

export interface Shift {
  id: number; rosterId: number; rosterTitle: string; unitName: string; shiftTypeId: number; shiftName: string; shiftCode: string;
  staffProfileId: number; staffName: string; staffNumber: string; shiftDate: string; startsAt: string; endsAt: string;
  note: string | null; warnings: string[];
}

export interface RosterDetail {
  roster: RosterSummary; shiftTypes: ShiftType[]; staff: StaffOption[]; shifts: Shift[]; minRestHours: number;
}

export interface AssignResult { added: Shift[]; skipped: string[] }

export interface ShiftAttendance {
  shiftId: number; staffProfileId: number; staffName: string; staffNumber: string; shiftName: string; shiftDate: string;
  startsAt: string; endsAt: string; status: AttendanceStatus; clockIn: string | null; clockOut: string | null;
  lateMinutes: number; earlyLeaveMinutes: number; extraMinutes: number;
}

export interface Swap {
  id: number; status: SwapStatus; shift: Shift; colleagueShift: Shift | null; requesterId: number; requesterName: string;
  colleagueId: number; colleagueName: string; reason: string; colleagueComment: string | null; colleagueRespondedAt: string | null;
  supervisorName: string | null; decidedBy: string | null; decisionComment: string | null; decidedAt: string | null;
  createdAt: string | null; warnings: string[];
}

export interface MyShifts { hasProfile: boolean; staffProfileId: number | null; upcoming: Shift[]; recent: ShiftAttendance[]; swaps: Swap[] }

export interface ColleagueOption { staffProfileId: number; name: string; staffNumber: string; shifts: Shift[]; warnings: string[] }

const DAY_FMT = new Intl.DateTimeFormat('en-GB', { weekday: 'short', day: 'numeric', month: 'short' });

/** "2027-01-04" -> "Mon 4 Jan" */
export function dayLabel(iso: string): string {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return DAY_FMT.format(new Date(y, m - 1, d)).replace(',', '');
}

/** "2027-01-04T22:00:00" -> "22:00" */
export function time(iso: string | null): string {
  return iso ? iso.slice(11, 16) : '';
}

export function shiftTimes(s: Pick<Shift, 'startsAt' | 'endsAt'>): string {
  const nextDay = s.endsAt.slice(0, 10) !== s.startsAt.slice(0, 10);
  return `${time(s.startsAt)}–${time(s.endsAt)}${nextDay ? ' (next day)' : ''}`;
}

export function shiftLabel(s: Shift): string {
  return `${s.shiftName}, ${dayLabel(s.shiftDate)} ${shiftTimes(s)}`;
}

export function minutesLabel(m: number): string {
  const h = Math.floor(m / 60);
  const r = m % 60;
  return h > 0 ? `${h}h${r ? ` ${r}m` : ''}` : `${r}m`;
}

export function isoDate(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Every date from start to end inclusive, as yyyy-MM-dd. */
export function datesBetween(start: string, end: string): string[] {
  const out: string[] = [];
  const [y, m, d] = start.split('-').map(Number);
  const cur = new Date(y, m - 1, d);
  while (isoDate(cur) <= end && out.length < 62) {
    out.push(isoDate(cur));
    cur.setDate(cur.getDate() + 1);
  }
  return out;
}

/**
 * Link to the overtime claim form, filled with the time worked after a shift ended. Overtime itself decides whether
 * the claim is allowed (non-academic staff, monthly limit).
 */
export function overtimeLink(a: ShiftAttendance): string | null {
  if (a.extraMinutes < 15 || !a.clockOut) return null;
  const params = new URLSearchParams({ date: a.endsAt.slice(0, 10), reason: `Stayed after the rostered ${a.shiftName} shift (ended ${time(a.endsAt)})` });
  if (a.clockOut.slice(0, 10) === a.endsAt.slice(0, 10)) {
    params.set('start', time(a.endsAt));
    params.set('end', time(a.clockOut));
  } else {
    params.set('hours', String(Math.round((a.extraMinutes / 60) * 4) / 4));
  }
  return `/my-overtime?${params.toString()}`;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}
