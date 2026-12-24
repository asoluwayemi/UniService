import { act, fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MySabbaticalPage } from './MySabbaticalPage';
import { SabbaticalApprovalsPage } from './SabbaticalApprovalsPage';
import { SabbaticalManagePage } from './SabbaticalManagePage';
import { ServiceBondCard } from './ServiceBondCard';
import type { Application, Eligibility, ManageList, ServiceBond } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

function readBlob(blob: Blob): Promise<string> {
  return new Promise((resolve) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.readAsText(blob);
  });
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

const eligible: Eligibility = {
  sabbaticalEligible: true, sabbaticalReasons: [], sabbaticalEligibleFrom: '2020-01-06', studyEligible: true,
  studyReasons: [], requiredYears: 6, yearsOfService: 12.9, serviceCountedFrom: '2014-01-06', maxSabbaticalMonths: 12,
  maxStudyMonths: 48, bondMultiplier: 2,
};

function bond(over: Partial<ServiceBond> = {}): ServiceBond {
  return {
    applicationId: 40, bondMonths: 48, signed: false, signedOn: null, document: null, resumptionDate: null,
    servedUntil: null, monthsServed: 0, monthsOwed: 48, served: false, leftOwing: false, ...over,
  };
}

function app(over: Partial<Application> = {}): Application {
  return {
    id: 40, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', kind: 'SABBATICAL',
    hostInstitution: 'University of Ghana', country: 'Ghana', programme: null, startDate: '2027-02-01',
    endDate: '2028-01-31', months: 12, workPlan: 'Write two papers', funding: 'TETFund', supportingDocument: null,
    status: 'PENDING_HEAD', headApproverName: 'Bayo Ade', headDecidedBy: null, headDecidedAt: null, headComment: null,
    deanApproverName: 'Chika Eze', deanDecidedBy: null, deanDecidedAt: null, deanComment: null, hrDecidedBy: null,
    hrDecidedAt: null, hrComment: null, createdAt: '2026-12-20T09:00:00Z', withdrawnAt: null, leaveRequestId: null,
    reports: [], reportsDue: [], reportOverdue: false, bond: null, resumptionDate: null, awaitingResumption: false,
    ...over,
  };
}

function mine(items: Application[], eligibility: Eligibility = eligible) {
  mockedGet.mockImplementation((url: string) =>
    Promise.resolve({ data: url === '/api/sabbatical/eligibility' ? eligibility : items }));
}

describe('MySabbaticalPage', () => {
  it('sends a study fellowship application as JSON with the document as a file', async () => {
    mine([]);
    mockedPost.mockResolvedValue({ data: app({ kind: 'STUDY_FELLOWSHIP', programme: 'PhD Physics' }) });
    render(<MemoryRouter><MySabbaticalPage /></MemoryRouter>);

    expect(await screen.findByText('No applications yet')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'New application' }));
    const dialog = screen.getByRole('dialog');
    const send = within(dialog).getByRole('button', { name: 'Send application' });
    expect(send).toBeDisabled();

    fireEvent.mouseDown(within(dialog).getByRole('combobox'));
    await userEvent.click(await screen.findByRole('option', { name: /Study fellowship/ }));
    expect(within(dialog).getByText(/bond to return and serve 2 times/)).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Degree programme/), { target: { value: 'PhD Physics' } });
    fireEvent.change(within(dialog).getByLabelText(/Host institution/), { target: { value: 'University of Ghana' } });
    fireEvent.change(within(dialog).getByLabelText(/Country/), { target: { value: 'Ghana' } });
    fireEvent.change(within(dialog).getByLabelText(/Start date/), { target: { value: '2027-02-01' } });
    fireEvent.change(within(dialog).getByLabelText(/End date/), { target: { value: '2029-01-31' } });
    fireEvent.change(within(dialog).getByLabelText(/Study plan/), { target: { value: 'Coursework then thesis' } });
    fireEvent.change(within(dialog).getByLabelText(/^Funding/), { target: { value: 'TETFund' } });
    const file = new File(['pdf'], 'admission.pdf', { type: 'application/pdf' });
    await userEvent.upload(within(dialog).getByLabelText('Supporting document'), file);
    await userEvent.click(send);

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/sabbatical/mine');
    const data = JSON.parse(await readBlob((form as FormData).get('data') as Blob));
    expect(data).toMatchObject({
      kind: 'STUDY_FELLOWSHIP', programme: 'PhD Physics', hostInstitution: 'University of Ghana', country: 'Ghana',
      startDate: '2027-02-01', endDate: '2029-01-31', funding: 'TETFund',
    });
    expect((form as FormData).get('file')).toBe(file);
    expect(await screen.findByText('Application sent to Bayo Ade.')).toBeInTheDocument();
  }, 30000);

  it('explains why the staff member cannot apply yet', async () => {
    mine([], {
      ...eligible, sabbaticalEligible: false, studyEligible: false,
      sabbaticalReasons: ['Your appointment has not been confirmed'], studyReasons: ['Your appointment has not been confirmed'],
    });
    render(<MemoryRouter><MySabbaticalPage /></MemoryRouter>);

    expect(await screen.findByText('Sabbatical leave: not yet')).toBeInTheDocument();
    expect(screen.getAllByText('Your appointment has not been confirmed')).toHaveLength(2);
    expect(screen.getByRole('button', { name: 'New application' })).toBeDisabled();
  });

  it('flags an overdue report and the unsigned bond, and files the report with the host report', async () => {
    mine([app({
      kind: 'STUDY_FELLOWSHIP', programme: 'PhD Physics', status: 'APPROVED', startDate: '2026-01-01', endDate: '2027-12-31',
      reportsDue: [{ periodNo: 1, dueDate: '2026-07-01', overdue: true }], reportOverdue: true, bond: bond(),
    })]);
    mockedPost.mockResolvedValue({ data: app() });
    render(<MemoryRouter><MySabbaticalPage /></MemoryRouter>);

    expect(await screen.findByText(/Progress report 1 for PhD Physics at University of Ghana was due/)).toBeInTheDocument();
    expect(screen.getByText(/Sign the bond for your study fellowship/)).toBeInTheDocument();
    expect(screen.getByText('Report overdue')).toBeInTheDocument();

    await userEvent.click(screen.getAllByRole('button', { name: 'File report' })[0]);
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/Summary of progress/), { target: { value: 'Passed qualifying exam' } });
    const host = new File(['pdf'], 'supervisor.pdf', { type: 'application/pdf' });
    await userEvent.upload(within(dialog).getByLabelText('Host institution report'), host);
    await userEvent.click(within(dialog).getByRole('button', { name: 'File report' }));

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/sabbatical/mine/40/reports');
    expect((form as FormData).get('summary')).toBe('Passed qualifying exam');
    expect((form as FormData).get('hostReport')).toBe(host);
    expect(await screen.findByText('Progress report filed. Thank you.')).toBeInTheDocument();
  }, 30000);
});

describe('SabbaticalApprovalsPage', () => {
  it('requires a reason to decline and recommends to the next step', async () => {
    mockedGet.mockResolvedValue({ data: [app()] });
    mockedPost.mockResolvedValue({ data: app({ status: 'PENDING_DEAN' }) });
    render(<MemoryRouter><SabbaticalApprovalsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Decide' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Do not approve' }));
    expect(within(dialog).getByText('Give a reason for not approving.')).toBeInTheDocument();
    expect(mockedPost).not.toHaveBeenCalled();

    await userEvent.click(within(dialog).getByRole('button', { name: 'Recommend' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/sabbatical/queue/40/decide', { approve: true, comment: null });
    expect(await screen.findByText('Application recommended and passed on.')).toBeInTheDocument();
  });
});

describe('SabbaticalManagePage', () => {
  const approvedStudy = app({
    kind: 'STUDY_FELLOWSHIP', programme: 'PhD Physics', status: 'APPROVED', startDate: '2025-01-06', endDate: '2026-12-01',
    bond: bond(), awaitingResumption: true, leaveRequestId: 77,
  });
  const list: ManageList = {
    applications: [app({ id: 41, status: 'PENDING_HR' }), approvedStudy],
    counts: { pendingHr: 1, awaitingBond: 1, overdueReports: 0, awaitingResumption: 1, owingService: 1 },
  };

  it('shows counts and records the signed bond with its upload', async () => {
    mockedGet.mockResolvedValue({ data: list });
    mockedPost.mockResolvedValue({ data: approvedStudy });
    render(<MemoryRouter><SabbaticalManagePage /></MemoryRouter>);

    expect(await screen.findByText('Bonds to record')).toBeInTheDocument();
    expect(screen.getByText('Return not recorded')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Record bond' }));
    const dialog = screen.getByRole('dialog');
    const save = within(dialog).getByRole('button', { name: 'Record bond' });
    expect(save).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Date signed/), { target: { value: '2025-01-02' } });
    const file = new File(['pdf'], 'bond.pdf', { type: 'application/pdf' });
    await userEvent.upload(within(dialog).getByLabelText('Signed bond'), file);
    await userEvent.click(save);

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/sabbatical/manage/40/bond');
    expect((form as FormData).get('signedOn')).toBe('2025-01-02');
    expect((form as FormData).get('file')).toBe(file);
    expect(await screen.findByText('Bond recorded.')).toBeInTheDocument();
  }, 30000);

  it('records the return and makes the final decision', async () => {
    mockedGet.mockResolvedValue({ data: list });
    mockedPost.mockResolvedValue({ data: app({ status: 'APPROVED' }) });
    render(<MemoryRouter><SabbaticalManagePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Record return' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText(/48 months of return of service are counted from this date/)).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Resumption date/), { target: { value: '2026-12-15' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Record return' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/sabbatical/manage/40/resumption', { resumptionDate: '2026-12-15' });

    await userEvent.click(await screen.findByRole('button', { name: 'Decide' }));
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Approve' }));
    expect(mockedPost).toHaveBeenLastCalledWith('/api/sabbatical/manage/41/decide', { approve: true, comment: null });
    expect(await screen.findByText('Approved and recorded as study leave.')).toBeInTheDocument();
  }, 30000);
});

describe('ServiceBondCard', () => {
  it('shows return of service still owed on the staff record', async () => {
    mockedGet.mockResolvedValue({ data: [bond({ signed: true, resumptionDate: '2025-01-06', servedUntil: '2029-01-06', monthsServed: 23, monthsOwed: 25 })] });
    render(<ServiceBondCard staffProfileId={10} />);

    expect(await screen.findByText(/25 of 48 months still owed/)).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/sabbatical/staff/10/bonds');
  });

  it('marks a leaver who left owing bond, and shows nothing when nothing is owed', async () => {
    mockedGet.mockResolvedValueOnce({ data: [bond({ leftOwing: true })] });
    const { unmount } = render(<ServiceBondCard staffProfileId={10} />);
    expect(await screen.findByText(/Left owing bond/)).toBeInTheDocument();
    unmount();

    mockedGet.mockResolvedValueOnce({ data: [] });
    let container!: HTMLElement;
    await act(async () => {
      container = render(<ServiceBondCard staffProfileId={11} />).container;
    });
    expect(container).toBeEmptyDOMElement();
  });
});
