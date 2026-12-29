import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { EngagementsManagePage } from './EngagementsManagePage';
import { UnitEngagementsPage } from './UnitEngagementsPage';
import { daysLeftText, monthOf } from './types';
import type { Engagement, Options, Report, Schedule } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

function engagement(over: Partial<Engagement> = {}): Engagement {
  return {
    id: 7, staffProfileId: 10, staffName: 'Musa Ali', staffNumber: 'CAS/10', type: 'CASUAL', typeLabel: 'Casual (daily-paid)',
    orgUnitId: 50, orgUnitName: 'Works Department', roleTitle: 'Mason', startDate: '2026-07-01', endDate: '2027-01-15',
    payBasis: 'DAILY', rate: 5000, fundingSource: 'Works budget', costCentre: 'CC-12', status: 'ACTIVE', state: 'ACTIVE',
    daysLeft: 18, renewedFromId: null, renewedById: null, letExpire: false, decisionNote: null, decidedBy: null, decidedAt: null,
    headRecommendation: null, headComment: null, headRecommendedBy: null, headRecommendedAt: null, headName: 'Head User',
    accessDeactivated: false, notes: null, ...over,
  };
}

const options: Options = {
  staff: [{ id: 10, name: 'Musa Ali', staffNumber: 'CAS/10', employmentType: 'CONTRACT', unitName: 'Works Department', separated: false }],
  units: [{ id: 50, name: 'Works Department' }],
};

function routes(map: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) => {
    const key = Object.keys(map).sort((a, b) => b.length - a.length).find((k) => url.startsWith(k));
    if (!key) return Promise.reject(new Error(`unexpected GET ${url}`));
    return Promise.resolve({ data: map[key] });
  });
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

describe('EngagementsManagePage', () => {
  it('lists running engagements with their pay, funding and days left', async () => {
    routes({ '/api/engagements/manage/options': options, '/api/engagements/manage': [engagement({ headRecommendation: 'RENEW' })] });
    render(<MemoryRouter><EngagementsManagePage /></MemoryRouter>);

    expect(await screen.findByText('Musa Ali')).toBeInTheDocument();
    expect(screen.getByText(/₦5,000.00 per day/)).toBeInTheDocument();
    expect(screen.getByText('Works budget (CC-12)')).toBeInTheDocument();
    expect(screen.getByText('18 days left')).toBeInTheDocument();
    expect(screen.getByText(/Head advises renewing/)).toBeInTheDocument();
  });

  it('renews an engagement from the day after it ends', async () => {
    routes({ '/api/engagements/manage/options': options, '/api/engagements/manage': [engagement()] });
    mockedPost.mockResolvedValue({ data: engagement({ id: 8, startDate: '2027-01-16', endDate: '2027-07-15' }) });
    const user = userEvent.setup();
    render(<MemoryRouter><EngagementsManagePage /></MemoryRouter>);

    await user.click(await screen.findByRole('button', { name: 'Renew' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('New start date')).toHaveValue('2027-01-16');
    fireEvent.change(within(dialog).getByLabelText(/New end date/), { target: { value: '2027-07-15' } });
    await user.click(within(dialog).getByRole('button', { name: 'Renew' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/engagements/manage/7/renew',
      expect.objectContaining({ startDate: '2027-01-16', endDate: '2027-07-15', rate: 5000, fundingSource: 'Works budget' })));
    expect(await screen.findByText(/renewed to/)).toBeInTheDocument();
  });

  it('lets an engagement expire with a note', async () => {
    routes({ '/api/engagements/manage/options': options, '/api/engagements/manage': [engagement()] });
    mockedPost.mockResolvedValue({ data: engagement({ letExpire: true }) });
    const user = userEvent.setup();
    render(<MemoryRouter><EngagementsManagePage /></MemoryRouter>);

    await user.click(await screen.findByRole('button', { name: 'Let expire' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/access to UniService is disabled/)).toBeInTheDocument();
    await user.type(within(dialog).getByLabelText(/Note/), 'Project finished');
    await user.click(within(dialog).getByRole('button', { name: 'Let it expire' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/engagements/manage/7/let-expire', { note: 'Project finished' }));
  });

  it('shows the pay schedule, saves days worked and explains why payroll is not used', async () => {
    const schedule: Schedule = {
      period: monthOf(-1), total: 15000, missingEntries: 1,
      payrollNote: 'Payroll pays from salary scales (grade level and step), so temporary engagements are not added to payroll runs.',
      rows: [{
        engagementId: 7, staffName: 'Musa Ali', staffNumber: 'CAS/10', orgUnitName: 'Works Department', type: 'CASUAL', roleTitle: 'Mason',
        payBasis: 'DAILY', rate: 5000, units: 0, unitsSource: 'MISSING', amount: 0, fundingSource: 'Works budget', costCentre: null,
        bankName: null, bankAccountNumber: null, note: null,
      }],
    };
    routes({ '/api/engagements/manage/schedule': schedule, '/api/engagements/manage/options': options, '/api/engagements/manage': [] });
    mockedPut.mockResolvedValue({ data: {} });
    const user = userEvent.setup();
    render(<MemoryRouter><EngagementsManagePage /></MemoryRouter>);

    await user.click(await screen.findByRole('tab', { name: 'Days worked & pay' }));
    expect(await screen.findByText(/not added to payroll runs/)).toBeInTheDocument();
    expect(screen.getByText(/1 engagement has no days or sessions/)).toBeInTheDocument();
    expect(screen.getByText('Not entered')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Days or sessions for Musa Ali'), '3');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(mockedPut).toHaveBeenCalledWith('/api/engagements/manage/work', { engagementId: 7, period: monthOf(-1), units: 3 }));
  });

  it('reports engagements by unit and type, those ending soon and the monthly cost', async () => {
    const report: Report = {
      asOf: '2026-12-28', activeTotal: 1, activeByUnitAndType: [{ unitName: 'Works Department', type: 'CASUAL', typeLabel: 'Casual (daily-paid)', count: 1 }],
      expiring: [engagement()], expiringWindowDays: 90, costPeriod: '2026-12',
      costByUnit: [{ label: 'Works Department', engagements: 1, amount: 60000 }],
      costByFunding: [{ label: 'Works budget (CC-12)', engagements: 1, amount: 60000 }], costTotal: 60000,
    };
    routes({ '/api/engagements/manage/reports': report, '/api/engagements/manage/options': options, '/api/engagements/manage': [] });
    const user = userEvent.setup();
    render(<MemoryRouter><EngagementsManagePage /></MemoryRouter>);

    await user.click(await screen.findByRole('tab', { name: 'Reports' }));
    expect(await screen.findByText('Ending in the next 90 days')).toBeInTheDocument();
    expect(screen.getByText('1 running on 28 Dec 2026')).toBeInTheDocument();
    expect(screen.getByText('Works budget (CC-12)')).toBeInTheDocument();
    expect(screen.getAllByText('₦60,000.00').length).toBeGreaterThan(0);
  });
});

describe('UnitEngagementsPage', () => {
  it('lets the head advise HR not to renew, with a reason', async () => {
    routes({ '/api/engagements/unit': [engagement()] });
    mockedPost.mockResolvedValue({ data: engagement({ headRecommendation: 'LET_EXPIRE' }) });
    const user = userEvent.setup();
    render(<MemoryRouter><UnitEngagementsPage /></MemoryRouter>);

    await user.click(await screen.findByRole('button', { name: 'Let it end' }));
    const dialog = await screen.findByRole('dialog');
    const send = within(dialog).getByRole('button', { name: 'Send to HR' });
    expect(send).toBeDisabled();
    await user.type(within(dialog).getByLabelText(/Why should it not be renewed/), 'Work finished');
    await user.click(send);

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/engagements/unit/7/recommend', { recommendation: 'LET_EXPIRE', comment: 'Work finished' }));
    expect(await screen.findByText('Your advice has been sent to HR.')).toBeInTheDocument();
  });
});

describe('helpers', () => {
  it('describes days left and builds month strings', () => {
    expect(daysLeftText({ daysLeft: 1, state: 'ACTIVE' })).toBe('1 day left');
    expect(daysLeftText({ daysLeft: 0, state: 'ACTIVE' })).toBe('ends today');
    expect(daysLeftText({ daysLeft: 5, state: 'RENEWED' })).toBe('');
    expect(monthOf(-1, new Date(2026, 0, 15))).toBe('2025-12');
  });
});
