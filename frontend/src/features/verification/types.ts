import { httpClient } from '../../app/httpClient';

export type ExerciseStatus = 'DRAFT' | 'OPEN' | 'CLOSED';
export type RowStatus = 'NOT_STARTED' | 'SUBMITTED' | 'QUERIED' | 'ACCEPTED';
export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';
export type DocumentType = 'APPOINTMENT_LETTER' | 'CONTRACT' | 'CERTIFICATE' | 'IDENTIFICATION' | 'MEDICAL' | 'OTHER';
export type DetailType =
  | 'LEGAL_NAME' | 'STAFF_NUMBER' | 'GRADE_STEP' | 'ORG_UNIT' | 'BANK_DETAILS' | 'DATE_OF_BIRTH' | 'FIRST_APPOINTMENT';

export interface UnitOption { id: number; name: string; code: string; type: string | null }

export interface MyExercise {
  id: number;
  title: string;
  instructions: string | null;
  opensOn: string;
  closesOn: string;
  pastClose: boolean;
  status: RowStatus;
  submittedAt: string | null;
  queryNote: string | null;
  acceptedAt: string | null;
  salaryHeld: boolean;
}

export interface DetailField { key: string; label: string; value: string | null }

export interface DetailGroup {
  changeType: DetailType;
  label: string;
  fields: DetailField[];
  display: string | null;
  changePending: boolean;
}

export interface DocumentCheck { type: DocumentType; label: string; onFile: boolean; titles: string[] }

export interface VerificationForm {
  exerciseId: number;
  title: string;
  instructions: string | null;
  closesOn: string;
  pastClose: boolean;
  status: RowStatus;
  queryNote: string | null;
  details: DetailGroup[];
  documents: DocumentCheck[];
  units: UnitOption[];
}

export interface Counts { audience: number; verified: number; awaitingReview: number; queried: number; notYet: number }

export interface ManagedExercise {
  id: number;
  title: string;
  instructions: string | null;
  audienceCategory: StaffCategory | null;
  units: UnitOption[];
  audienceLabel: string;
  opensOn: string;
  closesOn: string;
  requiredDocuments: DocumentType[];
  status: ExerciseStatus;
  live: boolean;
  pastClose: boolean;
  openedAt: string | null;
  openedBy: string | null;
  closedAt: string | null;
  closedBy: string | null;
  counts: Counts;
}

export interface SubmissionRow {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  status: RowStatus;
  submissionId: number | null;
  submittedAt: string | null;
  corrections: string[];
  changeRequestIds: number[];
  missingDocuments: DocumentType[];
  staffNote: string | null;
  queryNote: string | null;
  acceptedAt: string | null;
  acceptedBy: string | null;
  salaryHeld: boolean;
}

export interface UnitProgress { unitId: number | null; unitName: string; counts: Counts }

export interface Progress { exercise: ManagedExercise; units: UnitProgress[]; rows: SubmissionRow[] }

export interface ActiveHold {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  exerciseId: number | null;
  exerciseTitle: string | null;
  reason: string;
  placedAt: string;
  placedBy: string;
}

export interface ExerciseRequest {
  title: string;
  instructions: string;
  audienceCategory: StaffCategory | null;
  unitIds: number[];
  opensOn: string;
  closesOn: string;
  requiredDocuments: DocumentType[];
  open: boolean;
}

export const DOCUMENT_LABEL: Record<DocumentType, string> = {
  APPOINTMENT_LETTER: 'Appointment letter',
  CONTRACT: 'Contract',
  CERTIFICATE: 'Certificate',
  IDENTIFICATION: 'Identification',
  MEDICAL: 'Medical',
  OTHER: 'Other',
};

export const STATUS_LABEL: Record<RowStatus, string> = {
  NOT_STARTED: 'Not yet',
  SUBMITTED: 'Awaiting review',
  QUERIED: 'Queried',
  ACCEPTED: 'Verified',
};

export const STATUS_COLOR: Record<RowStatus, 'default' | 'info' | 'warning' | 'success'> = {
  NOT_STARTED: 'default',
  SUBMITTED: 'info',
  QUERIED: 'warning',
  ACCEPTED: 'success',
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

/** Downloads the results spreadsheet through the authenticated API (a plain link would not carry the token). */
export async function downloadResultsCsv(exercise: { id: number; title: string }): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/verification/exercises/${exercise.id}/results.csv`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${exercise.title.replace(/[^A-Za-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'verification'}-results.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

export interface HoldResultLike { held: number; alreadyHeld: number }
