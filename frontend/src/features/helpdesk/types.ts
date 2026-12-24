import { httpClient } from '../../app/httpClient';

export type HelpdeskCategory =
  | 'PAYSLIP_SALARY' | 'RECORDS_CORRECTION' | 'LEAVE' | 'LETTERS_DOCUMENTS' | 'PENSION_BENEFITS' | 'ID_CARD' | 'OTHER';
export type TicketStatus = 'OPEN' | 'IN_PROGRESS' | 'WAITING_ON_STAFF' | 'RESOLVED' | 'CLOSED';
export type TicketPriority = 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT';

export interface FileInfo {
  fileName: string;
  sizeBytes: number;
}

export interface MessageView {
  id: number;
  authorName: string;
  fromHr: boolean;
  internal: boolean;
  body: string;
  attachment: FileInfo | null;
  createdAt: string;
}

export interface TicketSummary {
  id: number;
  reference: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  category: HelpdeskCategory;
  subject: string;
  status: TicketStatus;
  priority: TicketPriority;
  assigneeId: number | null;
  assigneeName: string | null;
  createdAt: string;
  updatedAt: string;
  firstReplyDue: string;
  resolutionDue: string;
  firstRepliedAt: string | null;
  resolvedAt: string | null;
  closedAt: string | null;
  autoClosed: boolean;
  reopenUntil: string | null;
  firstReplyOverdue: boolean;
  resolutionOverdue: boolean;
  overdue: boolean;
}

export interface TicketDetail {
  ticket: TicketSummary;
  messages: MessageView[];
  canReopen: boolean;
}

export interface Officer {
  id: number;
  name: string;
}

export interface ServiceTarget {
  category: HelpdeskCategory;
  firstReplyDays: number;
  resolutionDays: number;
}

export interface MonthCount {
  month: string;
  category: HelpdeskCategory;
  count: number;
}

export interface CategoryStats {
  category: HelpdeskCategory;
  tickets: number;
  averageFirstReplyHours: number | null;
  averageResolutionHours: number | null;
  firstReplyTargetMetPercent: number | null;
}

export interface Report {
  from: string;
  to: string;
  tickets: number;
  averageFirstReplyHours: number | null;
  averageResolutionHours: number | null;
  byMonth: MonthCount[];
  byCategory: CategoryStats[];
}

export const CATEGORY: Record<HelpdeskCategory, string> = {
  PAYSLIP_SALARY: 'Payslip / salary',
  RECORDS_CORRECTION: 'Records correction',
  LEAVE: 'Leave',
  LETTERS_DOCUMENTS: 'Letters & documents',
  PENSION_BENEFITS: 'Pension / benefits',
  ID_CARD: 'ID card',
  OTHER: 'Other',
};

type ChipColor = 'default' | 'warning' | 'success' | 'error' | 'info' | 'primary';

export const STATUS: Record<TicketStatus, { label: string; color: ChipColor }> = {
  OPEN: { label: 'Open', color: 'info' },
  IN_PROGRESS: { label: 'In progress', color: 'primary' },
  WAITING_ON_STAFF: { label: 'Waiting on staff', color: 'warning' },
  RESOLVED: { label: 'Resolved', color: 'success' },
  CLOSED: { label: 'Closed', color: 'default' },
};

export const PRIORITY: Record<TicketPriority, { label: string; color: ChipColor }> = {
  LOW: { label: 'Low', color: 'default' },
  NORMAL: { label: 'Normal', color: 'default' },
  HIGH: { label: 'High', color: 'warning' },
  URGENT: { label: 'Urgent', color: 'error' },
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

export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleString('en-GB', { day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit' });
}

/** "5.5 h" under two days, otherwise "3.2 days". */
export function hours(h: number | null | undefined): string {
  if (h == null) return '—';
  return h < 48 ? `${h.toFixed(1)} h` : `${(h / 24).toFixed(1)} days`;
}

/** Downloads a message's attachment through the authenticated API (`mine` for staff, `manage` for HR). */
export async function downloadAttachment(m: MessageView, scope: 'mine' | 'manage'): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/helpdesk/${scope}/attachments/${m.id}`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = m.attachment?.fileName ?? 'attachment';
  a.click();
  URL.revokeObjectURL(url);
}
