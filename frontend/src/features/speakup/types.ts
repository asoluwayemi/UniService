export type CaseKind = 'GRIEVANCE' | 'WHISTLEBLOWING';
export type SpeakUpStatus = 'RECEIVED' | 'UNDER_REVIEW' | 'INVESTIGATING' | 'RESOLVED' | 'DISMISSED';
export type SpeakUpCategory =
  | 'WORKPLACE_TREATMENT' | 'PAY' | 'PROMOTION' | 'HARASSMENT' | 'DISCRIMINATION' | 'WORKING_CONDITIONS'
  | 'FRAUD' | 'CORRUPTION' | 'MISCONDUCT' | 'HEALTH_AND_SAFETY' | 'OTHER';

export const KIND: Record<CaseKind, string> = { GRIEVANCE: 'Grievance', WHISTLEBLOWING: 'Whistleblowing' };

export const STATUS: Record<SpeakUpStatus, { label: string; color: 'default' | 'info' | 'warning' | 'success' | 'error' }> = {
  RECEIVED: { label: 'Received', color: 'default' },
  UNDER_REVIEW: { label: 'Under review', color: 'info' },
  INVESTIGATING: { label: 'Investigating', color: 'warning' },
  RESOLVED: { label: 'Resolved', color: 'success' },
  DISMISSED: { label: 'Dismissed', color: 'error' },
};

export const CATEGORY: Record<SpeakUpCategory, string> = {
  WORKPLACE_TREATMENT: 'How I am treated at work',
  PAY: 'Pay',
  PROMOTION: 'Promotion',
  HARASSMENT: 'Harassment',
  DISCRIMINATION: 'Discrimination',
  WORKING_CONDITIONS: 'Working conditions',
  FRAUD: 'Fraud',
  CORRUPTION: 'Corruption or bribery',
  MISCONDUCT: 'Misconduct',
  HEALTH_AND_SAFETY: 'Health and safety',
  OTHER: 'Other',
};

export const GRIEVANCE_CATEGORIES: SpeakUpCategory[] = [
  'WORKPLACE_TREATMENT', 'PAY', 'PROMOTION', 'HARASSMENT', 'DISCRIMINATION', 'WORKING_CONDITIONS', 'OTHER',
];
export const WHISTLEBLOWING_CATEGORIES: SpeakUpCategory[] = [
  'FRAUD', 'CORRUPTION', 'MISCONDUCT', 'HEALTH_AND_SAFETY', 'HARASSMENT', 'DISCRIMINATION', 'OTHER',
];

/** Where a case can go next (mirrors the server's rules). */
export const NEXT: Record<SpeakUpStatus, SpeakUpStatus[]> = {
  RECEIVED: ['UNDER_REVIEW', 'DISMISSED'],
  UNDER_REVIEW: ['INVESTIGATING', 'RESOLVED', 'DISMISSED'],
  INVESTIGATING: ['RESOLVED', 'DISMISSED'],
  RESOLVED: [],
  DISMISSED: [],
};

export interface MessageView { id: number; fromReporter: boolean; author: string; body: string; sentAt: string }
export interface NoteView { id: number; author: string; body: string; writtenAt: string }
export interface PersonView { userId: number; name: string }

export interface ReporterView {
  id: number; reference: string; kind: CaseKind; anonymous: boolean; category: SpeakUpCategory; subject: string;
  description: string; status: SpeakUpStatus; handlerAssigned: boolean; outcome: string | null; submittedAt: string;
  closedAt: string | null; messages: MessageView[];
}

export interface CaseSummary {
  id: number; reference: string; kind: CaseKind; anonymous: boolean; category: SpeakUpCategory; subject: string | null;
  status: SpeakUpStatus; awaitingHandler: boolean; submittedAt: string;
}

export interface HandlerQueue { mine: CaseSummary[]; unassigned: CaseSummary[] }

export interface HandlerView {
  id: number; reference: string; kind: CaseKind; anonymous: boolean; reporterName: string | null; category: SpeakUpCategory;
  subject: string; description: string; otherPeople: string | null; namedPeople: PersonView[]; status: SpeakUpStatus;
  handlerName: string | null; assignedAt: string | null; awaitingHandler: boolean; outcome: string | null;
  submittedAt: string; closedAt: string | null; messages: MessageView[]; notes: NoteView[];
}

export interface AnonymousReceipt { reference: string; accessCode: string }

export interface Colleague { id: number; userId: number; firstName: string; lastName: string; staffNumber: string }

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}
