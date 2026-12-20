import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import { TenureCard } from './TenureCard';
import { TenurePage } from './TenurePage';
import type { TenureOverview, TenureRow, TenureSummary } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));
vi.mock('../../app/AuthContext', () => ({
  useAuth: vi.fn(),
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

function row(overrides: Partial<TenureRow>): TenureRow {
  return {
    staffProfileId: 9, staffName: 'Bola Ade', staffNumber: 'S-9', designation: 'Lecturer II', orgUnitName: 'Physics',
    dueDate: '2026-01-01', basis: 'Recorded', daysLeft: -151, overdue: true, estimated: false, exitCaseOpen: false,
    ...overrides,
  };
}

const overview: TenureOverview = {
  horizonMonths: 12,
  probation: [row({})],
  contracts: [],
  retirements: [row({ staffProfileId: 8, staffName: 'Chidi Eze', dueDate: '2026-09-01', basis: 'Age 65', daysLeft: 92, overdue: false, exitCaseOpen: true })],
};

const summary: TenureSummary = {
  staffProfileId: 9, employmentType: 'FULL_TIME', dateOfHire: '2024-01-01', serviceStartDate: '2024-01-01',
  probationEndDate: '2026-01-01', probationEstimated: false, confirmedOn: null, contractEndDate: null,
  retirementDate: '2057-01-01', retirementBasis: 'Age 65', events: [],
};

function auth(permissions: string[]) {
  (useAuth as Mock).mockReturnValue({ hasPermission: (p: string) => permissions.includes(p) });
}

describe('TenurePage', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  it('lists overdue probations with confirm, and confirms from the probation end date', async () => {
    auth(['STAFF_READ', 'STAFF_WRITE']);
    mockedGet.mockResolvedValue({ data: overview });
    mockedPost.mockResolvedValueOnce({ data: { ...summary, confirmedOn: '2026-01-01' } });
    render(<MemoryRouter><TenurePage /></MemoryRouter>);

    expect(await screen.findByText('Bola Ade')).toBeInTheDocument();
    expect(screen.getByText(/Overdue, 5 months ago/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Confirm' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByLabelText(/confirmed with effect from/i)).toHaveValue('2026-01-01');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Confirm appointment' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/tenure/staff/9/confirm', { effectiveDate: '2026-01-01', comment: null });
    expect(await screen.findByText('Saved for Bola Ade.')).toBeInTheDocument();
  });

  it('shows retirements with their rule and exit status, without decision buttons for read-only HR', async () => {
    auth(['STAFF_READ']);
    mockedGet.mockResolvedValue({ data: overview });
    render(<MemoryRouter><TenurePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: /retirements \(1\)/i }));
    expect(screen.getByText('Chidi Eze')).toBeInTheDocument();
    expect(screen.getByText('Exit in progress')).toBeInTheDocument();
    expect(screen.getByText('in 3 months')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: /probation/i }));
    expect(screen.queryByRole('button', { name: 'Confirm' })).not.toBeInTheDocument();
  });

  it('needs a reason to extend probation', async () => {
    auth(['STAFF_READ', 'STAFF_WRITE']);
    mockedGet.mockResolvedValue({ data: overview });
    render(<MemoryRouter><TenurePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Extend' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Extend probation' }));
    expect(within(dialog).getByText('Choose a date.')).toBeInTheDocument();
    expect(mockedPost).not.toHaveBeenCalled();
  });
});

describe('TenureCard', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  it("shows the staff member's own dates and history, without actions", async () => {
    mockedGet.mockResolvedValue({ data: { ...summary, confirmedOn: '2026-01-05', events: [
      { id: 1, eventType: 'CONFIRMED', label: 'Appointment confirmed', previousDate: '2026-01-01', newDate: '2026-01-05',
        comment: 'Good reports', recordedBy: 'hr.officer', createdAt: '2026-01-05T09:00:00Z' },
      { id: 2, eventType: 'RETIREMENT_NOTICE', label: 'Retirement notice sent', previousDate: null, newDate: '2057-01-01',
        comment: null, recordedBy: 'system', createdAt: '2026-01-06T09:00:00Z' },
    ] } });
    render(<TenureCard />);

    expect(await screen.findByText('Confirmed 2026-01-05')).toBeInTheDocument();
    expect(screen.getByText('2057-01-01')).toBeInTheDocument();
    expect(screen.getByText('Appointment confirmed')).toBeInTheDocument();
    expect(screen.queryByText('Retirement notice sent')).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/tenure/mine');
  });

  it('offers renewal for contract staff and hides retirement', async () => {
    mockedGet.mockResolvedValue({ data: { ...summary, employmentType: 'CONTRACT', contractEndDate: '2026-07-31', retirementDate: null, retirementBasis: null } });
    render(<TenureCard staffProfileId={9} staffName="Bola Ade" canDecide />);

    expect(await screen.findByText('2026-07-31')).toBeInTheDocument();
    expect(screen.queryByText('Retirement date')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Renew contract' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /confirm appointment/i })).not.toBeInTheDocument();
  });
});
