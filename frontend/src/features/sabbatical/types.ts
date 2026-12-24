import { httpClient } from '../../app/httpClient';

export type SabbaticalKind = 'SABBATICAL' | 'STUDY_FELLOWSHIP';
export type SabbaticalStatus = 'PENDING_HEAD' | 'PENDING_DEAN' | 'PENDING_HR' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN';

export interface FileInfo {
  fileName: string;
  sizeBytes: number;
}

export interface Eligibility {
  sabbaticalEligible: boolean;
  sabbaticalReasons: string[];
  sabbaticalEligibleFrom: string | null;
  studyEligible: boolean;
  studyReasons: string[];
  requiredYears: number;
  yearsOfService: number;
  serviceCountedFrom: string | null;
  maxSabbaticalMonths: number;
  maxStudyMonths: number;
  bondMultiplier: number;
}

export interface ProgressReport {
  id: number;
  periodNo: number;
  dueDate: string | null;
  summary: string;
  document: FileInfo | null;
  hostReport: FileInfo | null;
  submittedAt: string;
}

export interface ReportDue {
  periodNo: number;
  dueDate: string;
  overdue: boolean;
}

export interface ServiceBond {
  applicationId: number;
  bondMonths: number;
  signed: boolean;
  signedOn: string | null;
  document: FileInfo | null;
  resumptionDate: string | null;
  servedUntil: string | null;
  monthsServed: number;
  monthsOwed: number;
  served: boolean;
  leftOwing: boolean;
}

export interface Application {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  kind: SabbaticalKind;
  hostInstitution: string;
  country: string;
  programme: string | null;
  startDate: string;
  endDate: string;
  months: number;
  workPlan: string;
  funding: string;
  supportingDocument: FileInfo | null;
  status: SabbaticalStatus;
  headApproverName: string | null;
  headDecidedBy: string | null;
  headDecidedAt: string | null;
  headComment: string | null;
  deanApproverName: string | null;
  deanDecidedBy: string | null;
  deanDecidedAt: string | null;
  deanComment: string | null;
  hrDecidedBy: string | null;
  hrDecidedAt: string | null;
  hrComment: string | null;
  createdAt: string;
  withdrawnAt: string | null;
  leaveRequestId: number | null;
  reports: ProgressReport[];
  reportsDue: ReportDue[];
  reportOverdue: boolean;
  bond: ServiceBond | null;
  resumptionDate: string | null;
  awaitingResumption: boolean;
}

export interface Counts {
  pendingHr: number;
  awaitingBond: number;
  overdueReports: number;
  awaitingResumption: number;
  owingService: number;
}

export interface ManageList {
  applications: Application[];
  counts: Counts;
}

export const KIND: Record<SabbaticalKind, string> = {
  SABBATICAL: 'Sabbatical leave',
  STUDY_FELLOWSHIP: 'Study fellowship',
};

export const STATUS: Record<SabbaticalStatus, { label: string; color: 'default' | 'warning' | 'success' | 'error' | 'info' }> = {
  PENDING_HEAD: { label: 'With head of department', color: 'warning' },
  PENDING_DEAN: { label: 'With the dean', color: 'warning' },
  PENDING_HR: { label: 'With appointments & promotions', color: 'info' },
  APPROVED: { label: 'Approved', color: 'success' },
  REJECTED: { label: 'Not approved', color: 'error' },
  WITHDRAWN: { label: 'Withdrawn', color: 'default' },
};

export const PENDING: SabbaticalStatus[] = ['PENDING_HEAD', 'PENDING_DEAN', 'PENDING_HR'];

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function period(a: Pick<Application, 'startDate' | 'endDate' | 'months'>): string {
  return `${formatDate(a.startDate)} – ${formatDate(a.endDate)} (${a.months} month${a.months === 1 ? '' : 's'})`;
}

export function title(a: Application): string {
  return a.kind === 'STUDY_FELLOWSHIP' ? `${a.programme ?? 'Study'} at ${a.hostInstitution}` : `Sabbatical at ${a.hostInstitution}`;
}

/** What the bond still asks for, in a sentence. */
export function bondSummary(b: ServiceBond): string {
  if (b.served) return `Bond served (${b.bondMonths} months).`;
  if (!b.resumptionDate) return `${b.bondMonths} months of service owed after return.`;
  return `${b.monthsOwed} of ${b.bondMonths} months still owed, until ${formatDate(b.servedUntil)}.`;
}

/** Downloads one of an application's files through the authenticated API. */
export async function downloadFile(applicationId: number, kind: 'document' | 'bond' | 'report' | 'host-report', fileName: string, reportId?: number): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/sabbatical/${applicationId}/files/${kind}`, {
    responseType: 'blob',
    params: reportId ? { reportId } : undefined,
  });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(url);
}
