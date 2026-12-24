import { httpClient } from '../../app/httpClient';

export interface RetirementInfo {
  retirementDate: string | null;
  basis: 'AGE' | 'SERVICE' | null;
  basisLabel: string | null;
  rule: string | null;
  professorial: boolean;
  dateOfBirth: string | null;
  serviceStart: string | null;
  byAge: string | null;
  byService: string | null;
  yearsLeft: number;
  monthsLeft: number;
  totalMonthsLeft: number;
  daysLeft: number;
  pastDue: boolean;
  missing: string | null;
}

export interface PensionAccountView {
  hasAccount: boolean;
  pfaName: string | null;
  rsaPin: string | null;
  exempt: boolean;
  exemptionReason: string | null;
}

export interface YearTotal {
  year: number;
  employee: number;
  employer: number;
  total: number;
}

export interface ContributionSummary {
  employeeRate: number;
  employerRate: number;
  basis: string;
  employeeToDate: number;
  employerToDate: number;
  totalToDate: number;
  monthsContributed: number;
  firstPeriod: string | null;
  lastPeriod: string | null;
  lastMonthlyContribution: number;
  byYear: YearTotal[];
}

export interface Projection {
  annualReturnPercent: number;
  startingBalance: number;
  balanceFromStatement: boolean;
  monthsToRetirement: number;
  monthlyContribution: number;
  futureContributions: number;
  projectedBalance: number;
  note: string;
}

export type ChecklistItemCode =
  | 'BIRTH_CERTIFICATE' | 'FIRST_APPOINTMENT_LETTER' | 'PROMOTION_LETTERS' | 'RSA_STATEMENT' | 'PASSPORT_PHOTOGRAPHS' | 'CLEARANCE';

export interface ChecklistEntry {
  item: ChecklistItemCode;
  label: string;
  hint: string;
  done: boolean;
  doneAt: string | null;
  documentId: number | null;
  documentName: string | null;
}

export interface RetirementSummary {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  retirement: RetirementInfo;
  pension: PensionAccountView;
  contributions: ContributionSummary;
  projection: Projection | null;
  checklist: ChecklistEntry[];
  checklistDone: number;
  exitStatus: string | null;
  exitId: number | null;
}

export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';

export interface RetirementRow {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  designation: string | null;
  orgUnitId: number | null;
  orgUnitName: string | null;
  category: StaffCategory | null;
  dateOfBirth: string | null;
  serviceStart: string | null;
  retirementDate: string;
  basisLabel: string;
  professorial: boolean;
  daysLeft: number;
  totalMonthsLeft: number;
  pastDue: boolean;
  exitStatus: string | null;
  exitId: number | null;
  checklistDone: number;
  checklistTotal: number;
  canStartCase: boolean;
}

export interface RetirementsAhead {
  months: number;
  rows: RetirementRow[];
  pastDue: number;
  missingDates: number;
}

export const HORIZONS = [3, 6, 12, 24] as const;

export const CATEGORY: Record<StaffCategory, string> = { ACADEMIC: 'Academic', NON_ACADEMIC: 'Non-academic' };

export const EXIT_STATUS: Record<string, string> = {
  SUBMITTED: 'Exit submitted',
  APPROVED: 'In clearance',
  COMPLETED: 'Exit completed',
  REJECTED: 'Exit rejected',
  WITHDRAWN: 'Exit withdrawn',
};

const naira = new Intl.NumberFormat('en-NG', { style: 'currency', currency: 'NGN', maximumFractionDigits: 0 });

export function money(value: number | null | undefined): string {
  return value == null ? '—' : naira.format(Number(value));
}

/** "3 years, 4 months" / "11 months" / "12 days". */
export function countdown(info: RetirementInfo): string {
  if (!info.retirementDate) return '—';
  if (info.pastDue) return `Past by ${-info.daysLeft} day${info.daysLeft === -1 ? '' : 's'}`;
  const parts: string[] = [];
  if (info.yearsLeft > 0) parts.push(`${info.yearsLeft} year${info.yearsLeft === 1 ? '' : 's'}`);
  if (info.monthsLeft > 0) parts.push(`${info.monthsLeft} month${info.monthsLeft === 1 ? '' : 's'}`);
  if (parts.length === 0) return info.daysLeft === 0 ? 'Today' : `${info.daysLeft} day${info.daysLeft === 1 ? '' : 's'}`;
  return parts.join(', ');
}

export function rowCountdown(row: RetirementRow): string {
  if (row.pastDue) return `Past by ${-row.daysLeft}d`;
  if (row.totalMonthsLeft >= 1) return `${row.totalMonthsLeft} month${row.totalMonthsLeft === 1 ? '' : 's'}`;
  return `${row.daysLeft} day${row.daysLeft === 1 ? '' : 's'}`;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

/** Downloads the list as CSV through the authenticated API (a plain link would not carry the token). */
export async function downloadRetirementsCsv(months: number, orgUnitId: number | '', category: StaffCategory | ''): Promise<void> {
  const params: Record<string, string | number> = { months };
  if (orgUnitId !== '') params.orgUnitId = orgUnitId;
  if (category !== '') params.category = category;
  const res = await httpClient.get<Blob>('/api/retirement/ahead.csv', { params, responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `retirements-next-${months}-months.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

/** Opens an uploaded checklist document (kept with the staff member's documents). */
export async function downloadChecklistDocument(entry: ChecklistEntry): Promise<void> {
  if (!entry.documentId) return;
  const res = await httpClient.get<Blob>(`/api/staff-documents/${entry.documentId}/file`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = entry.documentName ?? 'document';
  a.click();
  URL.revokeObjectURL(url);
}
