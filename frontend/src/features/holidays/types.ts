import { httpClient } from '../../app/httpClient';

export type HolidayType = 'PUBLIC_HOLIDAY' | 'UNIVERSITY_CLOSURE' | 'OTHER';

export const HOLIDAY_TYPES: { value: HolidayType; label: string }[] = [
  { value: 'PUBLIC_HOLIDAY', label: 'Public holiday' },
  { value: 'UNIVERSITY_CLOSURE', label: 'University closure' },
  { value: 'OTHER', label: 'Other non-working day' },
];

export function typeLabel(t: HolidayType): string {
  return HOLIDAY_TYPES.find((x) => x.value === t)?.label ?? t;
}

export interface UnitOption {
  id: number;
  name: string;
}

/** A day off as staff see it: only the ones that apply to them. */
export interface HolidayItem {
  id: number;
  date: string;
  name: string;
  type: HolidayType;
  appliesTo: string;
}

export interface ManagedHoliday {
  id: number;
  date: string;
  name: string;
  type: HolidayType;
  fixedDate: boolean;
  notes: string | null;
  units: UnitOption[];
  appliesTo: string;
}

export interface HolidayRequest {
  date: string;
  name: string;
  type: HolidayType;
  fixedDate: boolean;
  notes: string | null;
  unitIds: number[];
}

export interface FillResult {
  year: number;
  added: number;
  skipped: string[];
  holidays: ManagedHoliday[];
}

/** The days off that apply to the signed-in person between two ISO dates (inclusive). */
export function fetchHolidays(from: string, to: string): Promise<HolidayItem[]> {
  return httpClient
    .get<HolidayItem[]>('/api/holidays', { params: { from, to } })
    .then((r) => (Array.isArray(r?.data) ? r.data : []));
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatHolidayDate(iso: string): string {
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' });
}

export function isoDate(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}
