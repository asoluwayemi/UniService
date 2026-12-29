import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyOvertimePage } from './MyOvertimePage';
import { OvertimeApprovalsPage } from './OvertimeApprovalsPage';
import { OvertimePage } from './OvertimePage';
import { hoursBetween, isWeekend, type Claim, type MonthlyTotals, type MyOvertime, type Settings } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
  vi.spyOn(window, 'confirm').mockReturnValue(true);
});

const settings: Settings = {
  weekdayMultiplier: 1.5, weekendMultiplier: 2, holidayMultiplier: 2, monthlyCapHours: 40, standardMonthlyHours: 176,
  updatedBy: 'hr@uni.edu', updatedAt: null,
};

function claim(overrides: Partial<Claim>): Claim {
  return {
    id: 1, staffProfileId: 10, staffName: 'Tunde Bakare', staffNumber: 'UI/NA/77', unitName: 'Works', workDate: '2026-12-16',
    startTime: '17:00:00', endTime: '20:00:00', hours: 3, dayType: 'WEEKDAY', reason: 'Generator repairs', status: 'PENDING',
    multiplier: 1.5, estimatedAmount: 4500, decidedBy: null, decisionComment: null, decidedAt: null, paidAmount: null,
    paidPeriod: null, payslipId: null, createdAt: null, ...overrides,
  };
}

function mine(data: MyOvertime) {
  mockedGet.mockResolvedValue({ data });
}

describe('overtime helpers', () => {
  it('works out hours across midnight and spots weekends', () => {
    expect(hoursBetween('09:00', '12:30')).toBe(3.5);
    expect(hoursBetween('22:00', '02:00')).toBe(4);
    expect(hoursBetween('09:00', '09:00')).toBe(0);
    expect(isWeekend('2026-12-19')).toBe(true);
    expect(isWeekend('2026-12-16')).toBe(false);
  });
});

describe('MyOvertimePage', () => {
  it('opens the claim form filled in when arriving from a rostered shift', async () => {
    mine({ eligible: true, hourlyBasic: 1000, settings, hoursThisMonth: 0, claims: [] });
    render(<MemoryRouter initialEntries={['/my-overtime?date=2026-12-16&start=16%3A00&end=17%3A30&reason=Stayed+after+the+Day+shift']}><MyOvertimePage /></MemoryRouter>);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText(/Date worked/)).toHaveValue('2026-12-16');
    expect(within(dialog).getByLabelText('Start')).toHaveValue('16:00');
    expect(within(dialog).getByLabelText('End')).toHaveValue('17:30');
    expect(within(dialog).getByLabelText(/Reason|What did you work on/)).toHaveValue('Stayed after the Day shift');
  });

  it('shows each claim with its status and where a paid claim was paid', async () => {
    mine({
      eligible: true, hourlyBasic: 1000, settings, hoursThisMonth: 5,
      claims: [
        claim({ id: 1 }),
        claim({ id: 2, status: 'PAID', workDate: '2026-11-03', paidAmount: 4500, paidPeriod: '2026-11', payslipId: 900, estimatedAmount: null }),
      ],
    });
    render(<MemoryRouter><MyOvertimePage /></MemoryRouter>);

    expect(await screen.findByText('5 h of 40 h')).toBeInTheDocument();
    expect(screen.getByText(/hourly basic pay of ₦1,000.00/)).toBeInTheDocument();
    const rows = screen.getAllByRole('row');
    expect(within(rows[1]).getByText('Waiting for decision')).toBeInTheDocument();
    expect(within(rows[1]).getByText('about ₦4,500.00')).toBeInTheDocument();
    expect(within(rows[2]).getByText('Paid')).toBeInTheDocument();
    expect(within(rows[2]).getByText('₦4,500.00')).toBeInTheDocument();
    expect(within(rows[2]).getByRole('link', { name: 'Nov 2026 payslip' })).toHaveAttribute('href', '/my-payslips');
    expect(within(rows[2]).queryByRole('button', { name: 'Withdraw' })).not.toBeInTheDocument();
  });

  it('sends a claim with start and end times', async () => {
    mine({ eligible: true, hourlyBasic: 1000, settings, hoursThisMonth: 0, claims: [] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyOvertimePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Claim overtime' }));
    const dialog = screen.getByRole('dialog');
    const date = within(dialog).getByLabelText(/Date worked/);
    fireEvent.change(date, { target: { value: '2026-12-16' } });
    fireEvent.change(within(dialog).getByLabelText('Start'), { target: { value: '17:00' } });
    fireEvent.change(within(dialog).getByLabelText('End'), { target: { value: '20:00' } });
    fireEvent.change(within(dialog).getByLabelText(/What did you work on/), { target: { value: 'Generator repairs' } });
    expect(within(dialog).getByText(/About ₦4,500.00 at 1.5×/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send claim' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/overtime/mine', {
      workDate: '2026-12-16', startTime: '17:00', endTime: '20:00', hours: null, publicHoliday: false, reason: 'Generator repairs',
    });
    expect(await screen.findByText(/The head of your unit will review it/)).toBeInTheDocument();
  });

  it('uses the holiday rate on a listed public holiday without the tick', async () => {
    const data: MyOvertime = { eligible: true, hourlyBasic: 1000, settings: { ...settings, holidayMultiplier: 2.5 }, hoursThisMonth: 0, claims: [] };
    mockedGet.mockImplementation((url: string) => Promise.resolve({
      data: url === '/api/holidays'
        ? [{ id: 1, date: '2026-12-16', name: 'Eid-el-Kabir', type: 'PUBLIC_HOLIDAY', appliesTo: 'Whole university' }]
        : data,
    }));
    render(<MemoryRouter><MyOvertimePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Claim overtime' }));
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/Date worked/), { target: { value: '2026-12-16' } });
    fireEvent.change(within(dialog).getByLabelText('Start'), { target: { value: '17:00' } });
    fireEvent.change(within(dialog).getByLabelText('End'), { target: { value: '19:00' } });

    expect(within(dialog).getByText(/Eid-el-Kabir is a public holiday/)).toBeInTheDocument();
    expect(within(dialog).queryByLabelText(/It was a public holiday/)).not.toBeInTheDocument();
    expect(within(dialog).getByText(/About ₦5,000.00 at 2.5×/)).toBeInTheDocument();
  });

  it('withdraws a claim waiting for a decision', async () => {
    mine({ eligible: true, hourlyBasic: 1000, settings, hoursThisMonth: 3, claims: [claim({ id: 7 })] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyOvertimePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Withdraw' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/overtime/mine/7/withdraw');
  });

  it('does not let academic staff claim', async () => {
    mine({ eligible: false, hourlyBasic: null, settings, hoursThisMonth: 0, claims: [] });
    render(<MemoryRouter><MyOvertimePage /></MemoryRouter>);

    expect(await screen.findByText(/non-academic staff only/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Claim overtime' })).toBeDisabled();
  });
});

describe('OvertimeApprovalsPage', () => {
  it('needs a reason to reject', async () => {
    mockedGet.mockResolvedValue({ data: [claim({ id: 4 })] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><OvertimeApprovalsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Reject' }));
    const dialog = screen.getByRole('dialog');
    const reject = within(dialog).getByRole('button', { name: 'Reject' });
    expect(reject).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: 'Not agreed in advance' } });
    await userEvent.click(reject);

    expect(mockedPost).toHaveBeenCalledWith('/api/overtime/4/reject', { reason: 'Not agreed in advance' });
    expect(await screen.findByText("Rejected Tunde Bakare's claim.")).toBeInTheDocument();
  });

  it('approves with an optional comment', async () => {
    mockedGet.mockResolvedValue({ data: [claim({ id: 4 })] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><OvertimeApprovalsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Approve' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Approve' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/overtime/4/approve', { comment: null });
  });

  it('says when nothing is waiting', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    render(<MemoryRouter><OvertimeApprovalsPage /></MemoryRouter>);
    expect(await screen.findByText('No overtime claims are waiting for you.')).toBeInTheDocument();
  });
});

describe('OvertimePage', () => {
  const totals: MonthlyTotals = {
    period: '2026-12', totalHours: 5, totalPaid: 4500,
    units: [{ unitId: 3, unitName: 'Works', claims: 3, pendingHours: 1, approvedHours: 2, paidHours: 3, paidAmount: 4500, approvedUnpaidEstimate: 3000 }],
  };

  function serve() {
    mockedGet.mockImplementation((url: string) => {
      if (url === '/api/overtime/claims') return Promise.resolve({ data: [claim({ status: 'APPROVED' })] });
      if (url === '/api/overtime/totals') return Promise.resolve({ data: totals });
      if (url === '/api/overtime/settings') return Promise.resolve({ data: settings });
      return Promise.reject(new Error(url));
    });
  }

  it('lists the claims and the totals by unit', async () => {
    serve();
    render(<MemoryRouter><OvertimePage /></MemoryRouter>);

    expect(await screen.findByText('Approved, awaiting payroll')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: 'Monthly totals' }));
    const row = screen.getByRole('cell', { name: 'Works' }).closest('tr')!;
    expect(within(row).getByText('₦4,500.00')).toBeInTheDocument();
    expect(within(row).getByText('₦3,000.00')).toBeInTheDocument();
    expect(screen.getByText('5 h approved or paid')).toBeInTheDocument();
  });

  it('saves the rates', async () => {
    serve();
    mockedPut.mockResolvedValue({ data: { ...settings, weekdayMultiplier: 1.25 } });
    render(<MemoryRouter><OvertimePage /></MemoryRouter>);

    await userEvent.click(screen.getByRole('tab', { name: 'Rates & limit' }));
    const weekday = await screen.findByLabelText('Weekday rate (×)');
    fireEvent.change(weekday, { target: { value: '1.25' } });
    await userEvent.click(screen.getByRole('button', { name: 'Save rates' }));

    expect(mockedPut).toHaveBeenCalledWith('/api/overtime/settings', {
      weekdayMultiplier: 1.25, weekendMultiplier: 2, holidayMultiplier: 2, monthlyCapHours: 40, standardMonthlyHours: 176,
    });
    expect(await screen.findByText(/Rates saved/)).toBeInTheDocument();
  });
});
