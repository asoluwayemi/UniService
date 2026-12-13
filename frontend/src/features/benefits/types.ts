export type PensionBasis = 'BASIC' | 'BASIC_AND_ALLOWANCES';
export type BenefitType = 'HEALTH_INSURANCE' | 'LIFE_INSURANCE' | 'HOUSING' | 'TRANSPORT' | 'OTHER';

export const BENEFIT_TYPES: BenefitType[] = ['HEALTH_INSURANCE', 'LIFE_INSURANCE', 'HOUSING', 'TRANSPORT', 'OTHER'];

export interface PensionSettings {
  employeeRate: number;
  employerRate: number;
  basis: PensionBasis;
  gratuityMonthsPerYear: number;
  gratuityMinYears: number;
  updatedBy: string | null;
}

export interface PensionAccount {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string | null;
  hasAccount: boolean;
  pfaName: string | null;
  rsaPin: string | null;
  exempt: boolean;
  exemptionReason: string | null;
}

export interface BenefitPlan {
  id: number;
  name: string;
  benefitType: BenefitType;
  provider: string | null;
  description: string | null;
  employeeMonthlyCost: number;
  employerMonthlyCost: number;
  active: boolean;
  activeMembers: number;
}

export interface BenefitEnrollment {
  id: number;
  planId: number;
  planName: string;
  benefitType: BenefitType;
  provider: string | null;
  employeeMonthlyCost: number;
  employerMonthlyCost: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  dependants: number;
  startDate: string;
  endDate: string | null;
  active: boolean;
}

export interface RemittanceRow {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  pfaName: string;
  rsaPin: string | null;
  employee: number;
  employer: number;
  total: number;
}

export interface Remittance {
  period: string;
  runStatus: 'DRAFT' | 'FINALIZED';
  rows: RemittanceRow[];
  byPfa: { pfaName: string; staffCount: number; total: number }[];
  totalEmployee: number;
  totalEmployer: number;
  total: number;
}

export interface Gratuity {
  staffProfileId: number;
  staffName: string;
  serviceStart: string;
  asOf: string;
  completedYears: number;
  monthlyBasic: number;
  monthsPerYear: number;
  minYears: number;
  eligible: boolean;
  amount: number;
}

export interface MyBenefits {
  pension: PensionAccount;
  pensionEmployeeToDate: number;
  pensionEmployerToDate: number;
  enrollments: BenefitEnrollment[];
  gratuity: Gratuity | null;
  settings: PensionSettings;
}

export function money(value: number): string {
  return value.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function label(value: string): string {
  const words = value.toLowerCase().split('_').join(' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export function basisLabel(b: PensionBasis): string {
  return b === 'BASIC' ? 'basic pay' : 'basic pay plus allowances';
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}
