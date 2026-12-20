export type AnnouncementCategory = 'GENERAL' | 'CIRCULAR' | 'EVENT' | 'CLOSURE' | 'URGENT';
export type AnnouncementStatus = 'DRAFT' | 'PUBLISHED' | 'WITHDRAWN';
export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';

export interface UnitOption { id: number; name: string; type: string | null }

export interface FeedItem {
  id: number;
  title: string;
  body: string;
  category: AnnouncementCategory;
  audienceLabel: string;
  pinned: boolean;
  requiresAcknowledgement: boolean;
  publishedAt: string;
  publishedBy: string | null;
  expiresOn: string | null;
  read: boolean;
  acknowledgedAt: string | null;
}

export interface Feed { items: FeedItem[]; unread: number; toAcknowledge: number }

export interface ManagedAnnouncement {
  id: number;
  title: string;
  body: string;
  category: AnnouncementCategory;
  audienceCategory: StaffCategory | null;
  units: UnitOption[];
  audienceLabel: string;
  requiresAcknowledgement: boolean;
  pinned: boolean;
  status: AnnouncementStatus;
  expiresOn: string | null;
  expired: boolean;
  createdAt: string;
  publishedAt: string | null;
  publishedBy: string | null;
  withdrawnAt: string | null;
  withdrawnBy: string | null;
  readCount: number;
  acknowledgedCount: number;
}

export interface ReaderRow {
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  readAt: string | null;
  acknowledgedAt: string | null;
}

export interface Report {
  announcementId: number;
  title: string;
  requiresAcknowledgement: boolean;
  audienceSize: number;
  readCount: number;
  acknowledgedCount: number;
  readers: ReaderRow[];
}

export interface AnnouncementForm {
  title: string;
  body: string;
  category: AnnouncementCategory;
  audienceCategory: StaffCategory | null;
  unitIds: number[];
  requiresAcknowledgement: boolean;
  pinned: boolean;
  expiresOn: string | null;
  publish: boolean;
}

export const CATEGORY: Record<AnnouncementCategory, { label: string; color: 'default' | 'primary' | 'info' | 'warning' | 'error' }> = {
  GENERAL: { label: 'General', color: 'default' },
  CIRCULAR: { label: 'Circular', color: 'primary' },
  EVENT: { label: 'Event', color: 'info' },
  CLOSURE: { label: 'Closure', color: 'warning' },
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
