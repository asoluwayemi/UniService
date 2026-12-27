import { httpClient } from '../../app/httpClient';

export type WelfareType = 'BEREAVEMENT' | 'WEDDING' | 'CHILDBIRTH' | 'SERIOUS_ILLNESS' | 'OTHER';
export type WelfareStatus = 'SUBMITTED' | 'APPROVED' | 'DECLINED' | 'PAID' | 'CANCELLED';

export const WELFARE_TYPES: WelfareType[] = ['BEREAVEMENT', 'WEDDING', 'CHILDBIRTH', 'SERIOUS_ILLNESS', 'OTHER'];

export const WELFARE_TYPE: Record<WelfareType, string> = {
  BEREAVEMENT: 'Bereavement of a close relative',
  WEDDING: 'Wedding',
  CHILDBIRTH: 'Childbirth',
  SERIOUS_ILLNESS: 'Serious illness',
  OTHER: 'Other',
};

export const WELFARE_STATUS: Record<WelfareStatus, { label: string; color: 'default' | 'info' | 'success' | 'error' }> = {
  SUBMITTED: { label: 'Waiting for a decision', color: 'info' },
  APPROVED: { label: 'Approved, to be paid', color: 'success' },
  DECLINED: { label: 'Declined', color: 'error' },
  PAID: { label: 'Paid', color: 'success' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export interface WelfareAmount {
  type: WelfareType;
  label: string;
  amount: number | null;
}

export interface WelfareRequest {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  type: WelfareType;
  typeLabel: string;
  note: string;
  hasDocument: boolean;
  documentName: string | null;
  raisedBy: string;
  raisedByHr: boolean;
  status: WelfareStatus;
  amount: number | null;
  standardAmount: number | null;
  decidedBy: string | null;
  decidedAt: string | null;
  decisionNote: string | null;
  paidOn: string | null;
  paymentReference: string | null;
  createdAt: string;
}

export interface MyWelfare {
  requests: WelfareRequest[];
  amounts: WelfareAmount[];
}

export interface StaffOption {
  id: number;
  staffName: string;
  staffNumber: string;
}

/** The request as a JSON part named data, with an optional document named file. */
export function welfareForm(data: { type: WelfareType; note: string; staffProfileId?: number }, file: File | null): FormData {
  const form = new FormData();
  form.append('data', new Blob([JSON.stringify(data)], { type: 'application/json' }));
  if (file) form.append('file', file);
  return form;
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

export function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Opens a supporting document through the authenticated API (a plain link would not carry the bearer token). */
export async function openDocument(path: string): Promise<void> {
  const res = await httpClient.get<Blob>(path, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  window.open(url, '_blank', 'noopener');
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
