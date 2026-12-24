import { httpClient } from '../../app/httpClient';

export type UnitType = 'ONE_BEDROOM_FLAT' | 'TWO_BEDROOM_FLAT' | 'THREE_BEDROOM_FLAT' | 'FOUR_BEDROOM_FLAT' | 'DUPLEX' | 'BOYS_QUARTERS';
export type UnitStatus = 'VACANT' | 'ALLOCATED' | 'UNDER_REPAIR' | 'CONDEMNED';
export type ApplicationStatus = 'WAITING' | 'ALLOCATED' | 'WITHDRAWN' | 'REMOVED';
export type MaintenanceCategory = 'PLUMBING' | 'ELECTRICAL' | 'ROOFING' | 'CARPENTRY' | 'PAINTING' | 'SECURITY' | 'PEST_CONTROL' | 'OTHER';
export type MaintenanceUrgency = 'LOW' | 'NORMAL' | 'HIGH' | 'EMERGENCY';
export type MaintenanceStatus = 'REPORTED' | 'SCHEDULED' | 'DONE';

export interface Occupant {
  allocationId: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  occupiedOn: string;
}

export interface Unit {
  id: number;
  estate: string;
  block: string | null;
  unitNumber: string;
  address: string;
  unitType: UnitType;
  minGrade: number | null;
  maxGrade: number | null;
  monthlyRent: number;
  status: UnitStatus;
  notes: string | null;
  occupant: Occupant | null;
}

export interface WaitingEntry {
  applicationId: number;
  position: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  gradeLevel: number | null;
  yearsOfService: number;
  monthsOnList: number;
  gradePoints: number;
  servicePoints: number;
  waitingPoints: number;
  points: number;
  preferredType: UnitType | null;
  preferredEstate: string | null;
  reason: string | null;
  appliedOn: string;
}

export interface WaitingList {
  pointsRule: string;
  entries: WaitingEntry[];
}

export interface Application {
  id: number;
  status: ApplicationStatus;
  preferredType: UnitType | null;
  preferredEstate: string | null;
  reason: string | null;
  appliedOn: string;
  closedOn: string | null;
  closedNote: string | null;
}

export interface Allocation {
  id: number;
  unitId: number;
  address: string;
  unitType: UnitType;
  monthlyRent: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  occupiedOn: string;
  inventoryNote: string | null;
  allocatedBy: string;
  vacatedOn: string | null;
  vacateCondition: string | null;
  damagesCharge: number | null;
  vacatedBy: string | null;
}

export interface Maintenance {
  id: number;
  allocationId: number;
  address: string;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  category: MaintenanceCategory;
  description: string;
  urgency: MaintenanceUrgency;
  hasPhoto: boolean;
  status: MaintenanceStatus;
  scheduledFor: string | null;
  officerNote: string | null;
  completedOn: string | null;
  reportedAt: string;
}

export interface RentCharge {
  period: string;
  amount: number;
  address: string;
}

export interface MyHousing {
  application: Application | null;
  standing: WaitingEntry | null;
  waitingCount: number;
  pointsRule: string;
  current: Allocation | null;
  past: Allocation[];
  maintenance: Maintenance[];
  rentCharges: RentCharge[];
}

export interface Summary {
  totalUnits: number;
  vacant: number;
  allocated: number;
  underRepair: number;
  condemned: number;
  occupancyPercent: number;
  waiting: number;
  openMaintenance: number;
  monthlyRentRoll: number;
}

type Tone = 'default' | 'info' | 'success' | 'warning' | 'error';

export const UNIT_TYPES: UnitType[] = ['ONE_BEDROOM_FLAT', 'TWO_BEDROOM_FLAT', 'THREE_BEDROOM_FLAT', 'FOUR_BEDROOM_FLAT', 'DUPLEX', 'BOYS_QUARTERS'];
export const UNIT_TYPE: Record<UnitType, string> = {
  ONE_BEDROOM_FLAT: '1-bedroom flat',
  TWO_BEDROOM_FLAT: '2-bedroom flat',
  THREE_BEDROOM_FLAT: '3-bedroom flat',
  FOUR_BEDROOM_FLAT: '4-bedroom flat',
  DUPLEX: 'Duplex',
  BOYS_QUARTERS: "Boys' quarters",
};

/** Statuses the housing officer can set on a unit; Allocated only comes from allocating it. */
export const EDITABLE_STATUSES: UnitStatus[] = ['VACANT', 'UNDER_REPAIR', 'CONDEMNED'];
export const UNIT_STATUS: Record<UnitStatus, { label: string; color: Tone }> = {
  VACANT: { label: 'Vacant', color: 'success' },
  ALLOCATED: { label: 'Allocated', color: 'info' },
  UNDER_REPAIR: { label: 'Under repair', color: 'warning' },
  CONDEMNED: { label: 'Condemned', color: 'default' },
};

export const APPLICATION_STATUS: Record<ApplicationStatus, { label: string; color: Tone }> = {
  WAITING: { label: 'On the waiting list', color: 'info' },
  ALLOCATED: { label: 'Allocated', color: 'success' },
  WITHDRAWN: { label: 'Withdrawn', color: 'default' },
  REMOVED: { label: 'Removed from the list', color: 'warning' },
};

export const CATEGORIES: MaintenanceCategory[] = ['PLUMBING', 'ELECTRICAL', 'ROOFING', 'CARPENTRY', 'PAINTING', 'SECURITY', 'PEST_CONTROL', 'OTHER'];
export const CATEGORY: Record<MaintenanceCategory, string> = {
  PLUMBING: 'Plumbing', ELECTRICAL: 'Electrical', ROOFING: 'Roofing', CARPENTRY: 'Carpentry', PAINTING: 'Painting',
  SECURITY: 'Security', PEST_CONTROL: 'Pest control', OTHER: 'Other',
};

export const URGENCIES: MaintenanceUrgency[] = ['LOW', 'NORMAL', 'HIGH', 'EMERGENCY'];
export const URGENCY: Record<MaintenanceUrgency, { label: string; color: Tone }> = {
  LOW: { label: 'Low', color: 'default' },
  NORMAL: { label: 'Normal', color: 'info' },
  HIGH: { label: 'High', color: 'warning' },
  EMERGENCY: { label: 'Emergency', color: 'error' },
};

export const MAINTENANCE_STATUS: Record<MaintenanceStatus, { label: string; color: Tone }> = {
  REPORTED: { label: 'Reported', color: 'warning' },
  SCHEDULED: { label: 'Scheduled', color: 'info' },
  DONE: { label: 'Done', color: 'success' },
};

/** "Grades 8–12", "Grade 14 and above", "Any grade". */
export function gradeRange(min: number | null, max: number | null): string {
  if (min === null && max === null) return 'Any grade';
  if (max === null) return `Grade ${min} and above`;
  if (min === null) return `Grade ${max} and below`;
  return min === max ? `Grade ${min}` : `Grades ${min}–${max}`;
}

/** Mirrors the server's rule, so the allocation dialog only offers applicants it will accept. */
export function eligible(unit: Pick<Unit, 'minGrade' | 'maxGrade'>, grade: number | null): boolean {
  if (unit.minGrade === null && unit.maxGrade === null) return true;
  if (grade === null) return false;
  return (unit.minGrade === null || grade >= unit.minGrade) && (unit.maxGrade === null || grade <= unit.maxGrade);
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

export function formatMoney(value: number | null | undefined): string {
  if (value === null || value === undefined) return '';
  return `₦${value.toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

/** "2027-03" → "Mar 2027". */
export function formatPeriod(period: string): string {
  const [y, m] = period.split('-').map(Number);
  return new Date(y, m - 1, 1).toLocaleDateString('en-GB', { month: 'short', year: 'numeric' });
}

export function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Opens a maintenance photo through the authenticated API (a plain link would not carry the bearer token). */
export async function openPhoto(path: string): Promise<void> {
  const res = await httpClient.get<Blob>(path, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  window.open(url, '_blank', 'noopener');
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
