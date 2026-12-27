import type { ReactNode } from 'react';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeAll, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { ConfirmProvider } from '../../components/ConfirmDialog';
import { MyVisitorsPage } from './MyVisitorsPage';
import { VisitorDeskPage } from './VisitorDeskPage';
import { localIsoDate, type OnSite, type Visit } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const today = localIsoDate();

beforeAll(() => {
  URL.createObjectURL = vi.fn(() => 'blob:x');
  URL.revokeObjectURL = vi.fn();
});

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

function visit(over: Partial<Visit> = {}): Visit {
  return {
    id: 40, visitCode: 'V-7K3Q', visitorName: 'Chidi Eze', visitorPhone: '08031234567', organisation: 'Acme Ltd',
    purpose: 'Project meeting', hostUserId: 5, hostName: 'Ada Obi', building: 'Senate Building', office: 'Room 12',
    visitDate: today, endDate: today, expectedTime: '11:00:00', vehiclePlate: null, walkIn: false, status: 'SCHEDULED',
    registeredBy: 'Ada Obi', createdAt: `${today}T08:00:00Z`, stage: 'EXPECTED', entries: [], deniedMatches: [],
    ...over,
  };
}

function blobText(blob: Blob): Promise<string> {
  return new Promise((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.readAsText(blob);
  });
}

function renderPage(page: ReactNode) {
  return render(<ConfirmProvider><MemoryRouter>{page}</MemoryRouter></ConfirmProvider>);
}

describe('MyVisitorsPage', () => {
  it('registers a visitor for a date range and shows the visit code', async () => {
    mockedGet.mockImplementation((url: string) =>
      url === '/api/visitors/mine' ? Promise.resolve({ data: [] }) : Promise.resolve({ data: new Blob() }),
    );
    mockedPost.mockResolvedValue({ data: visit({ endDate: '2099-01-03' }) });
    renderPage(<MyVisitorsPage />);

    expect(await screen.findByText('No visitors expected')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Register a visitor' }));
    const dialog = screen.getByRole('dialog');
    const save = within(dialog).getByRole('button', { name: 'Register visitor' });
    expect(save).toBeDisabled();

    await userEvent.type(within(dialog).getByLabelText(/Visitor's full name/), 'Chidi Eze');
    await userEvent.type(within(dialog).getByLabelText(/Purpose of visit/), 'Project meeting');
    await userEvent.type(within(dialog).getByLabelText(/^Building/), 'Senate Building');
    await userEvent.click(within(dialog).getByLabelText('Repeat visits over several days'));
    await userEvent.click(save);

    const [url, body] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/visitors/mine');
    expect(body).toMatchObject({ visitorName: 'Chidi Eze', building: 'Senate Building', visitDate: today, endDate: today });
    expect(await screen.findByText(/Their visit code is V-7K3Q/)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Share the visit code' })).toBeInTheDocument();
  });

  it('lets the host confirm a walk-in waiting at reception', async () => {
    mockedGet.mockResolvedValue({ data: [visit({ walkIn: true, status: 'AWAITING_HOST', stage: 'AWAITING_HOST' })] });
    mockedPost.mockResolvedValue({ data: {} });
    renderPage(<MyVisitorsPage />);

    expect(await screen.findByText(/is at reception, Senate Building, to see you/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Let them in' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/visitors/mine/40/confirm');
    expect(await screen.findByText('Reception can now let Chidi Eze in.')).toBeInTheDocument();
  });
});

describe('VisitorDeskPage', () => {
  function desk(today: Visit[], extra: Record<string, unknown> = {}) {
    mockedGet.mockImplementation((url: string) => {
      if (url === '/api/visitors/desk/today') return Promise.resolve({ data: today });
      if (url === '/api/visitors/desk/settings') return Promise.resolve({ data: { closingTime: '18:00', retentionMonths: 12 } });
      if (url in extra) return Promise.resolve({ data: extra[url] });
      return Promise.resolve({ data: [] });
    });
  }

  it('searches with the query in the request body, never the URL', async () => {
    desk([visit()]);
    mockedPost.mockResolvedValue({ data: [visit()] });
    renderPage(<VisitorDeskPage />);

    await screen.findByRole('heading', { name: 'Chidi Eze' });
    await userEvent.type(screen.getByLabelText('Search by name, visit code or phone'), '0803 123{Enter}');

    expect(mockedPost).toHaveBeenCalledWith('/api/visitors/desk/search', { query: '0803 123' });
    expect(mockedGet.mock.calls.every(([url]) => !String(url).includes('0803'))).toBe(true);
    expect(await screen.findByText('1 found')).toBeInTheDocument();
  });

  it('checks a visitor in with the ID shown and tells the desk the badge number', async () => {
    desk([visit()]);
    const checkedIn = visit({
      stage: 'ON_SITE',
      entries: [{
        id: 80, checkedInAt: new Date().toISOString(), checkedOutAt: null, idType: 'PASSPORT', badgeNumber: 'V-7K3Q-1',
        hasPhoto: false, checkedInBy: 'Femi', checkedOutBy: null, deniedOverrideReason: null, overstay: false,
      }],
    });
    mockedPost.mockResolvedValue({ data: checkedIn });
    renderPage(<VisitorDeskPage />);

    await userEvent.click(await screen.findByRole('button', { name: 'Check in' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Check in' }));

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/visitors/desk/visits/40/check-in');
    const details = JSON.parse(await blobText((form as FormData).get('details') as Blob));
    expect(details).toMatchObject({ idType: 'NATIONAL_ID', badgeNumber: null, overrideDenied: false });
    expect(await screen.findByText(/checked in with badge V-7K3Q-1. Ada Obi has been told/)).toBeInTheDocument();
  });

  it('warns about a denied visitor and needs security clearance with a reason', async () => {
    desk([visit({ deniedMatches: [{ id: 3, fullName: 'Chidi Eze', reason: 'Threatened staff' }] })]);
    renderPage(<VisitorDeskPage />);

    expect(await screen.findByText(/On the denied-entry list: Threatened staff/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Check in' }));
    const dialog = screen.getByRole('dialog');
    const go = within(dialog).getByRole('button', { name: 'Check in' });
    expect(go).toBeDisabled();
    await userEvent.click(within(dialog).getByLabelText('Security has cleared this visitor'));
    expect(go).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText(/Who cleared it and why/), 'CSO cleared');
    expect(go).toBeEnabled();
  });

  it('does not offer check-in for a walk-in still waiting for the host', async () => {
    desk([visit({ walkIn: true, status: 'AWAITING_HOST', stage: 'AWAITING_HOST' })]);
    renderPage(<VisitorDeskPage />);

    expect(await screen.findByText('Waiting for host')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Check in' })).not.toBeInTheDocument();
  });

  it('highlights visitors still on site after closing time', async () => {
    const row: OnSite = {
      visit: visit({ stage: 'ON_SITE' }),
      entry: {
        id: 80, checkedInAt: `${today}T08:00:00Z`, checkedOutAt: null, idType: 'NONE', badgeNumber: 'B-1', hasPhoto: false,
        checkedInBy: 'Femi', checkedOutBy: null, deniedOverrideReason: null, overstay: true,
      },
    };
    desk([], { '/api/visitors/desk/on-site': [row] });
    renderPage(<VisitorDeskPage />);

    await userEvent.click(screen.getByRole('tab', { name: 'On site now' }));
    expect(await screen.findByText('1 visitor is still on site after closing time.')).toBeInTheDocument();
    expect(screen.getByText('Overstay')).toBeInTheDocument();
  });
});
