import { httpClient } from '../../app/httpClient';

export type EngagementType = 'CASUAL' | 'FIXED_TERM' | 'VISITING' | 'CONSULTANT';
export type PayBasis = 'DAILY' | 'MONTHLY' | 'PER_SESSION';
export type EngagementState = 'ACTIVE' | 'UPCOMING' | 'RENEWED' | 'EXPIRED';
export type HeadRecommendation = 'RENEW' | 'LET_EXPIRE';
export type UnitsSource = 'ENTERED' | 'ATTENDANCE' | 'MISSING' | 'FULL_MONTH' | 'PRORATED';

export const TYPE_LABEL: Record<EngagementType, string> = {
  CASUAL: 'Casual (daily-paid)',
  FIXED_TERM: 'Fixed-term contract',
  VISITING: 'Visiting / adjunct',
  CONSULTANT: 'Consultant',
};

export const BASIS_LABEL: Record<PayBasis, string> = { DAILY: 'per day', MONTHLY: 'per month', PER_SESSION: 'per session' };

export const STATE: Record<EngagementState, { label: string; color: 'success' | 'info' | 'default' | 'warning' }> = {
  ACTIVE: { label: 'Running', color: 'success' },
  UPCOMING: { label: 'Not started', color: 'info' },
  RENEWED: { label: 'Renewed', color: 'default' },
  EXPIRED: { label: 'Ended', color: 'warning' },
};

export const SOURCE_LABEL: Record<UnitsSource, string> = {
  ENTERED: 'Entered',
  ATTENDANCE: 'From attendance',
  MISSING: 'Not entered',
  FULL_MONTH: 'Full month',
  PRORATED: 'Part month (pro rata)',
};

export interface Engagement {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  type: EngagementType;
  typeLabel: string;
  orgUnitId: number;
  orgUnitName: string;
  roleTitle: string;
  startDate: string;
  endDate: string;
  payBasis: PayBasis;
  rate: number;
  fundingSource: string;
  costCentre: string | null;
  status: 'ACTIVE' | 'RENEWED' | 'EXPIRED';
  state: EngagementState;
  daysLeft: number;
  renewedFromId: number | null;
  renewedById: number | null;
  letExpire: boolean;
  decisionNote: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
  headRecommendation: HeadRecommendation | null;
  headComment: string | null;
  headRecommendedBy: string | null;
  headRecommendedAt: string | null;
  headName: string | null;
  accessDeactivated: boolean;
  notes: string | null;
}

export interface EngagementInput {
  staffProfileId: number | null;
  type: EngagementType;
  orgUnitId: number | null;
  roleTitle: string;
  startDate: string;
  endDate: string;
  payBasis: PayBasis;
  rate: string;
  fundingSource: string;
  costCentre: string;
  notes: string;
}

export interface StaffOption { id: number; name: string; staffNumber: string; employmentType: string | null; unitName: string | null; separated: boolean }
export interface UnitOption { id: number; name: string }
export interface Options { staff: StaffOption[]; units: UnitOption[] }

export interface ScheduleRow {
  engagementId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string;
  type: EngagementType;
  roleTitle: string;
  payBasis: PayBasis;
  rate: number;
  units: number;
  unitsSource: UnitsSource;
  amount: number;
  fundingSource: string;
  costCentre: string | null;
  bankName: string | null;
  bankAccountNumber: string | null;
  note: string | null;
}

export interface Schedule { period: string; rows: ScheduleRow[]; total: number; missingEntries: number; payrollNote: string }

export interface CountRow { unitName: string; type: EngagementType; typeLabel: string; count: number }
export interface CostRow { label: string; engagements: number; amount: number }
export interface Report {
  asOf: string;
  activeByUnitAndType: CountRow[];
  activeTotal: number;
  expiring: Engagement[];
  expiringWindowDays: number;
  costPeriod: string;
  costByUnit: CostRow[];
  costByFunding: CostRow[];
  costTotal: number;
}

const NAIRA = new Intl.NumberFormat('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export function naira(amount: number | null | undefined): string {
  return amount == null ? '' : `₦${NAIRA.format(amount)}`;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso.length === 10 ? `${iso}T00:00:00` : iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** "2026-12" for the month that contains today, or the one before. */
export function monthOf(offset = 0, today = new Date()): string {
  const d = new Date(today.getFullYear(), today.getMonth() + offset, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function daysLeftText(e: Pick<Engagement, 'daysLeft' | 'state'>): string {
  if (e.state === 'RENEWED' || e.state === 'EXPIRED') return '';
  if (e.daysLeft < 0) return 'ended';
  if (e.daysLeft === 0) return 'ends today';
  return `${e.daysLeft} day${e.daysLeft === 1 ? '' : 's'} left`;
}

export async function downloadScheduleCsv(period: string): Promise<void> {
  const res = await httpClient.get<Blob>('/api/engagements/manage/schedule.csv', { responseType: 'blob', params: { period } });
  const href = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = href;
  a.download = `engagement-pay-${period}.csv`;
  a.click();
  URL.revokeObjectURL(href);
}
