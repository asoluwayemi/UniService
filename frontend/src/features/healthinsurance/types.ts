import { httpClient } from '../../app/httpClient';
import type { Relationship, Scheme } from '../medical/types';

export type PremiumBasis = 'FIXED' | 'PERCENT_OF_BASIC';
export type ProviderType = 'HOSPITAL' | 'CLINIC' | 'PHARMACY' | 'LABORATORY' | 'OTHER';
export type ProviderChangeStatus = 'PENDING' | 'APPROVED' | 'DECLINED' | 'CANCELLED';

export interface HealthScheme {
  id: number;
  name: string;
  schemeType: Scheme;
  hmoName: string | null;
  plan: string | null;
  description: string | null;
  premiumBasis: PremiumBasis;
  premiumValue: number;
  employeeSharePercent: number;
  maxSpouses: number;
  maxChildren: number;
  maxChildAge: number | null;
  maxOtherDependants: number;
  providerChangeMonths: number;
  effectiveFrom: string;
  effectiveTo: string | null;
  active: boolean;
  openForEnrolment: boolean;
  providerIds: number[];
  members: number;
}

export type SchemeInput = Omit<HealthScheme, 'id' | 'openForEnrolment' | 'members'>;

export interface HealthProvider {
  id: number;
  name: string;
  providerType: ProviderType;
  address: string | null;
  city: string | null;
  phone: string | null;
  accreditationCode: string | null;
  active: boolean;
  schemeIds: number[];
  members: number;
}

export type ProviderInput = Omit<HealthProvider, 'id' | 'schemeIds' | 'members'>;

export interface ProviderOption {
  id: number;
  name: string;
  providerType: ProviderType;
  address: string | null;
  city: string | null;
}

export interface SchemeOption {
  id: number;
  name: string;
  schemeType: Scheme;
  hmoName: string | null;
  plan: string | null;
  description: string | null;
  premiumBasis: PremiumBasis;
  premiumValue: number;
  employeeSharePercent: number;
  monthlyPremium: number;
  employeeShare: number;
  maxSpouses: number;
  maxChildren: number;
  maxChildAge: number | null;
  maxOtherDependants: number;
  providerChangeMonths: number;
  providers: ProviderOption[];
}

export interface DependantView {
  id: number;
  fullName: string;
  relationship: Relationship;
  dateOfBirth: string | null;
  cardNumber: string | null;
}

export interface EnrolmentView {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  schemeId: number | null;
  schemeName: string | null;
  schemeType: Scheme;
  hmoName: string | null;
  plan: string | null;
  providerId: number | null;
  providerName: string | null;
  providerSince: string | null;
  membershipNumber: string | null;
  startDate: string;
  endDate: string | null;
  active: boolean;
  selfEnrolled: boolean;
  awaitingCards: boolean;
  dependants: DependantView[];
  monthlyPremium: number | null;
  employeeShare: number | null;
  employerShare: number | null;
  manualDeductions: string[];
}

export interface ProviderChange {
  id: number;
  enrolmentId: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  schemeName: string | null;
  fromProviderName: string | null;
  toProviderId: number;
  toProviderName: string;
  reason: string;
  status: ProviderChangeStatus;
  decisionComment: string | null;
  createdAt: string;
  decidedAt: string | null;
}

export interface MyInsurance {
  enrolment: EnrolmentView | null;
  schemes: SchemeOption[];
  providerRequests: ProviderChange[];
  /** Accredited providers on the member's own scheme, for a change of provider. */
  providers: ProviderOption[];
  canRequestProviderChange: boolean;
  providerChangeFrom: string | null;
}

export interface GroupCount {
  id: number | null;
  name: string;
  members: number;
  dependants: number;
}

export interface Summary {
  staffOnPayroll: number;
  enrolled: number;
  notEnrolled: number;
  awaitingCards: number;
  pendingProviderChanges: number;
  deductionConflicts: number;
  byScheme: GroupCount[];
  byProvider: GroupCount[];
}

export interface NotEnrolled {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
}

export interface PremiumLine {
  schemeId: number;
  schemeName: string;
  hmoName: string | null;
  staffProfileId: number;
  staffNumber: string;
  staffName: string;
  dependants: number;
  basic: number;
  premium: number;
  employeeShare: number;
  employerShare: number;
  deducted: boolean;
}

export interface SchemeTotal {
  schemeId: number;
  schemeName: string;
  hmoName: string | null;
  members: number;
  lives: number;
  premium: number;
  employeeShare: number;
  employerShare: number;
}

export interface PremiumSchedule {
  period: string;
  lines: PremiumLine[];
  totals: SchemeTotal[];
}

export interface DeductionConflict {
  enrolmentId: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  schemeName: string;
  manualDeductions: string[];
}

export const PROVIDER_TYPE: Record<ProviderType, string> = {
  HOSPITAL: 'Hospital',
  CLINIC: 'Clinic',
  PHARMACY: 'Pharmacy',
  LABORATORY: 'Laboratory',
  OTHER: 'Other',
};

export const PROVIDER_CHANGE_STATUS: Record<ProviderChangeStatus, { label: string; color: 'default' | 'success' | 'error' | 'warning' }> = {
  PENDING: { label: 'Waiting for HR', color: 'warning' },
  APPROVED: { label: 'Approved', color: 'success' },
  DECLINED: { label: 'Declined', color: 'error' },
  CANCELLED: { label: 'Withdrawn', color: 'default' },
};

export function formatMoney(value: number | null | undefined): string {
  if (value === null || value === undefined) return '';
  return `₦${value.toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

/** "5% of basic pay" or "₦12,000.00 a month". */
export function premiumText(basis: PremiumBasis, value: number): string {
  return basis === 'FIXED' ? `${formatMoney(value)} a month` : `${value}% of basic pay`;
}

/** "Spouse + 4 children (to age 18)". */
export function coverText(s: { maxSpouses: number; maxChildren: number; maxChildAge: number | null; maxOtherDependants: number }): string {
  const parts: string[] = [];
  if (s.maxSpouses > 0) parts.push(s.maxSpouses === 1 ? 'spouse' : `${s.maxSpouses} spouses`);
  if (s.maxChildren > 0) {
    parts.push(`${s.maxChildren} ${s.maxChildren === 1 ? 'child' : 'children'}${s.maxChildAge !== null ? ` (to age ${s.maxChildAge})` : ''}`);
  }
  if (s.maxOtherDependants > 0) parts.push(`${s.maxOtherDependants} other`);
  if (parts.length === 0) return 'Member only';
  const text = `Member + ${parts.join(' + ')}`;
  return text;
}

export function thisMonth(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export async function downloadPremiumsCsv(period: string, schemeId: number | ''): Promise<void> {
  const params: Record<string, string | number> = { period };
  if (schemeId !== '') params.schemeId = schemeId;
  const res = await httpClient.get<Blob>('/api/health-insurance/reports/premiums.csv', { params, responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `health-insurance-premiums-${period}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}
