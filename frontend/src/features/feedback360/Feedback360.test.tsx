import { act, fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { FeedbackManagePage } from './FeedbackManagePage';
import { FeedbackReportView } from './FeedbackReportView';
import { MyFeedbackPage } from './MyFeedbackPage';
import { AppraisalFeedbackSection } from './AppraisalFeedbackSection';
import type { Participant, RatingRequest, Report, RoundDetail } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

const questions = [{ id: 1, text: 'Teamwork' }, { id: 2, text: 'Communication' }];

function report(over: Partial<Report> = {}): Report {
  return {
    participantId: 50, subjectName: 'Ada Obi', roundTitle: '2026 feedback', invited: 4, answered: 3, threshold: 3, shown: true,
    selfAnswered: true, overallAverage: 3.5, selfAverage: 4,
    questions: [
      { questionId: 1, text: 'Teamwork', average: 3.67, selfScore: 4, selfComment: 'I help out', comments: ['Always helpful', 'Shares the load'] },
      { questionId: 2, text: 'Communication', average: 3.33, selfScore: 4, selfComment: null, comments: [] },
    ],
    ...over,
  };
}

function participant(over: Partial<Participant> = {}): Participant {
  return {
    id: 50, roundId: 1, roundTitle: '2026 feedback', opensOn: '2026-10-01', closesOn: '2026-10-31', roundStatus: 'OPEN',
    subjectProfileId: 10, subjectName: 'Ada Obi', supervisorName: 'Bayo Ade', status: 'NOMINATING', supervisorComment: null,
    raters: [], appraisalFormId: null, viewerIsSubject: true, viewerIsSupervisor: false, ...over,
  };
}

function routes(map: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) => Promise.resolve({ data: map[url] ?? [] }));
}

describe('FeedbackReportView', () => {
  it('shows averages, anonymous comments and the self-rating once enough raters answered', () => {
    render(<FeedbackReportView report={report()} />);

    expect(screen.getByText('3.67')).toBeInTheDocument();
    expect(screen.getByText('• Always helpful')).toBeInTheDocument();
    expect(screen.getByText('Self: I help out')).toBeInTheDocument();
    expect(screen.getByText(/3 of 4 raters have answered/)).toBeInTheDocument();
  });

  it('holds results back below the anonymity threshold', () => {
    render(<FeedbackReportView report={report({
      answered: 2, shown: false, overallAverage: null,
      questions: [{ questionId: 1, text: 'Teamwork', average: null, selfScore: 4, selfComment: null, comments: [] }],
    })} />);

    expect(screen.getByText(/Results appear once at least 3 raters have answered/)).toBeInTheDocument();
    expect(screen.queryByText(/Comments \(in random order/)).not.toBeInTheDocument();
    const row = screen.getByText('Teamwork').closest('tr')!;
    expect(within(row).getByText('—')).toBeInTheDocument();
    expect(within(row).getByText('4')).toBeInTheDocument();
  });
});

describe('MyFeedbackPage', () => {
  it('answers a feedback request anonymously', async () => {
    const request: RatingRequest = {
      raterId: 77, participantId: 50, subjectName: 'Ada Obi', relationship: 'PEER', self: false, roundTitle: '2026 feedback',
      closesOn: '2026-10-31', questions,
    };
    routes({ '/api/feedback360/requests': [request], '/api/feedback360/mine': [], '/api/staff/colleagues': [] });
    mockedPost.mockResolvedValue({ data: null });
    render(<MemoryRouter><MyFeedbackPage /></MemoryRouter>);

    fireEvent.click(await screen.findByRole('button', { name: 'Answer' }));
    expect(screen.getByText(/Your answers are anonymous/)).toBeInTheDocument();
    const send = screen.getByRole('button', { name: 'Send answers' });
    expect(send).toBeDisabled();
    fireEvent.click(screen.getAllByLabelText('4 Stars')[0]!);
    fireEvent.click(screen.getAllByLabelText('2 Stars')[1]!);
    fireEvent.change(screen.getAllByLabelText('Comment (optional)')[0]!, { target: { value: 'Great team player' } });
    fireEvent.click(send);

    await screen.findByText('Thank you, your answers have been sent.');
    expect(mockedPost).toHaveBeenCalledWith('/api/feedback360/requests/77/answer', {
      answers: [
        { questionId: 1, score: 4, comment: 'Great team player' },
        { questionId: 2, score: 2, comment: null },
      ],
    });
  });

  it('needs at least three nominees before the list goes to the supervisor', async () => {
    routes({
      '/api/feedback360/requests': [],
      '/api/feedback360/mine': [participant({ raters: [
        { userId: 21, name: 'Chika Eze', relationship: 'PEER', addedBySupervisor: false },
        { userId: 22, name: 'Dayo Bello', relationship: 'JUNIOR', addedBySupervisor: false },
      ] })],
      '/api/staff/colleagues': [
        { id: 1, userId: 21, firstName: 'Chika', lastName: 'Eze', staffNumber: 'UI/21' },
        { id: 2, userId: 22, firstName: 'Dayo', lastName: 'Bello', staffNumber: 'UI/22' },
      ],
    });
    render(<MemoryRouter><MyFeedbackPage /></MemoryRouter>);

    expect(await screen.findByText('Chika Eze')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send to supervisor' })).toBeDisabled();
  });

  it('shows the supervisor\'s reason when the list is sent back', async () => {
    routes({
      '/api/feedback360/requests': [],
      '/api/feedback360/mine': [participant({ supervisorComment: 'Add someone from your committee' })],
    });
    render(<MemoryRouter><MyFeedbackPage /></MemoryRouter>);

    expect(await screen.findByText(/Add someone from your committee/)).toBeInTheDocument();
  });
});

describe('FeedbackManagePage', () => {
  it('shows HR who has answered, without scores or comments', async () => {
    const detail: RoundDetail = {
      round: { id: 1, title: '2026 feedback', opensOn: '2026-10-01', closesOn: '2026-10-31', status: 'OPEN', questions, participants: 1 },
      participants: [{
        participantId: 50, subjectName: 'Ada Obi', supervisorName: 'Bayo Ade', status: 'APPROVED', invited: 3, answered: 2,
        selfAnswered: true,
        raters: [
          { name: 'Chika Eze', relationship: 'PEER', answered: true },
          { name: 'Dayo Bello', relationship: 'JUNIOR', answered: true },
          { name: 'Efe Okon', relationship: 'OTHER', answered: false },
        ],
      }],
    };
    routes({ '/api/feedback360/manage/rounds': [detail.round], '/api/feedback360/manage/rounds/1': detail });
    render(<MemoryRouter><FeedbackManagePage /></MemoryRouter>);

    fireEvent.click(await screen.findByRole('button', { name: 'Open' }));

    expect(await screen.findByText('2 of 3 + self')).toBeInTheDocument();
    expect(screen.getByText('Chika Eze').closest('[title]')).toHaveAttribute('title', 'Has answered');
    expect(screen.getByText('Efe Okon').closest('[title]')).toHaveAttribute('title', 'Not answered yet');
    expect(screen.getByText(/you can see who has answered, not who said what/)).toBeInTheDocument();
  });
});

describe('AppraisalFeedbackSection', () => {
  it('shows reports attached to the appraisal', async () => {
    mockedGet.mockResolvedValue({ data: [report()] });
    render(<AppraisalFeedbackSection formId={90} />);

    expect(await screen.findByText('360 Feedback')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/feedback360/appraisal/90');
  });

  it('shows nothing when no report is attached', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    const { container } = render(<AppraisalFeedbackSection formId={90} />);
    await act(async () => {});
    expect(container).toBeEmptyDOMElement();
  });
});
