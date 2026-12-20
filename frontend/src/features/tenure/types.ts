export type TenureEventType =
  | 'PROBATION_SET' | 'PROBATION_EXTENDED' | 'CONFIRMED' | 'CONTRACT_RENEWED'
  | 'RETIREMENT_NOTICE' | 'CONTRACT_NOTICE' | 'PROBATION_NOTICE';

export interface TenureEvent {
  id: number;
  eventType: TenureEventType;
  label: string;
  previousDate: string | null;
  newDate: string | null;
  comment: string | null;
  recordedBy: string | null;
  createdAt: string;
}

export interface TenureSummary {
  staffProfileId: number;
  employmentType: string | null;
  dateOfHire: string | null;
  serviceStartDate: string | null;
  probationEndDate: string | null;
  probationEstimated: boolean;
  confirmedOn: string | null;
  contractEndDate: string | null;
  retirementDate: string | null;
  retirementBasis: string | null;
  events: TenureEvent[];
}

export interface TenureRow {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  designation: string | null;
  orgUnitName: string | null;
  dueDate: string;
  basis: string;
  daysLeft: number;
  overdue: boolean;
  estimated: boolean;
  exitCaseOpen: boolean;
}

export interface TenureOverview {
  horizonMonths: number;
  probation: TenureRow[];
  contracts: TenureRow[];
  retirements: TenureRow[];
}

export type DecisionKind = 'confirm' | 'extend-probation' | 'probation' | 'renew-contract';

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

/** "in 3 months", "in 12 days", "today", "5 days ago". */
export function relative(daysLeft: number): string {
  if (daysLeft === 0) return 'today';
  const n = Math.abs(daysLeft);
  const text = n >= 60 ? `${Math.round(n / 30.4)} months` : `${n} day${n === 1 ? '' : 's'}`;
  return daysLeft > 0 ? `in ${text}` : `${text} ago`;
}

export function todayIso(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
