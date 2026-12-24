export type ChangeType = 'BANK_DETAILS' | 'LEGAL_NAME' | 'DATE_OF_BIRTH' | 'GENDER' | 'NATIONALITY' | 'NIN' | 'TIN'
  // Raised from staff verification exercises.
  | 'STAFF_NUMBER' | 'GRADE_STEP' | 'ORG_UNIT' | 'FIRST_APPOINTMENT';

/** Labels for fields that only verification corrections carry (not offered in the request dialog). */
const VERIFICATION_FIELD_LABELS: Record<string, string> = {
  staffNumber: 'Staff number',
  gradeLevel: 'Grade level',
  gradeStep: 'Step',
  orgUnitCode: 'Unit code',
  dateOfFirstAppointment: 'Date of first appointment',
};
export type ChangeStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN';

export interface ChangeRequest {
  id: number;
  staffProfileId: number;
  staffName: string;
  staffNumber: string;
  requestedByUsername: string;
  changeType: ChangeType;
  changeLabel: string;
  requestedValues: Record<string, string>;
  /** The record's values now; only while the request is pending. */
  currentValues: Record<string, string | null> | null;
  /** What the approved change replaced. */
  previousValues: Record<string, string | null> | null;
  reason: string;
  status: ChangeStatus;
  reviewedBy: string | null;
  reviewedAt: string | null;
  reviewComment: string | null;
  createdAt: string;
}

export interface FieldSpec {
  key: string;
  label: string;
  kind?: 'date' | 'gender';
  hint?: string;
}

export const CHANGE_TYPES: { type: ChangeType; label: string; fields: FieldSpec[]; evidence: string }[] = [
  {
    type: 'BANK_DETAILS',
    label: 'Bank details',
    fields: [
      { key: 'bankName', label: 'Bank name' },
      { key: 'bankAccountName', label: 'Account name' },
      { key: 'bankAccountNumber', label: 'Account number', hint: 'Digits only, e.g. your 10-digit NUBAN.' },
    ],
    evidence: 'HR may ask for a bank letter or statement showing the account name and number.',
  },
  {
    type: 'LEGAL_NAME',
    label: 'Legal name',
    fields: [{ key: 'firstName', label: 'First name' }, { key: 'lastName', label: 'Last name' }],
    evidence: 'For example after marriage: HR may ask for the marriage certificate or a sworn affidavit.',
  },
  {
    type: 'DATE_OF_BIRTH',
    label: 'Date of birth',
    fields: [{ key: 'dateOfBirth', label: 'Date of birth', kind: 'date' }],
    evidence: 'This affects your retirement date. HR will ask for a birth certificate or sworn declaration.',
  },
  { type: 'GENDER', label: 'Gender', fields: [{ key: 'gender', label: 'Gender', kind: 'gender' }], evidence: '' },
  { type: 'NATIONALITY', label: 'Nationality', fields: [{ key: 'nationality', label: 'Nationality' }], evidence: 'HR may ask for a passport or certificate.' },
  { type: 'NIN', label: 'NIN', fields: [{ key: 'nin', label: 'National Identification Number', hint: '11 digits.' }], evidence: '' },
  { type: 'TIN', label: 'TIN', fields: [{ key: 'tin', label: 'Tax Identification Number' }], evidence: '' },
];

export const STATUS_COLOR: Record<ChangeStatus, 'warning' | 'success' | 'error' | 'default'> = {
  PENDING: 'warning',
  APPROVED: 'success',
  REJECTED: 'error',
  WITHDRAWN: 'default',
};

export function fieldLabel(key: string): string {
  for (const t of CHANGE_TYPES) {
    const f = t.fields.find((x) => x.key === key);
    if (f) return f.label;
  }
  return VERIFICATION_FIELD_LABELS[key] ?? key;
}

export function displayValue(value: string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '—';
  if (value === 'MALE' || value === 'FEMALE' || value === 'OTHER') return value.charAt(0) + value.slice(1).toLowerCase();
  return value;
}

export function errorMessage(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  const firstFieldError = response?.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response?.data?.message || fallback;
}
