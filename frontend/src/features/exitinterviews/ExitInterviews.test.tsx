import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyExitInterviewPage } from './MyExitInterviewPage';
import { ExitInterviewsPage } from './ExitInterviewsPage';
import { ExitTrendsPage } from './ExitTrendsPage';
import type { GroupTotals, InterviewDetail, InterviewSummary, MyExitInterview, Trends } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

const invitation = (over: Partial<MyExitInterview> = {}): MyExitInterview => ({
  id: 4, separationType: 'RESIGNATION', lastWorkingDay: '2027-01-15', status: 'INVITED', open: true,
  invitedAt: '2026-12-19T09:00:00Z', submittedAt: null, answers: null, ...over,
});

const summary = (over: Partial<InterviewSummary> = {}): InterviewSummary => ({
  id: 7, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', staffCategory: 'ACADEMIC',
  separationType: 'RESIGNATION', lastWorkingDay: '2027-01-15', status: 'INVITED', open: true,
  invitedAt: '2026-12-19T09:00:00Z', submittedAt: null, heldInPerson: false, ...over,
});

const group = (over: Partial<GroupTotals>): GroupTotals => ({
  label: 'All leavers', invited: 0, responded: 0, responseRate: 0, hidden: true, mainReasons: [], allReasons: [],
  ratings: [], wouldReturnPercent: null, wouldRecommendPercent: null, ...over,
});

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

describe('MyExitInterviewPage', () => {
  it('lets the leaver send the questionnaire once a main reason is chosen', async () => {
    mockedGet.mockResolvedValue({ data: [invitation()] });
    mockedPost.mockResolvedValue({ data: invitation({ status: 'COMPLETED', open: false }) });
    render(<MemoryRouter><MyExitInterviewPage /></MemoryRouter>);

    expect(await screen.findByText(/your head of unit never sees them/)).toBeInTheDocument();
    const send = screen.getByRole('button', { name: 'Send answers' });
    expect(send).toBeDisabled();

    const main = screen.getByRole('radiogroup', { name: /main reason/ });
    await userEvent.click(within(main).getByRole('radio', { name: 'Career growth' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Workload' }));
    expect(screen.queryByRole('checkbox', { name: 'Career growth' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Pay and benefits 2' }));
    const recommend = screen.getByRole('radiogroup', { name: /recommend/ });
    await userEvent.click(within(recommend).getByRole('radio', { name: 'Yes' }));
    await userEvent.type(screen.getByLabelText(/Anything else/), ' Thanks ');
    expect(send).toBeEnabled();
    await userEvent.click(send);

    expect(mockedPost).toHaveBeenCalledWith('/api/exit-interviews/mine/4', {
      mainReason: 'CAREER_GROWTH',
      otherReasons: ['WORKLOAD'],
      ratingJobSatisfaction: null,
      ratingSupervisor: null,
      ratingPay: 2,
      ratingTraining: null,
      ratingFacilities: null,
      wouldReturn: null,
      wouldRecommend: true,
      comments: 'Thanks',
    });
    expect(await screen.findByText(/sent to HR in confidence/)).toBeInTheDocument();
  }, 30_000);

  it('shows the answers already sent, without a form', async () => {
    mockedGet.mockResolvedValue({
      data: [invitation({
        status: 'COMPLETED', open: false, submittedAt: '2026-12-20T09:00:00Z',
        answers: {
          mainReason: 'PAY', otherReasons: ['FAMILY'], ratingJobSatisfaction: 4, ratingSupervisor: null, ratingPay: 1,
          ratingTraining: null, ratingFacilities: null, wouldReturn: false, wouldRecommend: true, comments: null,
        },
      })],
    });
    render(<MemoryRouter><MyExitInterviewPage /></MemoryRouter>);

    expect(await screen.findByText('Pay')).toBeInTheDocument();
    expect(screen.getByText('Family')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Send answers' })).not.toBeInTheDocument();
  });

  it('explains when there is no questionnaire', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    render(<MemoryRouter><MyExitInterviewPage /></MemoryRouter>);
    expect(await screen.findByText('No exit questionnaire')).toBeInTheDocument();
  });
});

describe('ExitInterviewsPage', () => {
  it('lists who has not answered and records an interview held in person', async () => {
    const detail: InterviewDetail = {
      summary: summary(), answers: null, interviewer: null, interviewDate: null, interviewNotes: null,
      interviewRecordedBy: null, interviewRecordedAt: null,
    };
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/exit-interviews' ? [summary()] : detail }),
    );
    mockedPut.mockResolvedValue({ data: { ...detail, interviewer: 'Ifeoma', interviewDate: '2026-12-18' } });
    render(<MemoryRouter><ExitInterviewsPage /></MemoryRouter>);

    expect(await screen.findByText('Ada Obi')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/exit-interviews', { params: { status: 'INVITED' } });
    expect(screen.getByText('Not answered yet')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Open' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Not answered.')).toBeInTheDocument();
    const save = within(dialog).getByRole('button', { name: 'Save interview' });
    expect(save).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText('Interviewer'), 'Ifeoma');
    await userEvent.type(within(dialog).getByLabelText('Date'), '2026-12-18');
    await userEvent.click(save);

    expect(mockedPut).toHaveBeenCalledWith('/api/exit-interviews/7/in-person', {
      interviewer: 'Ifeoma', interviewDate: '2026-12-18', notes: null,
    });
  }, 30_000);
});

describe('ExitTrendsPage', () => {
  it('shows totals and keeps small groups hidden', async () => {
    const trends: Trends = {
      groupBy: 'UNIT', year: null, minGroupSize: 5, years: [2026],
      overall: group({
        invited: 9, responded: 8, responseRate: 88.9, hidden: false, wouldRecommendPercent: 50, wouldReturnPercent: 25,
        mainReasons: [{ reason: 'PAY', label: 'Pay', count: 6, percent: 75 }, { reason: 'FAMILY', label: 'Family', count: 2, percent: 25 }],
        ratings: [{ key: 'jobSatisfaction', label: 'Job satisfaction', average: 3.25, answered: 8 }],
      }),
      groups: [
        group({ label: 'Bursary', invited: 3, responded: 2, responseRate: 66.7, hidden: true }),
        group({
          label: 'Physics', invited: 6, responded: 6, responseRate: 100, hidden: false, wouldRecommendPercent: 50,
          mainReasons: [{ reason: 'PAY', label: 'Pay', count: 6, percent: 100 }],
          ratings: [{ key: 'jobSatisfaction', label: 'Job satisfaction', average: 3, answered: 6 }],
        }),
      ],
    };
    mockedGet.mockResolvedValue({ data: trends });
    render(<MemoryRouter><ExitTrendsPage /></MemoryRouter>);

    expect(await screen.findByText('88.9%')).toBeInTheDocument();
    const table = screen.getByRole('table', { name: 'Totals by unit' });
    const bursary = within(table).getByText('Bursary').closest('tr') as HTMLElement;
    expect(within(bursary).getByText('Hidden: fewer than 5 responses')).toBeInTheDocument();
    const physics = within(table).getByText('Physics').closest('tr') as HTMLElement;
    expect(within(physics).getByText('Pay (100%)')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/exit-interviews/trends', { params: { groupBy: 'UNIT' } });
  });

  it('says so when nobody has been invited yet', async () => {
    mockedGet.mockResolvedValue({
      data: { groupBy: 'UNIT', year: null, minGroupSize: 5, years: [], overall: group({}), groups: [] },
    });
    render(<MemoryRouter><ExitTrendsPage /></MemoryRouter>);
    expect(await screen.findByText('No exit interviews yet')).toBeInTheDocument();
  });
});
