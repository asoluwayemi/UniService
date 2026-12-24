import { httpClient } from '../../app/httpClient';

export type ExitReason =
  | 'PAY' | 'CAREER_GROWTH' | 'WORKLOAD' | 'MANAGEMENT' | 'WORKING_CONDITIONS'
  | 'RELOCATION' | 'FAMILY' | 'FURTHER_STUDIES' | 'RETIREMENT' | 'OTHER';
export type ExitInterviewStatus = 'INVITED' | 'COMPLETED';
export type SeparationType = 'RESIGNATION' | 'RETIREMENT' | 'TERMINATION' | 'CONTRACT_END' | 'DECEASED';
export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';
export type GroupBy = 'UNIT' | 'CATEGORY' | 'YEAR';

export const REASONS: { value: ExitReason; label: string }[] = [
  { value: 'PAY', label: 'Pay' },
  { value: 'CAREER_GROWTH', label: 'Career growth' },
  { value: 'WORKLOAD', label: 'Workload' },
  { value: 'MANAGEMENT', label: 'Management' },
  { value: 'WORKING_CONDITIONS', label: 'Working conditions' },
  { value: 'RELOCATION', label: 'Relocation' },
  { value: 'FAMILY', label: 'Family' },
  { value: 'FURTHER_STUDIES', label: 'Further studies' },
  { value: 'RETIREMENT', label: 'Retirement' },
  { value: 'OTHER', label: 'Other' },
];

export const RATINGS = [
  { key: 'ratingJobSatisfaction', label: 'Job satisfaction' },
  { key: 'ratingSupervisor', label: 'Relationship with supervisor' },
  { key: 'ratingPay', label: 'Pay and benefits' },
  { key: 'ratingTraining', label: 'Training and development' },
  { key: 'ratingFacilities', label: 'Facilities' },
] as const;

export type RatingKey = (typeof RATINGS)[number]['key'];

export interface Answers {
  mainReason: ExitReason;
  otherReasons: ExitReason[];
  ratingJobSatisfaction: number | null;
  ratingSupervisor: number | null;
  ratingPay: number | null;
  ratingTraining: number | null;
  ratingFacilities: number | null;
  wouldReturn: boolean | null;
  wouldRecommend: boolean | null;
  comments: string | null;
}

export interface MyExitInterview {
  id: number;
  separationType: SeparationType;
  lastWorkingDay: string;
  status: ExitInterviewStatus;
  open: boolean;
  invitedAt: string;
  submittedAt: string | null;
  answers: Answers | null;
}

export interface InterviewSummary {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  staffCategory: StaffCategory | null;
  separationType: SeparationType;
  lastWorkingDay: string;
  status: ExitInterviewStatus;
  open: boolean;
  invitedAt: string;
  submittedAt: string | null;
  heldInPerson: boolean;
}

export interface InterviewDetail {
  summary: InterviewSummary;
  answers: Answers | null;
  interviewer: string | null;
  interviewDate: string | null;
  interviewNotes: string | null;
  interviewRecordedBy: string | null;
  interviewRecordedAt: string | null;
}

export interface ReasonCount { reason: ExitReason; label: string; count: number; percent: number }
export interface RatingAverage { key: string; label: string; average: number | null; answered: number }

export interface GroupTotals {
  label: string;
  invited: number;
  responded: number;
  responseRate: number;
  hidden: boolean;
  mainReasons: ReasonCount[];
  allReasons: ReasonCount[];
  ratings: RatingAverage[];
  wouldReturnPercent: number | null;
  wouldRecommendPercent: number | null;
}

export interface Trends {
  groupBy: GroupBy;
  year: number | null;
  minGroupSize: number;
  years: number[];
  overall: GroupTotals;
  groups: GroupTotals[];
}

export function reasonLabel(r: ExitReason | null | undefined): string {
  return REASONS.find((x) => x.value === r)?.label ?? '';
}

export function typeLabel(t: SeparationType): string {
  const words = t.toLowerCase().replace(/_/g, ' ');
  return t === 'CONTRACT_END' ? 'End of contract' : words.charAt(0).toUpperCase() + words.slice(1);
}

export function categoryLabel(c: StaffCategory | null): string {
  if (c === 'ACADEMIC') return 'Academic';
  if (c === 'NON_ACADEMIC') return 'Non-academic';
  return '';
}

export function yesNo(v: boolean | null | undefined): string {
  if (v === true) return 'Yes';
  if (v === false) return 'No';
  return 'Not answered';
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

/** Downloads the trends spreadsheet through the authenticated API (a plain link would not carry the token). */
export async function downloadTrendsCsv(groupBy: GroupBy, year: number | null): Promise<void> {
  const params: Record<string, string | number> = { groupBy };
  if (year != null) params.year = year;
  const res = await httpClient.get<Blob>('/api/exit-interviews/trends.csv', { params, responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `exit-interview-trends-${groupBy.toLowerCase()}${year == null ? '' : `-${year}`}.csv`;
  a.click();
  URL.revokeObjectURL(url);
}
