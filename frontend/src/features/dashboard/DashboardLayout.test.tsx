import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { DashboardLayout } from './DashboardLayout';
import { useAuth } from '../../app/AuthContext';
import { httpClient } from '../../app/httpClient';

vi.mock('../../app/AuthContext', () => ({ useAuth: vi.fn() }));
vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), defaults: { baseURL: '' } },
}));
vi.mock('../../components/NotificationBell', () => ({ NotificationBell: () => null }));

const mockedUseAuth = useAuth as unknown as Mock;

function signIn(roles: string[], permissions: string[], hrStepUpExpiresAt: string | null = null) {
  mockedUseAuth.mockReturnValue({
    user: { id: 1, username: 'ada', email: 'ada@uni.test', firstName: 'Ada', lastName: 'Obi', roles, permissions, totpEnabled: true, hrStepUpExpiresAt },
    hasRole: (r: string) => roles.includes(r),
    hasPermission: (p: string) => permissions.includes(p),
    logout: vi.fn(),
    refreshUser: vi.fn(),
  });
}

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={<DashboardLayout />}>
          <Route path="*" element={<div>page body</div>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  );
}

describe('DashboardLayout', () => {
  beforeEach(() => {
    window.localStorage.clear();
    (httpClient.get as Mock).mockResolvedValue({ data: {} });
  });

  it('groups the menu, marks the current page and names it in the breadcrumb', () => {
    // A desktop-width screen, where the breadcrumb also names the menu section.
    window.matchMedia = vi.fn().mockImplementation((query: string) => ({
      matches: true, media: query, onchange: null, addListener: vi.fn(), removeListener: vi.fn(),
      addEventListener: vi.fn(), removeEventListener: vi.fn(), dispatchEvent: vi.fn(),
    }));
    signIn(['FINANCE_OFFICER'], ['PAYROLL_MANAGE']);
    renderAt('/loans');

    const nav = screen.getByRole('navigation', { name: 'Main' });
    expect(nav).toHaveTextContent('Pay & benefits');
    expect(nav).toHaveTextContent('Finance');
    expect(screen.getAllByRole('link', { name: 'Staff loans' })[0]).toHaveAttribute('aria-current', 'page');
    expect(screen.getByRole('navigation', { name: 'Breadcrumb' })).toHaveTextContent('Finance/Staff loans');
    // Finance staff do not see the HR-only or admin-only entries.
    expect(nav).not.toHaveTextContent('Branding');
    expect(nav).not.toHaveTextContent('HR portal');
  });

  it('folds a section away and remembers it', async () => {
    signIn(['ACADEMIC_STAFF'], []);
    renderAt('/dashboard');

    const toggle = screen.getByRole('button', { name: /Requests/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    await userEvent.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(JSON.parse(window.localStorage.getItem('uniservice.nav.closed')!)).toContain('Requests');
  });

  it('shows only HR sections while the HR portal is open', () => {
    signIn(['HR_ADMIN'], ['STAFF_READ', 'HR_PORTAL_ACCESS'], new Date(Date.now() + 600000).toISOString());
    renderAt('/staff');

    const nav = screen.getByRole('navigation', { name: 'Main' });
    expect(nav).toHaveTextContent('People');
    expect(nav).not.toHaveTextContent('My payslips');
    expect(screen.getByRole('button', { name: 'Exit' })).toBeInTheDocument();
  });
});
