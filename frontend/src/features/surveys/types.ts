import { httpClient } from '../../app/httpClient';

export type SurveyKind = 'SURVEY' | 'POLL';
export type SurveyStatus = 'DRAFT' | 'PUBLISHED' | 'CLOSED';
export type QuestionType = 'SINGLE_CHOICE' | 'MULTIPLE_CHOICE' | 'RATING' | 'YES_NO' | 'TEXT';
export type StaffCategory = 'ACADEMIC' | 'NON_ACADEMIC';

export interface UnitOption { id: number; name: string; type: string | null }

export interface QuestionView { id: number; type: QuestionType; prompt: string; required: boolean; options: string[] }

export interface ManagedSurvey {
  id: number;
  title: string;
  description: string | null;
  kind: SurveyKind;
  audienceCategory: StaffCategory | null;
  units: UnitOption[];
  audienceLabel: string;
  anonymous: boolean;
  opensOn: string;
  closesOn: string;
  status: SurveyStatus;
  open: boolean;
  ended: boolean;
  createdAt: string;
  publishedAt: string | null;
  publishedBy: string | null;
  closedAt: string | null;
  closedBy: string | null;
  questions: QuestionView[];
  responseCount: number;
}

export interface OptionResult { label: string; count: number; percent: number }

export interface QuestionResult {
  questionId: number;
  type: QuestionType;
  prompt: string;
  required: boolean;
  answered: number;
  hidden: boolean;
  options: OptionResult[];
  average: number | null;
  texts: string[];
}

export interface PersonRow { staffName: string; staffNumber: string; unitName: string | null }

export interface Results {
  surveyId: number;
  title: string;
  kind: SurveyKind;
  anonymous: boolean;
  status: SurveyStatus;
  opensOn: string;
  closesOn: string;
  audienceSize: number;
  responseCount: number;
  responseRate: number;
  minimumForBreakdown: number;
  questions: QuestionResult[];
  nonRespondents: PersonRow[] | null;
}

export interface MySurvey {
  id: number;
  title: string;
  description: string | null;
  kind: SurveyKind;
  anonymous: boolean;
  opensOn: string;
  closesOn: string;
  questionCount: number;
  responded: boolean;
  respondedAt: string | null;
}

export interface SurveyForm {
  id: number;
  title: string;
  description: string | null;
  kind: SurveyKind;
  anonymous: boolean;
  closesOn: string;
  questions: QuestionView[];
}

export interface AnswerDraft { questionId: number; choices: number[]; rating: number | null; text: string }

export interface QuestionDraft { type: QuestionType; prompt: string; required: boolean; options: string[] }

export interface SurveyRequest {
  title: string;
  description: string;
  kind: SurveyKind;
  audienceCategory: StaffCategory | null;
  unitIds: number[];
  anonymous: boolean;
  opensOn: string;
  closesOn: string;
  questions: QuestionDraft[];
  publish: boolean;
}

export const QUESTION_TYPE: Record<QuestionType, string> = {
  SINGLE_CHOICE: 'Single choice',
  MULTIPLE_CHOICE: 'Multiple choice',
  RATING: 'Rating 1–5',
  YES_NO: 'Yes / no',
  TEXT: 'Free text',
};

export const hasOptions = (t: QuestionType) => t === 'SINGLE_CHOICE' || t === 'MULTIPLE_CHOICE';

/** Whether a draft answer counts as answered (empty answers to optional questions are left out). */
export function isAnswered(q: QuestionView, a: AnswerDraft | undefined): boolean {
  if (!a) return false;
  if (q.type === 'RATING') return a.rating !== null;
  if (q.type === 'TEXT') return a.text.trim() !== '';
  return a.choices.length > 0;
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

/** Downloads the results spreadsheet through the authenticated API (a plain link would not carry the token). */
export async function downloadResultsCsv(survey: { id: number; title: string }): Promise<void> {
  const res = await httpClient.get<Blob>(`/api/surveys/${survey.id}/results.csv`, { responseType: 'blob' });
  const url = URL.createObjectURL(res.data);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${survey.title.replace(/[^A-Za-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'survey'}-results.csv`;
  a.click();
  URL.revokeObjectURL(url);
}
