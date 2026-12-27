export type RoundStatus = 'OPEN' | 'CLOSED';
export type ParticipantStatus = 'NOMINATING' | 'AWAITING_APPROVAL' | 'APPROVED';
export type RaterRelationship = 'PEER' | 'JUNIOR' | 'OTHER' | 'SELF';

export interface Question { id: number; text: string }

export interface Round {
  id: number;
  title: string;
  opensOn: string;
  closesOn: string;
  status: RoundStatus;
  questions: Question[];
  participants: number;
}

export interface Nominee { userId: number; name: string; relationship: RaterRelationship; addedBySupervisor: boolean }

export interface Participant {
  id: number;
  roundId: number;
  roundTitle: string;
  opensOn: string;
  closesOn: string;
  roundStatus: RoundStatus;
  subjectProfileId: number;
  subjectName: string;
  supervisorName: string | null;
  status: ParticipantStatus;
  supervisorComment: string | null;
  raters: Nominee[];
  appraisalFormId: number | null;
  viewerIsSubject: boolean;
  viewerIsSupervisor: boolean;
}

export interface RatingRequest {
  raterId: number;
  participantId: number;
  subjectName: string;
  relationship: RaterRelationship;
  self: boolean;
  roundTitle: string;
  closesOn: string;
  questions: Question[];
}

export interface QuestionResult {
  questionId: number;
  text: string;
  average: number | null;
  selfScore: number | null;
  selfComment: string | null;
  comments: string[];
}

export interface Report {
  participantId: number;
  subjectName: string;
  roundTitle: string;
  invited: number;
  answered: number;
  threshold: number;
  shown: boolean;
  selfAnswered: boolean;
  overallAverage: number | null;
  selfAverage: number | null;
  questions: QuestionResult[];
}

export interface RaterStatus { name: string; relationship: RaterRelationship; answered: boolean }

export interface ParticipantProgress {
  participantId: number;
  subjectName: string;
  supervisorName: string | null;
  status: ParticipantStatus;
  invited: number;
  answered: number;
  selfAnswered: boolean;
  raters: RaterStatus[];
}

export interface RoundDetail { round: Round; participants: ParticipantProgress[] }

export interface Colleague { id: number; userId: number; firstName: string; lastName: string; staffNumber: string }

export interface NomineeInput { userId: number; relationship: RaterRelationship }

export const MIN_NOMINEES = 3;
export const MAX_NOMINEES = 8;

export const RELATIONSHIP_LABEL: Record<RaterRelationship, string> = {
  PEER: 'Peer',
  JUNIOR: 'Junior',
  OTHER: 'Other',
  SELF: 'Self',
};

export const STATUS_LABEL: Record<ParticipantStatus, string> = {
  NOMINATING: 'Choosing raters',
  AWAITING_APPROVAL: 'Waiting for supervisor',
  APPROVED: 'Collecting feedback',
};

export function colleagueName(c: Colleague): string {
  return `${c.firstName} ${c.lastName}`.trim();
}

export function errorMessage(err: unknown, fallback: string): string {
  return (err as { response?: { data?: { message?: string } } })?.response?.data?.message ?? fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—';
  return new Date(iso.length === 10 ? `${iso}T00:00:00` : iso).toLocaleDateString();
}
