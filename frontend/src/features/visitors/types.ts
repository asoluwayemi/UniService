import { httpClient } from '../../app/httpClient';

export { errorMessage, formatDate, useApiImage } from '../idcards/types';

export type VisitStatus = 'SCHEDULED' | 'AWAITING_HOST' | 'HOST_DECLINED' | 'CANCELLED';
export type Stage = VisitStatus | 'ON_SITE' | 'LEFT' | 'EXPECTED' | 'UPCOMING' | 'NO_SHOW' | 'VISITED';
export type IdType =
  | 'NATIONAL_ID' | 'DRIVERS_LICENCE' | 'PASSPORT' | 'VOTERS_CARD' | 'STAFF_OR_STUDENT_ID' | 'WORK_ID' | 'OTHER' | 'NONE';

export interface VisitEntry {
  id: number;
  checkedInAt: string;
  checkedOutAt: string | null;
  idType: IdType;
  badgeNumber: string;
  hasPhoto: boolean;
  checkedInBy: string;
  checkedOutBy: string | null;
  deniedOverrideReason: string | null;
  overstay: boolean;
}

export interface DeniedMatch { id: number; fullName: string; reason: string }

export interface Visit {
  id: number;
  visitCode: string;
  visitorName: string;
  visitorPhone: string | null;
  organisation: string | null;
  purpose: string;
  hostUserId: number;
  hostName: string;
  building: string;
  office: string | null;
  visitDate: string;
  endDate: string;
  expectedTime: string | null;
  vehiclePlate: string | null;
  walkIn: boolean;
  status: VisitStatus;
  registeredBy: string;
  createdAt: string;
  stage: Stage;
  entries: VisitEntry[];
  deniedMatches: DeniedMatch[];
}

export interface OnSite { visit: Visit; entry: VisitEntry }

export interface HostOption { userId: number; name: string; unitName: string | null; designation: string | null }

export interface Report {
  from: string;
  to: string;
  totalEntries: number;
  overstays: number;
  byDay: { day: string; visits: number }[];
  byBuilding: { building: string; visits: number }[];
  entries: OnSite[];
}

export interface DeniedPerson {
  id: number;
  fullName: string;
  phone: string | null;
  reason: string;
  active: boolean;
  addedBy: string;
  createdAt: string;
  removedBy: string | null;
  removedAt: string | null;
}

export interface DeskSettings { closingTime: string; retentionMonths: number }

export const STAGE: Record<Stage, { label: string; color: 'default' | 'primary' | 'success' | 'warning' | 'error' | 'info' }> = {
  SCHEDULED: { label: 'Booked', color: 'info' },
  EXPECTED: { label: 'Expected today', color: 'info' },
  UPCOMING: { label: 'Upcoming', color: 'default' },
  AWAITING_HOST: { label: 'Waiting for host', color: 'warning' },
  HOST_DECLINED: { label: 'Host declined', color: 'error' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
  ON_SITE: { label: 'On site', color: 'success' },
  LEFT: { label: 'Left', color: 'default' },
  NO_SHOW: { label: 'Did not come', color: 'default' },
  VISITED: { label: 'Visited', color: 'default' },
};

export const ID_TYPES: Record<IdType, string> = {
  NATIONAL_ID: 'National ID (NIN slip or card)',
  DRIVERS_LICENCE: "Driver's licence",
  PASSPORT: 'International passport',
  VOTERS_CARD: "Voter's card",
  STAFF_OR_STUDENT_ID: 'Staff or student ID',
  WORK_ID: 'Company / work ID',
  OTHER: 'Other ID',
  NONE: 'No ID shown',
};

export function time(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' });
}

/** "14:30:00" to "14:30". */
export function shortTime(t: string | null | undefined): string {
  return t ? t.slice(0, 5) : '';
}

export function dateRange(v: Pick<Visit, 'visitDate' | 'endDate'>, format: (d: string) => string): string {
  return v.visitDate === v.endDate ? format(v.visitDate) : `${format(v.visitDate)} to ${format(v.endDate)}`;
}

export function localIsoDate(d = new Date()): string {
  const off = d.getTimezoneOffset();
  return new Date(d.getTime() - off * 60000).toISOString().slice(0, 10);
}

/** Downloads a file from the API (with the bearer token) under the given name. */
export async function download(path: string, fileName: string): Promise<void> {
  const res = await httpClient.get<Blob>(path, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(url);
}
