export type LoanKind = 'SALARY_ADVANCE' | 'COOPERATIVE' | 'CAR' | 'HOUSING' | 'PERSONAL';
export type LoanStatus = 'REQUESTED' | 'ACTIVE' | 'COMPLETED' | 'REJECTED' | 'CANCELLED';

export const KIND_LABEL: Record<LoanKind, string> = {
  SALARY_ADVANCE: 'Salary advance', COOPERATIVE: 'Cooperative loan', CAR: 'Car loan', HOUSING: 'Housing loan', PERSONAL: 'Personal loan',
};

export const STATUS_LABEL: Record<LoanStatus, string> = {
  REQUESTED: 'Waiting for decision', ACTIVE: 'Being repaid', COMPLETED: 'Repaid', REJECTED: 'Not approved', CANCELLED: 'Cancelled',
};

export const STATUS_COLOR: Record<LoanStatus, 'default' | 'warning' | 'info' | 'success' | 'error'> = {
  REQUESTED: 'warning', ACTIVE: 'info', COMPLETED: 'success', REJECTED: 'error', CANCELLED: 'default',
};

export interface Repayment {
  id: number;
  amount: number;
  source: 'PAYROLL' | 'MANUAL';
  period: string | null;
  paidOn: string;
  note: string | null;
  recordedBy: string | null;
}

export interface Loan {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  kind: LoanKind;
  kindLabel: string;
  status: LoanStatus;
  principal: number;
  interestRate: number;
  totalRepayable: number;
  months: number;
  installment: number;
  startPeriod: string | null;
  /** Projected last deduction month while being repaid. */
  endPeriod: string | null;
  repaid: number;
  outstanding: number;
  purpose: string | null;
  decisionComment: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
  createdAt: string | null;
  repayments: Repayment[];
}

export interface Deduction {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  name: string;
  monthlyAmount: number;
  startPeriod: string;
  endPeriod: string | null;
  current: boolean;
  note: string | null;
}

export interface Limits {
  monthlyBasic: number | null;
  maxMonthlyRepayment: number;
  committedMonthly: number;
  availableMonthly: number;
  maxAdvance: number;
  advanceMaxMonths: number;
  maxLoan: number;
  loanMaxMonths: number;
}

export interface MyLoans {
  loans: Loan[];
  deductions: Deduction[];
  limits: Limits;
}

export interface StaffOption {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
}

export function naira(value: number): string {
  return `\u20A6${Number(value).toLocaleString('en-GB', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

/** "2027-01" -> "Jan 2027". */
export function monthLabel(period: string | null): string {
  if (!period) return '—';
  const [y, m] = period.split('-').map(Number);
  return new Date(y, m - 1, 1).toLocaleDateString('en-GB', { month: 'short', year: 'numeric' });
}

/** The month after today's, as yyyy-MM: the earliest sensible first deduction. */
export function nextMonth(today = new Date()): string {
  const d = new Date(today.getFullYear(), today.getMonth() + 1, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function thisMonth(today = new Date()): string {
  return `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}`;
}

/** Equal installments rounded up to the kobo, as the server does. */
export function installmentFor(total: number, months: number): number {
  if (!total || !months) return 0;
  return Math.ceil((total / months) * 100 - 1e-9) / 100;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}
