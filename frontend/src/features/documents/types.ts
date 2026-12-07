import { httpClient } from '../../app/httpClient';

export type DocumentType = 'APPOINTMENT_LETTER' | 'CONTRACT' | 'CERTIFICATE' | 'IDENTIFICATION' | 'MEDICAL' | 'OTHER';
export const DOCUMENT_TYPES: DocumentType[] = ['APPOINTMENT_LETTER', 'CONTRACT', 'CERTIFICATE', 'IDENTIFICATION', 'MEDICAL', 'OTHER'];

export interface StaffDocument {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  docType: DocumentType;
  title: string;
  expiryDate: string | null;
  daysToExpiry: number | null;
  filename: string;
  sizeBytes: number;
  uploadedAt: string;
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

/** Downloads through the authenticated API (a plain link would not carry the bearer token). */
export async function downloadDocument(doc: StaffDocument): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/staff-documents/${doc.id}/file`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = doc.filename;
  a.click();
  URL.revokeObjectURL(url);
}

export function expiryChip(days: number | null): { label: string; color: 'default' | 'warning' | 'error' } {
  if (days === null) return { label: 'No expiry', color: 'default' };
  if (days < 0) return { label: `Expired ${-days}d ago`, color: 'error' };
  if (days <= 60) return { label: `Expires in ${days}d`, color: 'warning' };
  return { label: `Expires in ${days}d`, color: 'default' };
}
