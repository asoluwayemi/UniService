import { httpClient } from '../../app/httpClient';

export type GoalPlanStatus = 'DRAFT' | 'SUBMITTED' | 'RETURNED' | 'AGREED';

export interface FileInfo { fileName: string; sizeBytes: number }

export interface GoalUpdate {
  id: number;
  authorName: string;
  bySupervisor: boolean;
  percent: number | null;
  note: string;
  document: FileInfo | null;
  createdAt: string;
}

export interface Goal {
  id: number;
  title: string;
  description: string | null;
  measure: string;
  weight: number;
  dueDate: string;
  progressPercent: number;
  supervisorRating: number | null;
  updates: GoalUpdate[];
}

export interface GoalPlan {
  id: number;
  year: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  status: GoalPlanStatus;
  supervisorName: string | null;
  supervisorComment: string | null;
  submittedAt: string | null;
  agreedAt: string | null;
  midYearStaffNote: string | null;
  midYearStaffAt: string | null;
  midYearSupervisorNote: string | null;
  midYearSupervisorAt: string | null;
  finalScore: number | null;
  scoredAt: string | null;
  carriedToAppraisalAt: string | null;
  totalWeight: number;
  goals: Goal[];
  viewerIsOwner: boolean;
  viewerIsSupervisor: boolean;
}

export interface GoalInput {
  title: string;
  description: string;
  measure: string;
  weight: number;
  dueDate: string;
}

export interface AppraisalGoals { plan: GoalPlan | null; appraisalGoalScore: number | null }

export const MIN_GOALS = 3;
export const MAX_GOALS = 8;

export const STATUS_LABEL: Record<GoalPlanStatus, string> = {
  DRAFT: 'Draft',
  SUBMITTED: 'Waiting for supervisor',
  RETURNED: 'Sent back',
  AGREED: 'Agreed',
};

export const STATUS_COLOR: Record<GoalPlanStatus, 'default' | 'warning' | 'error' | 'success'> = {
  DRAFT: 'default',
  SUBMITTED: 'warning',
  RETURNED: 'error',
  AGREED: 'success',
};

/** What is wrong with a goal list before it can be submitted, or null when it is ready. */
export function goalListProblem(goals: GoalInput[]): string | null {
  if (goals.length < MIN_GOALS || goals.length > MAX_GOALS) return `Set between ${MIN_GOALS} and ${MAX_GOALS} goals.`;
  if (goals.some((g) => !g.title.trim() || !g.measure.trim() || !g.dueDate)) return 'Each goal needs a title, a measure of success and a due date.';
  const total = goals.reduce((s, g) => s + (Number(g.weight) || 0), 0);
  if (total !== 100) return `The weights must add up to 100% (now ${total}%).`;
  return null;
}

export function errorMessage(err: unknown, fallback: string): string {
  return (err as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—';
  return new Date(iso.length === 10 ? `${iso}T00:00:00` : iso).toLocaleDateString();
}

/** Downloads a progress update's evidence through the authenticated API. */
export async function downloadEvidence(planId: number, update: GoalUpdate): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/goals/${planId}/updates/${update.id}/file`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = update.document?.fileName ?? 'evidence';
  a.click();
  URL.revokeObjectURL(url);
}
