import { httpClient } from '../../app/httpClient';

export type Day = 'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';
export type SlotKind = 'LECTURE' | 'TUTORIAL' | 'PRACTICAL';
export type LoadStatus = 'OVER' | 'UNDER' | 'OK' | 'UNAVAILABLE';

export interface Semester {
  id: number;
  sessionId: number;
  sessionName: string;
  name: string;
  label: string;
  startDate: string;
  endDate: string;
  current: boolean;
}

export interface Session {
  id: number;
  name: string;
  startDate: string;
  endDate: string;
  semesters: Semester[];
}

export interface Course {
  id: number;
  departmentId: number;
  departmentName: string;
  code: string;
  title: string;
  creditUnits: number;
  level: number;
  lectureHours: number;
  tutorialHours: number;
  practicalHours: number;
  weeklyHours: number;
  expectedClassSize: number;
  active: boolean;
}

export type CourseInput = Omit<Course, 'id' | 'departmentId' | 'departmentName' | 'weeklyHours'>;

export interface ImportResult {
  created: number;
  updated: number;
  errors: { line: number; message: string }[];
}

export interface Norm {
  key: string;
  label: string;
  hours: number;
  defaultHours: number;
}

export interface DepartmentOption {
  id: number;
  name: string;
  facultyName: string | null;
}

export interface Scope {
  departments: DepartmentOption[];
  faculties: DepartmentOption[];
  planner: boolean;
}

export interface LecturerShare {
  staffProfileId: number;
  name: string;
  sharePercent: number;
  hours: number;
}

export interface Slot {
  id: number;
  offeringId: number;
  courseCode: string;
  courseTitle: string;
  kind: SlotKind;
  dayOfWeek: Day;
  startTime: string;
  endTime: string;
  venue: string;
  lecturers: string[];
}

export interface Offering {
  id: number;
  semesterId: number;
  course: Course;
  lecturers: LecturerShare[];
  coordinatorId: number | null;
  coordinatorName: string | null;
  slots: Slot[];
  scheduledHours: number;
}

export interface Absence {
  kind: string;
  startDate: string;
  endDate: string;
}

export interface LecturerLoad {
  staffProfileId: number;
  name: string;
  staffNumber: string;
  rank: string;
  rankLabel: string;
  head: boolean;
  norm: number;
  hours: number;
  status: LoadStatus;
  courses: string[];
  available: boolean;
  absences: Absence[];
}

export interface DepartmentLoad {
  departmentId: number;
  departmentName: string;
  facultyName: string | null;
  semester: Semester;
  lecturers: LecturerLoad[];
  offerings: number;
  unassignedOfferings: number;
  totalHours: number;
  totalNorm: number;
  overloaded: number;
  underloaded: number;
}

export interface RollUpRow {
  departmentId: number;
  departmentName: string;
  facultyId: number | null;
  facultyName: string | null;
  staff: number;
  unavailable: number;
  offerings: number;
  unassignedOfferings: number;
  totalHours: number;
  totalNorm: number;
  overloaded: number;
  underloaded: number;
}

export interface RollUp {
  semester: Semester;
  rows: RollUpRow[];
}

export interface Clash {
  kind: 'LECTURER' | 'VENUE';
  subject: string;
  first: Slot;
  second: Slot;
  message: string;
}

export interface Timetable {
  slots: Slot[];
  clashes: Clash[];
}

export interface MyCourse {
  offeringId: number;
  code: string;
  title: string;
  departmentName: string;
  sharePercent: number;
  hours: number;
  coordinator: boolean;
  coordinatorName: string | null;
  coLecturers: string[];
}

export interface MyTeaching {
  semester: Semester | null;
  courses: MyCourse[];
  hours: number;
  norm: number;
  status: LoadStatus;
  rankLabel: string;
  timetable: Slot[];
  clashes: Clash[];
}

export const DAYS: Day[] = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];
export const KINDS: SlotKind[] = ['LECTURE', 'TUTORIAL', 'PRACTICAL'];

export function titleCase(value: string): string {
  const w = value.toLowerCase().replace(/_/g, ' ');
  return w.charAt(0).toUpperCase() + w.slice(1);
}

export function time(t: string): string {
  return t.slice(0, 5);
}

export const STATUS: Record<LoadStatus, { label: string; color: 'error' | 'warning' | 'success' | 'default' }> = {
  OVER: { label: 'Overloaded', color: 'error' },
  UNDER: { label: 'Underloaded', color: 'warning' },
  OK: { label: 'Within norm', color: 'success' },
  UNAVAILABLE: { label: 'Unavailable', color: 'default' },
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

/** Fetches a file from the API and saves it under the given name. */
export async function download(url: string, fileName: string): Promise<void> {
  const res = await httpClient.get<Blob>(url, { responseType: 'blob' });
  const href = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = href;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(href);
}

export function withSemester(url: string, semesterId: number | '' | null | undefined): string {
  return semesterId ? `${url}${url.includes('?') ? '&' : '?'}semesterId=${semesterId}` : url;
}
