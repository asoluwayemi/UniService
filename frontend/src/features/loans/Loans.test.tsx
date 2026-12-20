import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { LoansPage } from './LoansPage';
import { MyLoansPage } from './MyLoansPage';
import { installmentFor, type Limits, type Loan, type MyLoans } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const limits: Limits = {
  monthlyBasic: 100000, maxMonthlyRepayment: 33330, committedMonthly: 23330, availableMonthly: 10000,
  maxAdvance: 100000, advanceMaxMonths: 3, maxLoan: 1200000, loanMaxMonths: 60,
};

function loan(overrides: Partial<Loan>): Loan {
  return {
    id: 1, staffProfileId: 5, staffName: 'Ada Obi', staffNumber: 'S-5', kind: 'CAR', kindLabel: 'Car loan', status: 'ACTIVE',
    principal: 240000, interestRate: 0, totalRepayable: 240000, months: 12, installment: 20000, startPeriod: '2026-06',
    endPeriod: '2027-05', repaid: 120000, outstanding: 120000, purpose: 'Car', decisionComment: null, decidedBy: 'fin',
    decidedAt: null, createdAt: null,
    repayments: [{ id: 1, amount: 20000, source: 'PAYROLL', period: '2026-06', paidOn: '2026-06-30', note: null, recordedBy: 'fin' }],
    ...overrides,
  };
}

function renderIt(ui: React.ReactElement) {
  return render(<MemoryRouter>{ui}</MemoryRouter>);
}

describe('installmentFor', () => {
  it('rounds up to the kobo like the server', () => {
    expect(installmentFor(100000, 3)).toBe(33333.34);
    expect(installmentFor(300000, 12)).toBe(25000);
  });
});

describe('MyLoansPage', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  it('shows what can still be borrowed, current loans and deductions', async () => {
    const data: MyLoans = {
      loans: [loan({})],
      deductions: [{ id: 7, staffProfileId: 5, staffName: 'Ada Obi', staffNumber: 'S-5', name: 'Union dues', monthlyAmount: 3330, startPeriod: '2026-01', endPeriod: null, current: true, note: null }],
      limits,
    };
    mockedGet.mockResolvedValue({ data });
    renderIt(<MyLoansPage />);

    expect(await screen.findByText('₦10,000.00')).toBeInTheDocument();
    expect(screen.getByText('Car loan #1')).toBeInTheDocument();
    expect(screen.getByText(/₦120,000.00 left · deductions Jun 2026 to May 2027/)).toBeInTheDocument();
    expect(screen.getByText('Union dues')).toBeInTheDocument();
    expect(screen.getByText('Continuing')).toBeInTheDocument();
  });

  it('warns before asking for more than can be repaid, then sends the request', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue({ data: { loans: [], deductions: [], limits } });
    mockedPost.mockResolvedValue({ data: {} });
    renderIt(<MyLoansPage />);

    await user.click(await screen.findByRole('button', { name: 'Ask for a loan' }));
    await user.type(screen.getByRole('spinbutton', { name: /Amount/ }), '30000');
    expect(screen.getByText(/more than the ₦10,000.00 you can still commit/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send request' })).toBeDisabled();

    const months = screen.getByRole('spinbutton', { name: /Months to repay/ });
    await user.clear(months);
    await user.type(months, '3');
    await user.type(screen.getByRole('textbox', { name: /What is it for/ }), 'Rent');
    expect(screen.getByText(/About ₦10,000.00 a month/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Send request' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/loans/mine', { kind: 'SALARY_ADVANCE', amount: 30000, months: 3, purpose: 'Rent' });
    expect(await screen.findByText(/Request sent/)).toBeInTheDocument();
  }, 20000);

  it('blocks new requests while one is waiting, and lets it be cancelled', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue({ data: { loans: [loan({ status: 'REQUESTED', repaid: 0, outstanding: 0, repayments: [] })], deductions: [], limits } });
    mockedPost.mockResolvedValue({ data: {} });
    renderIt(<MyLoansPage />);

    expect(await screen.findByRole('button', { name: 'Ask for a loan' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Cancel request' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/loans/mine/1/cancel');
  });
});

describe('LoansPage', () => {
  beforeEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
    mockedGet.mockImplementation((url: string) => {
      if (url === '/api/loans') {
        return Promise.resolve({ data: [loan({ id: 2, status: 'REQUESTED', kind: 'PERSONAL', kindLabel: 'Personal loan', principal: 60000, totalRepayable: 60000, months: 6, installment: 10000, repaid: 0, outstanding: 0, repayments: [], purpose: 'Rent' }), loan({})] });
      }
      if (url === '/api/loans/deductions') return Promise.resolve({ data: [] });
      if (url === '/api/loans/staff') return Promise.resolve({ data: [] });
      if (url === '/api/loans/2/limits') return Promise.resolve({ data: limits });
      return Promise.reject(new Error(url));
    });
  });

  it('approves a request with interest, showing the monthly deduction against what is free', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({ data: {} });
    renderIt(<LoansPage />);

    const request = (await screen.findByText('Personal loan #2')).closest('div[class*="MuiBox"]') as HTMLElement;
    await user.click(within(request.parentElement!.parentElement!).getByRole('button', { name: 'Approve' }));

    expect(await screen.findByText(/₦10,000.00 more can be deducted/)).toBeInTheDocument();
    const interest = screen.getByRole('spinbutton', { name: /Interest/ });
    await user.clear(interest);
    await user.type(interest, '10');
    expect(screen.getByText(/₦66,000.00 to repay: ₦11,000.00 a month/)).toBeInTheDocument();
    expect(screen.getByText(/more than can be deducted/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Approve' })).toBeDisabled();

    const months = screen.getByRole('spinbutton', { name: 'Months' });
    await user.clear(months);
    await user.type(months, '8');
    await user.click(screen.getByRole('button', { name: 'Approve' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/loans/2/approve', expect.objectContaining({ interestRate: 10, months: 8, comment: null }));
  }, 20000);

  it('lists loans being repaid with a running total', async () => {
    const user = userEvent.setup();
    renderIt(<LoansPage />);
    await user.click(await screen.findByRole('tab', { name: /Being repaid \(1\)/ }));
    expect(screen.getByText(/1 loan being repaid: ₦120,000.00 outstanding, about ₦20,000.00 a month/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Record payment' })).toBeInTheDocument();
  });
});
