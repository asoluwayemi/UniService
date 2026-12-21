export type PropertyCategory = 'LAPTOP' | 'PHONE' | 'KEY' | 'VEHICLE' | 'TOOL' | 'FURNITURE' | 'OTHER';
export type PropertyCondition = 'NEW' | 'GOOD' | 'FAIR' | 'POOR' | 'DAMAGED';
export type PropertyStatus = 'IN_STORE' | 'ISSUED' | 'UNDER_REPAIR' | 'LOST' | 'DISPOSED';

export interface Holder {
  assignmentId: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  issuedOn: string;
  expectedReturnOn: string | null;
  overdue: boolean;
}

export interface PropertyItem {
  id: number;
  tagNumber: string;
  name: string;
  category: PropertyCategory;
  serialNumber: string | null;
  description: string | null;
  condition: PropertyCondition;
  location: string | null;
  orgUnitId: number | null;
  orgUnitName: string | null;
  purchaseDate: string | null;
  purchaseValue: number | null;
  status: PropertyStatus;
  holder: Holder | null;
}

export interface Assignment {
  id: number;
  itemId: number;
  tagNumber: string;
  itemName: string;
  category: PropertyCategory;
  serialNumber: string | null;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  issuedOn: string;
  conditionOut: PropertyCondition;
  expectedReturnOn: string | null;
  issueNotes: string | null;
  issuedBy: string;
  returnedOn: string | null;
  conditionIn: PropertyCondition | null;
  returnOutcome: PropertyStatus | null;
  returnNotes: string | null;
  receivedBy: string | null;
  overdue: boolean;
}

export interface StaffOption {
  id: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
}

export interface UnitOption {
  id: number;
  name: string;
}

export interface Options {
  staff: StaffOption[];
  units: UnitOption[];
}

export const CATEGORIES: PropertyCategory[] = ['LAPTOP', 'PHONE', 'KEY', 'VEHICLE', 'TOOL', 'FURNITURE', 'OTHER'];
export const CONDITIONS: PropertyCondition[] = ['NEW', 'GOOD', 'FAIR', 'POOR', 'DAMAGED'];
export const STATUSES: PropertyStatus[] = ['IN_STORE', 'ISSUED', 'UNDER_REPAIR', 'LOST', 'DISPOSED'];
/** Statuses HR can set by editing an item; ISSUED only comes from issuing it. */
export const EDITABLE_STATUSES: PropertyStatus[] = ['IN_STORE', 'UNDER_REPAIR', 'LOST', 'DISPOSED'];

export const CATEGORY: Record<PropertyCategory, string> = {
  LAPTOP: 'Laptop', PHONE: 'Phone', KEY: 'Key', VEHICLE: 'Vehicle', TOOL: 'Tool', FURNITURE: 'Furniture', OTHER: 'Other',
};

export const CONDITION: Record<PropertyCondition, string> = {
  NEW: 'New', GOOD: 'Good', FAIR: 'Fair', POOR: 'Poor', DAMAGED: 'Damaged',
};

export const STATUS: Record<PropertyStatus, { label: string; color: 'default' | 'info' | 'success' | 'warning' | 'error' }> = {
  IN_STORE: { label: 'In store', color: 'success' },
  ISSUED: { label: 'Issued', color: 'info' },
  UNDER_REPAIR: { label: 'Under repair', color: 'warning' },
  LOST: { label: 'Lost', color: 'error' },
  DISPOSED: { label: 'Disposed', color: 'default' },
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

export function formatMoney(value: number | null | undefined): string {
  if (value === null || value === undefined) return '';
  return value.toLocaleString('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function today(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** "Returned 3 Jan 2027 · Good" / "Lost" / "Still held" for a loan. */
export function returnSummary(a: Assignment): string {
  if (!a.returnedOn) return a.overdue ? 'Overdue' : 'Still held';
  if (a.returnOutcome === 'LOST') return `Recorded lost ${formatDate(a.returnedOn)}`;
  const parts = [`Returned ${formatDate(a.returnedOn)}`];
  if (a.conditionIn) parts.push(CONDITION[a.conditionIn]);
  if (a.returnOutcome === 'UNDER_REPAIR') parts.push('sent for repair');
  return parts.join(' · ');
}
