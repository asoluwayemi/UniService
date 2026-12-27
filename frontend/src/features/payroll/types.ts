import { httpClient } from '../../app/httpClient';

export interface SalaryScale { id: number; gradeLevel: number; gradeStep: number; annualBasic: number }

export interface PayComponent {
  id: number;
  name: string;
  componentType: 'ALLOWANCE' | 'DEDUCTION';
  calcMode: 'PERCENT_OF_BASIC' | 'FIXED';
  value: number;
  active: boolean;
}

export interface PayrollRun {
  id: number;
  period: string;
  status: 'DRAFT' | 'FINALIZED';
  staffCount: number;
  skippedCount: number;
  totalGross: number;
  totalDeductions: number;
  totalNet: number;
  finalizedBy: string | null;
  finalizedAt: string | null;
  /** Staff left out because their salary is held, e.g. pending verification. */
  heldCount?: number;
  /** One line per held staff member: name, staff number and the reason. */
  held?: string[];
}

export interface PayslipLine { name: string; componentType: 'ALLOWANCE' | 'DEDUCTION'; amount: number }

export interface Payslip {
  id: number;
  period: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  basic: number;
  gross: number;
  totalDeductions: number;
  net: number;
  lines: PayslipLine[];
  pensionEmployee: number;
  pensionEmployer: number;
  benefitsEmployer: number;
}

export function money(value: number): string {
  return value.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

/** "January 2027" for a "2027-01" payroll period. */
export function periodLabel(period: string): string {
  const [y, m] = period.split('-').map(Number);
  if (!y || !m) return period;
  return new Date(y, m - 1, 1).toLocaleDateString('en-GB', { month: 'long', year: 'numeric' });
}

/** Saves the payslip as a PDF, through the authenticated API (a plain link would not carry the bearer token). */
export async function downloadPayslipPdf(slip: Pick<Payslip, 'id' | 'period'>): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/payroll/payslips/${slip.id}/pdf`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `payslip-${slip.period}.pdf`;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}
