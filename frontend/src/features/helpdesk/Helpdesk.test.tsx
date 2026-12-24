import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { HelpdeskPage } from './HelpdeskPage';
import { MyHrRequestsPage } from './MyHrRequestsPage';
import type { Report, TicketDetail, TicketSummary } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

function readBlob(blob: Blob): Promise<string> {
  return new Promise((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.readAsText(blob);
  });
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

function ticket(over: Partial<TicketSummary> = {}): TicketSummary {
  return {
    id: 70, reference: 'HD-2026-00012', staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics',
    category: 'PAYSLIP_SALARY', subject: 'Missing allowance', status: 'OPEN', priority: 'NORMAL', assigneeId: null,
    assigneeName: null, createdAt: '2026-12-24T09:00:00Z', updatedAt: '2026-12-24T09:00:00Z', firstReplyDue: '2026-12-28',
    resolutionDue: '2026-12-31', firstRepliedAt: null, resolvedAt: null, closedAt: null, autoClosed: false, reopenUntil: null,
    firstReplyOverdue: false, resolutionOverdue: false, overdue: false,
    ...over,
  };
}

function detail(t: TicketSummary, extra: Partial<TicketDetail> = {}): TicketDetail {
  return {
    ticket: t,
    messages: [{ id: 80, authorName: 'Ada Obi', fromHr: false, internal: false, body: 'My December pay is short', attachment: null, createdAt: t.createdAt }],
    canReopen: false,
    ...extra,
  };
}

describe('MyHrRequestsPage', () => {
  it('sends a request as JSON with the attachment as a file', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    mockedPost.mockResolvedValue({ data: detail(ticket()) });
    render(<MemoryRouter><MyHrRequestsPage /></MemoryRouter>);

    expect(await screen.findByText('No HR requests yet')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'New request' }));
    const dialog = screen.getByRole('dialog');
    const send = within(dialog).getByRole('button', { name: 'Send to HR' });
    expect(send).toBeDisabled();

    fireEvent.change(within(dialog).getByLabelText(/Subject/), { target: { value: 'Missing allowance' } });
    fireEvent.change(within(dialog).getByLabelText(/Message/), { target: { value: 'My December pay is short' } });
    const file = new File(['pdf'], 'payslip.pdf', { type: 'application/pdf' });
    await userEvent.upload(within(dialog).getByLabelText('Attachment'), file);
    await userEvent.click(send);

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/helpdesk/mine');
    const data = JSON.parse(await readBlob((form as FormData).get('data') as Blob));
    expect(data).toEqual({ category: 'PAYSLIP_SALARY', subject: 'Missing allowance', message: 'My December pay is short' });
    expect((form as FormData).get('file')).toBe(file);
    expect(await screen.findByText(/Request HD-2026-00012 sent to HR/)).toBeInTheDocument();
  }, 30000);

  it('flags tickets waiting on the staff member and lets them reply', async () => {
    const waiting = ticket({ status: 'WAITING_ON_STAFF', assigneeName: 'Hauwa Bello' });
    mockedGet.mockImplementation((url: string) => Promise.resolve({
      data: url === '/api/helpdesk/mine' ? [waiting] : detail(waiting, {
        messages: [
          ...detail(waiting).messages,
          { id: 81, authorName: 'Hauwa Bello', fromHr: true, internal: false, body: 'Send your bank letter', attachment: null, createdAt: waiting.createdAt },
        ],
      }),
    }));
    mockedPost.mockResolvedValue({ data: detail({ ...waiting, status: 'IN_PROGRESS' }) });
    render(<MemoryRouter><MyHrRequestsPage /></MemoryRouter>);

    expect(await screen.findByText(/HR is waiting for your reply on HD-2026-00012/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Reply' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Send your bank letter')).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText('Your reply'), { target: { value: 'Attached now' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send reply' }));

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/helpdesk/mine/70/reply');
    expect((form as FormData).get('message')).toBe('Attached now');
  }, 30000);

  it('lets the staff member reopen a resolved ticket with a reason', async () => {
    const resolved = ticket({ status: 'RESOLVED', resolvedAt: '2026-12-24T10:00:00Z', reopenUntil: '2026-12-31' });
    mockedGet.mockImplementation((url: string) => Promise.resolve({
      data: url === '/api/helpdesk/mine' ? [resolved] : detail(resolved, { canReopen: true }),
    }));
    mockedPost.mockResolvedValue({ data: detail({ ...resolved, status: 'OPEN', resolvedAt: null }) });
    render(<MemoryRouter><MyHrRequestsPage /></MemoryRouter>);

    await userEvent.click((await screen.findAllByRole('button', { name: 'Open' }))[0]);
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByRole('button', { name: 'Confirm resolved' })).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Reopen' }));
    fireEvent.change(within(dialog).getByLabelText(/Why is it not sorted out/), { target: { value: 'Still short' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Reopen request' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/helpdesk/mine/70/reopen', { reason: 'Still short' });
  }, 30000);
});

describe('HelpdeskPage', () => {
  const report: Report = {
    from: '2026-01-01', to: '2026-12-24', tickets: 3, averageFirstReplyHours: 38, averageResolutionHours: 48,
    byMonth: [
      { month: '2026-11', category: 'LEAVE', count: 1 },
      { month: '2026-12', category: 'PAYSLIP_SALARY', count: 1 },
      { month: '2026-12', category: 'LEAVE', count: 1 },
    ],
    byCategory: [
      { category: 'PAYSLIP_SALARY', tickets: 1, averageFirstReplyHours: null, averageResolutionHours: null, firstReplyTargetMetPercent: null },
      { category: 'LEAVE', tickets: 2, averageFirstReplyHours: 38, averageResolutionHours: 48, firstReplyTargetMetPercent: 50 },
    ],
  };

  function routeGets(tickets: TicketSummary[], open?: TicketDetail) {
    mockedGet.mockImplementation((url: string) => {
      if (url === '/api/helpdesk/manage') return Promise.resolve({ data: tickets });
      if (url === '/api/helpdesk/manage/officers') return Promise.resolve({ data: [{ id: 9, name: 'Hauwa Bello' }] });
      if (url === '/api/helpdesk/manage/report') return Promise.resolve({ data: report });
      if (url.startsWith('/api/helpdesk/manage/70')) return Promise.resolve({ data: open });
      return Promise.reject(new Error(url));
    });
  }

  it('highlights overdue tickets and passes the filters to the API', async () => {
    routeGets([ticket({ overdue: true, firstReplyOverdue: true, firstReplyDue: '2026-12-22' }), ticket({ id: 71, reference: 'HD-2026-00013' })]);
    render(<MemoryRouter><HelpdeskPage /></MemoryRouter>);

    expect(await screen.findByText('HD-2026-00013')).toBeInTheDocument();
    expect(screen.getAllByTestId('overdue-row')).toHaveLength(1);
    expect(screen.getByText(/Reply was due 22 Dec 2026/)).toBeInTheDocument();
    expect(screen.getByText('1 ticket is past a service target.')).toBeInTheDocument();

    await userEvent.click(screen.getByLabelText('Overdue only'));
    const calls = mockedGet.mock.calls.filter(([u]) => u === '/api/helpdesk/manage');
    expect(calls[calls.length - 1][1]).toEqual({ params: { overdue: true } });
  }, 30000);

  it('shows internal notes to HR and sends a note to the note endpoint', async () => {
    const t = ticket({ status: 'IN_PROGRESS', assigneeId: 9, assigneeName: 'Hauwa Bello' });
    const d = detail(t, {
      messages: [
        ...detail(t).messages,
        { id: 81, authorName: 'Hauwa Bello', fromHr: true, internal: true, body: 'Payroll keyed it late', attachment: null, createdAt: t.createdAt },
      ],
    });
    routeGets([t], d);
    mockedPost.mockResolvedValue({ data: d });
    render(<MemoryRouter><HelpdeskPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Open' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Payroll keyed it late')).toBeInTheDocument();
    expect(within(dialog).getByTestId('internal-note')).toBeInTheDocument();

    await userEvent.click(within(dialog).getByRole('tab', { name: 'Internal note' }));
    fireEvent.change(within(dialog).getByLabelText('Note'), { target: { value: 'Called payroll' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add note' }));

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/helpdesk/manage/70/note');
    expect((form as FormData).get('message')).toBe('Called payroll');
    expect((form as FormData).get('waitingOnStaff')).toBeNull();
    expect(await within(dialog).findByText('Internal note added.')).toBeInTheDocument();
  }, 30000);

  it('replies to staff, optionally waiting on them', async () => {
    const t = ticket();
    routeGets([t], detail(t));
    mockedPost.mockResolvedValue({ data: detail({ ...t, status: 'WAITING_ON_STAFF' }) });
    render(<MemoryRouter><HelpdeskPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Open' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(await within(dialog).findByLabelText('Reply'), { target: { value: 'Send your bank letter' } });
    await userEvent.click(within(dialog).getByLabelText('Waiting on staff'));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send reply' }));

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/helpdesk/manage/70/reply');
    expect((form as FormData).get('waitingOnStaff')).toBe('true');
  }, 30000);

  it('shows the report by category and month', async () => {
    routeGets([]);
    render(<MemoryRouter><HelpdeskPage /></MemoryRouter>);

    await userEvent.click(screen.getByRole('tab', { name: 'Report' }));
    expect(await screen.findAllByText('38.0 h')).toHaveLength(2);
    expect(screen.getAllByText('2.0 days')).toHaveLength(2);
    const byCategory = screen.getByRole('table', { name: 'Tickets by category' });
    expect(within(byCategory).getByText('50%')).toBeInTheDocument();
    const byMonth = screen.getByRole('table', { name: 'Tickets by month' });
    expect(within(byMonth).getAllByRole('row')).toHaveLength(3);
  }, 30000);
});
