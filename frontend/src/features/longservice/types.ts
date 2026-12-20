import { httpClient } from '../../app/httpClient';

export type AwardType = 'CERTIFICATE' | 'PLAQUE' | 'CASH_GIFT' | 'GIFT' | 'OTHER';

export interface DueMilestone {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  designation: string | null;
  unitName: string | null;
  serviceStartDate: string;
  milestoneYears: number;
  milestoneDate: string;
  reached: boolean;
  awardId: number | null;
}

export interface Anniversary {
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  years: number;
  date: string;
  daysAway: number;
  milestone: boolean;
  awardId: number | null;
}

export interface StaffOption {
  id: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  serviceStartDate: string;
  yearsOfService: number;
  awardedMilestones: number[];
}

export interface Award {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  designation: string | null;
  unitName: string | null;
  milestoneYears: number;
  serviceStartDate: string;
  milestoneDate: string;
  datePresented: string;
  awardType: AwardType;
  description: string | null;
  cashAmount: number | null;
  ceremonyName: string | null;
  notes: string | null;
  signatoryName: string;
  signatoryTitle: string;
  recordedBy: string;
}

export interface MyService {
  serviceStartDate: string | null;
  startDateSource: 'FIRST_APPOINTMENT' | 'HIRE' | null;
  years: number | null;
  months: number | null;
  nextMilestoneYears: number | null;
  nextMilestoneDate: string | null;
  awards: Award[];
}

export interface RecordAwardBody {
  staffProfileId: number;
  milestoneYears: number;
  datePresented: string;
  awardType: AwardType;
  description: string | null;
  cashAmount: number | null;
  ceremonyName: string | null;
  notes: string | null;
  signatoryName: string;
  signatoryTitle: string;
  notifyStaff: boolean;
}

export const AWARD_TYPE: Record<AwardType, string> = {
  CERTIFICATE: 'Certificate',
  PLAQUE: 'Plaque',
  CASH_GIFT: 'Cash gift',
  GIFT: 'Gift',
  OTHER: 'Other',
};

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  const [y, m, d] = iso.slice(0, 10).split('-').map(Number);
  return new Date(y, m - 1, d).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function formatNaira(amount: number | null): string {
  return amount == null ? '' : `₦${Number(amount).toLocaleString('en-NG', { maximumFractionDigits: 2 })}`;
}

export function awardSummary(a: Pick<Award, 'awardType' | 'description' | 'cashAmount'>): string {
  const base = a.awardType === 'CASH_GIFT' ? `Cash gift ${formatNaira(a.cashAmount)}` : AWARD_TYPE[a.awardType];
  return a.description ? `${base} · ${a.description}` : base;
}

export async function downloadCertificate(award: Pick<Award, 'id' | 'milestoneYears' | 'staffNumber'>, mine: boolean) {
  const path = mine ? `/api/long-service/mine/awards/${award.id}/certificate` : `/api/long-service/awards/${award.id}/certificate`;
  const res = await httpClient.get<Blob>(path, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `Long-service-${award.milestoneYears}-years-${award.staffNumber.replace(/[^A-Za-z0-9]+/g, '-')}.pdf`;
  a.click();
  URL.revokeObjectURL(url);
}
