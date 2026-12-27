import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyWelfarePage } from './MyWelfarePage';
import { WelfarePage } from './WelfarePage';
import type { WelfareAmount, WelfareRequest } from './types';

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

const amounts: WelfareAmount[] = [
  { type: 'BEREAVEMENT', label: 'Bereavement of a close relative', amount: 50000 },
  { type: 'WEDDING', label: 'Wedding', amount: 20000 },
  { type: 'CHILDBIRTH', label: 'Childbirth', amount: null },
  { type: 'SERIOUS_ILLNESS', label: 'Serious illness', amount: 30000 },
  { type: 'OTHER', label: 'Other', amount: null },
];

const request: WelfareRequest = {
  id: 50, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', type: 'BEREAVEMENT',
  typeLabel: 'Bereavement of a close relative', note: 'My father passed away', hasDocument: false, documentName: null,
  raisedBy: 'ada', raisedByHr: false, status: 'SUBMITTED', amount: null, standardAmount: 50000, decidedBy: null,
  decidedAt: null, decisionNote: null, paidOn: null, paymentReference: null, createdAt: '2027-03-01T10:00:00Z',
};

describe('MyWelfarePage', () => {
  it('sends a request with a note and a document, showing the standard amount', async () => {
    serve({ '/api/welfare/mine': { requests: [], amounts } });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyWelfarePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Ask for welfare support' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('The standard welfare payment is ₦50,000.00.')).toBeInTheDocument();
    await userEvent.type(within(dialog).getByLabelText('A short note'), 'My father passed away');
    const doc = new File(['x'], 'certificate.pdf', { type: 'application/pdf' });
    await userEvent.upload(within(dialog).getByLabelText('Supporting document'), doc);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalled());
    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/welfare/mine');
    expect(JSON.parse(await readBlob((form as FormData).get('data') as Blob))).toEqual({ type: 'BEREAVEMENT', note: 'My father passed away' });
    expect((form as FormData).get('file')).toBe(doc);
    expect(await screen.findByText('Request sent. HR will review it and tell you the decision.')).toBeInTheDocument();
  });

  it('lists requests with their status and payment', async () => {
    serve({ '/api/welfare/mine': { requests: [{ ...request, status: 'PAID', amount: 50000, paidOn: '2027-03-05', paymentReference: 'TRF-9' }], amounts } });
    render(<MemoryRouter><MyWelfarePage /></MemoryRouter>);
    expect(await screen.findByText('Paid')).toBeInTheDocument();
    expect(screen.getByText(/ref TRF-9/)).toBeInTheDocument();
    expect(screen.getByText('₦50,000.00')).toBeInTheDocument();
  });
});

describe('WelfarePage', () => {
  it('approving at a different amount needs a reason', async () => {
    serve({ '/api/welfare/requests': [request], '/api/welfare/amounts': amounts });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><WelfarePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Approve' }));
    const dialog = await screen.findByRole('dialog');
    const amount = within(dialog).getByLabelText('Amount to pay');
    expect(amount).toHaveValue(50000);
    await userEvent.clear(amount);
    await userEvent.type(amount, '60000');
    const approve = within(dialog).getByRole('button', { name: 'Approve' });
    expect(approve).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText('Why the amount differs'), 'Two parents lost');
    await userEvent.click(approve);

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/welfare/requests/50/approve', { amount: 60000, note: 'Two parents lost' }));
  });

  it('records payment of an approved request', async () => {
    serve({ '/api/welfare/requests': [{ ...request, status: 'APPROVED', amount: 50000 }], '/api/welfare/amounts': amounts });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><WelfarePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Record payment' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('Payment reference'), 'TRF-9');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Record payment' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/welfare/requests/50/paid', expect.objectContaining({ reference: 'TRF-9' })));
  });

  it('HR sets the standard amounts; Other is always case by case', async () => {
    serve({ '/api/welfare/requests': [], '/api/welfare/amounts': amounts });
    mockedPut.mockResolvedValue({ data: amounts });
    render(<MemoryRouter><WelfarePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: 'Amounts per type' }));
    expect(screen.queryByLabelText('Other')).not.toBeInTheDocument();
    await userEvent.type(screen.getByLabelText('Childbirth'), '25000');
    await userEvent.click(screen.getByRole('button', { name: 'Save amounts' }));

    await waitFor(() => expect(mockedPut).toHaveBeenCalledWith('/api/welfare/amounts', {
      amounts: [
        { type: 'BEREAVEMENT', amount: 50000 }, { type: 'WEDDING', amount: 20000 },
        { type: 'CHILDBIRTH', amount: 25000 }, { type: 'SERIOUS_ILLNESS', amount: 30000 },
      ],
    }));
  });

  it('HR raises a request for a chosen staff member', async () => {
    serve({ '/api/welfare/requests': [], '/api/welfare/amounts': amounts, '/api/welfare/staff': [{ id: 10, staffName: 'Ada Obi', staffNumber: 'UI/1' }] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><WelfarePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Raise for a staff member' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByLabelText('Staff member'));
    await userEvent.click(await screen.findByRole('option', { name: 'Ada Obi (UI/1)' }));
    await userEvent.type(within(dialog).getByLabelText('A short note'), 'Family told HR');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Send' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalled());
    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/welfare/requests');
    expect(JSON.parse(await readBlob((form as FormData).get('data') as Blob))).toEqual({ type: 'BEREAVEMENT', note: 'Family told HR', staffProfileId: 10 });
  });
});
