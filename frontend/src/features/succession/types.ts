export type Readiness = 'READY_NOW' | 'ONE_TO_TWO_YEARS' | 'THREE_PLUS_YEARS';
export type Criticality = 'HIGH' | 'MEDIUM' | 'LOW';
export type ActionType = 'TRAINING' | 'ACTING_APPOINTMENT' | 'MENTORING' | 'SECONDMENT' | 'OTHER';
export type ActionStatus = 'PLANNED' | 'IN_PROGRESS' | 'DONE' | 'CANCELLED';
export type RiskLevel = 'HIGH' | 'MEDIUM' | 'LOW';

export interface StaffRef {
  id: number;
  staffNumber: string;
  name: string;
  designation: string | null;
  unitName: string | null;
  gradeLevel: number | null;
}

export interface Retirement { date: string; label: string; monthsLeft: number }

export interface Risk { level: RiskLevel; flags: string[]; readyNow: number; successorCount: number }

export interface DevAction {
  id: number;
  type: ActionType;
  description: string;
  trainingProgramId: number | null;
  trainingProgramTitle: string | null;
  startDate: string | null;
  dueDate: string | null;
  status: ActionStatus;
  overdue: boolean;
}

export interface Successor {
  id: number;
  keyPostId: number;
  staff: StaffRef;
  readiness: Readiness;
  notes: string | null;
  actions: DevAction[];
}

export interface KeyPost {
  id: number;
  title: string;
  orgUnitId: number | null;
  orgUnitName: string | null;
  establishmentPostId: number | null;
  establishmentLabel: string | null;
  criticality: Criticality;
  active: boolean;
  notes: string | null;
  incumbent: StaffRef | null;
  incumbentRetirement: Retirement | null;
  risk: Risk;
  successors: Successor[];
}

export interface RiskRow {
  keyPostId: number;
  title: string;
  orgUnitName: string | null;
  criticality: Criticality;
  incumbent: StaffRef | null;
  incumbentRetirement: Retirement | null;
  risk: Risk;
}

export interface Overview {
  keyPosts: number;
  highRisk: number;
  retiringSoon: number;
  withoutReadySuccessor: number;
  vacant: number;
  talentPools: number;
  poolMembers: number;
  windowMonths: number;
}

export interface PoolMember { id: number; staff: StaffRef; notes: string | null; addedOn: string }
export interface Pool { id: number; name: string; description: string | null; members: PoolMember[] }

export interface Option { id: number; label: string }
export interface Options { staff: StaffRef[]; orgUnits: Option[]; establishmentPosts: Option[]; trainingPrograms: Option[] }

export interface StaffSummary {
  staff: StaffRef;
  retirement: Retirement | null;
  lastPromotionDate: string | null;
  promotionDueDate: string | null;
  appraisals: { year: number | null; status: string; overallGrading: string | null; promotability: string | null }[];
  training: { title: string; type: string; startDate: string; endDate: string; status: string }[];
  promotions: { currentGradeLevel: number; requestedGradeLevel: number; eligibilityDate: string; status: string }[];
  nominations: { keyPostId: number; keyPostTitle: string; readiness: Readiness }[];
  talentPools: string[];
}

export const READINESS: Record<Readiness, { label: string; color: 'success' | 'warning' | 'default' }> = {
  READY_NOW: { label: 'Ready now', color: 'success' },
  ONE_TO_TWO_YEARS: { label: 'Ready in 1–2 years', color: 'warning' },
  THREE_PLUS_YEARS: { label: 'Ready in 3+ years', color: 'default' },
};

export const RISK_COLOR: Record<RiskLevel, 'error' | 'warning' | 'success'> = { HIGH: 'error', MEDIUM: 'warning', LOW: 'success' };

export const FLAG_LABEL: Record<string, string> = {
  VACANT: 'Vacant',
  RETIRING_SOON: 'Incumbent retiring soon',
  NO_SUCCESSOR: 'No successor named',
  NO_READY_SUCCESSOR: 'No successor ready now',
};

export const ACTION_TYPE: Record<ActionType, string> = {
  TRAINING: 'Training',
  ACTING_APPOINTMENT: 'Acting appointment',
  MENTORING: 'Mentoring',
  SECONDMENT: 'Secondment',
  OTHER: 'Other',
};

export const ACTION_STATUS: Record<ActionStatus, string> = {
  PLANNED: 'Planned', IN_PROGRESS: 'In progress', DONE: 'Done', CANCELLED: 'Cancelled',
};

export function staffLabel(s: StaffRef): string {
  return `${s.name} (${s.staffNumber})${s.unitName ? ` · ${s.unitName}` : ''}`;
}

export function humanize(value: string | null | undefined): string {
  if (!value) return '';
  const t = value.replace(/_/g, ' ').toLowerCase();
  return t.charAt(0).toUpperCase() + t.slice(1);
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso.length === 10 ? `${iso}T00:00:00` : iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}
