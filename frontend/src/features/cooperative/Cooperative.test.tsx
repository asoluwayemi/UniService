import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { CooperativePage } from './CooperativePage';
import { MyCooperativePage } from './MyCooperativePage';
import {
  installmentFor, totalRepayable,
  type Contributions, type CoopLoan, type MemberRequest, type Membership, type MembershipDetail, type MyCooperative, type Society,
} from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

function serve(routes: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) =>
    url in routes ? Promise.resolve({ data: routes[url] }) : Promise.reject(new Error(`unexpected GET ${url}`)),
  );
}

const society: Society = {
  id: 1, name: 'Staff Thrift', registrationNumber: 'CS/123', monthlyMinimum: 5000, entranceFee: 2000, loanMultiple: 2,
  maxLoanMonths: 12, loanInterestRate: 5, guarantorsRequired: 2, active: true, members: 3,
};

const membership: Membership = {
  id: 5, societyId: 1, societyName: 'Staff Thrift', staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1',
  status: 'ACTIVE', monthlyAmount: 10000, currentMonthlyAmount: 10000, appliedOn: '2026-12-01', startPeriod: '2027-01',
  balance: 26000, entranceFeePaid: true, entranceFee: 2000, loanOutstanding: 0, decidedBy: 'officer', decidedAt: null,
  decisionNote: null, standingDeductionWarning: null,
};

const loan: CoopLoan = {
  id: 70, membershipId: 5, societyName: 'Staff Thrift', staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1',
  status: 'ACTIVE', principal: 20000, interestRate: 0, totalRepayable: 20000, months: 2, installment: 10000,
  startPeriod: '2027-03', purpose: 'School fees', repaid: 10000, outstanding: 10000, decidedBy: 'officer', decidedAt: null,
  decisionNote: null, createdAt: '2027-02-01T10:00:00Z',
  guarantors: [{ id: 80, membershipId: 6, staffName: 'Bola Ade', staffNumber: 'UI/2', status: 'CONFIRMED', respondedAt: null, note: null }],
  schedule: [
    { period: '2027-03', amount: 10000, paid: 10000, settled: true },
    { period: '2027-04', amount: 10000, paid: 0, settled: false },
  ],
  repayments: [],
};

const detail: MembershipDetail = {
  membership,
  statement: [
    { id: 1, date: '2027-01-31', period: '2027-01', type: 'ENTRANCE_FEE', description: 'Entrance fee (not part of savings)', amount: 2000, balance: 0 },
    { id: 2, date: '2027-01-31', period: '2027-01', type: 'SAVINGS', description: 'Monthly savings, January 2027', amount: 10000, balance: 10000 },
    { id: 3, date: '2027-02-20', period: null, type: 'WITHDRAWAL', description: 'Withdrawal, ref T1', amount: 4000, balance: 6000 },
    { id: 4, date: '2027-02-28', period: '2027-02', type: 'SAVINGS', description: 'Monthly savings, February 2027', amount: 20000, balance: 26000 },
  ],
  loans: [loan],
  requests: [],
  loanLimit: { balance: 26000, multiple: 2, outstanding: 10000, available: 42000, maxMonths: 12, interestRate: 5, guarantorsRequired: 2 },
  withdrawable: 21000,
  possibleGuarantors: [
    { membershipId: 6, staffName: 'Bola Ade', staffNumber: 'UI/2' },
    { membershipId: 7, staffName: 'Chidi Eze', staffNumber: 'UI/3' },
    { membershipId: 8, staffName: 'Dayo Bello', staffNumber: 'UI/4' },
  ],
};

describe('loan maths', () => {
  it('matches the server: flat interest, installments rounded up to the kobo', () => {
    expect(totalRepayable(100000, 5)).toBe(105000);
    expect(installmentFor(100000, 3)).toBe(33333.34);
    expect(installmentFor(0, 3)).toBe(0);
  });
});

describe('MyCooperativePage', () => {
  it('shows the balance, the statement with running balances and the loan schedule', async () => {
    serve({ '/api/cooperative/mine': { societies: [society], memberships: [detail], guaranteeAsks: [] } satisfies MyCooperative });
    render(<MemoryRouter><MyCooperativePage /></MemoryRouter>);

    expect((await screen.findAllByText('₦26,000.00')).length).toBeGreaterThan(0);
    const statement = screen.getByRole('table', { name: 'Savings statement' });
    const rows = within(statement).getAllByRole('row').slice(1);
    expect(rows.map((r) => { const c = within(r).getAllByRole('cell'); return c[c.length - 1].textContent; }))
      .toEqual(['₦0.00', '₦10,000.00', '₦6,000.00', '₦26,000.00']);
    expect(within(statement).getByText('(₦2,000.00)')).toBeInTheDocument();

    const schedule = screen.getByRole('table', { name: 'Repayment schedule for loan 70' });
    expect(within(schedule).getByText('Deducted')).toBeInTheDocument();
    expect(within(schedule).getByText('Due')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Apply to join' })).not.toBeInTheDocument();
  });

  it('applies for a loan within the limit with exactly the guarantors the society needs', async () => {
    serve({ '/api/cooperative/mine': { societies: [society], memberships: [{ ...detail, loans: [] }], guaranteeAsks: [] } });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyCooperativePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Apply for a loan' }));
    const dialog = await screen.findByRole('dialog');
    const apply = within(dialog).getByRole('button', { name: 'Apply' });
    await userEvent.type(within(dialog).getByLabelText('Amount'), '50000');
    expect(within(dialog).getByText('At most ₦42,000.00')).toBeInTheDocument();
    await userEvent.clear(within(dialog).getByLabelText('Amount'));
    await userEvent.type(within(dialog).getByLabelText('Amount'), '30000');
    await userEvent.type(within(dialog).getByLabelText('Purpose'), 'Rent');
    expect(within(dialog).getByText(/you repay ₦31,500.00/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByLabelText('Bola Ade (UI/2)'));
    expect(apply).toBeDisabled();
    await userEvent.click(within(dialog).getByLabelText('Chidi Eze (UI/3)'));
    expect(within(dialog).getByLabelText('Dayo Bello (UI/4)')).toBeDisabled();
    await userEvent.click(apply);

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/cooperative/mine/memberships/5/loans',
      { amount: 30000, months: 6, purpose: 'Rent', guarantorMembershipIds: [6, 7] }));
    expect(await screen.findByText('Application sent. Your guarantors have been asked to confirm.')).toBeInTheDocument();
  });

  it('lets a member confirm a guarantee asked of them', async () => {
    serve({
      '/api/cooperative/mine': {
        societies: [society], memberships: [detail],
        guaranteeAsks: [{ guarantorId: 90, loanId: 71, societyName: 'Staff Thrift', borrowerName: 'Chidi Eze', principal: 40000, months: 10, purpose: 'Car repair', askedAt: '2027-03-01T10:00:00Z' }],
      },
    });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyCooperativePage /></MemoryRouter>);

    expect(await screen.findByText('Chidi Eze')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Confirm' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/cooperative/mine/guarantees/90', { accept: true }));
  });

  it('joins a society with at least the minimum monthly savings', async () => {
    serve({ '/api/cooperative/mine': { societies: [society], memberships: [], guaranteeAsks: [] } });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyCooperativePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Apply to join' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('Monthly savings'), '4000');
    expect(within(dialog).getByRole('button', { name: 'Apply' })).toBeDisabled();
    await userEvent.clear(within(dialog).getByLabelText('Monthly savings'));
    await userEvent.type(within(dialog).getByLabelText('Monthly savings'), '7500');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Apply' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/cooperative/mine/join', { societyId: 1, monthlyAmount: 7500 }));
  });
});

describe('CooperativePage', () => {
  const applicant: Membership = { ...membership, id: 9, staffName: 'Emeka Eze', staffNumber: 'UI/9', status: 'APPLIED', balance: 0,
    standingDeductionWarning: 'A standing deduction "Cooperative savings" of ₦5,000.00 a month is also set up in Loans & deductions.' };
  const withdrawal: MemberRequest = {
    id: 31, membershipId: 5, societyName: 'Staff Thrift', staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1',
    kind: 'WITHDRAWAL', amount: 5000, reason: 'Rent', status: 'APPROVED', effectivePeriod: null, decidedBy: 'officer',
    decidedAt: null, decisionNote: null, paidOn: null, paymentReference: null, createdAt: '2027-03-01T10:00:00Z',
  };
  const contributions: Contributions = {
    period: '2027-03', societyId: null, totalSavings: 10000, totalEntranceFees: 2000, totalLoanRepayments: 5000, total: 17000,
    rows: [{ period: '2027-03', membershipId: 5, societyName: 'Staff Thrift', staffNumber: 'UI/1', staffName: 'Ada Obi', savings: 10000, entranceFee: 2000, loanRepayment: 5000, total: 17000 }],
  };

  function serveOfficer() {
    mockedGet.mockImplementation((url: string) => {
      const routes: Record<string, unknown> = {
        '/api/cooperative/societies': [society],
        '/api/cooperative/members': [applicant, membership],
        '/api/cooperative/requests': [withdrawal],
        '/api/cooperative/loans': [{ ...loan, status: 'PENDING_APPROVAL' }],
        '/api/cooperative/contributions': contributions,
      };
      return url in routes ? Promise.resolve({ data: routes[url] }) : Promise.reject(new Error(`unexpected GET ${url}`));
    });
  }

  it('approves applications and warns about a duplicate standing deduction', async () => {
    serveOfficer();
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><CooperativePage /></MemoryRouter>);

    expect(await screen.findByText(/also set up in Loans & deductions/)).toBeInTheDocument();
    const row = screen.getByText('Emeka Eze').closest('tr')!;
    await userEvent.click(within(row).getByRole('button', { name: 'Approve' }));
    await userEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Approve' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/cooperative/members/9/approve', { note: null }));
  });

  it('declining needs a reason, and approved withdrawals are paid with a reference', async () => {
    serveOfficer();
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><CooperativePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: /Loans \(1\)/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Decline' }));
    let dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByRole('button', { name: 'Decline' })).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText(/Reason/), 'Savings too recent');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Decline' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/cooperative/loans/70/decline', { note: 'Savings too recent' }));

    await userEvent.click(screen.getByRole('tab', { name: /Requests/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Record payment' }));
    dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('Payment reference'), 'TRF-1');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Record payment' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/cooperative/requests/31/paid', expect.objectContaining({ reference: 'TRF-1' })));
  });

  it('shows what payroll deducted for a month with totals', async () => {
    serveOfficer();
    render(<MemoryRouter><CooperativePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: 'Contributions' }));
    const table = await screen.findByRole('table', { name: 'Contributions' });
    expect(within(table).getByText('Ada Obi (UI/1)')).toBeInTheDocument();
    expect(within(table).getAllByText('₦17,000.00')).toHaveLength(2);
    expect(mockedGet).toHaveBeenCalledWith('/api/cooperative/contributions', expect.objectContaining({ params: expect.objectContaining({ period: expect.stringMatching(/^\d{4}-\d{2}$/) }) }));
  });
});
