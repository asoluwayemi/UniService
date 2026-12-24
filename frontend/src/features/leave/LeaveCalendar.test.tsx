import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { LeaveCalendarPage } from './LeaveCalendarPage';
import { LeaveOverlapDialog } from './LeaveOverlapDialog';
import { covers, monthRange, weekdayIndex, type CalendarDay, type CalendarView, type OverlapCheck } from './calendarTypes';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;

beforeEach(() => {
  mockedGet.mockReset();
});

function daysOf(from: string, to: string, overrides: Record<string, Partial<CalendarDay>> = {}): CalendarDay[] {
  const result: CalendarDay[] = [];
  const last = Number(to.slice(8));
  for (let d = 1; d <= last; d++) {
    const date = `${from.slice(0, 8)}${String(d).padStart(2, '0')}`;
    result.push({ date, awayCount: 0, pendingCount: 0, clash: false, clashUnits: [], ...overrides[date] });
  }
  return result;
}

function viewFor(url: string, params: { from: string; to: string }): CalendarView {
  const prefix = params.from.slice(0, 8);
  const scope = url.endsWith('my-unit') ? 'MY_UNIT' : url.endsWith('team') ? 'TEAM' : 'UNIVERSITY';
  return {
    scope, from: params.from, to: params.to, unitId: null, unitName: null, staffCount: 4, clashPercent: 30,
    includePending: scope !== 'MY_UNIT',
    units: [{ id: 11, name: 'Physics' }, { id: 12, name: 'Chemistry' }],
    entries: [
      {
        leaveRequestId: 1, staffProfileId: 101, staffName: 'Ada Obi', unitId: 11, unitName: 'Physics',
        leaveType: scope === 'MY_UNIT' ? null : 'ANNUAL', startDate: `${prefix}04`, endDate: `${prefix}06`, status: 'APPROVED',
      },
      {
        leaveRequestId: 2, staffProfileId: 102, staffName: 'Bola Ade', unitId: 11, unitName: 'Physics',
        leaveType: 'SICK', startDate: `${prefix}05`, endDate: `${prefix}05`, status: 'PENDING',
      },
    ],
    days: daysOf(params.from, params.to, {
      [`${prefix}04`]: { awayCount: 1 },
      [`${prefix}05`]: {
        awayCount: 1, pendingCount: 1, clash: true,
        clashUnits: [{ unitId: 11, unitName: 'Physics', away: 2, headcount: 3 }],
      },
      [`${prefix}06`]: { awayCount: 1 },
    }),
  };
}

function serveCalendar() {
  mockedGet.mockImplementation((url: string, config: { params: { from: string; to: string } }) =>
    Promise.resolve({ data: viewFor(url, config.params) }),
  );
}

describe('calendar helpers', () => {
  it('works out month ranges, weekdays and coverage', () => {
    expect(monthRange(2027, 1)).toEqual({ from: '2027-02-01', to: '2027-02-28' });
    expect(monthRange(2028, 1)).toEqual({ from: '2028-02-01', to: '2028-02-29' });
    expect(weekdayIndex('2027-03-01')).toBe(0); // a Monday
    expect(weekdayIndex('2027-03-07')).toBe(6);
    expect(covers({ startDate: '2027-03-02', endDate: '2027-03-04' }, '2027-03-04')).toBe(true);
    expect(covers({ startDate: '2027-03-02', endDate: '2027-03-04' }, '2027-03-05')).toBe(false);
  });
});

describe('LeaveCalendarPage', () => {
  it('marks public holidays and closures on the calendar', async () => {
    mockedGet.mockImplementation((url: string, config: { params: { from: string; to: string } }) => {
      if (url === '/api/holidays') {
        const prefix = config.params.from.slice(0, 8);
        return Promise.resolve({ data: [
          { id: 9, date: `${prefix}10`, name: 'Library stocktaking', type: 'UNIVERSITY_CLOSURE', appliesTo: 'Library' },
        ] });
      }
      return Promise.resolve({ data: viewFor(url, config.params) });
    });
    render(<LeaveCalendarPage mode="unit" />);

    const day10 = await screen.findByRole('button', { name: /^10: 0 away, Library stocktaking/ });
    expect(within(day10).getByText('Library stocktaking')).toBeInTheDocument();
    await userEvent.click(day10);
    expect(screen.getByText(/Library stocktaking: no one is expected at work in Library/)).toBeInTheDocument();
  });

  it('shows a staff member their own unit without filters or leave types', async () => {
    serveCalendar();
    render(<LeaveCalendarPage mode="unit" />);

    const day4 = await screen.findByRole('button', { name: /^4: 1 away/ });
    const [url, config] = mockedGet.mock.calls[0];
    expect(url).toBe('/api/leave-calendar/my-unit');
    expect(Object.keys(config.params).sort()).toEqual(['from', 'to']);
    expect(screen.queryByLabelText('Unit')).not.toBeInTheDocument();
    expect(screen.queryByText(/clash day/)).not.toBeInTheDocument();

    await userEvent.click(day4);
    expect(await screen.findByText('Ada Obi')).toBeInTheDocument();
    expect(screen.queryByText(/Annual/)).not.toBeInTheDocument();
  });

  it('marks clash days and lists who is away on a chosen day for heads', async () => {
    serveCalendar();
    render(<LeaveCalendarPage mode="team" />);

    const clashDay = await screen.findByRole('button', { name: '5: 1 away, 1 pending, clash' });
    expect(clashDay).toHaveAttribute('data-clash', 'true');
    expect(screen.getByText('1 clash day')).toBeInTheDocument();
    expect(mockedGet.mock.calls[0][0]).toBe('/api/leave-calendar/team');
    expect(mockedGet.mock.calls[0][1].params).toMatchObject({ includePending: true, clashPercent: 30 });

    await userEvent.click(clashDay);
    expect(await screen.findByRole('alert')).toHaveTextContent('Physics: 2 of 3 away');
    expect(screen.getByText('Bola Ade')).toBeInTheDocument();
    expect(screen.getByText('Pending')).toBeInTheDocument();
  });

  it('lets HR filter by unit, leave type and clash share', async () => {
    serveCalendar();
    render(<LeaveCalendarPage mode="hr" />);
    await screen.findByRole('button', { name: /^4: 1 away/ });
    expect(mockedGet.mock.calls[0][0]).toBe('/api/leave-calendar/university');

    await userEvent.click(screen.getByLabelText('Unit'));
    await userEvent.click(await screen.findByRole('option', { name: 'Chemistry' }));
    await waitFor(() => expect(mockedGet.mock.lastCall?.[1].params).toMatchObject({ unitId: 12 }));

    await userEvent.click(screen.getByLabelText('Leave type'));
    await userEvent.click(await screen.findByRole('option', { name: 'Study' }));
    await waitFor(() => expect(mockedGet.mock.lastCall?.[1].params).toMatchObject({ unitId: 12, leaveType: 'STUDY' }));

    await userEvent.click(screen.getByLabelText('Clash when more than'));
    await userEvent.click(await screen.findByRole('option', { name: '50% of a unit is away' }));
    await waitFor(() => expect(mockedGet.mock.lastCall?.[1].params).toMatchObject({ clashPercent: 50 }));

    await userEvent.click(screen.getByLabelText('Include pending requests'));
    await waitFor(() => expect(mockedGet.mock.lastCall?.[1].params).toMatchObject({ includePending: false }));
  });

  it('moves between months', async () => {
    serveCalendar();
    render(<LeaveCalendarPage mode="unit" />);
    await screen.findByRole('button', { name: /^4: 1 away/ });
    const firstFrom = mockedGet.mock.calls[0][1].params.from as string;

    await userEvent.click(screen.getByRole('button', { name: 'Next month' }));
    await waitFor(() => expect(mockedGet.mock.lastCall?.[1].params.from).not.toBe(firstFrom));
    expect(mockedGet.mock.lastCall?.[1].params.from).toMatch(/-01$/);
  });

  it('shows the server message when the calendar cannot be loaded', async () => {
    mockedGet.mockRejectedValue({ response: { data: { message: 'Only heads of a unit can see this' } } });
    render(<LeaveCalendarPage mode="team" />);
    expect(await screen.findByText('Only heads of a unit can see this')).toBeInTheDocument();
  });
});

describe('LeaveOverlapDialog', () => {
  const request = { id: 9, staffName: 'Jane Doe', startDate: '2027-03-04', endDate: '2027-03-06' };

  it('lists colleagues away on overlapping dates and lets the head decide', async () => {
    const check: OverlapCheck = {
      leaveRequestId: 9, unitName: 'Physics', unitHeadcount: 4, peakAway: 3,
      overlaps: [
        { leaveRequestId: 20, staffName: 'Bola Ade', leaveType: 'SICK', startDate: '2027-03-04', endDate: '2027-03-04', status: 'APPROVED' },
        { leaveRequestId: 21, staffName: 'Chidi Eze', leaveType: 'ANNUAL', startDate: '2027-03-05', endDate: '2027-03-08', status: 'PENDING' },
      ],
    };
    mockedGet.mockResolvedValue({ data: check });
    const onReview = vi.fn();
    const onClose = vi.fn();
    render(<LeaveOverlapDialog request={request} onClose={onClose} onReview={onReview} />);

    expect(await screen.findByText(/3 of 4 people in Physics would be away \(75%\)/)).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/leave-requests/9/overlaps');
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText('Bola Ade')).toBeInTheDocument();
    expect(within(dialog).getByText('Chidi Eze')).toBeInTheDocument();

    await userEvent.click(within(dialog).getByRole('button', { name: 'Approve' }));
    expect(onClose).toHaveBeenCalled();
    expect(onReview).toHaveBeenCalledWith(9, 'approve');
  });

  it('says so when nobody else is away', async () => {
    mockedGet.mockResolvedValue({ data: { leaveRequestId: 9, unitName: 'Physics', unitHeadcount: 4, peakAway: 1, overlaps: [] } });
    render(<LeaveOverlapDialog request={request} onClose={vi.fn()} onReview={vi.fn()} />);
    expect(await screen.findByText('Nobody else in Physics is away on these dates.')).toBeInTheDocument();
  });

  it('renders nothing without a request', () => {
    render(<LeaveOverlapDialog request={null} onClose={vi.fn()} onReview={vi.fn()} />);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(mockedGet).not.toHaveBeenCalled();
  });
});
