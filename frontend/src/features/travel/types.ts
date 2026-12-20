import { httpClient } from '../../app/httpClient';

export type TravelPurpose = 'CONFERENCE' | 'FIELDWORK' | 'OFFICIAL_MEETING' | 'TRAINING' | 'OTHER';
export type TransportMode = 'AIR' | 'ROAD' | 'RAIL' | 'SEA' | 'OTHER';
export type CostCategory = 'TRANSPORT' | 'ACCOMMODATION' | 'ALLOWANCE' | 'REGISTRATION' | 'OTHER';
export type TravelStatus = 'PENDING_HEAD' | 'PENDING_HR' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN';

export interface CostLine {
  category: CostCategory;
  description: string | null;
  amount: number;
}

export interface FileInfo {
  fileName: string;
  sizeBytes: number;
}

export interface LeaveOverlap {
  leaveId: number;
  leaveType: string | null;
  startDate: string;
  endDate: string;
}

export interface TravelRequest {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  purpose: TravelPurpose;
  purposeDetails: string;
  destination: string;
  international: boolean;
  departureDate: string;
  returnDate: string;
  days: number;
  transportMode: TransportMode;
  fundingSource: string;
  estimatedCost: number;
  costLines: CostLine[];
  supportingDocument: FileInfo | null;
  status: TravelStatus;
  headApproverName: string | null;
  headDecidedBy: string | null;
  headDecidedAt: string | null;
  headAmount: number | null;
  headComment: string | null;
  finalDecidedBy: string | null;
  finalDecidedAt: string | null;
  approvedAmount: number | null;
  finalComment: string | null;
  createdAt: string;
  withdrawnAt: string | null;
  reportDueDate: string | null;
  reportOverdue: boolean;
  reportSummary: string | null;
  reportActualCost: number | null;
  reportDocument: FileInfo | null;
  reportSubmittedAt: string | null;
  leaveOverlaps: LeaveOverlap[];
}

export interface Totals {
  count: number;
  estimated: number;
  approved: number;
  actual: number;
}

export interface ManageList {
  requests: TravelRequest[];
  totals: Totals;
}

export interface UnitOption {
  id: number;
  name: string;
}

export const PURPOSE: Record<TravelPurpose, string> = {
  CONFERENCE: 'Conference',
  FIELDWORK: 'Fieldwork',
  OFFICIAL_MEETING: 'Official meeting',
  TRAINING: 'Training',
  OTHER: 'Other',
};

export const TRANSPORT: Record<TransportMode, string> = {
  AIR: 'Air',
  ROAD: 'Road',
  RAIL: 'Rail',
  SEA: 'Sea',
  OTHER: 'Other',
};

export const COST: Record<CostCategory, string> = {
  TRANSPORT: 'Transport',
  ACCOMMODATION: 'Accommodation',
  ALLOWANCE: 'Allowances / per diem',
  REGISTRATION: 'Registration',
  OTHER: 'Other',
};

export const STATUS: Record<TravelStatus, { label: string; color: 'default' | 'warning' | 'success' | 'error' | 'info' }> = {
  PENDING_HEAD: { label: 'With head of unit', color: 'warning' },
  PENDING_HR: { label: 'With HR/finance', color: 'info' },
  APPROVED: { label: 'Approved', color: 'success' },
  REJECTED: { label: 'Not approved', color: 'error' },
  WITHDRAWN: { label: 'Withdrawn', color: 'default' },
};

const NAIRA = new Intl.NumberFormat('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export function naira(amount: number | null | undefined): string {
  return amount == null ? '' : `₦${NAIRA.format(amount)}`;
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

export function tripDates(t: Pick<TravelRequest, 'departureDate' | 'returnDate' | 'days'>): string {
  return `${formatDate(t.departureDate)} – ${formatDate(t.returnDate)} (${t.days} day${t.days === 1 ? '' : 's'})`;
}

export function needsReport(t: TravelRequest): boolean {
  return t.status === 'APPROVED' && !t.reportSubmittedAt;
}

/** Downloads the supporting document or the trip report's file through the authenticated API. */
export async function downloadFile(t: TravelRequest, which: 'document' | 'report-document'): Promise<void> {
  const info = which === 'document' ? t.supportingDocument : t.reportDocument;
  const res = await httpClient.get<Blob>(`/api/travel/${t.id}/${which}`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = info?.fileName ?? 'document';
  a.click();
  URL.revokeObjectURL(url);
}
