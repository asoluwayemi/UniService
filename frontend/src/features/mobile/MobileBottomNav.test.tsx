import { fireEvent, render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MobileBottomNav } from './MobileBottomNav';
import { httpClient } from '../../app/httpClient';
import { mockScreen } from './testUtils';

vi.mock('../../app/httpClient', () => ({ httpClient: { get: vi.fn(), post: vi.fn() } }));

function Where() {
  return <div data-testid="where">{useLocation().pathname}</div>;
}

function renderNav(path: string, onMore = vi.fn()) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="*" element={<><Where /><MobileBottomNav onMore={onMore} /></>} />
      </Routes>
    </MemoryRouter>,
  );
  return onMore;
}

describe('MobileBottomNav', () => {
  beforeEach(() => {
    vi.mocked(httpClient.get).mockReset();
    vi.mocked(httpClient.get).mockResolvedValue({ data: { count: 4 } });
  });

  it('is not drawn on tablets and desktops', () => {
    mockScreen(false);
    renderNav('/dashboard');
    expect(screen.queryByRole('navigation', { name: 'Quick navigation' })).not.toBeInTheDocument();
    expect(httpClient.get).not.toHaveBeenCalled();
  });

  it('shows Home, Leave, Payslips, Notifications and More on phones', () => {
    mockScreen(true);
    renderNav('/dashboard');
    const nav = screen.getByRole('navigation', { name: 'Quick navigation' });
    const labels = within(nav).getAllByRole('button').map((b) => b.textContent);
    expect(labels).toEqual(['Home', 'Leave', 'Payslips', expect.stringContaining('Notifications'), 'More']);
  });

  it('marks the tab of the page that is open', () => {
    mockScreen(true);
    renderNav('/leave/calendar');
    expect(screen.getByRole('button', { name: 'Leave' })).toHaveClass('Mui-selected');
    expect(screen.getByRole('button', { name: 'Home' })).not.toHaveClass('Mui-selected');
  });

  it('goes to the page of the tab that is tapped', () => {
    mockScreen(true);
    renderNav('/dashboard');
    fireEvent.click(screen.getByRole('button', { name: 'Payslips' }));
    expect(screen.getByTestId('where')).toHaveTextContent('/my-payslips');
    fireEvent.click(screen.getByRole('button', { name: /Notifications/ }));
    expect(screen.getByTestId('where')).toHaveTextContent('/notifications');
  });

  it('"More" opens the full menu instead of navigating', () => {
    mockScreen(true);
    const onMore = renderNav('/my-payslips');
    fireEvent.click(screen.getByRole('button', { name: 'More' }));
    expect(onMore).toHaveBeenCalled();
    expect(screen.getByTestId('where')).toHaveTextContent('/my-payslips');
  });

  it('shows the unread notification count', async () => {
    mockScreen(true);
    renderNav('/dashboard');
    expect(await screen.findByText('4')).toBeInTheDocument();
    expect(httpClient.get).toHaveBeenCalledWith('/api/notifications/unread-count');
  });
});
