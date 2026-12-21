import { httpClient } from '../../app/httpClient';

export type CommitteeType = 'SENATE' | 'COUNCIL_COMMITTEE' | 'FACULTY_BOARD' | 'APPOINTMENTS_PROMOTIONS' | 'STANDING' | 'AD_HOC';
export type CommitteeStatus = 'ACTIVE' | 'DISSOLVED';
export type MemberRole = 'CHAIR' | 'SECRETARY' | 'MEMBER' | 'EX_OFFICIO';
export type MembershipBasis = 'ELECTED' | 'APPOINTED' | 'BY_OFFICE';
export type MeetingStatus = 'SCHEDULED' | 'HELD' | 'CANCELLED';
export type AttendanceStatus = 'PRESENT' | 'APOLOGIES' | 'ABSENT';
export type ActionItemStatus = 'OPEN' | 'DONE';

export interface StaffOption { id: number; staffName: string; staffNumber: string; unitName: string | null }
export interface UnitOption { id: number; name: string }

export interface CommitteeSummary {
  id: number;
  name: string;
  type: CommitteeType;
  unitName: string | null;
  secretaryName: string | null;
  status: CommitteeStatus;
  dissolvedOn: string | null;
  memberCount: number;
  termsEndingSoon: number;
  nextMeeting: string | null;
}

export interface MemberView {
  id: number;
  staffId: number;
  staffName: string;
  staffNumber: string;
  role: MemberRole;
  basis: MembershipBasis;
  termStart: string;
  termEnd: string | null;
  endedOn: string | null;
  current: boolean;
  endingSoon: boolean;
}

export interface AttendanceView { staffId: number; staffName: string; status: AttendanceStatus }

export interface ActionView {
  id: number;
  meetingId: number;
  committeeId: number;
  committeeName: string;
  meetingTitle: string;
  meetingDate: string;
  description: string;
  ownerId: number;
  ownerName: string;
  dueOn: string | null;
  status: ActionItemStatus;
  completedAt: string | null;
  completedBy: string | null;
  overdue: boolean;
}

export interface MeetingView {
  id: number;
  committeeId: number;
  committeeName: string;
  title: string;
  startsAt: string;
  venue: string | null;
  agenda: string | null;
  minutes: string | null;
  minutesFileName: string | null;
  status: MeetingStatus;
  attendance: AttendanceView[];
  actions: ActionView[];
}

export interface CommitteeDetail {
  id: number;
  name: string;
  type: CommitteeType;
  orgUnitId: number | null;
  unitName: string | null;
  termsOfReference: string | null;
  secretaryId: number | null;
  secretaryName: string | null;
  status: CommitteeStatus;
  dissolvedOn: string | null;
  canManageMeetings: boolean;
  canManageMembers: boolean;
  members: MemberView[];
  meetings: MeetingView[];
}

export interface TermEnding {
  memberId: number;
  committeeId: number;
  committeeName: string;
  staffName: string;
  role: MemberRole;
  termEnd: string;
  daysLeft: number;
}

export interface MyMembership {
  committeeId: number;
  committeeName: string;
  type: CommitteeType;
  role: MemberRole;
  basis: MembershipBasis;
  termStart: string | null;
  termEnd: string | null;
  secretary: boolean;
}

export interface MeetingBrief {
  id: number;
  committeeId: number;
  committeeName: string;
  title: string;
  startsAt: string;
  venue: string | null;
  status: MeetingStatus;
  hasMinutes: boolean;
}

export interface MyCommittees {
  memberships: MyMembership[];
  upcoming: MeetingBrief[];
  recent: MeetingBrief[];
  actions: ActionView[];
}

export const COMMITTEE_TYPES: Record<CommitteeType, string> = {
  SENATE: 'Senate',
  COUNCIL_COMMITTEE: 'Council committee',
  FACULTY_BOARD: 'Faculty board',
  APPOINTMENTS_PROMOTIONS: 'Appointments & promotions',
  STANDING: 'Standing committee',
  AD_HOC: 'Ad-hoc panel',
};

export const ROLES: Record<MemberRole, string> = {
  CHAIR: 'Chair',
  SECRETARY: 'Secretary',
  MEMBER: 'Member',
  EX_OFFICIO: 'Ex-officio',
};

export const BASES: Record<MembershipBasis, string> = {
  ELECTED: 'Elected',
  APPOINTED: 'Appointed',
  BY_OFFICE: 'By office',
};

export const ATTENDANCE: Record<AttendanceStatus, string> = {
  PRESENT: 'Present',
  APOLOGIES: 'Apologies',
  ABSENT: 'Absent',
};

export const MEETING_STATUS: Record<MeetingStatus, { label: string; color: 'default' | 'info' | 'success' }> = {
  SCHEDULED: { label: 'Scheduled', color: 'info' },
  HELD: { label: 'Held', color: 'success' },
  CANCELLED: { label: 'Cancelled', color: 'default' },
};

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso.length === 10 ? `${iso}T00:00:00` : iso)
    .toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** Meeting times are the university's local time, sent without a zone. */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleString('en-GB', {
    day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  });
}

/** Downloads the uploaded minutes through the authenticated API (a plain link would not carry the bearer token). */
export async function downloadMinutes(meeting: Pick<MeetingView, 'id' | 'minutesFileName'>): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/committees/meetings/${meeting.id}/minutes-file`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = meeting.minutesFileName ?? 'minutes';
  a.click();
  URL.revokeObjectURL(url);
}
