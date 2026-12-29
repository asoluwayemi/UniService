import { httpClient } from '../../app/httpClient';

export type PeriodStatus = 'DRAFT' | 'OPEN' | 'CLOSED';
export type DeclarationStatus = 'DRAFT' | 'SUBMITTED' | 'SUPERSEDED';
export type ReviewStatus = 'PENDING' | 'REVIEWED' | 'FOLLOW_UP';
export type MyStatus = 'NOT_STARTED' | 'DRAFT' | 'SUBMITTED' | 'AMENDING';
export type ComplianceStatus = 'SUBMITTED' | 'LATE' | 'NOT_SUBMITTED';
export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';

type Row = Record<string, string | number | boolean | null>;

export interface DeclarationContent {
  properties: Row[];
  vehicles: Row[];
  shares: Row[];
  bankAccounts: Row[];
  liabilities: Row[];
  outsideInterests: Row[];
  gifts: Row[];
  relativesOnStaff: Row[];
  supplierInterests: Row[];
  otherConflicts: string | null;
}

export type ListKey = Exclude<keyof DeclarationContent, 'otherConflicts'>;

export const EMPTY_CONTENT: DeclarationContent = {
  properties: [], vehicles: [], shares: [], bankAccounts: [], liabilities: [], outsideInterests: [], gifts: [],
  relativesOnStaff: [], supplierInterests: [], otherConflicts: null,
};

export interface MyPeriod {
  id: number;
  title: string;
  instructions: string | null;
  opensOn: string;
  deadline: string;
  giftThreshold: number | null;
  open: boolean;
  pastDeadline: boolean;
  status: MyStatus;
  submittedAt: string | null;
  submittedVersions: number;
  late: boolean;
}

export interface VersionSummary { id: number; version: number; status: DeclarationStatus; submittedAt: string | null; late: boolean }

export interface MyDeclaration {
  period: MyPeriod;
  declarationId: number | null;
  version: number;
  status: DeclarationStatus;
  editable: boolean;
  content: DeclarationContent;
  versions: VersionSummary[];
}

export interface Counts { audience: number; submitted: number; late: number; notSubmitted: number; reviewed: number; followUp: number }

export interface ManagedPeriod {
  id: number;
  title: string;
  instructions: string | null;
  categories: StaffCategory[];
  audienceLabel: string;
  opensOn: string;
  deadline: string;
  giftThreshold: number | null;
  status: PeriodStatus;
  live: boolean;
  pastDeadline: boolean;
  counts: Counts;
}

export interface ComplianceRow {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  status: ComplianceStatus;
  declarationId: number | null;
  version: number | null;
  submittedAt: string | null;
  draftStarted: boolean;
  reviewStatus: ReviewStatus | null;
  reviewNote: string | null;
  reviewedBy: string | null;
}

export interface Compliance { period: ManagedPeriod; rows: ComplianceRow[] }

export interface DeclarationView {
  id: number;
  periodId: number;
  periodTitle: string;
  giftThreshold: number | null;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  version: number;
  status: DeclarationStatus;
  submittedAt: string | null;
  late: boolean;
  reviewStatus: ReviewStatus;
  reviewNote: string | null;
  reviewedAt: string | null;
  reviewedBy: string | null;
  content: DeclarationContent;
  versions: VersionSummary[];
}

// ---- the form, described once and used for both editing and reading ----

export interface FieldDef {
  key: string;
  label: string;
  type: 'text' | 'money' | 'year' | 'date' | 'select' | 'yesno';
  options?: Record<string, string>;
  required?: boolean;
  maxLength?: number;
}

export interface SectionDef {
  key: ListKey;
  title: string;
  help: string;
  group: 'Assets' | 'Liabilities' | 'Outside interests' | 'Gifts' | 'Conflicts of interest';
  fields: FieldDef[];
}

export const SECTIONS: SectionDef[] = [
  {
    key: 'properties', group: 'Assets', title: 'Land and property', help: 'Land, houses and other buildings you own in whole or in part.',
    fields: [
      { key: 'kind', label: 'Type', type: 'select', required: true, options: { LAND: 'Land', HOUSE: 'House', BUILDING: 'Other building', OTHER: 'Other' } },
      { key: 'location', label: 'Location', type: 'text', required: true, maxLength: 300 },
      { key: 'description', label: 'Description', type: 'text', maxLength: 500 },
      { key: 'ownership', label: 'Ownership', type: 'select', options: { SOLE: 'Sole', JOINT: 'Joint', FAMILY: 'Family', COMPANY: 'Through a company' } },
      { key: 'estimatedValue', label: 'Estimated value (₦)', type: 'money' },
      { key: 'yearAcquired', label: 'Year acquired', type: 'year' },
    ],
  },
  {
    key: 'vehicles', group: 'Assets', title: 'Vehicles', help: 'Cars, buses, motorcycles and other vehicles you own.',
    fields: [
      { key: 'makeAndModel', label: 'Make and model', type: 'text', required: true, maxLength: 200 },
      { key: 'year', label: 'Year', type: 'year' },
      { key: 'registrationNumber', label: 'Registration number', type: 'text', maxLength: 30 },
      { key: 'estimatedValue', label: 'Estimated value (₦)', type: 'money' },
    ],
  },
  {
    key: 'shares', group: 'Assets', title: 'Shares and investments', help: 'Shares, bonds and stakes in companies.',
    fields: [
      { key: 'company', label: 'Company', type: 'text', required: true, maxLength: 200 },
      { key: 'holding', label: 'Holding (e.g. 10,000 units)', type: 'text', maxLength: 100 },
      { key: 'estimatedValue', label: 'Estimated value (₦)', type: 'money' },
    ],
  },
  {
    key: 'bankAccounts', group: 'Assets', title: 'Bank accounts',
    help: 'Give only the type of account and the bank. Never enter an account number.',
    fields: [
      {
        key: 'accountType', label: 'Account type', type: 'select', required: true,
        options: { SAVINGS: 'Savings', CURRENT: 'Current', DOMICILIARY: 'Domiciliary', FIXED_DEPOSIT: 'Fixed deposit', OTHER: 'Other' },
      },
      { key: 'bankName', label: 'Bank', type: 'text', required: true, maxLength: 150 },
    ],
  },
  {
    key: 'liabilities', group: 'Liabilities', title: 'Liabilities', help: 'Mortgages, loans and other debts you owe.',
    fields: [
      {
        key: 'kind', label: 'Type', type: 'select', required: true,
        options: { MORTGAGE: 'Mortgage', BANK_LOAN: 'Bank loan', COOPERATIVE_LOAN: 'Cooperative loan', PERSONAL_LOAN: 'Personal loan', OTHER: 'Other' },
      },
      { key: 'creditor', label: 'Owed to', type: 'text', required: true, maxLength: 200 },
      { key: 'amountOutstanding', label: 'Amount outstanding (₦)', type: 'money' },
    ],
  },
  {
    key: 'outsideInterests', group: 'Outside interests', title: 'Outside employment and directorships',
    help: 'Other jobs, directorships, consultancies, partnerships and businesses.',
    fields: [
      {
        key: 'kind', label: 'Type', type: 'select', required: true,
        options: { EMPLOYMENT: 'Employment', DIRECTORSHIP: 'Directorship', CONSULTANCY: 'Consultancy', PARTNERSHIP: 'Partnership', BUSINESS: 'Own business', OTHER: 'Other' },
      },
      { key: 'organisation', label: 'Organisation', type: 'text', required: true, maxLength: 200 },
      { key: 'role', label: 'Role', type: 'text', maxLength: 200 },
      { key: 'paid', label: 'Paid', type: 'yesno' },
    ],
  },
  {
    key: 'gifts', group: 'Gifts', title: 'Gifts received', help: 'Gifts and hospitality worth more than the threshold for this period.',
    fields: [
      { key: 'description', label: 'Gift', type: 'text', required: true, maxLength: 300 },
      { key: 'giver', label: 'From', type: 'text', required: true, maxLength: 200 },
      { key: 'receivedOn', label: 'Received on', type: 'date' },
      { key: 'estimatedValue', label: 'Estimated value (₦)', type: 'money' },
    ],
  },
  {
    key: 'relativesOnStaff', group: 'Conflicts of interest', title: 'Relatives on staff', help: 'Relatives who also work for the university.',
    fields: [
      { key: 'name', label: 'Name', type: 'text', required: true, maxLength: 200 },
      { key: 'relationship', label: 'Relationship', type: 'text', required: true, maxLength: 100 },
      { key: 'unit', label: 'Unit', type: 'text', maxLength: 200 },
    ],
  },
  {
    key: 'supplierInterests', group: 'Conflicts of interest', title: 'Interests in university suppliers',
    help: 'Any interest you or your family have in a company that supplies the university.',
    fields: [
      { key: 'supplier', label: 'Supplier', type: 'text', required: true, maxLength: 200 },
      { key: 'nature', label: 'Nature of the interest', type: 'text', required: true, maxLength: 500 },
    ],
  },
];

/** Six or more digits in a row look like an account number; the server refuses them too. */
export const looksLikeAccountNumber = (s: string) => /\d[\d\s-]{4,}\d/.test(s);

export function rowProblems(section: SectionDef, row: Row): string[] {
  const out: string[] = [];
  for (const f of section.fields) {
    const v = row[f.key];
    if (f.required && (v === null || v === undefined || String(v).trim() === '')) out.push(`${f.label} is required`);
  }
  if (section.key === 'bankAccounts' && typeof row.bankName === 'string' && looksLikeAccountNumber(row.bankName)) {
    out.push('Do not enter an account number');
  }
  return out;
}

export function contentProblems(content: DeclarationContent): string[] {
  return SECTIONS.flatMap((s) => content[s.key].flatMap((r, i) => rowProblems(s, r).map((p) => `${s.title}, entry ${i + 1}: ${p}`)));
}

export function displayValue(f: FieldDef, v: string | number | boolean | null | undefined): string {
  if (v === null || v === undefined || v === '') return '—';
  if (f.type === 'select') return f.options?.[String(v)] ?? String(v);
  if (f.type === 'yesno') return v ? 'Yes' : 'No';
  if (f.type === 'money') return formatMoney(Number(v));
  if (f.type === 'date') return formatDate(String(v));
  return String(v);
}

export const STATUS_LABEL: Record<MyStatus, string> = {
  NOT_STARTED: 'Not started', DRAFT: 'Draft saved', SUBMITTED: 'Submitted', AMENDING: 'Amendment in progress',
};

export const COMPLIANCE_LABEL: Record<ComplianceStatus, string> = {
  SUBMITTED: 'Submitted', LATE: 'Submitted late', NOT_SUBMITTED: 'Not submitted',
};

export const REVIEW_LABEL: Record<ReviewStatus, string> = { PENDING: 'To review', REVIEWED: 'Reviewed', FOLLOW_UP: 'Follow-up' };

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function formatMoney(n: number | null | undefined): string {
  if (n === null || n === undefined || Number.isNaN(n)) return '—';
  return `₦${n.toLocaleString('en-NG', { maximumFractionDigits: 2 })}`;
}

/** Downloads the compliance list through the authenticated API (a plain link would not carry the token). */
export async function downloadComplianceCsv(period: { id: number; title: string }): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/declarations/periods/${period.id}/compliance.csv`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${period.title.replace(/[^A-Za-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'declarations'}-compliance.csv`;
  a.click();
  URL.revokeObjectURL(url);
}
