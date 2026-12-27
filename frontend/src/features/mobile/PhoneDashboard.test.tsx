import { fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { DashboardHome } from '../dashboard/DashboardHome';
import { useAuth } from '../../app/AuthContext';
import { authValue, mockScreen } from './testUtils';

vi.mock('../../app/AuthContext', () => ({ useAuth: vi.fn() }));
vi.mock('./MobileHome', () => ({
  MobileHome: ({ onShowFullDashboard }: { onShowFullDashboard: () => void }) => (
    <button type="button" onClick={onShowFullDashboard}>Phone home</button>
  ),
}));
vi.mock('../dashboard/PendingActionsCard', () => ({ PendingActionsCard: () => null }));
vi.mock('../dashboard/AcademicStaffDashboard', () => ({ AcademicStaffDashboard: () => <div>Academic Dashboard</div> }));

describe('DashboardHome on phones', () => {
  beforeEach(() => {
    vi.mocked(useAuth).mockReturnValue(authValue(['ACADEMIC_STAFF']) as never);
    sessionStorage.clear();
  });

  it('shows the phone home on a phone, and the full dashboard when asked', () => {
    mockScreen(true);
    render(<DashboardHome />);
    expect(screen.queryByText('Academic Dashboard')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Phone home' }));
    expect(screen.getByText('Academic Dashboard')).toBeInTheDocument();
  });

  it('keeps the desktop dashboard on wider screens', () => {
    mockScreen(false);
    render(<DashboardHome />);
    expect(screen.getByText('Academic Dashboard')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Phone home' })).not.toBeInTheDocument();
  });
});
