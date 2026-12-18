export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';

export interface PostRow {
  id: number;
  orgUnitId: number;
  orgUnitName: string;
  category: StaffCategory;
  designation: string;
  gradeLevel: number | null;
  approved: number;
  filled: number;
  /** Unfilled positions of open vacancies raised against this post. */
  inRecruitment: number;
  /** Posts left to recruit for. */
  free: number;
  /** Staff above the approved number. */
  over: number;
  notes: string | null;
}

export interface UnitSummary {
  orgUnitId: number;
  orgUnitName: string;
  approved: number;
  filled: number;
  inRecruitment: number;
  free: number;
  postsOver: number;
  notOnEstablishment: number;
}

export interface UnplacedStaff {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  designation: string;
  orgUnitId: number;
  orgUnitName: string;
}

export interface Totals {
  approved: number;
  filled: number;
  inRecruitment: number;
  free: number;
  postsOver: number;
  notOnEstablishment: number;
}

export interface EstablishmentOverview {
  totals: Totals;
  units: UnitSummary[];
  posts: PostRow[];
  notOnEstablishment: UnplacedStaff[];
}

export interface PostHolder {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  employmentType: string;
}

export const CATEGORY_LABEL: Record<StaffCategory, string> = { ACADEMIC: 'Academic', NON_ACADEMIC: 'Non-academic' };

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}
