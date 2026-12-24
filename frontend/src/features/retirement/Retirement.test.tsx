import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyRetirementPage } from './MyRetirementPage';
import { RetirementCard } from './RetirementCard';
import { RetirementsPage } from './RetirementsPage';
import { countdown, type RetirementInfo, type RetirementRow, type RetirementSummary, type RetirementsAhead } from './types';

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

function info(over: Partial<RetirementInfo> = {}): RetirementInfo {
  return {
    retirementDate: '2029-09-15', basis: 'AGE', basisLabel: 'Age 65', rule: 'age 65 or 35 years of pensionable service, whichever is earlier',
    professorial: false, dateOfBirth: '1964-09-15', serviceStart: '2005-01-10', byAge: '2029-09-15', byService: '2040-01-10',
    yearsLeft: 2, monthsLeft: 8, totalMonthsLeft: 32, daysLeft: 996, pastDue: false, missing: null, ...over,
  };
}

function summary(over: Partial<RetirementSummary> = {}): RetirementSummary {
  return {
    staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', retirement: info(),
    pension: { hasAccount: true, pfaName: 'Example Pensions', rsaPin: 'PEN100123456789', exempt: false, exemptionReason: null },
    contributions: {
      employeeRate: 8, employerRate: 10, basis: 'Monthly emoluments (basic plus allowances)', employeeToDate: 44000,
      employerToDate: 55000, totalToDate: 99000, monthsContributed: 3, firstPeriod: '2025-12', lastPeriod: '2026-05',
      lastMonthlyContribution: 36000, byYear: [{ year: 2026, employee: 32000, employer: 40000, total: 72000 }],
    },
    projection: {
      annualReturnPercent: 10, startingBalance: 99000, balanceFromStatement: false, monthsToRetirement: 32,
      monthlyContribution: 36000, futureContributions: 1152000, projectedBalance: 1450000,
      note: 'Estimate only, not financial advice. Assumes 10% a year.',
    },
    checklist: [
      { item: 'BIRTH_CERTIFICATE', label: 'Birth certificate or sworn declaration of age', hint: 'Proves your date of birth.', done: false, doneAt: null, documentId: null, documentName: null },
      { item: 'RSA_STATEMENT', label: 'Latest RSA statement', hint: 'From your PFA.', done: true, doneAt: '2026-12-01T09:00:00Z', documentId: 7, documentName: 'rsa.pdf' },
    ],
    checklistDone: 1, exitStatus: null, exitId: null, ...over,
  };
}

function row(over: Partial<RetirementRow> = {}): RetirementRow {
  return {
    staffProfileId: 21, staffName: 'Bayo Ade', staffNumber: 'UI/21', designation: 'Chief Technologist', orgUnitId: 3,
    orgUnitName: 'Physics', category: 'NON_ACADEMIC', dateOfBirth: '1961-08-01', serviceStart: '1995-01-01',
    retirementDate: '2027-03-01', basisLabel: 'Age 65', professorial: false, daysLeft: 67, totalMonthsLeft: 2,
    pastDue: false, exitStatus: null, exitId: null, checklistDone: 2, checklistTotal: 6, canStartCase: true, ...over,
  };
}

describe('countdown', () => {
  it('reads as years and months, days near the end, and past due', () => {
    expect(countdown(info())).toBe('2 years, 8 months');
    expect(countdown(info({ yearsLeft: 0, monthsLeft: 0, daysLeft: 12 }))).toBe('12 days');
    expect(countdown(info({ pastDue: true, daysLeft: -40 }))).toBe('Past by 40 days');
    expect(countdown(info({ retirementDate: null }))).toBe('—');
  });
});

describe('MyRetirementPage', () => {
  it('shows the date, the rule, contributions, the labelled estimate and the RSA', async () => {
    mockedGet.mockResolvedValue({ data: summary() });
    render(<MemoryRouter><MyRetirementPage /></MemoryRouter>);

    expect(await screen.findByText('2029-09-15')).toBeInTheDocument();
    expect(screen.getByText('2 years, 8 months')).toBeInTheDocument();
    expect(screen.getByText(/whichever is earlier/)).toBeInTheDocument();
    expect(screen.getByText('PEN100123456789')).toBeInTheDocument();
    expect(screen.getByText('Estimate')).toBeInTheDocument();
    expect(screen.getByText(/not financial advice/)).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Contributions by year' })).toBeInTheDocument();
    expect(screen.getByText('1 of 2')).toBeInTheDocument();
  });

  it('recalculates the projection with the assumed return and statement balance', async () => {
    mockedGet.mockResolvedValue({ data: summary() });
    const user = userEvent.setup();
    render(<MemoryRouter><MyRetirementPage /></MemoryRouter>);
    await screen.findByText('2029-09-15');

    const rate = screen.getByLabelText('Assumed return a year');
    await user.clear(rate);
    await user.type(rate, '7');
    await user.type(screen.getByLabelText(/latest RSA statement/), '2500000');
    await user.click(screen.getByRole('button', { name: 'Update estimate' }));

    await waitFor(() => expect(mockedGet).toHaveBeenLastCalledWith('/api/retirement/mine',
      { params: { annualReturn: '7', balance: '2500000' } }));
  });

  it('ticks a checklist item and uploads a copy', async () => {
    mockedGet.mockResolvedValue({ data: summary() });
    const ticked = summary({ checklistDone: 2, checklist: summary().checklist.map((c) => ({ ...c, done: true })) });
    mockedPut.mockResolvedValue({ data: ticked });
    mockedPost.mockResolvedValue({ data: ticked });
    const user = userEvent.setup();
    render(<MemoryRouter><MyRetirementPage /></MemoryRouter>);
    await screen.findByText('2029-09-15');

    await user.click(screen.getByRole('checkbox', { name: 'Birth certificate or sworn declaration of age' }));
    expect(mockedPut).toHaveBeenCalledWith('/api/retirement/mine/checklist/BIRTH_CERTIFICATE', { done: true });
    expect(await screen.findByText('2 of 2')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Upload Birth certificate or sworn declaration of age' }));
    await user.upload(screen.getByTestId('checklist-file'), new File(['x'], 'birth.pdf', { type: 'application/pdf' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/retirement/mine/checklist/BIRTH_CERTIFICATE/document', expect.any(FormData)));
  });

  it('explains a missing date and a past-due retirement, with no projection', async () => {
    mockedGet.mockResolvedValue({ data: summary({
      retirement: info({ pastDue: true, daysLeft: -30, missing: 'Date of first appointment is not recorded, so only age is counted.' }),
      projection: null,
    }) });
    render(<MemoryRouter><MyRetirementPage /></MemoryRouter>);

    expect(await screen.findByText(/statutory retirement date has passed/)).toBeInTheDocument();
    expect(screen.getByText(/only age is counted/)).toBeInTheDocument();
    expect(screen.queryByText('Projection to retirement')).not.toBeInTheDocument();
  });
});

describe('RetirementsPage', () => {
  function serve(ahead: RetirementsAhead) {
    mockedGet.mockImplementation((url: string) => Promise.resolve({
      data: url === '/api/org/units' ? [{ id: 3, name: 'Physics' }, { id: 4, name: 'Bursary' }] : ahead,
    }));
  }

  it('lists retirements ahead, flags past-due staff and changes the horizon', async () => {
    serve({ months: 12, pastDue: 1, missingDates: 2, rows: [
      row({ staffProfileId: 20, staffName: 'Chika Eze', retirementDate: '2026-10-01', daysLeft: -84, pastDue: true }),
      row({ exitStatus: 'APPROVED', canStartCase: false }),
    ] });
    const user = userEvent.setup();
    render(<MemoryRouter><RetirementsPage /></MemoryRouter>);

    expect(await screen.findByText('Chika Eze')).toBeInTheDocument();
    expect(screen.getByText(/1 staff member is past the statutory retirement date/)).toBeInTheDocument();
    expect(screen.getByText(/2 staff members have no date of birth/)).toBeInTheDocument();
    expect(screen.getByText('Past due · Past by 84d')).toBeInTheDocument();
    expect(screen.getByText('In clearance')).toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: 'Start retirement case' })).toHaveLength(1);

    await user.click(screen.getByRole('button', { name: 'Next 6 months' }));
    await waitFor(() => expect(mockedGet).toHaveBeenCalledWith('/api/retirement/ahead', { params: { months: 6 } }));
  });

  it('starts the retirement case with one click after confirming', async () => {
    serve({ months: 12, pastDue: 0, missingDates: 0, rows: [row()] });
    mockedPost.mockResolvedValue({ data: {} });
    const user = userEvent.setup();
    render(<MemoryRouter><RetirementsPage /></MemoryRouter>);

    await user.click(await screen.findByRole('button', { name: 'Start retirement case' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/retirement/staff/21/start-case', {}));
    expect(await screen.findByText(/Retirement case started for Bayo Ade/)).toBeInTheDocument();
  });

  it('shows an empty state when nobody retires', async () => {
    serve({ months: 3, pastDue: 0, missingDates: 0, rows: [] });
    render(<MemoryRouter><RetirementsPage /></MemoryRouter>);
    expect(await screen.findByText('No retirements')).toBeInTheDocument();
  });
});

describe('RetirementCard', () => {
  it('shows HR the date and countdown and saves the PFA and RSA PIN', async () => {
    mockedGet.mockResolvedValue({ data: summary({ pension: { hasAccount: false, pfaName: null, rsaPin: null, exempt: false, exemptionReason: null } }) });
    mockedPut.mockResolvedValue({ data: {} });
    const user = userEvent.setup();
    render(<MemoryRouter><RetirementCard staffProfileId={10} /></MemoryRouter>);

    expect(await screen.findByText('2 years, 8 months')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/retirement/staff/10');
    await user.click(screen.getByRole('button', { name: 'Edit PFA / RSA PIN' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Pension Fund Administrator'), 'Example Pensions');
    await user.type(within(dialog).getByLabelText('RSA PIN'), 'PEN100123456789');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(mockedPut).toHaveBeenCalledWith('/api/retirement/staff/10/pension',
      { pfaName: 'Example Pensions', rsaPin: 'PEN100123456789', exempt: false, exemptionReason: '' });
  });

  it('shows nothing when HR may not see it', async () => {
    mockedGet.mockRejectedValue({ response: { status: 403 } });
    const { container } = render(<MemoryRouter><RetirementCard staffProfileId={10} /></MemoryRouter>);
    await waitFor(() => expect(mockedGet).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
