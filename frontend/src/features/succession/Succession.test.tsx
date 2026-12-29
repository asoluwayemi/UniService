import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { SuccessionPage } from './SuccessionPage';
import type { KeyPost, Options, Overview, Pool, RiskRow, StaffRef, StaffSummary } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const registrar: StaffRef = { id: 1, staffNumber: 'UI/1', name: 'Ada Okafor', designation: 'Registrar', unitName: 'Registry', gradeLevel: 17 };
const deputy: StaffRef = { id: 2, staffNumber: 'UI/2', name: 'Bola Ade', designation: 'Deputy Registrar', unitName: 'Registry', gradeLevel: 16 };

const overview: Overview = {
  keyPosts: 3, highRisk: 1, retiringSoon: 1, withoutReadySuccessor: 2, vacant: 0, talentPools: 1, poolMembers: 4, windowMonths: 24,
};

const risk: RiskRow = {
  keyPostId: 10, title: 'Registrar', orgUnitName: 'Registry', criticality: 'HIGH', incumbent: registrar,
  incumbentRetirement: { date: '2027-10-01', label: 'Age 65', monthsLeft: 9 },
  risk: { level: 'HIGH', flags: ['RETIRING_SOON', 'NO_READY_SUCCESSOR'], readyNow: 0, successorCount: 1 },
};

const post: KeyPost = {
  id: 10, title: 'Registrar', orgUnitId: 5, orgUnitName: 'Registry', establishmentPostId: null, establishmentLabel: null,
  criticality: 'HIGH', active: true, notes: null, incumbent: registrar,
  incumbentRetirement: { date: '2027-10-01', label: 'Age 65', monthsLeft: 9 },
  risk: risk.risk,
  successors: [{
    id: 20, keyPostId: 10, staff: deputy, readiness: 'ONE_TO_TWO_YEARS', notes: null,
    actions: [{
      id: 30, type: 'ACTING_APPOINTMENT', description: 'Act as Registrar in August', trainingProgramId: null,
      trainingProgramTitle: null, startDate: '2026-08-01', dueDate: '2026-08-31', status: 'PLANNED', overdue: true,
    }],
  }],
};

const options: Options = { staff: [registrar, deputy], orgUnits: [{ id: 5, label: 'Registry' }], establishmentPosts: [], trainingPrograms: [] };

const pools: Pool[] = [{ id: 40, name: 'Future HODs', description: null, members: [{ id: 41, staff: deputy, notes: 'Strong appraisal', addedOn: '2026-12-01' }] }];

const summary: StaffSummary = {
  staff: deputy, retirement: { date: '2040-01-01', label: 'Age 65', monthsLeft: 156 }, lastPromotionDate: '2023-10-01',
  promotionDueDate: null,
  appraisals: [{ year: 2025, status: 'COMPLETED', overallGrading: 'EXCELLENT', promotability: 'WELL_FITTED' }],
  training: [{ title: 'Leadership for managers', type: 'WORKSHOP', startDate: '2026-03-01', endDate: '2026-03-05', status: 'ATTENDED' }],
  promotions: [], nominations: [{ keyPostId: 10, keyPostTitle: 'Registrar', readiness: 'ONE_TO_TWO_YEARS' }], talentPools: ['Future HODs'],
};

function answer(url: string) {
  const data: Record<string, unknown> = {
    '/api/succession/overview': overview,
    '/api/succession/options': options,
    '/api/succession/risks': [risk],
    '/api/succession/key-posts': [post],
    '/api/succession/key-posts/10': post,
    '/api/succession/pools': pools,
    '/api/succession/staff/2/summary': summary,
  };
  if (!(url in data)) return Promise.reject(new Error(`unexpected GET ${url}`));
  return Promise.resolve({ data: data[url] });
}

function renderPage() {
  return render(<MemoryRouter><SuccessionPage /></MemoryRouter>);
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedGet.mockImplementation(answer);
});

describe('SuccessionPage', () => {
  it('shows the headline figures and the key posts at risk, with why', async () => {
    renderPage();

    expect(await screen.findByText('Incumbent retiring within 24 months')).toBeInTheDocument();
    const row = (await screen.findByText('Incumbent retiring soon; No successor ready now')).closest('tr')!;
    expect(within(row).getByText('Registrar')).toBeInTheDocument();
    expect(within(row).getByText('Ada Okafor')).toBeInTheDocument();
    expect(within(row).getByText('High risk')).toBeInTheDocument();
    expect(within(row).getByText('0 ready now of 1')).toBeInTheDocument();
  });

  it('opens a key post with its successors and flags an overdue development action', async () => {
    renderPage();
    await userEvent.click(await screen.findByText('Incumbent retiring soon; No successor ready now'));

    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Bola Ade')).toBeInTheDocument();
    expect(within(dialog).getByText(/Act as Registrar in August/)).toBeInTheDocument();
    expect(within(dialog).getByText('Overdue')).toBeInTheDocument();
  });

  it("shows a successor's summary from appraisal, training and promotion records", async () => {
    renderPage();
    await userEvent.click(await screen.findByText('Incumbent retiring soon; No successor ready now'));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(await within(dialog).findByRole('button', { name: 'Bola Ade' }));

    expect(await screen.findByText(/2025: Excellent · Well fitted for promotion/)).toBeInTheDocument();
    expect(screen.getByText(/Leadership for managers/)).toBeInTheDocument();
    expect(screen.getByText('Registrar: Ready in 1–2 years')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/succession/staff/2/summary');
  });

  it('adds a talent pool', async () => {
    mockedPost.mockResolvedValue({ data: {} });
    renderPage();
    await userEvent.click(await screen.findByRole('tab', { name: 'Talent pools' }));
    expect(await screen.findByText('Future HODs')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Add talent pool' }));
    await userEvent.type(screen.getByLabelText(/Name/), 'Future Deans');
    await userEvent.click(screen.getByRole('button', { name: 'Save pool' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/succession/pools', { name: 'Future Deans', description: '' });
  });
});
