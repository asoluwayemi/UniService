export interface Slice { key: string; label: string; count: number | null; suppressed: boolean }
export interface Cell { key: string; count: number | null; suppressed: boolean }
export interface UnitBreakdown { unitId: number | null; unitName: string; total: number | null; totalSuppressed: boolean; cells: Cell[] }

export interface MonthPoint { month: string; headcount: number; joiners: number; leavers: number }
export interface YearTurnover {
  year: number; openingHeadcount: number; closingHeadcount: number; joiners: number; leavers: number;
  turnoverRate: number | null; leaversByReason: Slice[];
}
export interface Mix {
  total: number; byCategory: Slice[]; byGradeLevel: Slice[]; byGender: Slice[]; byAgeBand: Slice[];
  byQualification: Slice[]; byAcademicRank: Slice[];
  genderKeys: string[]; genderByUnit: UnitBreakdown[]; ageBandKeys: string[]; ageBandByUnit: UnitBreakdown[];
}
export interface RetirementWindow { yearsAhead: number; label: string; from: string; to: string; academic: number; nonAcademic: number; total: number }
export interface VacancyUnit { unitId: number; unitName: string; approved: number; filled: number; vacant: number; over: number }
export interface Vacancies { approved: number; filled: number; vacant: number; over: number; units: VacancyUnit[] }
export interface LeaveRow { type: string; label: string; days: number; requests: number }
export interface CostRow {
  month: string; unitId: number | null; unitName: string; payrollGross: number; employerCost: number; payslips: number;
  overtimeAmount: number; overtimeHours: number; overtimeClaims: number;
}
export interface Pay {
  months: string[]; units: { id: number | null; name: string }[]; rows: CostRow[];
  totalPayrollGross: number; totalEmployerCost: number; totalOvertime: number;
}
export interface TeachingRow {
  departmentId: number; departmentName: string; facultyName: string | null; lecturers: number; unavailable: number;
  offerings: number; unassignedOfferings: number; totalHours: number; totalNorm: number; averageHours: number | null;
  overloaded: number; underloaded: number;
}
export interface Teaching { semester: string | null; rows: TeachingRow[]; lecturers: number; totalHours: number; totalNorm: number; averageHours: number | null }

export interface WorkforceAnalytics {
  filters: { unitId: number | null; unitName: string | null; leafUnit: boolean; category: string | null; from: string; to: string };
  generatedAt: string;
  payVisible: boolean;
  summary: {
    headcount: number; joiners: number; leavers: number; turnoverRate: number | null; retiringWithinFiveYears: number;
    approvedPosts: number; vacantPosts: number;
  };
  headcount: MonthPoint[];
  turnover: YearTurnover[];
  mix: Mix;
  retirements: RetirementWindow[];
  vacancies: Vacancies;
  leave: LeaveRow[];
  pay: Pay | null;
  teaching: Teaching | null;
}

export interface UnitOption { id: number; name: string; parentId: number | null }

/** What a table or CSV cell holds; suppressed counts are the string "<5". */
export type CellValue = string | number | null;
export interface Column { key: string; label: string; numeric?: boolean }
export type Row = Record<string, CellValue>;

export const SUPPRESSED = '<5';

export function count(value: number | null, suppressed: boolean): CellValue {
  return suppressed ? SUPPRESSED : value;
}

export function display(value: CellValue): string {
  if (value == null) return '';
  return typeof value === 'number' ? value.toLocaleString() : value;
}

export function money(value: number): string {
  return value.toLocaleString(undefined, { minimumFractionDigits: 0, maximumFractionDigits: 0 });
}

/** CSV text; text cells that a spreadsheet would run as a formula are prefixed with an apostrophe. */
export function toCsv(columns: Column[], rows: Row[]): string {
  const cell = (v: CellValue): string => {
    if (v == null) return '';
    let s = String(v);
    if (typeof v === 'string' && /^[=+\-@\t\r]/.test(s)) s = `'${s}`;
    return /[",\r\n]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const lines = [columns.map((c) => cell(c.label)).join(','), ...rows.map((r) => columns.map((c) => cell(r[c.key] ?? null)).join(','))];
  return lines.join('\r\n') + '\r\n';
}

export function downloadCsv(filename: string, columns: Column[], rows: Row[]): void {
  const blob = new Blob(['\ufeff' + toCsv(columns, rows)], { type: 'text/csv;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

/** Units in tree order (parents before children, siblings by name) with their depth, for an indented picker. */
export function unitTree(units: UnitOption[]): { unit: UnitOption; depth: number }[] {
  const ids = new Set(units.map((u) => u.id));
  const children = new Map<number | null, UnitOption[]>();
  for (const u of units) {
    const parent = u.parentId != null && ids.has(u.parentId) ? u.parentId : null;
    children.set(parent, [...(children.get(parent) ?? []), u]);
  }
  const out: { unit: UnitOption; depth: number }[] = [];
  const walk = (parent: number | null, depth: number) => {
    for (const u of [...(children.get(parent) ?? [])].sort((a, b) => a.name.localeCompare(b.name))) {
      out.push({ unit: u, depth });
      walk(u.id, depth + 1);
    }
  };
  walk(null, 0);
  return out;
}
