import { httpClient } from '../../app/httpClient';

export type MembershipStatus = 'APPLIED' | 'ACTIVE' | 'DECLINED' | 'CANCELLED';
export type RequestKind = 'CHANGE_AMOUNT' | 'WITHDRAWAL';
export type RequestStatus = 'PENDING' | 'APPROVED' | 'PAID' | 'DECLINED' | 'CANCELLED';
export type EntryType = 'ENTRANCE_FEE' | 'SAVINGS' | 'WITHDRAWAL';
export type LoanStatus = 'AWAITING_GUARANTORS' | 'PENDING_APPROVAL' | 'ACTIVE' | 'COMPLETED' | 'DECLINED' | 'CANCELLED';
export type GuarantorStatus = 'PENDING' | 'CONFIRMED' | 'DECLINED';

export interface Society {
  id: number;
  name: string;
  registrationNumber: string | null;
  monthlyMinimum: number;
  entranceFee: number;
  loanMultiple: number;
  maxLoanMonths: number;
  loanInterestRate: number;
  guarantorsRequired: number;
  active: boolean;
  members: number;
}

export interface SocietyInput {
  name: string;
  registrationNumber: string;
  monthlyMinimum: number;
  entranceFee: number;
  loanMultiple: number;
  maxLoanMonths: number;
  loanInterestRate: number;
  guarantorsRequired: number;
  active: boolean;
}

export interface Membership {
  id: number;
  societyId: number;
  societyName: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  status: MembershipStatus;
  monthlyAmount: number;
  currentMonthlyAmount: number;
  appliedOn: string;
  startPeriod: string | null;
  balance: number;
  entranceFeePaid: boolean;
  entranceFee: number;
  loanOutstanding: number;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
  standingDeductionWarning: string | null;
}

export interface StatementLine {
  id: number;
  date: string;
  period: string | null;
  type: EntryType;
  description: string;
  amount: number;
  balance: number;
}

export interface MemberRequest {
  id: number;
  membershipId: number;
  societyName: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  kind: RequestKind;
  amount: number;
  reason: string | null;
  status: RequestStatus;
  effectivePeriod: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
  paidOn: string | null;
  paymentReference: string | null;
  createdAt: string;
}

export interface Guarantor {
  id: number;
  membershipId: number;
  staffName: string;
  staffNumber: string;
  status: GuarantorStatus;
  respondedAt: string | null;
  note: string | null;
}

export interface ScheduleLine {
  period: string;
  amount: number;
  paid: number;
  settled: boolean;
}

export interface CoopLoan {
  id: number;
  membershipId: number;
  societyName: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  status: LoanStatus;
  principal: number;
  interestRate: number;
  totalRepayable: number;
  months: number;
  installment: number;
  startPeriod: string | null;
  purpose: string;
  repaid: number;
  outstanding: number;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
  createdAt: string;
  guarantors: Guarantor[];
  schedule: ScheduleLine[];
  repayments: { id: number; amount: number; source: string; period: string | null; paidOn: string; note: string | null }[];
}

export interface LoanLimit {
  balance: number;
  multiple: number;
  outstanding: number;
  available: number;
  maxMonths: number;
  interestRate: number;
  guarantorsRequired: number;
}

export interface MemberOption {
  membershipId: number;
  staffName: string;
  staffNumber: string;
}

export interface MembershipDetail {
  membership: Membership;
  statement: StatementLine[];
  loans: CoopLoan[];
  requests: MemberRequest[];
  loanLimit: LoanLimit | null;
  withdrawable: number;
  possibleGuarantors: MemberOption[];
}

export interface GuaranteeAsk {
  guarantorId: number;
  loanId: number;
  societyName: string;
  borrowerName: string;
  principal: number;
  months: number;
  purpose: string;
  askedAt: string;
}

export interface MyCooperative {
  societies: Society[];
  memberships: MembershipDetail[];
  guaranteeAsks: GuaranteeAsk[];
}

export interface ContributionRow {
  period: string;
  membershipId: number;
  societyName: string;
  staffNumber: string;
  staffName: string;
  savings: number;
  entranceFee: number;
  loanRepayment: number;
  total: number;
}

export interface Contributions {
  period: string;
  societyId: number | null;
  rows: ContributionRow[];
  totalSavings: number;
  totalEntranceFees: number;
  totalLoanRepayments: number;
  total: number;
}

type Tone = 'default' | 'info' | 'success' | 'warning' | 'error';

export const MEMBERSHIP_STATUS: Record<MembershipStatus, { label: string; color: Tone }> = {
  APPLIED: { label: 'Waiting for approval', color: 'info' },
  ACTIVE: { label: 'Member', color: 'success' },
  DECLINED: { label: 'Declined', color: 'error' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export const REQUEST_STATUS: Record<RequestStatus, { label: string; color: Tone }> = {
  PENDING: { label: 'Waiting for a decision', color: 'info' },
  APPROVED: { label: 'Approved', color: 'success' },
  PAID: { label: 'Paid', color: 'success' },
  DECLINED: { label: 'Declined', color: 'error' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export const LOAN_STATUS: Record<LoanStatus, { label: string; color: Tone }> = {
  AWAITING_GUARANTORS: { label: 'Waiting for guarantors', color: 'info' },
  PENDING_APPROVAL: { label: 'With the cooperative officer', color: 'warning' },
  ACTIVE: { label: 'Being repaid', color: 'success' },
  COMPLETED: { label: 'Repaid', color: 'default' },
  DECLINED: { label: 'Declined', color: 'error' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export const REQUEST_KIND: Record<RequestKind, string> = {
  CHANGE_AMOUNT: 'Change monthly savings',
  WITHDRAWAL: 'Withdrawal',
};

/** Equal monthly installments rounded up to the kobo, as the server works them out. */
export function installmentFor(total: number, months: number): number {
  if (!(total > 0) || !(months >= 1)) return 0;
  return Math.ceil((total * 100) / months) / 100;
}

/** Principal plus the society's flat interest, rounded to the kobo. */
export function totalRepayable(principal: number, ratePercent: number): number {
  return Math.round(principal * (1 + ratePercent / 100) * 100) / 100;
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

/** Downloads a month's contributions as CSV through the authenticated API (a plain link would not carry the token). */
export async function downloadContributionsCsv(period: string, societyId: number | ''): Promise<void> {
  const params: Record<string, string | number> = { period };
  if (societyId !== '') params.societyId = societyId;
  const res = await httpClient.get<Blob>('/api/cooperative/contributions.csv', { params, responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `cooperative-contributions-${period}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}
