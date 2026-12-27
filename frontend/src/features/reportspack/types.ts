import { httpClient } from '../../app/httpClient';

export type ReportFormat = 'csv' | 'pdf';

export interface SessionOption {
  name: string;
  startDate: string;
  endDate: string;
}

export interface ReportOption {
  slug: string;
  title: string;
}

export interface PackOptions {
  today: string;
  defaultSession: string;
  sessions: SessionOption[];
  reports: ReportOption[];
}

/** What each report holds, shown under its title. */
export const REPORT_DESCRIPTIONS: Record<string, string> = {
  'nominal-roll': 'Every serving staff member by faculty and department, with grade, appointment dates and highest qualification.',
  'staff-strength': 'Counts by faculty and department and category, by academic rank, by gender and by grade level.',
  'nuc-academic-return': 'Academic staff by department and rank, with highest qualification and mode of employment.',
  movements: 'Appointments, promotions, transfers, retirements, resignations, deaths and dismissals in the session.',
  'leave-training': 'Approved leave by type and category, and training programmes and attendance in the session.',
};

export function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

function readText(blob: Blob): Promise<string> {
  if (typeof blob.text === 'function') return blob.text();
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result ?? ''));
    reader.onerror = () => reject(reader.error);
    reader.readAsText(blob);
  });
}

/** A Blob error body (the download asks for a Blob) carries the server's JSON message as text. */
async function blobErrorMessage(e: unknown, fallback: string): Promise<string> {
  const data = (e as { response?: { data?: unknown } }).response?.data;
  if (data instanceof Blob) {
    try {
      const parsed = JSON.parse(await readText(data)) as { message?: string };
      if (parsed.message) return parsed.message;
    } catch {
      // not JSON
    }
    return fallback;
  }
  return errorMessage(e, fallback);
}

export async function loadOptions(): Promise<PackOptions> {
  return (await httpClient.get<PackOptions>('/api/reports-pack/options')).data;
}

/** Downloads one report through the authenticated API (a plain link would not carry the token). */
export async function downloadReport(slug: string, format: ReportFormat, asAt: string, session: string): Promise<void> {
  try {
    const res = await httpClient.get<Blob>(`/api/reports-pack/${slug}`, {
      params: { format, asAt, session },
      responseType: 'blob',
      timeout: 180000,
    });
    const url = URL.createObjectURL(res.data);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${slug}_${asAt}.${format}`;
    a.click();
    URL.revokeObjectURL(url);
  } catch (e) {
    throw new Error(await blobErrorMessage(e, 'Could not download the report.'));
  }
}
