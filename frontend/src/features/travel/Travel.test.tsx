import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyTravelPage } from './MyTravelPage';
import { TravelApprovalsPage } from './TravelApprovalsPage';
import { TravelManagePage } from './TravelManagePage';
import type { ManageList, TravelRequest } from './types';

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

function trip(over: Partial<TravelRequest> = {}): TravelRequest {
  return {
    id: 40, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics',
    purpose: 'CONFERENCE', purposeDetails: 'Present a paper', destination: 'Lagos', international: false,
    departureDate: '2027-01-10', returnDate: '2027-01-14', days: 5, transportMode: 'AIR', fundingSource: 'TETFund',
    estimatedCost: 350000, costLines: [{ category: 'TRANSPORT', description: 'Flight', amount: 350000 }],
    supportingDocument: null, status: 'PENDING_HEAD', headApproverName: 'Bayo Ade', headDecidedBy: null,
    headDecidedAt: null, headAmount: null, headComment: null, finalDecidedBy: null, finalDecidedAt: null,
    approvedAmount: null, finalComment: null, createdAt: '2026-12-20T09:00:00Z', withdrawnAt: null,
    reportDueDate: null, reportOverdue: false, reportSummary: null, reportActualCost: null, reportDocument: null,
    reportSubmittedAt: null, leaveOverlaps: [],
    ...over,
  };
}

describe('MyTravelPage', () => {
  it('sends a request with its cost lines as JSON and the document as a file', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    mockedPost.mockResolvedValue({ data: trip() });
    render(<MemoryRouter><MyTravelPage /></MemoryRouter>);

    expect(await screen.findByText('No travel requests yet')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'New travel request' }));
    const dialog = screen.getByRole('dialog');
    const send = within(dialog).getByRole('button', { name: 'Send request' });
    expect(send).toBeDisabled();

    fireEvent.change(within(dialog).getByLabelText(/What the trip is for/), { target: { value: 'Present a paper' } });
    fireEvent.change(within(dialog).getByLabelText(/Destination/), { target: { value: 'Lagos' } });
    fireEvent.change(within(dialog).getByLabelText(/Departure date/), { target: { value: '2027-01-10' } });
    fireEvent.change(within(dialog).getByLabelText(/Return date/), { target: { value: '2027-01-14' } });
    fireEvent.change(within(dialog).getByLabelText(/Funding source/), { target: { value: 'TETFund' } });
    fireEvent.change(within(dialog).getByLabelText('Transport amount'), { target: { value: '150000' } });
    fireEvent.change(within(dialog).getByLabelText('Accommodation amount'), { target: { value: '200000' } });
    expect(within(dialog).getByText('Total ₦350,000.00')).toBeInTheDocument();
    const file = new File(['pdf'], 'invite.pdf', { type: 'application/pdf' });
    await userEvent.upload(within(dialog).getByLabelText('Supporting document'), file);
    await userEvent.click(send);

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/travel/mine');
    const data = JSON.parse(await readBlob((form as FormData).get('data') as Blob));
    expect(data).toMatchObject({ purpose: 'CONFERENCE', destination: 'Lagos', departureDate: '2027-01-10', returnDate: '2027-01-14' });
    expect(data.costLines).toEqual([
      { category: 'TRANSPORT', description: null, amount: 150000 },
      { category: 'ACCOMMODATION', description: null, amount: 200000 },
    ]);
    expect((form as FormData).get('file')).toBe(file);
    expect(await screen.findByText('Request sent to Bayo Ade.')).toBeInTheDocument();
  }, 30000);

  it('lets the traveller withdraw a pending request', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    mockedGet.mockResolvedValue({ data: [trip()] });
    mockedPost.mockResolvedValue({ data: trip({ status: 'WITHDRAWN' }) });
    render(<MemoryRouter><MyTravelPage /></MemoryRouter>);

    expect(await screen.findByText('With head of unit')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Withdraw' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/travel/mine/40/withdraw');
  }, 30000);

  it('asks for an overdue trip report and files it', async () => {
    const done = trip({
      status: 'APPROVED', departureDate: '2026-11-20', returnDate: '2026-11-24', approvedAmount: 300000,
      reportDueDate: '2026-12-08', reportOverdue: true,
    });
    mockedGet.mockResolvedValue({ data: [done] });
    mockedPost.mockResolvedValue({ data: done });
    render(<MemoryRouter><MyTravelPage /></MemoryRouter>);

    expect(await screen.findByText(/Your trip report for Lagos is overdue/)).toBeInTheDocument();
    expect(screen.getByText('Report overdue')).toBeInTheDocument();
    await userEvent.click(screen.getAllByRole('button', { name: 'File report' })[0]);
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/What happened on the trip/), { target: { value: 'Presented the paper' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'File report' }));

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/travel/mine/40/report');
    expect((form as FormData).get('summary')).toBe('Presented the paper');
    expect((form as FormData).get('actualCost')).toBe('300000');
  }, 30000);
});

describe('TravelApprovalsPage', () => {
  it('shows overlapping leave and needs a reason to decline', async () => {
    const t = trip({ leaveOverlaps: [{ leaveId: 7, leaveType: 'ANNUAL', startDate: '2027-01-13', endDate: '2027-01-20' }] });
    mockedGet.mockResolvedValue({ data: [t] });
    mockedPost.mockResolvedValue({ data: { ...t, status: 'REJECTED' } });
    render(<MemoryRouter><TravelApprovalsPage /></MemoryRouter>);

    expect(await screen.findByText('Overlaps leave')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Decide' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText(/overlaps approved leave/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Do not approve' }));
    const record = within(dialog).getByRole('button', { name: 'Record decision' });
    expect(record).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: 'No budget' } });
    await userEvent.click(record);

    expect(mockedPost).toHaveBeenCalledWith('/api/travel/queue/40/decide', { approve: false, amount: null, comment: 'No budget' });
    expect(await screen.findByText(/told the trip was not approved/)).toBeInTheDocument();
  }, 30000);

  it('approves a lower amount', async () => {
    mockedGet.mockResolvedValue({ data: [trip()] });
    mockedPost.mockResolvedValue({ data: trip({ status: 'PENDING_HR', headAmount: 300000 }) });
    render(<MemoryRouter><TravelApprovalsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Decide' }));
    const dialog = screen.getByRole('dialog');
    const amount = within(dialog).getByLabelText(/Approved amount/);
    fireEvent.change(amount, { target: { value: '400000' } });
    expect(within(dialog).getAllByRole('button', { name: 'Approve' })[1]).toBeDisabled();
    fireEvent.change(amount, { target: { value: '300000' } });
    await userEvent.click(within(dialog).getAllByRole('button', { name: 'Approve' })[1]);

    expect(mockedPost).toHaveBeenCalledWith('/api/travel/queue/40/decide', { approve: true, amount: 300000, comment: null });
  }, 30000);
});

describe('TravelManagePage', () => {
  const list = (requests: TravelRequest[], approved = 0): ManageList => ({
    requests, totals: { count: requests.length, estimated: 350000, approved, actual: 0 },
  });

  it('shows the final-decision queue, totals of approved cost and overdue reports', async () => {
    const waiting = trip({ status: 'PENDING_HR', headAmount: 300000 });
    const done = trip({ id: 41, staffName: 'Uche Eze', status: 'APPROVED', approvedAmount: 250000 });
    const late = trip({ id: 42, staffName: 'Femi Ojo', status: 'APPROVED', approvedAmount: 100000, reportOverdue: true, reportDueDate: '2026-12-01' });
    mockedGet.mockImplementation((url: string, config?: { params?: Record<string, unknown> }) => {
      if (url === '/api/travel/manage/overdue-reports') return Promise.resolve({ data: [late] });
      if (url === '/api/travel/manage/units') return Promise.resolve({ data: [{ id: 101, name: 'Physics' }] });
      if (config?.params?.status === 'PENDING_HR') return Promise.resolve({ data: list([waiting]) });
      if (config?.params?.status === 'APPROVED') return Promise.resolve({ data: list([done], 250000) });
      return Promise.resolve({ data: list([waiting, done], 250000) });
    });
    mockedPost.mockResolvedValue({ data: { ...waiting, status: 'APPROVED', approvedAmount: 300000 } });
    render(<MemoryRouter><TravelManagePage /></MemoryRouter>);

    expect(await screen.findByRole('tab', { name: 'To decide (1)' })).toBeInTheDocument();
    await userEvent.click(await screen.findByRole('button', { name: 'Decide' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByLabelText(/Approved amount/)).toHaveValue(300000);
    await userEvent.click(within(dialog).getAllByRole('button', { name: 'Approve' })[1]);
    expect(mockedPost).toHaveBeenCalledWith('/api/travel/manage/40/decide', { approve: true, amount: 300000, comment: null });
    expect(await screen.findByText("Approved Ada Obi's trip for ₦300,000.00.")).toBeInTheDocument();

    await userEvent.click(screen.getByRole('tab', { name: 'All requests' }));
    expect(await screen.findByText('Approved cost')).toBeInTheDocument();
    expect(screen.getByText('₦250,000.00', { selector: 'h6' })).toBeInTheDocument();
    await userEvent.click(screen.getByLabelText('Status'));
    await userEvent.click(screen.getByRole('option', { name: 'Approved' }));
    expect(mockedGet).toHaveBeenCalledWith('/api/travel/manage', { params: { status: 'APPROVED' } });

    await userEvent.click(screen.getByRole('tab', { name: 'Overdue reports (1)' }));
    expect(await screen.findByText('Femi Ojo')).toBeInTheDocument();
    expect(screen.getByText(/Report was due/)).toBeInTheDocument();
  }, 30000);
});
