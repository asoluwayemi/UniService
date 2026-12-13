export type TrainingType = 'WORKSHOP' | 'COURSE' | 'SEMINAR' | 'CONFERENCE' | 'CERTIFICATION';
export type ProgramStatus = 'OPEN' | 'COMPLETED' | 'CANCELLED';
export type EnrollmentStatus = 'REQUESTED' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN' | 'CANCELLED' | 'ATTENDED' | 'NO_SHOW';

export const TRAINING_TYPES: TrainingType[] = ['WORKSHOP', 'COURSE', 'SEMINAR', 'CONFERENCE', 'CERTIFICATION'];

export interface TrainingProgram {
  id: number;
  title: string;
  trainingType: TrainingType;
  provider: string | null;
  description: string | null;
  location: string | null;
  startDate: string;
  endDate: string;
  durationHours: number;
  capacity: number | null;
  costPerParticipant: number | null;
  status: ProgramStatus;
  seatsTaken: number;
  pendingRequests: number;
  attended: number;
  averageRating: number | null;
}

export interface Enrollment {
  id: number;
  programId: number;
  programTitle: string;
  trainingType: TrainingType;
  provider: string | null;
  startDate: string;
  endDate: string;
  durationHours: number;
  programStatus: ProgramStatus;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string | null;
  status: EnrollmentStatus;
  nominatedByHr: boolean;
  justification: string | null;
  requestedAt: string;
  reviewedBy: string | null;
  reviewedAt: string | null;
  reviewComment: string | null;
  certificateNumber: string | null;
  rating: number | null;
  feedback: string | null;
}

type ChipColor = 'default' | 'info' | 'success' | 'error' | 'warning';

export const ENROLLMENT_COLOR: Record<EnrollmentStatus, ChipColor> = {
  REQUESTED: 'warning', APPROVED: 'info', REJECTED: 'error', WITHDRAWN: 'default', CANCELLED: 'default',
  ATTENDED: 'success', NO_SHOW: 'error',
};

export const PROGRAM_COLOR: Record<ProgramStatus, ChipColor> = {
  OPEN: 'info', COMPLETED: 'success', CANCELLED: 'default',
};

export function label(value: string): string {
  return value.charAt(0) + value.slice(1).toLowerCase().replace('_', ' ');
}

export function dates(p: { startDate: string; endDate: string }): string {
  return p.startDate === p.endDate ? p.startDate : `${p.startDate} to ${p.endDate}`;
}

export function seats(p: TrainingProgram): string {
  return p.capacity === null ? `${p.seatsTaken} taken` : `${p.seatsTaken} / ${p.capacity}`;
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}
