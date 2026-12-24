import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { HolidaysPage } from './HolidaysPage';
import { ManageHolidaysPage } from './ManageHolidaysPage';
import { UpcomingHolidaysCard } from './UpcomingHolidaysCard';
import type { FillResult, HolidayItem, ManagedHoliday } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedDelete = httpClient.delete as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedDelete.mockReset();
});

const year = new Date().getFullYear();

const christmas: ManagedHoliday = {
  id: 1, date: `${year}-12-25`, name: 'Christmas Day', type: 'PUBLIC_HOLIDAY', fixedDate: true, notes: null, units: [],
  appliesTo: 'Whole university',
};
const stocktaking: ManagedHoliday = {
  id: 2, date: `${year}-11-20`, name: 'Library stocktaking', type: 'UNIVERSITY_CLOSURE', fixedDate: false, notes: 'Annual count',
  units: [{ id: 12, name: 'Library' }], appliesTo: 'Library',
};

describe('HolidaysPage', () => {
  it("lists this year's holidays and moves between years", async () => {
    const items: HolidayItem[] = [
      { id: 2, date: `${year}-11-20`, name: 'Library stocktaking', type: 'UNIVERSITY_CLOSURE', appliesTo: 'Library' },
      { id: 1, date: `${year}-12-25`, name: 'Christmas Day', type: 'PUBLIC_HOLIDAY', appliesTo: 'Whole university' },
    ];
    mockedGet.mockResolvedValue({ data: items });
    render(<MemoryRouter><HolidaysPage /></MemoryRouter>);

    expect(await screen.findByText('Christmas Day')).toBeInTheDocument();
    expect(screen.getByText('University closure')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/holidays', { params: { year } });

    mockedGet.mockResolvedValue({ data: [] });
    await userEvent.click(screen.getByRole('button', { name: 'Next year' }));
    expect(await screen.findByText(`No holidays listed for ${year + 1} yet`)).toBeInTheDocument();
  });
});

describe('UpcomingHolidaysCard', () => {
  it('shows the next holidays, or says there are none', async () => {
    mockedGet.mockResolvedValue({ data: [{ id: 1, date: `${year}-12-25`, name: 'Christmas Day', type: 'PUBLIC_HOLIDAY', appliesTo: 'Whole university' }] });
    const { unmount } = render(<MemoryRouter><UpcomingHolidaysCard /></MemoryRouter>);
    expect(await screen.findByText('Christmas Day')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/holidays/upcoming');
    unmount();

    mockedGet.mockRejectedValue(new Error('offline'));
    render(<MemoryRouter><UpcomingHolidaysCard /></MemoryRouter>);
    expect(await screen.findByText('No holidays in the next 90 days.')).toBeInTheDocument();
  });
});

describe('ManageHolidaysPage', () => {
  function serve(list: ManagedHoliday[]) {
    mockedGet.mockImplementation((url: string) =>
      url === '/api/holidays/manage/units'
        ? Promise.resolve({ data: [{ id: 12, name: 'Library' }] })
        : Promise.resolve({ data: list }),
    );
  }

  it("adds Nigeria's fixed holidays and reports what was skipped", async () => {
    serve([]);
    render(<MemoryRouter><ManageHolidaysPage /></MemoryRouter>);
    expect(await screen.findByText(`Nothing listed for ${year}`)).toBeInTheDocument();

    const result: FillResult = { year, added: 5, skipped: ["New Year's Day (already listed)"], holidays: [christmas] };
    mockedPost.mockResolvedValue({ data: result });
    await userEvent.click(screen.getByRole('button', { name: /Add Nigeria’s fixed holidays/ }));

    expect(mockedPost).toHaveBeenCalledWith('/api/holidays/manage/nigeria-fixed', null, { params: { year } });
    expect(await screen.findByText(/5 days added/)).toBeInTheDocument();
    expect(screen.getByText(/New Year's Day \(already listed\)/)).toBeInTheDocument();
    expect(screen.getByText('Christmas Day')).toBeInTheDocument();
  });

  it("copies last year's list", async () => {
    serve([]);
    render(<MemoryRouter><ManageHolidaysPage /></MemoryRouter>);
    await screen.findByText(`Nothing listed for ${year}`);
    mockedPost.mockResolvedValue({ data: { year, added: 2, skipped: [], holidays: [stocktaking, christmas] } satisfies FillResult });

    await userEvent.click(screen.getByRole('button', { name: `Copy ${year - 1}’s list` }));

    expect(mockedPost).toHaveBeenCalledWith('/api/holidays/manage/copy-previous', null, { params: { year } });
    expect(await screen.findByText(/Copied from/)).toBeInTheDocument();
    expect(screen.getByText('Library stocktaking')).toBeInTheDocument();
  });

  it('adds a moveable holiday by hand', async () => {
    serve([christmas]);
    render(<MemoryRouter><ManageHolidaysPage /></MemoryRouter>);
    await screen.findByText('Christmas Day');
    const eid: ManagedHoliday = { id: 3, date: `${year}-03-20`, name: 'Eid-el-Fitr', type: 'PUBLIC_HOLIDAY', fixedDate: false,
      notes: null, units: [], appliesTo: 'Whole university' };
    mockedPost.mockResolvedValue({ data: eid });

    await userEvent.click(screen.getByRole('button', { name: 'Add day' }));
    const date = screen.getByLabelText(/Date/);
    await userEvent.clear(date);
    await userEvent.type(date, `${year}-03-20`);
    await userEvent.type(screen.getByLabelText(/Name/), 'Eid-el-Fitr');
    await userEvent.click(screen.getByRole('button', { name: 'Add' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/holidays/manage', {
      date: `${year}-03-20`, name: 'Eid-el-Fitr', type: 'PUBLIC_HOLIDAY', fixedDate: false, notes: null, unitIds: [],
    }));
    expect(await screen.findByText('Eid-el-Fitr saved.')).toBeInTheDocument();
  });

  it('removes a day after confirming', async () => {
    serve([christmas, stocktaking]);
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    mockedDelete.mockResolvedValue({});
    render(<MemoryRouter><ManageHolidaysPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Remove Library stocktaking' }));

    expect(mockedDelete).toHaveBeenCalledWith('/api/holidays/manage/2');
    expect(await screen.findByText('Library stocktaking removed.')).toBeInTheDocument();
  });
});
