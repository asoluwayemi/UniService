import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyUnionPage } from './MyUnionPage';
import { UnionsPage } from './UnionsPage';
import { duesFor, type MyUnion, type Remittance, type StaffUnion, type UnionMembership } from './types';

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

afterEach(() => vi.restoreAllMocks());

function serve(routes: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) =>
    url in routes ? Promise.resolve({ data: routes[url] }) : Promise.reject(new Error(`unexpected GET ${url}`)),
  );
}

const asuu: StaffUnion = {
  id: 1, code: 'ASUU', name: 'Academic Staff Union of Universities', categories: ['ACADEMIC'], remittanceDetails: 'First Bank 123',
  active: true, members: 1,
  currentRate: { id: 7, calcMode: 'PERCENT_OF_BASIC', rate: 1, effectiveFrom: '2026-01', note: null, description: '1% of basic', createdBy: 'system', createdAt: null, removable: false },
  rates: [{ id: 7, calcMode: 'PERCENT_OF_BASIC', rate: 1, effectiveFrom: '2026-01', note: null, description: '1% of basic', createdBy: 'system', createdAt: null, removable: false }],
};

const member: UnionMembership = {
  id: 5, unionId: 1, unionCode: 'ASUU', unionName: asuu.name, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1',
  category: 'ACADEMIC', joinDate: '2027-01-15', exitDate: null, exitReason: null, note: null, current: true, monthlyDues: 1000,
  rateDescription: '1% of basic', manualDeductionWarning: null,
};

describe('duesFor', () => {
  it('matches the server rounding', () => {
    expect(duesFor('PERCENT_OF_BASIC', 1.5, 123456.78)).toBe(1851.85);
    expect(duesFor('FIXED', 2500, 999999)).toBe(2500);
  });
});

describe('MyUnionPage', () => {
  it('shows the current membership and dues history', async () => {
    const data: MyUnion = {
      category: 'ACADEMIC', current: member, history: [member],
      deductions: [{ id: 1, period: '2027-02', unionCode: 'ASUU', amount: 1000, basic: 100000, rateDescription: '1% of basic' }],
      totalPaid: 1000, canJoin: [],
    };
    serve({ '/api/unions/mine': data });
    render(<MemoryRouter><MyUnionPage /></MemoryRouter>);

    expect(await screen.findByText(/ASUU · Academic Staff Union/)).toBeInTheDocument();
    const table = screen.getByRole('table', { name: 'Dues history' });
    expect(within(table).getByText('Feb 2027')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Leave union' })).toBeInTheDocument();
  });

  it('lets a non-member join a union open to their category', async () => {
    serve({
      '/api/unions/mine': { category: 'ACADEMIC', current: null, history: [], deductions: [], totalPaid: 0,
        canJoin: [{ id: 1, code: 'ASUU', name: asuu.name, rateDescription: '1% of basic' }] },
    });
    mockedPost.mockResolvedValue({ data: member });
    render(<MemoryRouter><MyUnionPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Join ASUU' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/unions/mine/join', { unionId: 1 }));
    expect(await screen.findByText('You are now a member of ASUU.')).toBeInTheDocument();
  });
});

describe('UnionsPage', () => {
  it('lists members and flags hand-entered union deductions', async () => {
    serve({
      '/api/unions': [asuu],
      '/api/unions/members': [member, { ...member, id: 6, staffName: 'Bola Ade', staffNumber: 'UI/2', manualDeductionWarning: 'A standing deduction "ASUU check-off" already takes union dues.' }],
    });
    render(<MemoryRouter><UnionsPage /></MemoryRouter>);

    expect(await screen.findByRole('tab', { name: /Members \(2\) · 1 flagged/ })).toBeInTheDocument();
    expect(screen.getByText(/ASUU check-off/)).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Union members' })).toHaveTextContent('₦1,000.00');
  });

  it('shows the remittance per union with totals', async () => {
    const remittance: Remittance = {
      period: '2027-02', status: 'FINALIZED', members: 1, total: 1000,
      unions: [{ unionId: 1, code: 'ASUU', name: asuu.name, remittanceDetails: 'First Bank 123', members: 1, total: 1000,
        rows: [{ staffNumber: 'UI/1', staffName: 'Ada Obi', basic: 100000, rateDescription: '1% of basic', amount: 1000 }] }],
    };
    serve({ '/api/unions': [asuu], '/api/unions/members': [member], '/api/unions/remittance': remittance });
    render(<MemoryRouter><UnionsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: 'Remittance' }));

    const table = await screen.findByRole('table', { name: 'ASUU remittance' });
    expect(within(table).getByText('Ada Obi')).toBeInTheDocument();
    expect(within(table).getByText('1 members')).toBeInTheDocument();
    expect(screen.getByText('Pay to: First Bank 123')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Export CSV' })).toBeEnabled();
  });

  it('shows each union with its rate history', async () => {
    serve({ '/api/unions': [asuu], '/api/unions/members': [] });
    render(<MemoryRouter><UnionsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: /Unions \(1\)/ }));

    expect(screen.getByText('Current dues: 1% of basic')).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'ASUU rate history' })).toHaveTextContent('Jan 2026');
  });
});
