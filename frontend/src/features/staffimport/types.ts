import { httpClient } from '../../app/httpClient';

export type RowAction = 'NEW' | 'UPDATE' | 'UNCHANGED' | 'ERROR';
export type ImportMode = 'ALL_OR_NOTHING' | 'SKIP_ERRORS';
export type ImportStatus = 'PREVIEWED' | 'IMPORTED' | 'DISCARDED';

export interface CellProblem { column: string; message: string }

export interface PreviewRow {
  rowNumber: number;
  staffNumber: string | null;
  name: string | null;
  action: RowAction;
  changes: string[];
  errors: CellProblem[];
}

export interface Preview {
  id: number;
  fileName: string;
  totalRows: number;
  newRows: number;
  updateRows: number;
  unchangedRows: number;
  errorRows: number;
  ignoredColumns: string[];
  setPasswordLinksAvailable: boolean;
  rows: PreviewRow[];
}

export interface ImportSummary {
  id: number;
  fileName: string;
  status: ImportStatus;
  mode: ImportMode | null;
  totalRows: number;
  newRows: number;
  updateRows: number;
  unchangedRows: number;
  errorRows: number;
  createdCount: number;
  updatedCount: number;
  skippedCount: number;
  linksSent: number;
  uploadedBy: string | null;
  uploadedAt: string | null;
  importedBy: string | null;
  importedAt: string | null;
  hasErrorReport: boolean;
}

export const ACTION_LABEL: Record<RowAction, { label: string; color: 'success' | 'info' | 'default' | 'error' }> = {
  NEW: { label: 'New', color: 'success' },
  UPDATE: { label: 'Update', color: 'info' },
  UNCHANGED: { label: 'No change', color: 'default' },
  ERROR: { label: 'Problem', color: 'error' },
};

/** The template's columns, with what each accepts. */
export const COLUMN_GUIDE: { column: string; hint: string }[] = [
  { column: 'Staff number', hint: 'Always needed. An existing number updates that staff member; a new one adds them.' },
  { column: 'First name, Last name, Email', hint: 'Needed for new staff. Email must not belong to another staff member.' },
  { column: 'Phone', hint: 'Digits, spaces and an optional leading +.' },
  { column: 'Gender', hint: 'Male, Female or Other (M and F work too).' },
  { column: 'Date of birth, Date of first appointment, Date of hire', hint: 'YYYY-MM-DD (or DD/MM/YYYY). Date of hire is needed for new staff.' },
  { column: 'Staff category', hint: 'Academic or Non-academic. Needed for new staff.' },
  { column: 'Employment type', hint: 'Full time (default), Part time, Contract or Adjunct.' },
  { column: 'Unit', hint: 'The unit code or exact name, as on the Organisation page.' },
  { column: 'Designation', hint: 'For example Lecturer II or Senior Executive Officer.' },
  { column: 'Grade level, Grade step', hint: 'Whole numbers on the salary scale; give both for new staff.' },
  { column: 'Employment status', hint: 'Active (default), On leave, Suspended or Separated.' },
  { column: 'Bank name, Bank account name, Bank account number', hint: 'Account number in digits.' },
];

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleString('en-GB', {
    day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  });
}

/** Downloads through the authenticated API (a plain link would not carry the bearer token). */
export async function download(path: string, fileName: string): Promise<void> {
  const res = await httpClient.get<Blob>(path, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(url);
}
