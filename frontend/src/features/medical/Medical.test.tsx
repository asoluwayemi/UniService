import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import { MyHealthPage } from './MyHealthPage';
import { MedicalRecordsPage } from './MedicalRecordsPage';
import type { DependantChange, DueCheck, MedicalFile, StaffOption } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));
vi.mock('../../app/AuthContext', () => ({ useAuth: vi.fn() }));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedUseAuth = vi.mocked(useAuth);

function asHr() {
  mockedUseAuth.mockReturnValue({
    hasPermission: () => false,
    hasRole: (r: string) => r === 'HR_ADMIN',
  } as unknown as ReturnType<typeof useAuth>);
}

function asClinic() {
  mockedUseAuth.mockReturnValue({
    hasPermission: (p: string) => p === 'MEDICAL_MANAGE',
    hasRole: () => false,
  } as unknown as ReturnType<typeof useAuth>);
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

const baseFile: MedicalFile = {
  staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', clinicalAccess: true,
  fitnessChecks: [{
    id: 1, staffProfileId: 10, checkType: 'PERIODIC', checkDate: '2026-09-20', examiner: 'Dr Ajayi',
    outcome: 'FIT_WITH_RESTRICTIONS', restrictions: 'No night shifts', reviewDate: null, nextDueDate: '2027-09-20',
    current: true, clinicalNotes: 'BP high',
  }],
  sickNotes: [{
    id: 2, staffProfileId: 10, startDate: '2026-12-01', endDate: '2026-12-04', numberOfDays: 4, label: 'Sick leave',
    recordedAsLeave: false, issuingDoctor: 'Dr Ajayi', reason: 'Malaria',
  }],
  insurance: {
    id: 3, scheme: 'HMO', hmoName: 'Hygeia', membershipNumber: 'HMO-1', plan: 'Gold', startDate: '2026-01-01', endDate: null,
    dependants: [{ id: 4, fullName: 'Chidi Obi', relationship: 'CHILD', dateOfBirth: '2019-04-02' }],
  },
  dependantRequests: [],
};

/** What HR gets back: the server has already blanked the confidential fields. */
const hrFile: MedicalFile = {
  ...baseFile,
  clinicalAccess: false,
  fitnessChecks: baseFile.fitnessChecks.map((c) => ({ ...c, clinicalNotes: null })),
  sickNotes: baseFile.sickNotes.map((n) => ({ ...n, issuingDoctor: null, reason: null })),
};

const staff: StaffOption[] = [{ id: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics' }];
const due: DueCheck[] = [{
  fitnessCheckId: 1, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', lastCheckType: 'PERIODIC',
  lastOutcome: 'FIT', nextDueDate: '2026-12-01', overdue: true,
}];
const request: DependantChange = {
  id: 7, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', changeType: 'ADD', dependantId: null,
  fullName: 'Ngozi Obi', relationship: 'SPOUSE', dateOfBirth: null, status: 'PENDING', decisionComment: null,
  createdAt: '2026-12-19T10:00:00Z', decidedAt: null,
};

function serve(file: MedicalFile) {
  mockedGet.mockImplementation((url: string) => {
    if (url === '/api/medical/staff') return Promise.resolve({ data: staff });
    if (url === '/api/medical/fitness/due') return Promise.resolve({ data: due });
    if (url === '/api/medical/dependant-requests') return Promise.resolve({ data: [request] });
    if (url === '/api/medical/staff/10' || url === '/api/medical/mine') return Promise.resolve({ data: file });
    return Promise.reject(new Error(url));
  });
}

describe('MyHealthPage', () => {
  it('shows my own record in full and asks to add a dependant', async () => {
    serve(baseFile);
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyHealthPage /></MemoryRouter>);

    expect(await screen.findByText('Malaria')).toBeInTheDocument();
    expect(screen.getByText('Restrictions: No night shifts')).toBeInTheDocument();
    expect(screen.getByText('Chidi Obi')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Add a dependant' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText(/Full name/), 'Ngozi Obi');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send for approval' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/medical/mine/dependants',
      { fullName: 'Ngozi Obi', relationship: 'CHILD', dateOfBirth: null });
    expect(await screen.findByText(/will approve it before the dependant is covered/)).toBeInTheDocument();
  }, 20000);
});

describe('MedicalRecordsPage', () => {
  async function openAda() {
    render(<MemoryRouter><MedicalRecordsPage /></MemoryRouter>);
    await userEvent.click(await screen.findByText('Overdue'));
    return screen.findByRole('table', { name: 'Sick notes' });
  }

  it('gives HR dates and outcomes only, with no clinical controls', async () => {
    asHr();
    serve(hrFile);
    const sickTable = await openAda();

    expect(mockedGet).toHaveBeenCalledWith('/api/medical/staff/10');
    expect(screen.getByText('Only the dates are shown. The reason stays with the staff clinic.')).toBeInTheDocument();
    expect(within(sickTable).queryByText('Reason')).not.toBeInTheDocument();
    expect(within(sickTable).getByText('Sick leave')).toBeInTheDocument();
    expect(screen.queryByText('Clinical notes')).not.toBeInTheDocument();
    expect(screen.getByText('Restrictions: No night shifts')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Record a check' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Record a sick note' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Change' })).toBeInTheDocument();
  });

  it('lets the clinic see reasons and record a sick note as leave', async () => {
    asClinic();
    serve(baseFile);
    mockedPost.mockResolvedValue({ data: {} });
    const sickTable = await openAda();

    expect(within(sickTable).getByText('Malaria')).toBeInTheDocument();
    expect(screen.getByText('BP high')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Record a sick note' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText(/Issuing doctor/), 'Dr Ajayi');
    await userEvent.type(within(dialog).getByLabelText(/Reason/), 'Flu');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save sick note' }));

    const [url, body] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/medical/sick-notes');
    expect(body).toMatchObject({ staffProfileId: 10, issuingDoctor: 'Dr Ajayi', reason: 'Flu', recordAsLeave: true });
    expect(await screen.findByText('Sick note recorded and added to leave as sick leave.')).toBeInTheDocument();
  }, 20000);

  it('shows overdue checks and approves a dependant change', async () => {
    asHr();
    serve(hrFile);
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MedicalRecordsPage /></MemoryRouter>);

    expect(await screen.findByText('Overdue')).toBeInTheDocument();
    await userEvent.click(await screen.findByRole('button', { name: 'Approve' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/medical/dependant-requests/7/approve', {});
    expect(await screen.findByText('Added Ngozi Obi.')).toBeInTheDocument();
  });
});
