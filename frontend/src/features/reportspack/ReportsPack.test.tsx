import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { ReportsPackPage } from './ReportsPackPage';
import type { PackOptions } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;

const options: PackOptions = {
  today: '2026-12-27',
  defaultSession: '2026/2027',
  sessions: [
    { name: '2026/2027', startDate: '2026-10-01', endDate: '2027-09-30' },
    { name: '2025/2026', startDate: '2025-10-01', endDate: '2026-09-30' },
  ],
  reports: [
    { slug: 'nominal-roll', title: 'Nominal roll' },
    { slug: 'movements', title: 'Staff movements during the year' },
  ],
};

function respond(download: (url: string, config: { params: Record<string, string> }) => unknown) {
  mockedGet.mockImplementation((url: string, config: { params: Record<string, string> }) => {
    if (url === '/api/reports-pack/options') return Promise.resolve({ data: options });
    return download(url, config);
  });
}

beforeEach(() => {
  mockedGet.mockReset();
  URL.createObjectURL = vi.fn(() => 'blob:report');
  URL.revokeObjectURL = vi.fn();
  vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
});

describe('ReportsPackPage', () => {
  it('lists each report with spreadsheet and PDF downloads for the chosen date and session', async () => {
    respond(() => Promise.resolve({ data: new Blob(['%PDF-']) }));
    render(<MemoryRouter><ReportsPackPage /></MemoryRouter>);

    const roll = await screen.findByRole('region', { name: 'Nominal roll' });
    expect(within(roll).getByText(/Every serving staff member/)).toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Staff movements during the year' })).toBeInTheDocument();
    expect(screen.getByLabelText('As at')).toHaveValue('2026-12-27');

    fireEvent.change(screen.getByLabelText('As at'), { target: { value: '2026-12-15' } });
    await userEvent.click(screen.getByRole('combobox', { name: 'Session' }));
    await userEvent.click(await screen.findByRole('option', { name: '2025/2026' }));

    await userEvent.click(within(roll).getByRole('button', { name: 'PDF' }));
    expect(await screen.findByText('Nominal roll downloaded.')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/reports-pack/nominal-roll', expect.objectContaining({
      params: { format: 'pdf', asAt: '2026-12-15', session: '2025/2026' },
      responseType: 'blob',
    }));

    await userEvent.click(within(roll).getByRole('button', { name: 'Excel (CSV)' }));
    await waitFor(() => expect(mockedGet).toHaveBeenCalledWith('/api/reports-pack/nominal-roll',
      expect.objectContaining({ params: { format: 'csv', asAt: '2026-12-15', session: '2025/2026' } })));
  }, 20000);

  it('shows the server message when a download fails', async () => {
    const body = new Blob([JSON.stringify({ message: 'The report took longer than 120 seconds and was stopped.' })]);
    respond(() => Promise.reject({ response: { status: 503, data: body } }));
    render(<MemoryRouter><ReportsPackPage /></MemoryRouter>);

    const movements = await screen.findByRole('region', { name: 'Staff movements during the year' });
    await userEvent.click(within(movements).getByRole('button', { name: 'PDF' }));
    expect(await screen.findByText(/took longer than 120 seconds/)).toBeInTheDocument();
  });

  it('refuses a future date', async () => {
    respond(() => Promise.resolve({ data: new Blob(['x']) }));
    render(<MemoryRouter><ReportsPackPage /></MemoryRouter>);

    const roll = await screen.findByRole('region', { name: 'Nominal roll' });
    fireEvent.change(screen.getByLabelText('As at'), { target: { value: '2027-01-05' } });
    expect(screen.getByText('The date cannot be in the future.')).toBeInTheDocument();
    expect(within(roll).getByRole('button', { name: 'PDF' })).toBeDisabled();
  });

  it('says so when the pack cannot be loaded', async () => {
    mockedGet.mockRejectedValue({ response: { data: { message: 'Verify your identity first.' } } });
    render(<MemoryRouter><ReportsPackPage /></MemoryRouter>);
    expect(await screen.findByText('Verify your identity first.')).toBeInTheDocument();
  });
});
