import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MobileHome } from './MobileHome';
import { useAuth } from '../../app/AuthContext';
import { httpClient } from '../../app/httpClient';
import { __setInstallPromptForTest, type BeforeInstallPromptEvent } from '../../app/pwa';
import { authValue, mockScreen } from './testUtils';

vi.mock('../../app/AuthContext', () => ({ useAuth: vi.fn() }));
vi.mock('../../app/httpClient', () => ({ httpClient: { get: vi.fn(), post: vi.fn() } }));

const get = vi.mocked(httpClient.get);

const DATA: Record<string, unknown> = {
  '/api/payroll/payslips/mine': [
    { id: 42, period: '2027-01', net: 112000, lines: [], staffName: 'Ada Obi', staffNumber: 'S-1' },
    { id: 41, period: '2026-12', net: 100000, lines: [], staffName: 'Ada Obi', staffNumber: 'S-1' },
  ],
  '/api/leave-requests/balance': { gradeLevel: 10, annualEntitlementDays: 30, usedDaysThisYear: 18, remainingDaysThisYear: 12 },
  '/api/id-cards/mine': { cards: [{ id: 1, status: 'ACTIVE', expiresOn: '2029-05-31' }], requests: [], hasPhoto: false },
  '/api/notifications/unread-count': { count: 3 },
  '/api/dashboard/actions': [
    { category: 'Appraisal', title: 'Complete your self-assessment', detail: null, link: '/my-appraisal', dueDate: '2027-02-01', overdue: false, count: 1 },
  ],
};

function Where() {
  const l = useLocation();
  return <div data-testid="where">{l.pathname + l.search}</div>;
}

function renderHome(onShowFullDashboard?: () => void) {
  return render(
    <MemoryRouter initialEntries={['/dashboard']}>
      <Routes>
        <Route path="/dashboard" element={<MobileHome onShowFullDashboard={onShowFullDashboard} />} />
        <Route path="*" element={<Where />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('MobileHome', () => {
  beforeEach(() => {
    mockScreen(true);
    vi.mocked(useAuth).mockReturnValue(authValue(['ACADEMIC_STAFF']) as never);
    get.mockReset();
    get.mockImplementation((url: string) =>
      url in DATA ? Promise.resolve({ data: DATA[url] }) : Promise.reject(new Error(`unexpected ${url}`)),
    );
    localStorage.clear();
  });

  afterEach(() => {
    __setInstallPromptForTest(null);
  });

  it('shows the latest payslip, leave balance, ID card and unread notifications as tiles', async () => {
    renderHome();

    expect(screen.getByText(/Ada/)).toBeInTheDocument();
    const payslip = screen.getByRole('button', { name: 'Latest payslip' });
    await waitFor(() => expect(within(payslip).getByText('112,000.00')).toBeInTheDocument());
    expect(within(payslip).getByText(/January 2027/)).toBeInTheDocument();

    expect(await screen.findByText('12 days')).toBeInTheDocument();
    expect(screen.getByText('left of 30 this year')).toBeInTheDocument();
    expect(screen.getByText('Valid')).toBeInTheDocument();
    expect(within(screen.getByRole('button', { name: 'Notifications' })).getByText('unread')).toBeInTheDocument();
    expect(await screen.findByText('Complete your self-assessment')).toBeInTheDocument();
  });

  it('links to the self-service pages, with My teaching only for academic staff', async () => {
    const { unmount } = renderHome();
    const links = screen.getByRole('list', { name: 'My self-service' });
    for (const name of ['My profile', 'My retirement & pension', 'My HR requests', 'My teaching']) {
      expect(within(links).getByText(name)).toBeInTheDocument();
    }
    unmount();

    vi.mocked(useAuth).mockReturnValue(authValue(['NON_ACADEMIC_STAFF']) as never);
    renderHome();
    expect(within(screen.getByRole('list', { name: 'My self-service' })).queryByText('My teaching')).not.toBeInTheDocument();
  });

  it('"Apply for leave" opens the leave form', async () => {
    renderHome();
    fireEvent.click(screen.getByRole('button', { name: 'Apply for leave' }));
    expect(screen.getByTestId('where')).toHaveTextContent('/leave?apply=1');
  });

  it('tapping a tile opens its page', () => {
    renderHome();
    fireEvent.click(screen.getByRole('button', { name: 'My ID card' }));
    expect(screen.getByTestId('where')).toHaveTextContent('/my-id-card');
  });

  it('downloads the latest payslip as a PDF', async () => {
    const createObjectURL = vi.fn(() => 'blob:payslip');
    Object.assign(URL, { createObjectURL, revokeObjectURL: vi.fn() });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    get.mockImplementation((url: string) =>
      url === '/api/payroll/payslips/42/pdf'
        ? Promise.resolve({ data: new Blob(['%PDF']) })
        : url in DATA ? Promise.resolve({ data: DATA[url] }) : Promise.reject(new Error(url)),
    );
    renderHome();

    fireEvent.click(await screen.findByRole('button', { name: 'Download' }));

    await waitFor(() => expect(click).toHaveBeenCalled());
    expect(get).toHaveBeenCalledWith('/api/payroll/payslips/42/pdf', { responseType: 'blob' });
    click.mockRestore();
  });

  it('says so when there is no payslip yet and hides the download', async () => {
    get.mockImplementation((url: string) =>
      url === '/api/payroll/payslips/mine' ? Promise.resolve({ data: [] }) : url in DATA ? Promise.resolve({ data: DATA[url] }) : Promise.reject(new Error(url)),
    );
    renderHome();
    expect(await screen.findByText('None issued yet')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Download' })).not.toBeInTheDocument();
  });

  it('offers to install the app when the browser can, and remembers "Not now"', async () => {
    const prompt = vi.fn(() => Promise.resolve());
    __setInstallPromptForTest({ prompt, userChoice: Promise.resolve({ outcome: 'accepted' }) } as unknown as BeforeInstallPromptEvent);
    renderHome();

    fireEvent.click(screen.getByRole('button', { name: 'Install app' }));
    await waitFor(() => expect(prompt).toHaveBeenCalled());

    __setInstallPromptForTest({ prompt, userChoice: Promise.resolve({ outcome: 'accepted' }) } as unknown as BeforeInstallPromptEvent);
    fireEvent.click(await screen.findByRole('button', { name: 'Not now' }));
    expect(screen.queryByRole('button', { name: 'Install app' })).not.toBeInTheDocument();
    expect(localStorage.getItem('uniservice:install-hint-dismissed')).toBe('1');
  });

  it('shows no install hint where the browser cannot install apps', () => {
    renderHome();
    expect(screen.queryByRole('button', { name: 'Install app' })).not.toBeInTheDocument();
  });

  it('can switch to the full dashboard', () => {
    const onFull = vi.fn();
    renderHome(onFull);
    fireEvent.click(screen.getByRole('button', { name: 'Show the full dashboard' }));
    expect(onFull).toHaveBeenCalled();
  });
});
