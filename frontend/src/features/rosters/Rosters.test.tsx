import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyShiftsPage } from './MyShiftsPage';
import { SwapApprovalsPage } from './SwapApprovalsPage';
import { RosterEditor } from './RosterEditor';
import { overtimeLink, shiftTimes, type MyShifts, type RosterDetail, type Shift, type ShiftAttendance, type Swap } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  vi.spyOn(window, 'confirm').mockReturnValue(true);
});

function routes(map: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) => {
    if (url in map) return Promise.resolve({ data: map[url] });
    return Promise.reject(new Error(`unexpected GET ${url}`));
  });
}

function shift(over: Partial<Shift> = {}): Shift {
  return {
    id: 100, rosterId: 5, rosterTitle: 'Week 1', unitName: 'Security', shiftTypeId: 21, shiftName: 'Night', shiftCode: 'N',
    staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/10', shiftDate: '2027-01-04',
    startsAt: '2027-01-04T22:00:00', endsAt: '2027-01-05T06:00:00', note: null, warnings: [], ...over,
  };
}

function swap(over: Partial<Swap> = {}): Swap {
  return {
    id: 900, status: 'PENDING_COLLEAGUE', shift: shift({ staffProfileId: 11, staffName: 'Bayo Ade' }), colleagueShift: null,
    requesterId: 11, requesterName: 'Bayo Ade', colleagueId: 10, colleagueName: 'Ada Obi', reason: 'Family event',
    colleagueComment: null, colleagueRespondedAt: null, supervisorName: 'Head Security', decidedBy: null, decisionComment: null,
    decidedAt: null, createdAt: null, warnings: [], ...over,
  };
}

function attendance(over: Partial<ShiftAttendance> = {}): ShiftAttendance {
  return {
    shiftId: 90, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/10', shiftName: 'Day', shiftDate: '2026-12-28',
    startsAt: '2026-12-28T08:00:00', endsAt: '2026-12-28T16:00:00', status: 'LATE', clockIn: '2026-12-28T08:20:00',
    clockOut: '2026-12-28T17:30:00', lateMinutes: 20, earlyLeaveMinutes: 0, extraMinutes: 90, ...over,
  };
}

describe('roster helpers', () => {
  it('marks night shifts as ending the next day and builds the overtime link from time after the shift', () => {
    expect(shiftTimes(shift())).toBe('22:00–06:00 (next day)');
    expect(overtimeLink(attendance())).toBe('/my-overtime?date=2026-12-28&reason=Stayed+after+the+rostered+Day+shift+%28ended+16%3A00%29&start=16%3A00&end=17%3A30');
    expect(overtimeLink(attendance({ extraMinutes: 10 }))).toBeNull();
  });
});

describe('MyShiftsPage', () => {
  it('shows upcoming shifts with clashes, recent attendance, and asks a colleague to swap', async () => {
    const mine: MyShifts = {
      hasProfile: true, staffProfileId: 10,
      upcoming: [shift({ warnings: ['Only 2h rest before the Day shift on Tue 5 Jan (08:00–16:00)'] })],
      recent: [attendance()], swaps: [],
    };
    routes({
      '/api/rosters/mine': mine,
      '/api/rosters/mine/100/colleagues': [{ staffProfileId: 11, name: 'Bayo Ade', staffNumber: 'UI/11', warnings: [],
        shifts: [shift({ id: 101, staffProfileId: 11, shiftName: 'Day', shiftDate: '2027-01-06', startsAt: '2027-01-06T08:00:00', endsAt: '2027-01-06T16:00:00' })] }],
    });
    mockedPost.mockResolvedValue({ data: swap() });
    render(<MemoryRouter><MyShiftsPage /></MemoryRouter>);

    expect(await screen.findByText('22:00–06:00 (next day)')).toBeInTheDocument();
    expect(screen.getByLabelText(/Clashes: Only 2h rest/)).toBeInTheDocument();
    expect(screen.getByText('20m late')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Claim overtime' })).toHaveAttribute('href', expect.stringContaining('/my-overtime?date=2026-12-28'));

    await userEvent.click(screen.getByRole('button', { name: 'Ask to swap' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.click(within(dialog).getByLabelText('Colleague'));
    await userEvent.click(await screen.findByRole('option', { name: /Bayo Ade/ }));
    await userEvent.click(within(dialog).getByLabelText(/in exchange/));
    await userEvent.click(await screen.findByRole('option', { name: /Day, Wed 6 Jan/ }));
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: 'Family event' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send request' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/rosters/mine/100/swap', { colleagueStaffProfileId: 11, colleagueShiftId: 101, reason: 'Family event' });
    expect(await screen.findByText('Swap request sent to your colleague.')).toBeInTheDocument();
  }, 30000);

  it('lets the colleague accept a swap request addressed to them', async () => {
    routes({ '/api/rosters/mine': { hasProfile: true, staffProfileId: 10, upcoming: [], recent: [], swaps: [swap()] } as MyShifts });
    mockedPost.mockResolvedValue({ data: swap({ status: 'PENDING_SUPERVISOR' }) });
    render(<MemoryRouter><MyShiftsPage /></MemoryRouter>);

    expect(await screen.findByText('Swap requests for you')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Accept' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Accept' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/rosters/swaps/900/answer', { accept: true, comment: null });
    expect(await screen.findByText('Accepted. Your supervisor will now decide.')).toBeInTheDocument();
  }, 30000);
});

describe('SwapApprovalsPage', () => {
  it('shows the clashes and needs a reason to reject', async () => {
    routes({ '/api/rosters/swaps/approvals': [swap({ status: 'PENDING_SUPERVISOR', warnings: ['Ada Obi: On approved annual leave from Mon 4 Jan to Wed 6 Jan'] })] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><SwapApprovalsPage /></MemoryRouter>);

    expect(await screen.findByText(/On approved annual leave/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Reject' }));
    const dialog = screen.getByRole('dialog');
    const reject = within(dialog).getByRole('button', { name: 'Reject' });
    expect(reject).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: 'Ada is on leave' } });
    await userEvent.click(reject);
    expect(mockedPost).toHaveBeenCalledWith('/api/rosters/swaps/900/decide', { approve: false, comment: 'Ada is on leave' });
  }, 30000);
});

describe('RosterEditor', () => {
  it('lays shifts out by person and day, flags clashes, adds a shift and publishes', async () => {
    const detail: RosterDetail = {
      roster: { id: 5, unitId: 50, unitName: 'Security', title: 'Week 1', periodStart: '2027-01-04', periodEnd: '2027-01-06',
        status: 'DRAFT', notes: null, shifts: 1, publishedAt: null, publishedBy: null },
      shiftTypes: [
        { id: 20, unitId: 50, unitName: 'Security', name: 'Day', code: 'D', startTime: '08:00:00', endTime: '16:00:00', crossesMidnight: false, active: true, hours: 8 },
        { id: 21, unitId: 50, unitName: 'Security', name: 'Night', code: 'N', startTime: '22:00:00', endTime: '06:00:00', crossesMidnight: true, active: true, hours: 8 },
      ],
      staff: [{ id: 10, name: 'Ada Obi', staffNumber: 'UI/10', designation: 'Guard', unitName: 'Security' }],
      shifts: [shift({ warnings: ['On approved annual leave from Mon 4 Jan to Wed 6 Jan'] })],
      minRestHours: 11,
    };
    routes({ '/api/rosters/manage/rosters/5': detail });
    mockedPost.mockResolvedValue({ data: { added: [], skipped: [] } });
    render(<MemoryRouter><RosterEditor rosterId={5} others={[]} onBack={() => {}} /></MemoryRouter>);

    expect(await screen.findByText('1 with clashes')).toBeInTheDocument();
    expect(screen.getByLabelText('Ada Obi Night 2027-01-04 (clash)')).toBeInTheDocument();

    await userEvent.click(screen.getByLabelText('Add shift for Ada Obi on 2027-01-05'));
    await userEvent.click(await screen.findByRole('option', { name: 'D · Day' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/rosters/manage/rosters/5/shifts', { entries: [{ staffProfileId: 10, shiftTypeId: 20, date: '2027-01-05' }] });

    await userEvent.click(screen.getByRole('button', { name: 'Publish' }));
    expect(window.confirm).toHaveBeenCalledWith(expect.stringContaining('1 shift has clashes'));
    expect(mockedPost).toHaveBeenCalledWith('/api/rosters/manage/rosters/5/publish');
  }, 30000);
});

describe('RosterEditor borrowing', () => {
  it('finds staff from another unit and adds them as a row to the roster', async () => {
    const detail: RosterDetail = {
      roster: { id: 5, unitId: 50, unitName: 'Security', title: 'Week 1', periodStart: '2027-01-04', periodEnd: '2027-01-05',
        status: 'DRAFT', notes: null, shifts: 0, publishedAt: null, publishedBy: null },
      shiftTypes: [{ id: 21, unitId: 50, unitName: 'Security', name: 'Night', code: 'N', startTime: '22:00:00', endTime: '06:00:00', crossesMidnight: true, active: true, hours: 8 }],
      staff: [], shifts: [], minRestHours: 11,
    };
    const nurse = { id: 12, name: 'Ngozi Eze', staffNumber: 'UI/12', designation: 'Nurse', unitName: 'Clinic' };
    mockedGet.mockImplementation((url: string, config?: { params?: { q?: string } }) => {
      if (url === '/api/rosters/manage/rosters/5') return Promise.resolve({ data: detail });
      if (url === '/api/rosters/manage/rosters/5/staff-search') {
        return Promise.resolve({ data: config?.params?.q === 'ngo' ? [nurse] : [] });
      }
      return Promise.reject(new Error(`unexpected GET ${url}`));
    });
    mockedPost.mockResolvedValue({ data: { added: [], skipped: [] } });
    render(<MemoryRouter><RosterEditor rosterId={5} others={[]} onBack={() => {}} /></MemoryRouter>);

    expect(await screen.findByText('No staff in this unit.')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Borrow staff from another unit'), 'ngo');
    await userEvent.click(await screen.findByRole('option', { name: /Ngozi Eze/ }, { timeout: 3000 }));

    expect(screen.getByText('From Clinic')).toBeInTheDocument();
    await userEvent.click(screen.getByLabelText('Add shift for Ngozi Eze on 2027-01-04'));
    await userEvent.click(await screen.findByRole('option', { name: 'N · Night' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/rosters/manage/rosters/5/shifts', { entries: [{ staffProfileId: 12, shiftTypeId: 21, date: '2027-01-04' }] });
  }, 30000);
});
