export type SeparationType = 'RESIGNATION' | 'RETIREMENT' | 'TERMINATION' | 'CONTRACT_END' | 'DECEASED';
export type SeparationStatus = 'SUBMITTED' | 'APPROVED' | 'COMPLETED' | 'REJECTED' | 'WITHDRAWN';

export const ALL_TYPES: SeparationType[] = ['RESIGNATION', 'RETIREMENT', 'TERMINATION', 'CONTRACT_END', 'DECEASED'];
export const SELF_SERVICE_TYPES: SeparationType[] = ['RESIGNATION', 'RETIREMENT'];

export interface Separation {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  orgUnitName: string | null;
  separationType: SeparationType;
  status: SeparationStatus;
  reason: string | null;
  lastWorkingDay: string;
  initiatedByHr: boolean;
  submittedAt: string;
  reviewedBy: string | null;
  reviewedAt: string | null;
  reviewComment: string | null;
  exitInterviewNotes: string | null;
  settlementAmount: number | null;
  settlementNotes: string | null;
  completedBy: string | null;
  completedAt: string | null;
  clearanceTotal: number;
  clearanceDone: number;
}

export interface ClearanceTask {
  id: number;
  separationRequestId: number;
  title: string;
  department: string;
  status: 'PENDING' | 'CLEARED';
  notes: string | null;
  completedBy: string | null;
  completedAt: string | null;
  /** University property the leaver still holds; only on the property clearance item. */
  outstandingProperty?: string[];
}

export const STATUS_COLOR: Record<SeparationStatus, 'default' | 'info' | 'success' | 'error' | 'warning'> = {
  SUBMITTED: 'warning', APPROVED: 'info', COMPLETED: 'success', REJECTED: 'error', WITHDRAWN: 'default',
};

export function typeLabel(t: SeparationType): string {
  return t.charAt(0) + t.slice(1).toLowerCase().replace('_', ' ');
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}
