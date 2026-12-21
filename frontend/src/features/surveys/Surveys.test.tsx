import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { SurveysPage } from './SurveysPage';
import { SurveyEditorDialog } from './SurveyEditorDialog';
import { SurveyResultsDialog } from './SurveyResultsDialog';
import { ManageSurveysPage } from './ManageSurveysPage';
import type { ManagedSurvey, MySurvey, Results, SurveyForm } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const mine = (over: Partial<MySurvey>): MySurvey => ({
  id: 1, title: 'Staff welfare', description: 'Tell us how we are doing', kind: 'SURVEY', anonymous: true,
  opensOn: '2026-12-18', closesOn: '2026-12-31', questionCount: 3, responded: false, respondedAt: null, ...over,
});

const form: SurveyForm = {
  id: 1, title: 'Staff welfare', description: null, kind: 'SURVEY', anonymous: true, closesOn: '2026-12-31',
  questions: [
    { id: 11, type: 'SINGLE_CHOICE', prompt: 'How is the canteen?', required: true, options: ['Good', 'Poor'] },
    { id: 12, type: 'RATING', prompt: 'Rate the shuttle', required: true, options: [] },
    { id: 13, type: 'MULTIPLE_CHOICE', prompt: 'Which benefits matter?', required: false, options: ['Health', 'Housing', 'Transport'] },
    { id: 14, type: 'TEXT', prompt: 'Anything else?', required: false, options: [] },
  ],
};

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

describe('SurveysPage', () => {
  it('lets staff answer an open survey, sending only answered questions', async () => {
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/surveys/mine' ? [mine({})] : form }),
    );
    mockedPost.mockResolvedValue({ data: mine({ responded: true, respondedAt: '2026-12-19T10:00:00Z' }) });
    render(<MemoryRouter><SurveysPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Answer now' }));
    expect(await screen.findByText(/This survey is anonymous/)).toBeInTheDocument();
    const send = screen.getByRole('button', { name: 'Send answers' });
    expect(send).toBeDisabled();
    expect(screen.getByText('2 required questions still to answer')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('radio', { name: 'Good' }));
    await userEvent.click(screen.getByRole('button', { name: 'Rating 4' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Transport' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Health' }));
    expect(send).toBeEnabled();
    await userEvent.click(send);

    expect(mockedPost).toHaveBeenCalledWith('/api/surveys/mine/1/respond', {
      answers: [
        { questionId: 11, choices: [0], rating: null, text: '' },
        { questionId: 12, choices: [], rating: 4, text: '' },
        { questionId: 13, choices: [0, 2], rating: null, text: '' },
      ],
    });
    expect(await screen.findByText(/Your answers to "Staff welfare" have been sent/)).toBeInTheDocument();
  }, 30_000);

  it('shows answered surveys without an answer button', async () => {
    mockedGet.mockResolvedValue({ data: [mine({ responded: true, respondedAt: '2026-12-19T10:00:00Z', anonymous: false })] });
    render(<MemoryRouter><SurveysPage /></MemoryRouter>);

    expect(await screen.findByText(/You answered on/)).toBeInTheDocument();
    expect(screen.getByText('Named')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Answer now' })).not.toBeInTheDocument();
  });

  it('says so when there is nothing to answer', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    render(<MemoryRouter><SurveysPage /></MemoryRouter>);
    expect(await screen.findByText('No open surveys')).toBeInTheDocument();
  });
});

describe('SurveyEditorDialog', () => {
  it('builds a survey with a choice question and a rating, then publishes it', async () => {
    const onSaved = vi.fn();
    (httpClient.post as Mock).mockResolvedValue({ data: { id: 5, title: 'Canteen' } });
    render(<SurveyEditorDialog survey={null} units={[]} onClose={() => {}} onSaved={onSaved} />);

    const publish = screen.getByRole('button', { name: 'Publish now' });
    expect(publish).toBeDisabled();
    expect(screen.getByText('Give the survey a title')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Title/), { target: { value: 'Canteen' } });
    fireEvent.change(screen.getByLabelText(/Question 1/), { target: { value: 'How is the food?' } });
    expect(screen.getByText('Give question 1 at least two choices')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Choice 1'), { target: { value: 'Good' } });
    fireEvent.change(screen.getByLabelText('Choice 2'), { target: { value: 'Poor' } });

    await userEvent.click(screen.getByRole('button', { name: 'Add question' }));
    fireEvent.change(screen.getByLabelText(/Question 2/), { target: { value: 'Rate the service' } });
    const typeSelects = screen.getAllByRole('combobox', { name: 'Answer type' });
    await userEvent.click(typeSelects[1]);
    await userEvent.click(await screen.findByRole('option', { name: 'Rating 1–5' }));

    expect(publish).toBeEnabled();
    await userEvent.click(publish);

    const [url, payload] = (httpClient.post as Mock).mock.calls[0];
    expect(url).toBe('/api/surveys');
    expect(payload).toMatchObject({
      title: 'Canteen',
      kind: 'SURVEY',
      anonymous: true,
      publish: true,
      questions: [
        { type: 'SINGLE_CHOICE', prompt: 'How is the food?', required: true, options: ['Good', 'Poor'] },
        { type: 'RATING', prompt: 'Rate the service', required: true, options: [] },
      ],
    });
    expect(onSaved).toHaveBeenCalledWith({ id: 5, title: 'Canteen' }, true);
  }, 30_000);

  it('keeps a quick poll to one question', async () => {
    render(<SurveyEditorDialog survey={null} units={[]} onClose={() => {}} onSaved={() => {}} />);
    await userEvent.click(screen.getByRole('button', { name: 'Quick poll (one question)' }));
    expect(screen.queryByRole('button', { name: 'Add question' })).not.toBeInTheDocument();
  });
});

const results = (over: Partial<Results>): Results => ({
  surveyId: 1, title: 'Staff welfare', kind: 'SURVEY', anonymous: true, status: 'PUBLISHED', opensOn: '2026-12-18',
  closesOn: '2026-12-31', audienceSize: 40, responseCount: 12, responseRate: 30, minimumForBreakdown: 5,
  questions: [], nonRespondents: null, ...over,
});

describe('SurveyResultsDialog', () => {
  it('shows bars, free text and hidden breakdowns for an anonymous survey, with no names', () => {
    render(
      <SurveyResultsDialog
        onClose={() => {}}
        results={results({
          questions: [
            { questionId: 11, type: 'SINGLE_CHOICE', prompt: 'Canteen?', required: true, answered: 12, hidden: false,
              options: [{ label: 'Good', count: 9, percent: 75 }, { label: 'Poor', count: 3, percent: 25 }], average: null, texts: [] },
            { questionId: 12, type: 'TEXT', prompt: 'Anything else?', required: false, answered: 6, hidden: false,
              options: [], average: null, texts: ['More shade', 'Longer hours'] },
            { questionId: 13, type: 'RATING', prompt: 'Rare question', required: false, answered: 3, hidden: true,
              options: [], average: null, texts: [] },
          ],
        })}
      />,
    );

    expect(screen.getByText('12 of 40 staff have answered (30%).')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Good: 75%' })).toBeInTheDocument();
    expect(screen.getByText('9 · 75%')).toBeInTheDocument();
    expect(screen.getByText('More shade')).toBeInTheDocument();
    expect(screen.getByText(/Hidden to protect anonymity until at least 5 people/)).toBeInTheDocument();
    expect(screen.queryByText(/Not answered yet/)).not.toBeInTheDocument();
  });

  it('lists who has not answered a named survey', () => {
    render(
      <SurveyResultsDialog
        onClose={() => {}}
        results={results({ anonymous: false, nonRespondents: [{ staffName: 'Bayo Ade', staffNumber: 'UI/2', unitName: 'Bursary' }] })}
      />,
    );
    const heading = screen.getByText('Not answered yet (1)');
    expect(heading).toBeInTheDocument();
    expect(within(screen.getByRole('table')).getByText('Bayo Ade')).toBeInTheDocument();
  });

  it('downloads the results as CSV', async () => {
    const createObjectURL = vi.fn(() => 'blob:1');
    const revokeObjectURL = vi.fn();
    Object.assign(URL, { createObjectURL, revokeObjectURL });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    mockedGet.mockResolvedValue({ data: new Blob(['a,b']) });
    render(<SurveyResultsDialog onClose={() => {}} results={results({})} />);

    await userEvent.click(screen.getByRole('button', { name: 'Download CSV' }));

    expect(mockedGet).toHaveBeenCalledWith('/api/surveys/1/results.csv', { responseType: 'blob' });
    expect(click).toHaveBeenCalled();
    click.mockRestore();
  });
});

const managed = (over: Partial<ManagedSurvey>): ManagedSurvey => ({
  id: 1, title: 'Staff welfare', description: null, kind: 'SURVEY', audienceCategory: null, units: [],
  audienceLabel: 'All staff', anonymous: true, opensOn: '2026-12-18', closesOn: '2026-12-31', status: 'PUBLISHED',
  open: true, ended: false, createdAt: '2026-12-17T09:00:00Z', publishedAt: '2026-12-18T09:00:00Z',
  publishedBy: 'Hauwa Bello', closedAt: null, closedBy: null, questions: [], responseCount: 7, ...over,
});

describe('ManageSurveysPage', () => {
  it('lists surveys with their status and opens the results', async () => {
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({
        data:
          url === '/api/surveys'
            ? [managed({}), managed({ id: 2, title: 'Draft poll', kind: 'POLL', status: 'DRAFT', open: false })]
            : url === '/api/surveys/units'
              ? []
              : results({}),
      }),
    );
    render(<MemoryRouter><ManageSurveysPage /></MemoryRouter>);

    expect(await screen.findByText('Draft poll')).toBeInTheDocument();
    expect(screen.getByText('Open')).toBeInTheDocument();
    expect(screen.getByText('Draft')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: '7 · results' }));

    expect(mockedGet).toHaveBeenCalledWith('/api/surveys/1/results');
    expect(await screen.findByText('Results: Staff welfare')).toBeInTheDocument();
  });
});
