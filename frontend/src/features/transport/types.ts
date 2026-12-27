import { httpClient } from '../../app/httpClient';

export type VehicleType = 'CAR' | 'BUS' | 'COASTER' | 'PICKUP' | 'AMBULANCE';
export type VehicleStatus = 'AVAILABLE' | 'IN_USE' | 'UNDER_REPAIR' | 'OUT_OF_SERVICE';
export type TransportStatus =
  | 'PENDING_HEAD' | 'PENDING_OFFICER' | 'ASSIGNED' | 'IN_PROGRESS' | 'COMPLETED' | 'REJECTED' | 'WITHDRAWN' | 'CANCELLED';

export interface FileInfo {
  fileName: string;
  sizeBytes: number;
}

export interface Fuel {
  id: number;
  boughtOn: string;
  litres: number;
  amount: number;
  receipt: FileInfo | null;
  recordedBy: string;
}

export interface TransportRequest {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  travelRequestId: number | null;
  travelDestination: string | null;
  purpose: string;
  pickup: string;
  destination: string;
  departAt: string;
  returnAt: string;
  passengers: number;
  status: TransportStatus;
  headApproverName: string | null;
  headDecidedBy: string | null;
  headDecidedAt: string | null;
  headComment: string | null;
  officerDecidedBy: string | null;
  officerDecidedAt: string | null;
  officerComment: string | null;
  vehicleId: number | null;
  vehiclePlate: string | null;
  vehicleLabel: string | null;
  driverId: number | null;
  driverName: string | null;
  withdrawnAt: string | null;
  odometerOut: number | null;
  odometerIn: number | null;
  distanceKm: number | null;
  actualDepartAt: string | null;
  actualReturnAt: string | null;
  tripNotes: string | null;
  loggedBy: string | null;
  fuel: Fuel[];
  fuelLitres: number;
  fuelAmount: number;
  createdAt: string;
}

export interface TravelOption {
  id: number;
  destination: string;
  departureDate: string;
  returnDate: string;
}

export interface Me {
  driver: boolean;
  toReview: number;
  travel: TravelOption[];
}

export interface Alert {
  kind: 'INSURANCE' | 'ROADWORTHINESS' | 'SERVICE' | 'LICENCE';
  subject: string;
  message: string;
  dueDate: string | null;
  overdue: boolean;
}

export interface Vehicle {
  id: number;
  plateNumber: string;
  make: string;
  model: string;
  type: VehicleType;
  seats: number;
  status: VehicleStatus;
  propertyItemId: number | null;
  propertyTagNumber: string | null;
  insuranceExpiry: string | null;
  roadworthinessExpiry: string | null;
  odometerKm: number;
  serviceIntervalKm: number | null;
  serviceIntervalMonths: number | null;
  lastServiceDate: string | null;
  lastServiceOdometerKm: number | null;
  nextServiceKm: number | null;
  nextServiceDate: string | null;
  notes: string | null;
  alerts: Alert[];
}

export interface Driver {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
  licenceNumber: string;
  licenceExpiry: string;
  active: boolean;
  alerts: Alert[];
}

export interface Maintenance {
  id: number;
  vehicleId: number;
  doneOn: string;
  workDone: string;
  cost: number;
  odometerKm: number | null;
  service: boolean;
  recordedBy: string;
}

export interface StaffOption {
  id: number;
  staffName: string;
  staffNumber: string;
  unitName: string | null;
}

export interface PropertyOption {
  id: number;
  tagNumber: string;
  name: string;
}

export interface FleetOptions {
  staff: StaffOption[];
  property: PropertyOption[];
}

export interface VehicleOption {
  id: number;
  plateNumber: string;
  label: string;
  type: VehicleType;
  seats: number;
  status: VehicleStatus;
}

export interface DriverOption {
  id: number;
  name: string;
  licenceExpiry: string;
}

export interface Suggestions {
  vehicles: VehicleOption[];
  drivers: DriverOption[];
}

export interface Booking {
  requestId: number;
  departAt: string;
  returnAt: string;
  status: TransportStatus;
  destination: string;
  staffName: string;
  driverName: string | null;
}

export interface Board {
  weekStart: string;
  weekEnd: string;
  rows: { vehicle: VehicleOption; bookings: Booking[] }[];
  waiting: number;
}

export interface VehicleUsage {
  vehicleId: number;
  plateNumber: string;
  label: string;
  trips: number;
  distanceKm: number;
  litres: number;
  fuelCost: number;
  kmPerLitre: number | null;
  costPerKm: number | null;
  maintenanceCost: number;
}

export interface Report {
  from: string;
  to: string;
  units: { unitName: string; month: string; trips: number }[];
  vehicles: VehicleUsage[];
  idle: VehicleOption[];
}

export const VEHICLE_TYPE: Record<VehicleType, string> = {
  CAR: 'Car',
  BUS: 'Bus',
  COASTER: 'Coaster',
  PICKUP: 'Pick-up',
  AMBULANCE: 'Ambulance',
};

export const VEHICLE_STATUS: Record<VehicleStatus, { label: string; color: 'default' | 'warning' | 'success' | 'error' | 'info' }> = {
  AVAILABLE: { label: 'Available', color: 'success' },
  IN_USE: { label: 'In use', color: 'info' },
  UNDER_REPAIR: { label: 'Under repair', color: 'warning' },
  OUT_OF_SERVICE: { label: 'Out of service', color: 'default' },
};

export const STATUS: Record<TransportStatus, { label: string; color: 'default' | 'warning' | 'success' | 'error' | 'info' }> = {
  PENDING_HEAD: { label: 'With head of unit', color: 'warning' },
  PENDING_OFFICER: { label: 'With transport officer', color: 'info' },
  ASSIGNED: { label: 'Booked', color: 'success' },
  IN_PROGRESS: { label: 'On the road', color: 'info' },
  COMPLETED: { label: 'Completed', color: 'default' },
  REJECTED: { label: 'Not approved', color: 'error' },
  WITHDRAWN: { label: 'Withdrawn', color: 'default' },
  CANCELLED: { label: 'Cancelled', color: 'error' },
};

const NAIRA = new Intl.NumberFormat('en-NG', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

export function naira(amount: number | null | undefined): string {
  return amount == null ? '' : `₦${NAIRA.format(amount)}`;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '';
  return new Date(iso.length === 10 ? `${iso}T00:00:00` : iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
}

/** A local date-time from the API ("2026-12-28T08:00:00") as "28 Dec 2026, 08:00". */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '';
  const [date, time = ''] = iso.split('T');
  return `${formatDate(date)}, ${time.slice(0, 5)}`;
}

export function tripTimes(t: Pick<TransportRequest, 'departAt' | 'returnAt'>): string {
  const sameDay = t.departAt.slice(0, 10) === t.returnAt.slice(0, 10);
  return sameDay
    ? `${formatDateTime(t.departAt)} – ${t.returnAt.slice(11, 16)}`
    : `${formatDateTime(t.departAt)} – ${formatDateTime(t.returnAt)}`;
}

/** The current local time as a value for a datetime-local input. */
export function nowLocal(): string {
  const d = new Date();
  d.setMinutes(d.getMinutes() - d.getTimezoneOffset());
  return d.toISOString().slice(0, 16);
}

async function saveBlob(url: string, fileName: string, params?: Record<string, string>): Promise<void> {
  const res = await httpClient.get<Blob>(url, { responseType: 'blob', params });
  const href = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = href;
  a.download = fileName;
  a.click();
  URL.revokeObjectURL(href);
}

export function downloadReceipt(t: TransportRequest, f: Fuel): Promise<void> {
  return saveBlob(`/api/transport/${t.id}/fuel/${f.id}/receipt`, f.receipt?.fileName ?? 'receipt');
}

export function downloadReportCsv(kind: 'vehicles' | 'units' | 'idle', from: string, to: string): Promise<void> {
  return saveBlob('/api/transport/manage/reports.csv', `transport-${kind}.csv`, { kind, from, to });
}
