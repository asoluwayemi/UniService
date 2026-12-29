import { httpClient } from '../../app/httpClient';

export type OwnerType = 'HR' | 'UNIT' | 'DEPARTMENT' | 'NEW_HIRE';
export type ChecklistStatus = 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED';
export type TaskStatus = 'PENDING' | 'DONE';
export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';
export type EmploymentType = 'FULL_TIME' | 'PART_TIME' | 'CONTRACT' | 'ADJUNCT';

export const OWNER_TYPES: { value: OwnerType; label: string }[] = [
  { value: 'HR', label: 'HR' },
  { value: 'UNIT', label: 'A unit (ICT, Bursary, Works...)' },
  { value: 'DEPARTMENT', label: "The new hire's department head" },
  { value: 'NEW_HIRE', label: 'The new staff member' },
];

export const CATEGORY_LABEL: Record<StaffCategory, string> = { ACADEMIC: 'Academic', NON_ACADEMIC: 'Non-academic' };
export const EMPLOYMENT_LABEL: Record<EmploymentType, string> = {
  FULL_TIME: 'Full time', PART_TIME: 'Part time', CONTRACT: 'Contract', ADJUNCT: 'Adjunct',
};

export const CHECKLIST_STATUS: Record<ChecklistStatus, { label: string; color: 'info' | 'success' | 'default' }> = {
  IN_PROGRESS: { label: 'In progress', color: 'info' },
  COMPLETED: { label: 'Completed', color: 'success' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export interface OnboardingTask {
  id: number;
  checklistId: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  title: string;
  description: string | null;
  ownerType: OwnerType;
  ownerUnitId: number | null;
  ownerLabel: string;
  dueDate: string | null;
  overdue: boolean;
  status: TaskStatus;
  completedAt: string | null;
  completedBy: string | null;
  completionNote: string | null;
  canComplete: boolean;
}

export interface PackItem {
  id: number;
  title: string;
  url: string | null;
  document: boolean;
  fileName: string | null;
}

export interface ChecklistSummary {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string | null;
  templateName: string | null;
  startDate: string;
  status: ChecklistStatus;
  totalTasks: number;
  doneTasks: number;
  overdueTasks: number;
}

export interface ChecklistDetail {
  summary: ChecklistSummary;
  welcomeMessage: string | null;
  tasks: OnboardingTask[];
  pack: PackItem[];
}

export interface TemplateTask {
  id?: number;
  title: string;
  description: string | null;
  ownerType: OwnerType;
  ownerUnitId: number | null;
  ownerUnitName?: string | null;
  ownerLabel?: string;
  dueOffsetDays: number;
}

export interface Template {
  id: number;
  name: string;
  description: string | null;
  staffCategory: StaffCategory | null;
  employmentType: EmploymentType | null;
  welcomeMessage: string | null;
  active: boolean;
  tasks: TemplateTask[];
  pack: PackItem[];
  timesUsed: number;
}

export interface StaffOption {
  id: number;
  staffName: string;
  staffNumber: string;
  category: StaffCategory | null;
  dateOfHire: string | null;
  hasActiveChecklist: boolean;
}

export interface UnitOption {
  id: number;
  name: string;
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

export function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function dueText(days: number): string {
  if (days === 0) return 'On resumption day';
  if (days < 0) return `${-days} day${days === -1 ? '' : 's'} before resumption`;
  return `${days} day${days === 1 ? '' : 's'} after resumption`;
}

export async function openPackDocument(itemId: number): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/onboarding/pack/${itemId}`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  window.open(url, '_blank', 'noopener');
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
