import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyChangeRequestsCard } from './MyChangeRequestsCard';
import { ProfileChangesPage } from './ProfileChangesPage';
import type { ChangeRequest } from './types';
import type { StaffProfile } from '../staff/types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const profile = {
  id: 10, firstName: 'Jane', lastName: 'Doe', bankName: 'First Bank', bankAccountName: 'Jane Doe',
  bankAccountNumber: '1234567890', dateOfBirth: '1980-03-04', gender: 'FEMALE',
} as unknown as StaffProfile;

function request(overrides: Partial<ChangeRequest>): ChangeRequest {
  return {
    id: 50, staffProfileId: 10, staffName: 'Jane Doe', staffNumber: 'CM/PF.1001', requestedByUsername: 'jdoe',
    changeType: 'BANK_DETAILS', changeLabel: 'Bank details',
    requestedValues: { bankName: 'Access Bank', bankAccountName: 'Jane Doe', bankAccountNumber: '0987654321' },
    currentValues: { bankName: 'First Bank', bankAccountName: 'Jane Doe', bankAccountNumber: '1234567890' },
    previousValues: null, reason: 'New salary account', status: 'PENDING', reviewedBy: null, reviewedAt: null,
    reviewComment: null, createdAt: '2026-06-01T09:00:00Z', ...overrides,
  };
}

describe('MyChangeRequestsCard', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  it('sends a bank details change pre-filled from the record', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    mockedPost.mockResolvedValueOnce({ data: request({}) });
    render(<MyChangeRequestsCard profile={profile} />);

    await userEvent.click(await screen.findByRole('button', { name: /request a change/i }));
    const number = screen.getByLabelText(/new account number/i);
    expect(number).toHaveValue('1234567890');
    await userEvent.clear(number);
    await userEvent.type(number, '0987654321');
    await userEvent.type(screen.getByLabelText(/reason for the change/i), 'New salary account');
    await userEvent.click(screen.getByRole('button', { name: /send to hr/i }));

    expect(mockedPost).toHaveBeenCalledWith('/api/profile-changes', {
      changeType: 'BANK_DETAILS',
      values: { bankName: 'First Bank', bankAccountName: 'Jane Doe', bankAccountNumber: '0987654321' },
      reason: 'New salary account',
    });
  }, 15000);

  it('lists requests with HR comments and lets a pending one be withdrawn', async () => {
    mockedGet.mockResolvedValue({ data: [
      request({}),
      request({ id: 51, changeType: 'GENDER', changeLabel: 'Gender', requestedValues: { gender: 'OTHER' }, status: 'REJECTED', reviewComment: 'Attach the affidavit' }),
    ] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MyChangeRequestsCard profile={profile} />);

    expect(await screen.findByText('HR: Attach the affidavit')).toBeInTheDocument();
    expect(screen.getByText(/Account number: 0987654321/)).toBeInTheDocument();
    const withdrawButtons = screen.getAllByRole('button', { name: 'Withdraw' });
    expect(withdrawButtons).toHaveLength(1);
    await userEvent.click(withdrawButtons[0]);
    expect(mockedPost).toHaveBeenCalledWith('/api/profile-changes/50/withdraw');
  });
});

describe('ProfileChangesPage', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  function renderPage() {
    return render(<MemoryRouter><ProfileChangesPage /></MemoryRouter>);
  }

  it('shows the record and the requested values side by side, and approves', async () => {
    mockedGet.mockResolvedValue({ data: [request({})] });
    mockedPost.mockResolvedValueOnce({ data: {} });
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: 'Review' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText('1234567890')).toBeInTheDocument();
    expect(within(dialog).getByText('0987654321')).toBeInTheDocument();
    expect(within(dialog).getByText(/redirected salaries are a common fraud/i)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: /approve and update record/i }));

    expect(mockedPost).toHaveBeenCalledWith('/api/profile-changes/50/approve', { comment: null });
  });

  it('needs a comment to reject, and shows the server refusal for an own-record review', async () => {
    mockedGet.mockResolvedValue({ data: [request({})] });
    mockedPost.mockRejectedValueOnce({ response: { status: 403, data: { message: 'Someone else in HR must review a change to your own record.' } } });
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: 'Review' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(within(dialog).getByText(/say why it is rejected/i)).toBeInTheDocument();
    expect(mockedPost).not.toHaveBeenCalled();

    await userEvent.type(within(dialog).getByLabelText(/comment/i), 'Wrong account name');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(await within(dialog).findByText(/someone else in hr must review/i)).toBeInTheDocument();
  });
});
