export type CaseCategory =
  | 'MISCONDUCT' | 'ABSENTEEISM' | 'NEGLIGENCE' | 'ACADEMIC_MISCONDUCT' | 'HARASSMENT' | 'FRAUD' | 'INSUBORDINATION' | 'OTHER';
export type CaseStatus = 'QUERY_ISSUED' | 'RESPONDED' | 'HEARING_SCHEDULED' | 'DECIDED' | 'APPEALED' | 'CLOSED' | 'WITHDRAWN';
export type CaseOutcome =
  | 'NO_CASE' | 'VERBAL_WARNING' | 'WRITTEN_WARNING' | 'FINAL_WARNING' | 'SUSPENSION' | 'DEMOTION' | 'DISMISSAL';
export type AppealOutcome = 'UPHELD' | 'OVERTURNED';
export type GrievanceCategory =
  | 'WORKLOAD' | 'PAY_AND_BENEFITS' | 'HARASSMENT' | 'DISCRIMINATION' | 'WORKING_CONDITIONS' | 'MANAGEMENT' | 'OTHER';
export type GrievanceStatus = 'SUBMITTED' | 'UNDER_REVIEW' | 'RESOLVED' | 'DISMISSED' | 'WITHDRAWN';

export const CASE_CATEGORIES: CaseCategory[] = [
  'MISCONDUCT', 'ABSENTEEISM', 'NEGLIGENCE', 'ACADEMIC_MISCONDUCT', 'HARASSMENT', 'FRAUD', 'INSUBORDINATION', 'OTHER',
];
export const CASE_STATUSES: CaseStatus[] = ['QUERY_ISSUED', 'RESPONDED', 'HEARING_SCHEDULED', 'DECIDED', 'APPEALED', 'CLOSED', 'WITHDRAWN'];
export const OUTCOMES: CaseOutcome[] = [
  'NO_CASE', 'VERBAL_WARNING', 'WRITTEN_WARNING', 'FINAL_WARNING', 'SUSPENSION', 'DEMOTION', 'DISMISSAL',
];
export const GRIEVANCE_CATEGORIES: GrievanceCategory[] = [
  'WORKLOAD', 'PAY_AND_BENEFITS', 'HARASSMENT', 'DISCRIMINATION', 'WORKING_CONDITIONS', 'MANAGEMENT', 'OTHER',
];
export const GRIEVANCE_STATUSES: GrievanceStatus[] = ['SUBMITTED', 'UNDER_REVIEW', 'RESOLVED', 'DISMISSED', 'WITHDRAWN'];

export interface DisciplinaryCase {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string | null;
  category: CaseCategory;
  status: CaseStatus;
  allegation: string;
  incidentDate: string;
  responseDueDate: string;
  staffResponse: string | null;
  respondedAt: string | null;
  hearingDate: string | null;
  panel: string | null;
  hearingNotes: string | null;
  outcome: CaseOutcome | null;
  outcomeNotes: string | null;
  suspensionStart: string | null;
  suspensionEnd: string | null;
  decidedBy: string | null;
  decidedAt: string | null;
  appealDeadline: string | null;
  canAppeal: boolean;
  appealText: string | null;
  appealedAt: string | null;
  appealOutcome: AppealOutcome | null;
  appealNotes: string | null;
  closedBy: string | null;
  closedAt: string | null;
  openedAt: string;
  openedBy: string | null;
}

export interface Grievance {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string | null;
  category: GrievanceCategory;
  status: GrievanceStatus;
  subject: string;
  description: string;
  againstParty: string | null;
  confidential: boolean;
  assignedTo: string | null;
  resolution: string | null;
  resolvedBy: string | null;
  resolvedAt: string | null;
  submittedAt: string;
}

type ChipColor = 'default' | 'info' | 'success' | 'error' | 'warning';

export const CASE_COLOR: Record<CaseStatus, ChipColor> = {
  QUERY_ISSUED: 'warning', RESPONDED: 'info', HEARING_SCHEDULED: 'info', DECIDED: 'error', APPEALED: 'warning',
  CLOSED: 'default', WITHDRAWN: 'default',
};

export const GRIEVANCE_COLOR: Record<GrievanceStatus, ChipColor> = {
  SUBMITTED: 'warning', UNDER_REVIEW: 'info', RESOLVED: 'success', DISMISSED: 'error', WITHDRAWN: 'default',
};

export function label(value: string): string {
  const words = value.toLowerCase().split('_').join(' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export function day(iso: string | null): string {
  return iso ? iso.slice(0, 10) : '—';
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}
