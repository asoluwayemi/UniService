export type VacancyStatus = 'DRAFT' | 'OPEN' | 'CLOSED' | 'FILLED';
export type ApplicationStatus =
  | 'APPLIED' | 'SHORTLISTED' | 'INTERVIEW_SCHEDULED' | 'OFFERED'
  | 'OFFER_ACCEPTED' | 'HIRED' | 'REJECTED' | 'WITHDRAWN';

export interface Vacancy {
  id: number;
  title: string;
  description: string | null;
  requirements: string | null;
  orgUnitId: number | null;
  orgUnitName: string | null;
  category: 'ACADEMIC' | 'NON_ACADEMIC';
  employmentType: 'FULL_TIME' | 'PART_TIME' | 'CONTRACT' | 'ADJUNCT';
  positions: number;
  closingDate: string | null;
  status: VacancyStatus;
  applicationCount: number;
  hiredCount: number;
  establishmentPostId: number | null;
  establishmentPostLabel: string | null;
}

export interface PublicVacancy {
  id: number;
  title: string;
  description: string | null;
  requirements: string | null;
  orgUnitName: string | null;
  category: string;
  employmentType: string;
  positions: number;
  closingDate: string | null;
}

export interface JobApplication {
  id: number;
  vacancyId: number;
  vacancyTitle: string;
  firstName: string;
  lastName: string;
  email: string;
  phone: string | null;
  coverLetter: string | null;
  cvUrl: string | null;
  status: ApplicationStatus;
  appliedAt: string;
  interviewAt: string | null;
  interviewNotes: string | null;
  rating: number | null;
  offerDetails: string | null;
  offeredAt: string | null;
  rejectionReason: string | null;
  staffProfileId: number | null;
}

export interface OnboardingTask {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  title: string;
  description: string | null;
  dueDate: string | null;
  status: 'PENDING' | 'DONE';
  completedAt: string | null;
  completedBy: string | null;
}

export interface HireResult {
  applicationId: number;
  staffProfileId: number;
  username: string;
  temporaryPassword: string;
}

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}
