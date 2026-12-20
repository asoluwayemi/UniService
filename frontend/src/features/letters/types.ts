import { httpClient } from '../../app/httpClient';

export type LetterRequestStatus = 'REQUESTED' | 'ISSUED' | 'DECLINED' | 'CANCELLED';

export interface LetterTemplate {
  id: number;
  code: string;
  name: string;
  heading: string;
  addressee: string | null;
  body: string;
  closing: string;
  selfService: boolean;
  active: boolean;
}

export interface Placeholder { key: string; description: string }

export interface IssuedLetter {
  id: number;
  referenceNo: string;
  verificationCode: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  templateName: string | null;
  heading: string;
  addressee: string | null;
  body: string;
  closing: string;
  signatoryName: string;
  signatoryTitle: string;
  issuedBy: string;
  issuedAt: string;
  revokedAt: string | null;
  revokeReason: string | null;
}

export interface LetterRequest {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string | null;
  templateId: number;
  templateName: string;
  purpose: string;
  addressee: string | null;
  status: LetterRequestStatus;
  decisionComment: string | null;
  createdAt: string;
  decidedAt: string | null;
  issuedLetterId: number | null;
}

export interface MyLetters {
  letters: IssuedLetter[];
  requests: LetterRequest[];
  requestable: { id: number; name: string; heading: string }[];
}

export interface StaffOption { id: number; staffName: string; staffNumber: string; orgUnitName: string | null }

export interface Preview { heading: string; addressee: string | null; body: string; closing: string; missing: string[] }

export interface Verification {
  valid: boolean;
  status: 'VALID' | 'REVOKED' | 'NOT_FOUND';
  referenceNo: string | null;
  heading: string | null;
  staffName: string | null;
  issuedAt: string | null;
  revokedAt: string | null;
  institution: string;
}

export const REQUEST_STATUS: Record<LetterRequestStatus, { label: string; color: 'default' | 'warning' | 'success' | 'error' }> = {
  REQUESTED: { label: 'With HR', color: 'warning' },
  ISSUED: { label: 'Issued', color: 'success' },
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

/** Downloads a letter PDF through the authenticated API (a plain link would not carry the bearer token). */
export async function downloadLetter(letter: Pick<IssuedLetter, 'id' | 'referenceNo'>, mine: boolean): Promise<void> {
  const path = mine ? `/api/letters/mine/${letter.id}/pdf` : `/api/letters/${letter.id}/pdf`;
  const res = await httpClient.get<Blob>(path, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${letter.referenceNo.replace(/[^A-Za-z0-9]+/g, '-')}.pdf`;
  a.click();
  URL.revokeObjectURL(url);
}
