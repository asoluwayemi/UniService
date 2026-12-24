export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';
export type MessageStatus = 'SCHEDULED' | 'QUEUED' | 'SENDING' | 'SENT' | 'CANCELLED';
export type DeliveryChannel = 'EMAIL' | 'SMS';
export type DeliveryStatus = 'PENDING' | 'SENT' | 'FAILED' | 'SKIPPED';

export interface Settings {
  emailConfigured: boolean;
  smsProvider: string;
  smsDelivers: boolean;
  smsMaxSegments: number;
  placeholders: string[];
  maxAttachmentBytes: number;
}

export interface UnitOption { id: number; name: string; type: string | null }
export interface StaffOption { id: number; name: string; staffNumber: string; unitName: string | null }
export interface AttachmentInfo { key: string; filename: string; sizeBytes: number }

export interface AudienceRequest {
  category: StaffCategory | null;
  unitIds: number[];
  gradeMin: number | null;
  gradeMax: number | null;
  staffIds: number[];
}

export interface ComposeRequest {
  subject: string;
  body: string;
  smsText: string | null;
  sendEmail: boolean;
  sendSms: boolean;
  audience: AudienceRequest;
  attachmentKey: string | null;
  scheduledFor: string | null;
  previewStaffId: number | null;
}

export interface SmsInfo { characters: number; segments: number; unicode: boolean; perSegment: number; maxSegments: number }

export interface Sample {
  staffId: number;
  staffName: string;
  email: string | null;
  phone: string | null;
  subject: string;
  body: string;
  smsText: string | null;
}

export interface Preview {
  audienceLabel: string;
  recipients: number;
  withEmail: number;
  missingEmail: number;
  withPhone: number;
  missingPhone: number;
  optedOut: number;
  sms: SmsInfo | null;
  sample: Sample | null;
}

export interface Counts { total: number; pending: number; sent: number; failed: number; skipped: number }

export interface MessageSummary {
  id: number;
  subject: string;
  sendEmail: boolean;
  sendSms: boolean;
  audienceLabel: string;
  status: MessageStatus;
  scheduledFor: string | null;
  createdAt: string;
  startedAt: string | null;
  finishedAt: string | null;
  requestedBy: string | null;
  attachmentName: string | null;
  smsProvider: string | null;
  email: Counts | null;
  sms: Counts | null;
}

export interface DeliveryRow {
  id: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  channel: DeliveryChannel;
  address: string | null;
  status: DeliveryStatus;
  reason: string | null;
  segments: number | null;
  attempts: number;
  lastAttemptAt: string | null;
  sentAt: string | null;
}

export interface MessageDetail { summary: MessageSummary; body: string; smsText: string | null; deliveries: DeliveryRow[] }

export const MESSAGE_STATUS: Record<MessageStatus, { label: string; color: 'default' | 'info' | 'warning' | 'success' }> = {
  SCHEDULED: { label: 'Scheduled', color: 'info' },
  QUEUED: { label: 'Queued', color: 'warning' },
  SENDING: { label: 'Sending', color: 'warning' },
  SENT: { label: 'Sent', color: 'success' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export const DELIVERY_STATUS: Record<DeliveryStatus, { label: string; color: 'default' | 'warning' | 'success' | 'error' }> = {
  PENDING: { label: 'Waiting', color: 'warning' },
  SENT: { label: 'Sent', color: 'success' },
  FAILED: { label: 'Failed', color: 'error' },
  SKIPPED: { label: 'Skipped', color: 'default' },
};

const GSM_BASIC =
  '@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !"#¤%&\'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà';
const GSM_EXTENDED = '^{}\\[~]|€\f';

/**
 * SMS segments for a text, as the server counts them: 160 plain characters in one message, 153 per part once split
 * (a few symbols count twice); anything outside that alphabet makes it Unicode, at 70 characters (67 per part).
 */
export function smsSegments(text: string): SmsInfo {
  let units = 0;
  let unicode = false;
  for (const ch of text) {
    if (GSM_BASIC.includes(ch)) units += 1;
    else if (GSM_EXTENDED.includes(ch)) units += 2;
    else {
      unicode = true;
      break;
    }
  }
  if (unicode) units = text.length;
  const [single, multi] = unicode ? [70, 67] : [160, 153];
  const segments = units === 0 ? 0 : units <= single ? 1 : Math.ceil(units / multi);
  return { characters: units, segments, unicode, perSegment: segments <= 1 ? single : multi, maxSegments: 0 };
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleString('en-GB', {
    day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  });
}

export function formatSize(bytes: number): string {
  return bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1)} MB` : `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

export function plural(n: number, one: string, many = `${one}s`): string {
  return `${n} ${n === 1 ? one : many}`;
}
