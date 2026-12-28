import { httpClient } from '../../app/httpClient';

export type PublicationCategory = 'JOURNAL' | 'BOOK' | 'BOOK_CHAPTER' | 'CONFERENCE' | 'PATENT' | 'OTHER';

export const CATEGORY_LABELS: Record<PublicationCategory, string> = {
  JOURNAL: 'Journal article',
  BOOK: 'Book',
  BOOK_CHAPTER: 'Book chapter',
  CONFERENCE: 'Conference paper',
  PATENT: 'Patent',
  OTHER: 'Other',
};

export interface AuthorInput {
  name: string;
  staffProfileId: number | null;
}

export interface PublicationInput {
  category: PublicationCategory;
  title: string;
  year: number | null;
  authors: AuthorInput[];
  venue: string | null;
  volume: string | null;
  issue: string | null;
  pages: string | null;
  doi: string | null;
  url: string | null;
  documentUrl: string | null;
  indexedScopus: boolean;
  indexedWos: boolean;
  indexedOther: string | null;
}

export interface AuthorView {
  position: number;
  name: string;
  staffProfileId: number | null;
  staffName: string | null;
}

export interface Publication {
  id: number;
  category: PublicationCategory;
  title: string;
  authors: AuthorView[];
  venue: string | null;
  year: number;
  volume: string | null;
  issue: string | null;
  pages: string | null;
  doi: string | null;
  url: string | null;
  documentUrl: string | null;
  indexedScopus: boolean;
  indexedWos: boolean;
  indexedOther: string | null;
  verified: boolean;
  verifiedAt: string | null;
  verifiedByName: string | null;
  showOnProfile: boolean;
  ownerId: number;
  ownerName: string;
  department: string;
  recordedByMe: boolean;
}

export interface ImportRow {
  index: number;
  publication: PublicationInput;
  duplicate: boolean;
  duplicateReason: string | null;
  problems: string[];
}

export interface ImportPreview {
  format: string;
  rows: ImportRow[];
  duplicates: number;
}

export interface ImportResult {
  saved: number;
  skipped: number;
  skippedTitles: string[];
}

export interface StaffOption {
  id: number;
  name: string;
  staffNumber: string;
  department: string;
}

export type FunderType = 'TETFUND' | 'INTERNATIONAL' | 'INDUSTRY' | 'INTERNAL' | 'OTHER';
export type GrantStatus = 'APPLIED' | 'AWARDED' | 'ONGOING' | 'COMPLETED' | 'DECLINED';
export type InvestigatorRole = 'PRINCIPAL_INVESTIGATOR' | 'CO_INVESTIGATOR';
export type ReportKind = 'INTERIM' | 'FINAL';
export type ReportState = 'SUBMITTED' | 'OVERDUE' | 'DUE' | 'UPCOMING';

export const FUNDER_LABELS: Record<FunderType, string> = {
  TETFUND: 'TETFund',
  INTERNATIONAL: 'International',
  INDUSTRY: 'Industry',
  INTERNAL: 'Internal',
  OTHER: 'Other',
};

export const GRANT_STATUS_LABELS: Record<GrantStatus, string> = {
  APPLIED: 'Applied',
  AWARDED: 'Awarded',
  ONGOING: 'Ongoing',
  COMPLETED: 'Completed',
  DECLINED: 'Declined',
};

export const ROLE_LABELS: Record<InvestigatorRole, string> = {
  PRINCIPAL_INVESTIGATOR: 'Principal investigator',
  CO_INVESTIGATOR: 'Co-investigator',
};

export const REPORT_STATE_LABELS: Record<ReportState, string> = {
  SUBMITTED: 'Filed',
  OVERDUE: 'Overdue',
  DUE: 'Due soon',
  UPCOMING: 'Upcoming',
};

export interface GrantInput {
  title: string;
  funder: string;
  funderType: FunderType;
  amount: number | null;
  currency: string;
  rateToNaira: number | null;
  startDate: string | null;
  endDate: string | null;
  status: GrantStatus;
  myRole: InvestigatorRole;
  piStaffProfileId: number | null;
  externalPiName: string | null;
  coInvestigatorIds: number[];
  description: string | null;
}

export interface Investigator {
  staffProfileId: number;
  name: string;
  role: InvestigatorRole;
}

export interface GrantReport {
  id: number;
  kind: ReportKind;
  dueDate: string;
  state: ReportState;
  submittedAt: string | null;
  summary: string | null;
  hasDocument: boolean;
}

export interface Grant {
  id: number;
  title: string;
  funder: string;
  funderType: FunderType;
  amount: number;
  currency: string;
  rateToNaira: number;
  amountNaira: number;
  startDate: string | null;
  endDate: string | null;
  status: GrantStatus;
  piName: string | null;
  externalPiName: string | null;
  description: string | null;
  recordedById: number;
  recordedByName: string;
  department: string;
  investigators: Investigator[];
  reports: GrantReport[];
  canEdit: boolean;
  reportingLead: boolean;
  myRole: InvestigatorRole | null;
}

export interface TotalRow {
  key: string;
  count: number;
  naira: number;
}

export interface CurrencyTotal {
  currency: string;
  count: number;
  amount: number;
  naira: number;
}

export interface GrantTotals {
  year: number | null;
  count: number;
  totalNaira: number;
  byFunder: TotalRow[];
  byFunderType: TotalRow[];
  byDepartment: TotalRow[];
  byYear: TotalRow[];
  byCurrency: CurrencyTotal[];
}

export interface StatRow {
  department: string;
  staffProfileId: number | null;
  staffName: string | null;
  year: number;
  count: number;
  indexed: number;
}

export interface PublicationStats {
  total: number;
  verified: number;
  indexed: number;
  indexedShare: number;
  years: number[];
  byDepartment: StatRow[];
  byStaff: StatRow[];
}

export interface PromotionOutput {
  since: string | null;
  count: number;
  indexed: number;
  publications: Publication[];
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function naira(n: number | null | undefined): string {
  return '₦' + Number(n ?? 0).toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function money(amount: number, currency: string): string {
  return `${currency} ${Number(amount).toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** "Obi A, Bello T (2024). Title. Journal 13(2), 101-115." */
export function citation(p: Publication): string {
  const authors = p.authors.map((a) => a.name).join(', ');
  let venue = p.venue ?? '';
  if (p.volume) venue += ` ${p.volume}`;
  if (p.issue) venue += `(${p.issue})`;
  if (p.pages) venue += `${venue ? ', ' : ''}${p.pages}`;
  return [authors && `${authors} (${p.year})`, p.title, venue.trim()].filter(Boolean).join('. ') + '.';
}

/** Fetches a file from the API and saves it under the given name. */
export async function download(url: string, fileName: string): Promise<void> {
  const res = await httpClient.get<Blob>(url, { responseType: 'blob' });
  const href = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = href;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(href);
}

export function emptyPublication(): PublicationInput {
  return {
    category: 'JOURNAL', title: '', year: new Date().getFullYear(), authors: [{ name: '', staffProfileId: null }], venue: null,
    volume: null, issue: null, pages: null, doi: null, url: null, documentUrl: null, indexedScopus: false, indexedWos: false,
    indexedOther: null,
  };
}

export function toInput(p: Publication): PublicationInput {
  return {
    category: p.category, title: p.title, year: p.year,
    authors: p.authors.map((a) => ({ name: a.name, staffProfileId: a.staffProfileId })), venue: p.venue, volume: p.volume,
    issue: p.issue, pages: p.pages, doi: p.doi, url: p.url, documentUrl: p.documentUrl, indexedScopus: p.indexedScopus,
    indexedWos: p.indexedWos, indexedOther: p.indexedOther,
  };
}
