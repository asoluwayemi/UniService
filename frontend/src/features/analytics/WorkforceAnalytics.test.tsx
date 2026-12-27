import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { WorkforceAnalyticsPage } from './WorkforceAnalyticsPage';
import { niceMax } from './Charts';
import { toCsv, unitTree, type UnitOption, type WorkforceAnalytics } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;

const units: UnitOption[] = [
  { id: 1, name: 'University', parentId: null },
  { id: 2, name: 'Faculty of Science', parentId: 1 },
  { id: 3, name: 'Physics', parentId: 2 },
  { id: 5, name: 'Registry', parentId: 1 },
];

function analytics(over: Partial<WorkforceAnalytics> = {}): WorkforceAnalytics {
  return {
    filters: { unitId: null, unitName: null, leafUnit: false, category: null, from: '2025-01-01', to: '2026-12-31' },
    generatedAt: '2026-12-26T09:00:00Z',
    payVisible: false,
    summary: { headcount: 240, joiners: 18, leavers: 9, turnoverRate: 3.8, retiringWithinFiveYears: 14, approvedPosts: 300, vacantPosts: 60 },
    headcount: [
      { month: '2026-11', headcount: 238, joiners: 2, leavers: 1 },
      { month: '2026-12', headcount: 240, joiners: 3, leavers: 1 },
    ],
    turnover: [{ year: 2026, openingHeadcount: 231, closingHeadcount: 240, joiners: 18, leavers: 9, turnoverRate: 3.8,
      leaversByReason: [{ key: 'RESIGNATION', label: 'Resignation', count: 6, suppressed: false }, { key: 'RETIREMENT', label: 'Retirement', count: 3, suppressed: false }] }],
    mix: {
      total: 240,
      byCategory: [{ key: 'ACADEMIC', label: 'Academic', count: 140, suppressed: false }, { key: 'NON_ACADEMIC', label: 'Non academic', count: 100, suppressed: false }],
      byGradeLevel: [{ key: '7', label: 'Grade level 7', count: 40, suppressed: false }],
      byGender: [{ key: 'MALE', label: 'Male', count: 130, suppressed: false }, { key: 'OTHER', label: 'Other', count: null, suppressed: true }],
      byAgeBand: [{ key: '30-39', label: '30-39', count: 90, suppressed: false }],
      byQualification: [{ key: '5', label: 'Doctorate', count: 60, suppressed: false }],
      byAcademicRank: [{ key: 'PROFESSOR', label: 'Professor', count: 20, suppressed: false }],
      genderKeys: ['MALE', 'FEMALE', 'OTHER', 'Not recorded'],
      genderByUnit: [{ unitId: 3, unitName: 'Physics', total: 16, totalSuppressed: false, cells: [
        { key: 'MALE', count: null, suppressed: true }, { key: 'FEMALE', count: 12, suppressed: false },
        { key: 'OTHER', count: null, suppressed: true }, { key: 'Not recorded', count: 0, suppressed: false }] }],
      ageBandKeys: ['Under 30', '30-39'],
      ageBandByUnit: [{ unitId: 5, unitName: 'Registry', total: null, totalSuppressed: true, cells: [
        { key: 'Under 30', count: null, suppressed: true }, { key: '30-39', count: 0, suppressed: false }] }],
    },
    retirements: [1, 2, 3, 4, 5].map((y) => ({ yearsAhead: y, label: y === 1 ? 'Within 1 year' : `${y - 1} to ${y} years`,
      from: '2026-12-26', to: '2027-12-26', academic: y, nonAcademic: 1, total: y + 1 })),
    vacancies: { approved: 300, filled: 240, vacant: 60, over: 2, units: [{ unitId: 3, unitName: 'Physics', approved: 30, filled: 20, vacant: 10, over: 0 }] },
    leave: [{ type: 'ANNUAL', label: 'Annual', days: 1200, requests: 80 }],
    pay: null,
    teaching: null,
    ...over,
  };
}

function routes(data: WorkforceAnalytics) {
  mockedGet.mockImplementation((url: string) => {
    if (url === '/api/analytics/units') return Promise.resolve({ data: units });
    if (url === '/api/analytics/workforce') return Promise.resolve({ data });
    return Promise.reject(new Error(`unexpected ${url}`));
  });
}

function renderPage() {
  return render(<MemoryRouter><WorkforceAnalyticsPage /></MemoryRouter>);
}

function card(title: string): HTMLElement {
  return screen.getByRole('region', { name: title });
}

describe('WorkforceAnalyticsPage', () => {
  beforeEach(() => mockedGet.mockReset());
  afterEach(() => vi.restoreAllMocks());

  it('shows the headline figures and the charts', async () => {
    routes(analytics());
    renderPage();

    expect(await screen.findByText('Current headcount')).toBeInTheDocument();
    expect(screen.getByText('240', { selector: 'p' })).toBeInTheDocument();
    expect(screen.getByText('3.8%')).toBeInTheDocument();
    expect(screen.getByText('Vacant of 300 approved posts')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Headcount over time' })).toBeInTheDocument();
    expect(card('By highest qualification')).toHaveTextContent('Doctorate');
    expect(card('Academic staff by rank')).toHaveTextContent('Professor');
    expect(card('Reasons for leaving')).toHaveTextContent('Resignation');
  });

  it('shows small groups as <5 in charts and in the unit tables', async () => {
    routes(analytics());
    renderPage();

    expect(within(await screen.findByRole('region', { name: 'By gender' })).getByText('<5')).toBeInTheDocument();
    const genderTable = within(card('Gender by unit')).getByRole('table');
    const physics = within(genderTable).getByText('Physics').closest('tr')!;
    expect(within(physics).getAllByText('<5')).toHaveLength(2);
    expect(within(physics).getByText('12')).toBeInTheDocument();
    const registry = within(within(card('Age band by unit')).getByRole('table')).getByText('Registry').closest('tr')!;
    expect(within(registry).getAllByText('<5')).toHaveLength(2); // the cell and the unit total
  });

  it('switches a chart to its table', async () => {
    routes(analytics());
    renderPage();

    const headcount = await screen.findByRole('region', { name: 'Headcount over time' });
    await userEvent.click(within(headcount).getByRole('button', { name: 'Table' }));
    const table = within(headcount).getByRole('table');
    expect(within(table).getByText('2026-12')).toBeInTheDocument();
    expect(within(table).getByText('240')).toBeInTheDocument();
  });

  it('downloads a chart as CSV', async () => {
    routes(analytics());
    const createObjectURL = vi.fn(() => 'blob:x');
    const revokeObjectURL = vi.fn();
    Object.assign(URL, { createObjectURL, revokeObjectURL });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    renderPage();

    await userEvent.click(within(await screen.findByRole('region', { name: 'Leave days taken by type' }))
      .getByRole('button', { name: 'Download Leave days taken by type as CSV' }));

    expect(createObjectURL).toHaveBeenCalledTimes(1);
    expect(click).toHaveBeenCalled();
    const blob = (createObjectURL.mock.calls[0] as unknown as [Blob])[0];
    expect(blob.type).toContain('text/csv');
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:x');
  });

  it('hides the pay charts unless the server sends pay data', async () => {
    routes(analytics());
    renderPage();
    await screen.findByText('Current headcount');
    expect(screen.queryByText('Pay and overtime cost')).not.toBeInTheDocument();
  });

  it('shows pay by unit and month when the viewer may see pay', async () => {
    routes(analytics({
      payVisible: true,
      pay: {
        months: ['2026-11', '2026-12'], units: [{ id: 2, name: 'Faculty of Science' }],
        rows: [{ month: '2026-12', unitId: 2, unitName: 'Faculty of Science', payrollGross: 5000000, employerCost: 5600000, payslips: 40,
          overtimeAmount: 120000, overtimeHours: 30, overtimeClaims: 6 }],
        totalPayrollGross: 5000000, totalEmployerCost: 5600000, totalOvertime: 120000,
      },
    }));
    renderPage();

    expect(await screen.findByText('Pay and overtime cost')).toBeInTheDocument();
    const payroll = card('Payroll cost by unit and month');
    await userEvent.click(within(payroll).getByRole('button', { name: 'Table' }));
    expect(within(payroll).getByText('5,600,000')).toBeInTheDocument();
  });

  it('sends the unit, category and dates as filters', async () => {
    routes(analytics());
    renderPage();
    await screen.findByText('Current headcount');

    fireEvent.mouseDown(screen.getByLabelText('Unit (with its sub-units)'));
    const options = await screen.findAllByRole('option');
    expect(options.map((o) => o.textContent)).toEqual(['Whole university', 'University', 'Faculty of Science', 'Physics', 'Registry']);
    fireEvent.click(screen.getByRole('option', { name: 'Faculty of Science' }));
    fireEvent.mouseDown(screen.getByLabelText('Staff category'));
    fireEvent.click(await screen.findByRole('option', { name: 'Academic' }));
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2024-01-01' } });

    await waitFor(() => expect(mockedGet).toHaveBeenLastCalledWith('/api/analytics/workforce',
      { params: expect.objectContaining({ unitId: '2', category: 'ACADEMIC', from: '2024-01-01' }) }));
  }, 60_000); // three filter changes re-render the whole dashboard: slow on a busy machine

  it('does not ask for a backwards date range', async () => {
    routes(analytics());
    renderPage();
    await screen.findByText('Current headcount');
    const calls = mockedGet.mock.calls.length;

    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2099-01-01' } });

    expect(await screen.findByText('Must be on or after the start date')).toBeInTheDocument();
    expect(mockedGet.mock.calls.length).toBe(calls);
  });

  it('shows the server message when loading fails', async () => {
    mockedGet.mockImplementation((url: string) => url === '/api/analytics/units'
      ? Promise.resolve({ data: [] })
      : Promise.reject({ response: { data: { message: 'Organization unit not found' } } }));
    renderPage();
    expect(await screen.findByText('Organization unit not found')).toBeInTheDocument();
  });

  it('shows teaching load when the teaching module has figures', async () => {
    routes(analytics({ teaching: { semester: '2026/2027 First semester', lecturers: 5, totalHours: 40, totalNorm: 48, averageHours: 10,
      rows: [{ departmentId: 3, departmentName: 'Physics', facultyName: 'Faculty of Science', lecturers: 5, unavailable: 1, offerings: 10,
        unassignedOfferings: 1, totalHours: 40, totalNorm: 48, averageHours: 10, overloaded: 1, underloaded: 2 }] } }));
    renderPage();
    expect(within(await screen.findByRole('region', { name: 'Teaching load' })).getByText('10 h')).toBeInTheDocument();
  });
});

describe('analytics helpers', () => {
  it('writes CSV with quoting and no spreadsheet formulas', () => {
    const csv = toCsv([{ key: 'a', label: 'Unit' }, { key: 'b', label: 'Staff' }],
      [{ a: 'Science, "Pure"', b: 3 }, { a: '=HYPERLINK("x")', b: '<5' }, { a: null, b: -2 }]);
    expect(csv).toBe('Unit,Staff\r\n"Science, ""Pure""",3\r\n"\'=HYPERLINK(""x"")",<5\r\n,-2\r\n');
  });

  it('orders units as a tree', () => {
    expect(unitTree(units).map((u) => `${u.depth}:${u.unit.name}`)).toEqual(['0:University', '1:Faculty of Science', '2:Physics', '1:Registry']);
  });

  it('rounds axis maxima up', () => {
    expect(niceMax(0)).toBe(1);
    expect(niceMax(7)).toBe(10);
    expect(niceMax(240)).toBe(250);
    expect(niceMax(1100)).toBe(2000);
  });
});
