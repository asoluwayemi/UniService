import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import { SpeakUpPage } from './SpeakUpPage';
import { CaseHandlingPage, RequireSpeakUpHandler } from './CaseHandlingPage';
import type { HandlerQueue, HandlerView, ReporterView } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));
vi.mock('../../app/AuthContext', () => ({ useAuth: vi.fn() }));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedUseAuth = vi.mocked(useAuth);

function routes(map: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) =>
    url in map ? Promise.resolve({ data: map[url] }) : Promise.reject(new Error(`unexpected GET ${url}`)));
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedUseAuth.mockReturnValue({ hasPermission: (p: string) => p === 'SPEAKUP_HANDLE' } as unknown as ReturnType<typeof useAuth>);
});

const myCase: ReporterView = {
  id: 1, reference: 'GR-ABCD2345', kind: 'GRIEVANCE', anonymous: false, category: 'PROMOTION', subject: 'Passed over',
  description: 'I was passed over', status: 'UNDER_REVIEW', handlerAssigned: true, outcome: null,
  submittedAt: '2026-12-20T10:00:00Z', closedAt: null,
  messages: [{ id: 5, fromReporter: false, author: 'Case handler', body: 'Can you share dates?', sentAt: '2026-12-21T10:00:00Z' }],
};

describe('SpeakUpPage', () => {
  it('shows my cases with messages from the case handler', async () => {
    routes({ '/api/speak-up/mine': [myCase] });
    render(<MemoryRouter><SpeakUpPage /></MemoryRouter>);
    expect(await screen.findByText('Passed over')).toBeInTheDocument();
    expect(screen.getByText('Can you share dates?')).toBeInTheDocument();
    expect(screen.getByText(/Case handler/)).toBeInTheDocument();
  });

  it('files an anonymous whistleblowing report and shows the code once', async () => {
    const user = userEvent.setup();
    routes({ '/api/speak-up/mine': [], '/api/staff/colleagues': [] });
    mockedPost.mockResolvedValue({ data: { reference: 'WB-ZZZZ2345', accessCode: 'AAAA-BBBB-CCCC-DDDD' } });
    render(<MemoryRouter><SpeakUpPage /></MemoryRouter>);

    await user.click(screen.getByRole('tab', { name: 'Raise a concern' }));
    // Grievances are always named: no anonymous switch.
    expect(screen.queryByLabelText('Report anonymously')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Whistleblowing' }));
    await user.click(screen.getByLabelText('Report anonymously'));
    await user.type(screen.getByLabelText(/Subject/), 'Payroll padding');
    await user.type(screen.getByLabelText(/What happened/), 'Ghost workers');
    await user.click(screen.getByRole('button', { name: 'Send anonymously' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/speak-up/anonymous', expect.objectContaining({
      kind: 'WHISTLEBLOWING', anonymous: true, category: 'FRAUD', subject: 'Payroll padding',
    })));
    expect(await screen.findByTestId('receipt-code')).toHaveTextContent('AAAA-BBBB-CCCC-DDDD');
    expect(screen.getByTestId('receipt-reference')).toHaveTextContent('WB-ZZZZ2345');
  });

  it('sends a named grievance to my cases', async () => {
    const user = userEvent.setup();
    routes({ '/api/speak-up/mine': [], '/api/staff/colleagues': [] });
    mockedPost.mockResolvedValue({ data: myCase });
    render(<MemoryRouter><SpeakUpPage /></MemoryRouter>);
    await user.click(screen.getByRole('tab', { name: 'Raise a concern' }));
    await user.type(screen.getByLabelText(/Subject/), 'Passed over');
    await user.type(screen.getByLabelText(/What happened/), 'Details');
    await user.click(screen.getByRole('button', { name: 'Send' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/speak-up/mine', expect.objectContaining({
      kind: 'GRIEVANCE', anonymous: false,
    })));
    expect(await screen.findByText(/GR-ABCD2345 was received/)).toBeInTheDocument();
  });

  it('opens an anonymous report with reference and code', async () => {
    const user = userEvent.setup();
    routes({ '/api/speak-up/mine': [] });
    mockedPost.mockResolvedValue({ data: { ...myCase, reference: 'WB-ZZZZ2345', anonymous: true, subject: 'Payroll padding' } });
    render(<MemoryRouter><SpeakUpPage /></MemoryRouter>);
    await user.click(screen.getByRole('tab', { name: 'Check an anonymous report' }));
    await user.type(screen.getByLabelText('Reference'), 'WB-ZZZZ2345');
    await user.type(screen.getByLabelText('Access code'), 'AAAA-BBBB-CCCC-DDDD');
    await user.click(screen.getByRole('button', { name: 'Open' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/speak-up/anonymous/view', { reference: 'WB-ZZZZ2345', accessCode: 'AAAA-BBBB-CCCC-DDDD' });
    expect(await screen.findByText('Payroll padding')).toBeInTheDocument();
  });
});

const queue: HandlerQueue = {
  mine: [{ id: 1, reference: 'GR-ABCD2345', kind: 'GRIEVANCE', anonymous: false, category: 'PROMOTION', subject: 'Passed over',
    status: 'UNDER_REVIEW', awaitingHandler: true, submittedAt: '2026-12-20T10:00:00Z' }],
  unassigned: [{ id: 2, reference: 'WB-ZZZZ2345', kind: 'WHISTLEBLOWING', anonymous: true, category: 'FRAUD', subject: null,
    status: 'RECEIVED', awaitingHandler: true, submittedAt: '2026-12-20T00:00:00Z' }],
};

const detail: HandlerView = {
  id: 1, reference: 'GR-ABCD2345', kind: 'GRIEVANCE', anonymous: false, reporterName: 'Ada Obi', category: 'PROMOTION',
  subject: 'Passed over', description: 'I was passed over', otherPeople: null, namedPeople: [{ userId: 12, name: 'Bayo Ade' }],
  status: 'UNDER_REVIEW', handlerName: 'Grace Okon', assignedAt: '2026-12-20T11:00:00Z', awaitingHandler: true, outcome: null,
  submittedAt: '2026-12-20T10:00:00Z', closedAt: null, messages: [],
  notes: [{ id: 3, author: 'Grace Okon', body: 'Check the promotion minutes', writtenAt: '2026-12-21T09:00:00Z' }],
};

describe('CaseHandlingPage', () => {
  it('lists my cases and new cases without their subject, and opens my case with notes', async () => {
    const user = userEvent.setup();
    routes({ '/api/speak-up/cases': queue, '/api/speak-up/cases/1': detail });
    render(<MemoryRouter><CaseHandlingPage /></MemoryRouter>);
    expect(await screen.findByText('Passed over')).toBeInTheDocument();
    expect(screen.getByText('WB-ZZZZ2345')).toBeInTheDocument();

    await user.click(screen.getByText('Passed over'));
    expect(await screen.findByText('Check the promotion minutes')).toBeInTheDocument();
    expect(screen.getByText(/Raised by Ada Obi/)).toBeInTheDocument();
    expect(screen.getByText(/Named: Bayo Ade/)).toBeInTheDocument();
  });

  it('needs an outcome to resolve a case', async () => {
    const user = userEvent.setup();
    routes({ '/api/speak-up/cases': queue, '/api/speak-up/cases/1': detail });
    mockedPost.mockResolvedValue({ data: { ...detail, status: 'RESOLVED', outcome: 'Promotion reviewed' } });
    render(<MemoryRouter><CaseHandlingPage /></MemoryRouter>);
    await user.click(await screen.findByText('Passed over'));
    await user.click(await screen.findByRole('button', { name: 'Resolve' }));
    const resolveButtons = screen.getAllByRole('button', { name: 'Resolve' });
    const confirm = resolveButtons[resolveButtons.length - 1];
    expect(confirm).toBeDisabled();
    await user.type(screen.getByLabelText('Outcome'), 'Promotion reviewed');
    await user.click(confirm);
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/speak-up/cases/1/status',
      { status: 'RESOLVED', outcome: 'Promotion reviewed' }));
  });

  it('sends people without the permission away', () => {
    mockedUseAuth.mockReturnValue({ hasPermission: () => false } as unknown as ReturnType<typeof useAuth>);
    render(
      <MemoryRouter initialEntries={['/speak-up/cases']}>
        <Routes>
          <Route path="/speak-up/cases" element={<RequireSpeakUpHandler><p>secret</p></RequireSpeakUpHandler>} />
          <Route path="/dashboard" element={<p>dashboard</p>} />
        </Routes>
      </MemoryRouter>,
    );
    expect(screen.queryByText('secret')).not.toBeInTheDocument();
    expect(screen.getByText('dashboard')).toBeInTheDocument();
  });
});
