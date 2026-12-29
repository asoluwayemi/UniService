export type CheckType = 'PRE_EMPLOYMENT' | 'PERIODIC' | 'RETURN_TO_WORK';
export type Outcome = 'FIT' | 'FIT_WITH_RESTRICTIONS' | 'UNFIT' | 'REVIEW';
export type Scheme = 'NHIS' | 'HMO' | 'OTHER';
export type Relationship = 'SPOUSE' | 'CHILD' | 'PARENT' | 'OTHER';
export type ChangeType = 'ADD' | 'REMOVE';
export type ChangeStatus = 'PENDING' | 'APPROVED' | 'DECLINED' | 'CANCELLED';

export interface FitnessCheck {
  id: number;
  staffProfileId: number;
  checkType: CheckType;
  checkDate: string;
  examiner: string;
  outcome: Outcome;
  restrictions: string | null;
  reviewDate: string | null;
  nextDueDate: string | null;
  current: boolean;
  /** Only for medical staff and the owner; always null for HR. */
  clinicalNotes: string | null;
}

export interface SickNote {
  id: number;
  staffProfileId: number;
  startDate: string;
  endDate: string;
  numberOfDays: number;
  label: string;
  recordedAsLeave: boolean;
  issuingDoctor: string | null;
  reason: string | null;
}

export interface Dependant {
  id: number;
  fullName: string;
  relationship: Relationship;
  dateOfBirth: string | null;
  cardNumber?: string | null;
}

export interface Enrolment {
  id: number;
  scheme: Scheme;
  hmoName: string | null;
  /** The principal's card number; null until the HMO issues it. */
  membershipNumber: string | null;
  plan: string | null;
  startDate: string;
  endDate: string | null;
  dependants: Dependant[];
  healthSchemeId?: number | null;
  healthSchemeName?: string | null;
  providerName?: string | null;
}

export interface DependantChange {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  changeType: ChangeType;
  dependantId: number | null;
  fullName: string;
  relationship: Relationship;
  dateOfBirth: string | null;
  status: ChangeStatus;
  decisionComment: string | null;
  createdAt: string;
  decidedAt: string | null;
}

export interface MedicalFile {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  clinicalAccess: boolean;
  fitnessChecks: FitnessCheck[];
  sickNotes: SickNote[];
  insurance: Enrolment | null;
  dependantRequests: DependantChange[];
}

export interface StaffOption {
  id: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
}

export interface DueCheck {
  fitnessCheckId: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  lastCheckType: CheckType;
  lastOutcome: Outcome;
  nextDueDate: string;
  overdue: boolean;
}

export const CHECK_TYPE: Record<CheckType, string> = {
  PRE_EMPLOYMENT: 'Pre-employment medical',
  PERIODIC: 'Periodic check',
  RETURN_TO_WORK: 'Return to work',
};

export const OUTCOME: Record<Outcome, { label: string; color: 'success' | 'warning' | 'error' | 'info' }> = {
  FIT: { label: 'Fit', color: 'success' },
  FIT_WITH_RESTRICTIONS: { label: 'Fit with restrictions', color: 'warning' },
  UNFIT: { label: 'Unfit', color: 'error' },
  REVIEW: { label: 'Review', color: 'info' },
};

export const SCHEME: Record<Scheme, string> = { NHIS: 'NHIS', HMO: 'HMO', OTHER: 'Other scheme' };

export const RELATIONSHIP: Record<Relationship, string> = {
  SPOUSE: 'Spouse',
  CHILD: 'Child',
  PARENT: 'Parent',
  OTHER: 'Other',
};

export const CHANGE_STATUS: Record<ChangeStatus, { label: string; color: 'default' | 'success' | 'error' | 'warning' }> = {
  PENDING: { label: 'Waiting for approval', color: 'warning' },
  APPROVED: { label: 'Approved', color: 'success' },
  DECLINED: { label: 'Declined', color: 'error' },
  CANCELLED: { label: 'Withdrawn', color: 'default' },
};

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function dateRange(from: string, to: string): string {
  return from === to ? formatDate(from) : `${formatDate(from)} – ${formatDate(to)}`;
}
