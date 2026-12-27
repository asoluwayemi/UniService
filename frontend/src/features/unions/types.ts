import { httpClient } from '../../app/httpClient';

export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';
export type CalcMode = 'PERCENT_OF_BASIC' | 'FIXED';
export type RemittanceStatus = 'FINALIZED' | 'DRAFT' | 'NONE';

export const CATEGORY_LABEL: Record<StaffCategory, string> = { ACADEMIC: 'Academic', NON_ACADEMIC: 'Non-academic' };

export interface DuesRate {
  id: number;
  calcMode: CalcMode;
  rate: number;
  effectiveFrom: string;
  note: string | null;
  description: string;
  createdBy: string | null;
  createdAt: string | null;
  removable: boolean;
}

export interface StaffUnion {
  id: number;
  code: string;
  name: string;
  categories: StaffCategory[];
  remittanceDetails: string | null;
  active: boolean;
  members: number;
  currentRate: DuesRate | null;
  rates: DuesRate[];
}

export interface UnionInput {
  code: string;
  name: string;
  categories: StaffCategory[];
  remittanceDetails: string;
  active: boolean;
}

export interface RateInput {
  calcMode: CalcMode;
  rate: number;
  effectiveFrom: string;
  note: string;
}

export interface UnionMembership {
  id: number;
  unionId: number;
  unionCode: string;
  unionName: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  category: StaffCategory | null;
  joinDate: string;
  exitDate: string | null;
  exitReason: string | null;
  note: string | null;
  current: boolean;
  monthlyDues: number | null;
  rateDescription: string | null;
  manualDeductionWarning: string | null;
}

export interface StaffOption {
  staffProfileId: number;
  name: string;
  staffNumber: string;
  category: StaffCategory | null;
  currentUnion: string | null;
}

export interface DuesDeduction {
  id: number;
  period: string;
  unionCode: string;
  amount: number;
  basic: number | null;
  rateDescription: string | null;
}

export interface UnionOption {
  id: number;
  code: string;
  name: string;
  rateDescription: string | null;
}

export interface MyUnion {
  category: StaffCategory | null;
  current: UnionMembership | null;
  history: UnionMembership[];
  deductions: DuesDeduction[];
  totalPaid: number;
  canJoin: UnionOption[];
}

export interface RemittanceRow {
  staffNumber: string;
  staffName: string;
  basic: number | null;
  rateDescription: string | null;
  amount: number;
}

export interface RemittanceUnion {
  unionId: number;
  code: string;
  name: string;
  remittanceDetails: string | null;
  members: number;
  total: number;
  rows: RemittanceRow[];
}

export interface Remittance {
  period: string;
  status: RemittanceStatus;
  unions: RemittanceUnion[];
  members: number;
  total: number;
}

/** Monthly dues as the server works them out: a percentage of monthly basic, or a fixed amount, to the kobo. */
export function duesFor(mode: CalcMode, rate: number, monthlyBasic: number): number {
  if (mode === 'FIXED') return Math.round(rate * 100) / 100;
  return Math.round(monthlyBasic * rate) / 100;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function formatMoney(value: number | null | undefined): string {
  if (value === null || value === undefined) return '';
  return `₦${value.toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

/** "2027-03" → "Mar 2027". */
export function formatPeriod(period: string | null | undefined): string {
  if (!period) return '';
  const [y, m] = period.split('-').map(Number);
  return new Date(y, m - 1, 1).toLocaleDateString('en-GB', { month: 'short', year: 'numeric' });
}

export function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function thisMonth(): string {
  return today().slice(0, 7);
}

/** Downloads a month's remittance as CSV through the authenticated API (a plain link would not carry the token). */
export async function downloadRemittanceCsv(period: string, unionId: number | ''): Promise<void> {
  const params: Record<string, string | number> = { period };
  if (unionId !== '') params.unionId = unionId;
  const res = await httpClient.get<Blob>('/api/unions/remittance.csv', { params, responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `union-dues-${period}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}
