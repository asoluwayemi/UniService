import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { ConfirmProvider } from '../../components/ConfirmDialog';
import { VerificationPage } from './VerificationPage';
import { ProgressDialog } from './ProgressDialog';
import { ManageVerificationPage } from './ManageVerificationPage';
import type { ManagedExercise, MyExercise, Progress, SubmissionRow, VerificationForm } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const mine = (over: Partial<MyExercise> = {}): MyExercise => ({
  id: 1, title: 'Headcount 2026', instructions: 'Confirm your details', opensOn: '2026-12-01', closesOn: '2026-12-31',
  pastClose: false, status: 'NOT_STARTED', submittedAt: null, queryNote: null, acceptedAt: null, salaryHeld: false, ...over,
});

const form: VerificationForm = {
  exerciseId: 1, title: 'Headcount 2026', instructions: null, closesOn: '2026-12-31', pastClose: false,
  status: 'NOT_STARTED', queryNote: null,
  details: [
    {
      changeType: 'LEGAL_NAME', label: 'Legal name', display: 'Ada · Obi', changePending: false,
      fields: [{ key: 'firstName', label: 'First name', value: 'Ada' }, { key: 'lastName', label: 'Last name', value: 'Obi' }],
    },
    {
      changeType: 'GRADE_STEP', label: 'Grade level and step', display: 'Grade level 8, step 3', changePending: false,
      fields: [{ key: 'gradeLevel', label: 'Grade level', value: '8' }, { key: 'gradeStep', label: 'Step', value: '3' }],
    },
    {
      changeType: 'BANK_DETAILS', label: 'Bank details', display: 'First Bank', changePending: true,
      fields: [{ key: 'bankName', label: 'Bank name', value: 'First Bank' }],
    },
  ],
  documents: [
    { type: 'APPOINTMENT_LETTER', label: 'Appointment letter', onFile: true, titles: ['Letter 2012'] },
    { type: 'IDENTIFICATION', label: 'Identification', onFile: false, titles: [] },
  ],
  units: [],
};

const counts = { audience: 3, verified: 1, awaitingReview: 1, queried: 0, notYet: 1 };

const exercise = (over: Partial<ManagedExercise> = {}): ManagedExercise => ({
  id: 5, title: 'Headcount 2026', instructions: null, audienceCategory: null, units: [], audienceLabel: 'All serving staff',
  opensOn: '2026-12-01', closesOn: '2026-12-20', requiredDocuments: [], status: 'OPEN', live: true, pastClose: false,
  openedAt: null, openedBy: null, closedAt: null, closedBy: null, counts, ...over,
});

const row = (over: Partial<SubmissionRow>): SubmissionRow => ({
  staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UNI/001', unitName: 'Physics', status: 'SUBMITTED',
  submissionId: 100, submittedAt: '2026-12-05T10:00:00Z', corrections: [], changeRequestIds: [], missingDocuments: [],
  staffNote: null, queryNote: null, acceptedAt: null, acceptedBy: null, salaryHeld: false, ...over,
});

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

describe('VerificationPage', () => {
  it('lets staff confirm their details, sending only the corrected fields', async () => {
    mockedGet.mockImplementation((url: string) => Promise.resolve({ data: url === '/api/verification/mine' ? [mine()] : form }));
    mockedPost.mockResolvedValue({ data: mine({ status: 'SUBMITTED', submittedAt: '2026-12-10T09:00:00Z' }) });
    render(<MemoryRouter><VerificationPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Verify my details' }));
    expect(await screen.findByText('A change is already waiting for HR')).toBeInTheDocument();
    expect(screen.getByText(/Identification: not on file/)).toBeInTheDocument();
    const submit = screen.getByRole('button', { name: 'Submit verification' });
    expect(submit).toBeDisabled();

    const grade = screen.getByRole('group', { name: 'Grade level and step' });
    await userEvent.click(within(grade).getByRole('button', { name: 'Wrong' }));
    const step = screen.getByLabelText('Correct step');
    await userEvent.clear(step);
    await userEvent.type(step, '4');
    await userEvent.click(screen.getByRole('checkbox', { name: /I confirm the documents/ }));
    expect(submit).toBeEnabled();
    await userEvent.click(submit);

    expect(mockedPost).toHaveBeenCalledWith('/api/verification/mine/1/submit', {
      corrections: { GRADE_STEP: { gradeStep: '4' } },
      documentsConfirmed: true,
      note: null,
    });
    expect(await screen.findByText(/Your verification for "Headcount 2026" has been sent to HR/)).toBeInTheDocument();
  }, 30_000);

  it('shows an HR query and a salary hold', async () => {
    mockedGet.mockResolvedValue({ data: [mine({ status: 'QUERIED', queryNote: 'Upload your ID', salaryHeld: true, pastClose: true })] });
    render(<MemoryRouter><VerificationPage /></MemoryRouter>);

    expect(await screen.findByText(/HR queried your submission: Upload your ID/)).toBeInTheDocument();
    expect(screen.getByText(/Your salary is on hold pending verification/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Check and resubmit' })).toBeInTheDocument();
  });

  it('says so when nothing is open', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    render(<MemoryRouter><VerificationPage /></MemoryRouter>);
    expect(await screen.findByText('No verification exercise open')).toBeInTheDocument();
  });
});

describe('ProgressDialog', () => {
  const progress = (over: Partial<ManagedExercise> = {}): Progress => ({
    exercise: exercise(over),
    units: [{ unitId: 1, unitName: 'Physics', counts }],
    rows: [
      row({ corrections: ['Grade level and step: Grade level 8, Step 4'], changeRequestIds: [77], missingDocuments: ['IDENTIFICATION'] }),
      row({ staffProfileId: 11, staffName: 'Bola Ade', staffNumber: 'UNI/002', status: 'NOT_STARTED', submissionId: null, submittedAt: null }),
      row({ staffProfileId: 12, staffName: 'Chidi Eze', staffNumber: 'UNI/003', status: 'ACCEPTED', submissionId: 102 }),
    ],
  });

  it('shows progress per unit and lets HR query a submission with a note', async () => {
    mockedGet.mockResolvedValue({ data: progress() });
    mockedPost.mockResolvedValue({ data: {} });
    render(<ConfirmProvider><ProgressDialog exerciseId={5} onClose={() => {}} onChanged={() => {}} /></ConfirmProvider>);

    expect(await screen.findByText('1 verified')).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: 'Physics' })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('tab', { name: /Submissions/ }));
    expect(screen.getByText('Grade level and step: Grade level 8, Step 4')).toBeInTheDocument();
    expect(screen.getByText(/request #77/)).toBeInTheDocument();
    expect(screen.getByText('Missing: Identification')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Query' }));
    const send = screen.getByRole('button', { name: 'Send query' });
    expect(send).toBeDisabled();
    await userEvent.type(screen.getByLabelText('What needs putting right?'), 'Upload your ID');
    await userEvent.click(send);
    expect(mockedPost).toHaveBeenCalledWith('/api/verification/submissions/100/query', { note: 'Upload your ID' });
    expect(await screen.findByText('Sent the query back to Ada Obi.')).toBeInTheDocument();
  }, 30_000);

  it('accepts a submission', async () => {
    mockedGet.mockResolvedValue({ data: progress() });
    mockedPost.mockResolvedValue({ data: {} });
    render(<ConfirmProvider><ProgressDialog exerciseId={5} onClose={() => {}} onChanged={() => {}} /></ConfirmProvider>);

    await userEvent.click(await screen.findByRole('tab', { name: /Submissions/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Accept' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/verification/submissions/100/accept', {});
  });

  it('holds the salary of staff who did not verify, only after the close date', async () => {
    mockedGet.mockResolvedValue({ data: progress() });
    const { unmount } = render(<ConfirmProvider><ProgressDialog exerciseId={5} onClose={() => {}} onChanged={() => {}} /></ConfirmProvider>);
    await userEvent.click(await screen.findByRole('tab', { name: /Not verified/ }));
    expect(screen.getByText(/you can hold their salary/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Hold salary pending verification' })).not.toBeInTheDocument();
    unmount();

    mockedGet.mockResolvedValue({ data: progress({ pastClose: true }) });
    mockedPost.mockResolvedValue({ data: { held: 1, alreadyHeld: 0 } });
    render(<ConfirmProvider><ProgressDialog exerciseId={5} onClose={() => {}} onChanged={() => {}} /></ConfirmProvider>);
    await userEvent.click(await screen.findByRole('tab', { name: /Not verified/ }));
    expect(screen.getByText(/may be ghost workers/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Bola Ade' }));
    await userEvent.click(screen.getByRole('button', { name: 'Hold salary pending verification' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Hold salary' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/verification/exercises/5/hold-salary', { staffProfileIds: [11] });
    expect(await screen.findByText('Salary held for 1.')).toBeInTheDocument();
  }, 30_000);
});

describe('ManageVerificationPage', () => {
  it('lists exercises and salary holds, and lifts a hold with a reason', async () => {
    mockedGet.mockImplementation((url: string) => Promise.resolve({
      data: url === '/api/verification/exercises' ? [exercise(), exercise({ id: 6, title: 'Draft check', status: 'DRAFT' })]
        : url === '/api/verification/holds' ? [{
          id: 9, staffProfileId: 11, staffName: 'Bola Ade', staffNumber: 'UNI/002', unitName: 'Registry', exerciseId: 5,
          exerciseTitle: 'Headcount 2026', reason: 'Salary held pending verification', placedAt: '2026-12-21T09:00:00Z', placedBy: 'Hana',
        }] : [],
    }));
    mockedPost.mockResolvedValue({ data: {} });
    render(<ConfirmProvider><MemoryRouter><ManageVerificationPage /></MemoryRouter></ConfirmProvider>);

    expect(await screen.findByRole('button', { name: '1 of 3 verified' })).toBeInTheDocument();
    expect(screen.getByText('Draft')).toBeInTheDocument();
    expect(await screen.findByText('Salary held pending verification')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Lift' }));
    await userEvent.type(screen.getByLabelText('Why is the hold lifted?'), 'Seen in person');
    await userEvent.click(screen.getByRole('button', { name: 'Lift hold' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/verification/holds/9/lift', { note: 'Seen in person' });
    expect(await screen.findByText('Lifted the salary hold on Bola Ade.')).toBeInTheDocument();
  }, 30_000);
});
