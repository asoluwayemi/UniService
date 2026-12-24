import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { HousingPage } from './HousingPage';
import { MyHousingPage } from './MyHousingPage';
import { eligible, gradeRange, type Allocation, type Maintenance, type MyHousing, type Summary, type Unit, type WaitingEntry } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

function serve(routes: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) =>
    url in routes ? Promise.resolve({ data: routes[url] }) : Promise.reject(new Error(`unexpected GET ${url}`)),
  );
}

function readBlob(blob: Blob): Promise<string> {
  return new Promise((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.readAsText(blob);
  });
}

const vacant: Unit = {
  id: 1, estate: 'Staff Quarters', block: 'A', unitNumber: '3', address: 'Unit 3, Block A, Staff Quarters',
  unitType: 'THREE_BEDROOM_FLAT', minGrade: 8, maxGrade: 12, monthlyRent: 25000, status: 'VACANT', notes: null, occupant: null,
};

const occupied: Unit = {
  ...vacant, id: 2, unitNumber: '4', address: 'Unit 4, Block A, Staff Quarters', status: 'ALLOCATED',
  occupant: { allocationId: 50, staffProfileId: 9, staffName: 'Emeka Eze', staffNumber: 'UI/9', occupiedOn: '2025-02-01' },
};

const entry = (over: Partial<WaitingEntry>): WaitingEntry => ({
  applicationId: 1, position: 1, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', gradeLevel: 10,
  yearsOfService: 20, monthsOnList: 6, gradePoints: 100, servicePoints: 40, waitingPoints: 6, points: 146,
  preferredType: 'THREE_BEDROOM_FLAT', preferredEstate: null, reason: null, appliedOn: '2026-06-01', ...over,
});

const ada = entry({});
const bola = entry({ applicationId: 2, position: 2, staffProfileId: 11, staffName: 'Bola Ade', staffNumber: 'UI/2', gradeLevel: 14, gradePoints: 140, points: 140, servicePoints: 0, waitingPoints: 0 });
const chidi = entry({ applicationId: 3, position: 3, staffProfileId: 12, staffName: 'Chidi Okafor', staffNumber: 'UI/3', gradeLevel: 9, points: 120 });

const allocation: Allocation = {
  id: 50, unitId: 2, address: 'Unit 4, Block A, Staff Quarters', unitType: 'THREE_BEDROOM_FLAT', monthlyRent: 25000,
  staffProfileId: 9, staffName: 'Emeka Eze', staffNumber: 'UI/9', occupiedOn: '2025-02-01', inventoryNote: 'Two keys',
  allocatedBy: 'housing', vacatedOn: null, vacateCondition: null, damagesCharge: null, vacatedBy: null,
};

const repair: Maintenance = {
  id: 70, allocationId: 50, address: 'Unit 4, Block A, Staff Quarters', staffProfileId: 9, staffName: 'Emeka Eze',
  staffNumber: 'UI/9', category: 'PLUMBING', description: 'Leaking tap', urgency: 'HIGH', hasPhoto: false,
  status: 'REPORTED', scheduledFor: null, officerNote: null, completedOn: null, reportedAt: '2026-12-01T10:00:00Z',
};

const summary: Summary = {
  totalUnits: 2, vacant: 1, allocated: 1, underRepair: 0, condemned: 0, occupancyPercent: 50, waiting: 3,
  openMaintenance: 1, monthlyRentRoll: 25000,
};

const RULE = 'Points = 10 per grade level + 2 per completed year of service + 1 per full month on the list.';

function serveOfficer() {
  serve({
    '/api/housing/units': [vacant, occupied],
    '/api/housing/waiting-list': { pointsRule: RULE, entries: [ada, bola, chidi] },
    '/api/housing/allocations': [allocation],
    '/api/housing/maintenance': [repair],
    '/api/housing/summary': summary,
  });
}

describe('housing rules', () => {
  it('describes grade ranges and checks eligibility like the server', () => {
    expect(gradeRange(8, 12)).toBe('Grades 8–12');
    expect(gradeRange(14, null)).toBe('Grade 14 and above');
    expect(gradeRange(null, null)).toBe('Any grade');
    expect(eligible({ minGrade: 8, maxGrade: 12 }, 12)).toBe(true);
    expect(eligible({ minGrade: 8, maxGrade: 12 }, 13)).toBe(false);
    expect(eligible({ minGrade: 8, maxGrade: 12 }, null)).toBe(false);
    expect(eligible({ minGrade: null, maxGrade: null }, null)).toBe(true);
  });
});

describe('HousingPage', () => {
  it('shows the register, occupancy summary and occupants', async () => {
    serveOfficer();
    render(<MemoryRouter><HousingPage /></MemoryRouter>);

    expect(await screen.findByText('Unit 3, Block A, Staff Quarters')).toBeInTheDocument();
    expect(await screen.findByText('50%')).toBeInTheDocument();
    const row = screen.getByText('Unit 4, Block A, Staff Quarters').closest('tr')!;
    expect(within(row).getByText('Emeka Eze (UI/9)')).toBeInTheDocument();
    expect(within(row).getByRole('button', { name: 'Vacate' })).toBeInTheDocument();
    expect(within(row).queryByRole('button', { name: 'Allocate' })).not.toBeInTheDocument();
    const vacantRow = screen.getByText('Unit 3, Block A, Staff Quarters').closest('tr')!;
    expect(within(vacantRow).getByText('Grades 8–12')).toBeInTheDocument();
  });

  it('shows the waiting list in order with the points rule', async () => {
    serveOfficer();
    render(<MemoryRouter><HousingPage /></MemoryRouter>);
    await userEvent.click(await screen.findByRole('tab', { name: /Waiting list \(3\)/ }));

    expect(screen.getByText(RULE)).toBeInTheDocument();
    const rows = screen.getAllByRole('row').slice(1);
    expect(within(rows[0]).getByText('Ada Obi (UI/1)')).toBeInTheDocument();
    expect(within(rows[0]).getByText('146')).toBeInTheDocument();
    expect(within(rows[1]).getByText('Bola Ade (UI/2)')).toBeInTheDocument();
  });

  it('only offers applicants whose grade fits the unit when allocating', async () => {
    serveOfficer();
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><HousingPage /></MemoryRouter>);

    const row = (await screen.findByText('Unit 3, Block A, Staff Quarters')).closest('tr')!;
    await waitFor(() => expect(mockedGet).toHaveBeenCalledWith('/api/housing/waiting-list'));
    await userEvent.click(within(row).getByRole('button', { name: 'Allocate' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByRole('combobox', { name: 'Applicant' }));
    const options = screen.getAllByRole('option').map((o) => o.textContent);
    expect(options.some((o) => o?.includes('Ada Obi'))).toBe(true);
    expect(options.some((o) => o?.includes('Chidi Okafor'))).toBe(true);
    expect(options.some((o) => o?.includes('Bola Ade'))).toBe(false);
    await userEvent.click(screen.getByRole('option', { name: /Ada Obi/ }));
    await userEvent.type(within(dialog).getByLabelText('Inventory and condition at handover'), 'Two keys, fridge');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Allocate' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/housing/allocations',
      expect.objectContaining({ unitId: 1, applicationId: 1, inventoryNote: 'Two keys, fridge' })));
    expect(await screen.findByText('Unit 3, Block A, Staff Quarters allocated to Ada Obi.')).toBeInTheDocument();
  });

  it('records vacating with condition and damages', async () => {
    serveOfficer();
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><HousingPage /></MemoryRouter>);

    const row = (await screen.findByText('Unit 4, Block A, Staff Quarters')).closest('tr')!;
    await waitFor(() => expect(mockedGet).toHaveBeenCalledWith('/api/housing/allocations'));
    await userEvent.click(within(row).getByRole('button', { name: 'Vacate' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText(/Condition on exit/), 'Broken door');
    await userEvent.type(within(dialog).getByLabelText('Damages charge'), '12000');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Record vacating' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/housing/allocations/50/vacate',
      expect.objectContaining({ condition: 'Broken door', damagesCharge: 12000, unitStatus: 'VACANT' })));
  });

  it('schedules a repair and tells the occupant', async () => {
    serveOfficer();
    mockedPut.mockResolvedValue({ data: {} });
    render(<MemoryRouter><HousingPage /></MemoryRouter>);
    await userEvent.click(await screen.findByRole('tab', { name: /Maintenance/ }));

    const row = (await screen.findByText(/Leaking tap/)).closest('tr')!;
    await userEvent.click(within(row).getByRole('button', { name: 'Update' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save and notify' }));
    expect(await within(dialog).findByText('Enter the date the repair is scheduled for.')).toBeInTheDocument();

    await userEvent.type(within(dialog).getByLabelText('Scheduled for'), '2027-01-05');
    await userEvent.type(within(dialog).getByLabelText('Note to the occupant'), 'Plumber visiting');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save and notify' }));
    await waitFor(() => expect(mockedPut).toHaveBeenCalledWith('/api/housing/maintenance/70',
      { status: 'SCHEDULED', scheduledFor: '2027-01-05', note: 'Plumber visiting' }));
  });
});

const empty: MyHousing = {
  application: null, standing: null, waitingCount: 0, pointsRule: RULE, current: null, past: [], maintenance: [], rentCharges: [],
};

describe('MyHousingPage', () => {
  it('lets staff without quarters apply for housing', async () => {
    serve({ '/api/housing/mine': empty });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyHousingPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Apply for housing' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText(/Preferred estate/), 'Staff Quarters');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Join the waiting list' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/housing/mine/application',
      { preferredType: null, preferredEstate: 'Staff Quarters', reason: null }));
    expect(await screen.findByText('You are now on the housing waiting list.')).toBeInTheDocument();
  });

  it('shows the applicant their position and points', async () => {
    serve({
      '/api/housing/mine': {
        ...empty,
        application: { id: 1, status: 'WAITING', preferredType: 'TWO_BEDROOM_FLAT', preferredEstate: null, reason: null, appliedOn: '2026-06-01', closedOn: null, closedNote: null },
        standing: entry({ position: 2 }),
        waitingCount: 7,
      },
    });
    render(<MemoryRouter><MyHousingPage /></MemoryRouter>);

    expect(await screen.findByText('Number 2 of 7 on the waiting list')).toBeInTheDocument();
    expect(screen.getByText(/100 for grade level 10, 40 for 20 years of service, 6 for 6 months on the list/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Withdraw application' })).toBeInTheDocument();
  });

  it('shows the occupant their unit, rent and repairs, and sends a repair request with a photo', async () => {
    serve({
      '/api/housing/mine': {
        ...empty,
        current: allocation,
        maintenance: [{ ...repair, status: 'SCHEDULED', scheduledFor: '2027-01-05', officerNote: 'Plumber visiting' }],
        rentCharges: [{ period: '2026-11', amount: 25000, address: allocation.address }],
      },
    });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyHousingPage /></MemoryRouter>);

    expect(await screen.findByText('Unit 4, Block A, Staff Quarters')).toBeInTheDocument();
    expect(screen.getAllByText('₦25,000.00').length).toBeGreaterThan(0);
    expect(screen.getByText('Housing officer: Plumber visiting')).toBeInTheDocument();
    expect(screen.getByText('Scheduled')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Report a repair' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText(/What is wrong/), 'Ceiling leaks');
    const photo = new File(['x'], 'leak.jpg', { type: 'image/jpeg' });
    await userEvent.upload(within(dialog).getByLabelText('Photo'), photo);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalled());
    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/housing/mine/maintenance');
    expect(JSON.parse(await readBlob((form as FormData).get('data') as Blob)))
      .toEqual({ category: 'PLUMBING', urgency: 'NORMAL', description: 'Ceiling leaks' });
    expect((form as FormData).get('file')).toBe(photo);
  });
});
