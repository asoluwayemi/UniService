import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyPropertyPage } from './MyPropertyPage';
import { PropertyPage } from './PropertyPage';
import { returnSummary, type Assignment, type Options, type PropertyItem } from './types';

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

const laptop: PropertyItem = {
  id: 5, tagNumber: 'LT-1', name: 'Dell laptop', category: 'LAPTOP', serialNumber: 'SN123', description: null,
  condition: 'GOOD', location: 'Room 4', orgUnitId: null, orgUnitName: 'Physics', purchaseDate: '2025-01-10',
  purchaseValue: 450000, status: 'IN_STORE', holder: null,
};

const keyItem: PropertyItem = {
  ...laptop, id: 6, tagNumber: 'KY-7', name: 'Office key', category: 'KEY', serialNumber: null, status: 'ISSUED',
  purchaseValue: null,
  holder: {
    assignmentId: 70, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', issuedOn: '2026-10-01',
    expectedReturnOn: '2026-11-01', overdue: true,
  },
};

const options: Options = {
  staff: [{ id: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics' }],
  units: [{ id: 3, name: 'Physics' }],
};

const loan: Assignment = {
  id: 70, itemId: 6, tagNumber: 'KY-7', itemName: 'Office key', category: 'KEY', serialNumber: null,
  staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', issuedOn: '2026-10-01', conditionOut: 'GOOD',
  expectedReturnOn: '2026-11-01', issueNotes: 'Room 12', issuedBy: 'Hauwa Bello', returnedOn: null, conditionIn: null,
  returnOutcome: null, returnNotes: null, receivedBy: null, overdue: true,
};

function serve(routes: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) =>
    url in routes ? Promise.resolve({ data: routes[url] }) : Promise.reject(new Error(`unexpected GET ${url}`)),
  );
}

describe('PropertyPage', () => {
  it('lists the register with holders, overdue items and filters', async () => {
    serve({ '/api/property/items': [laptop, keyItem], '/api/property/options': options });
    render(<MemoryRouter><PropertyPage /></MemoryRouter>);

    expect(await screen.findByText('Dell laptop')).toBeInTheDocument();
    expect(screen.getByText('2 items · 1 issued · 1 overdue for return')).toBeInTheDocument();
    const keyRow = screen.getByText('Office key').closest('tr')!;
    expect(within(keyRow).getByText('Ada Obi (UI/1)')).toBeInTheDocument();
    expect(within(keyRow).getByText('Overdue')).toBeInTheDocument();
    expect(within(keyRow).getByRole('button', { name: 'Return' })).toBeInTheDocument();
    expect(within(keyRow).queryByRole('button', { name: 'Delete KY-7' })).not.toBeInTheDocument();

    await userEvent.type(screen.getByPlaceholderText(/Search tag/), 'ada');
    expect(screen.queryByText('Dell laptop')).not.toBeInTheDocument();
    expect(screen.getByText('Office key')).toBeInTheDocument();
  });

  it('adds an item to the register', async () => {
    serve({ '/api/property/items': [], '/api/property/options': options });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><PropertyPage /></MemoryRouter>);

    expect(await screen.findByText('No property recorded yet')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Add property' }));
    const dialog = await screen.findByRole('dialog');
    const add = within(dialog).getByRole('button', { name: 'Add item' });
    expect(add).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText(/Tag number/), 'LT-2');
    await userEvent.type(within(dialog).getByLabelText(/^Name/), 'HP laptop');
    await userEvent.type(within(dialog).getByLabelText(/Purchase value/), '300000');
    await userEvent.click(add);

    const [url, body] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/property/items');
    expect(body).toMatchObject({ tagNumber: 'LT-2', name: 'HP laptop', category: 'LAPTOP', purchaseValue: 300000, status: 'IN_STORE' });
    expect(await screen.findByText('LT-2 added to the register.')).toBeInTheDocument();
  }, 15000);

  it('issues an item in store to a staff member', async () => {
    serve({ '/api/property/items': [laptop], '/api/property/options': options });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><PropertyPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Issue' }));
    const dialog = await screen.findByRole('dialog');
    const issue = within(dialog).getByRole('button', { name: 'Issue item' });
    expect(issue).toBeDisabled();
    await userEvent.click(within(dialog).getByLabelText(/Staff member/));
    await userEvent.click(await screen.findByRole('option', { name: /Ada Obi/ }));
    await userEvent.click(issue);

    const [url, body] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/property/items/5/issue');
    expect(body).toMatchObject({ staffProfileId: 10, conditionOut: 'GOOD', expectedReturnOn: null });
    expect(await screen.findByText('LT-1 issued to Ada Obi.')).toBeInTheDocument();
  });

  it('records a return with the condition it came back in', async () => {
    serve({ '/api/property/items': [keyItem], '/api/property/options': options });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><PropertyPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Return' }));
    const dialog = await screen.findByRole('dialog');
    const save = within(dialog).getByRole('button', { name: 'Record return' });
    expect(save).toBeDisabled();
    await userEvent.click(within(dialog).getByLabelText(/Condition in/));
    await userEvent.click(await screen.findByRole('option', { name: 'Fair' }));
    await userEvent.click(save);

    const [url, body] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/property/items/6/return');
    expect(body).toMatchObject({ conditionIn: 'FAIR', outcome: 'IN_STORE' });
    expect(await screen.findByText('KY-7 returned.')).toBeInTheDocument();
  });

  it('shows the error when the server refuses', async () => {
    serve({ '/api/property/items': [keyItem], '/api/property/options': options });
    mockedPost.mockRejectedValue({ response: { data: { message: 'The return date cannot be in the future' } } });
    render(<MemoryRouter><PropertyPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Return' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByLabelText(/What happens to it/));
    await userEvent.click(await screen.findByRole('option', { name: /record it lost/ }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Record lost' }));

    expect(mockedPost.mock.calls[0][1]).toMatchObject({ outcome: 'LOST', conditionIn: null });
    expect(await within(dialog).findByText('The return date cannot be in the future')).toBeInTheDocument();
  });

  it('shows an item history and a staff member history', async () => {
    serve({
      '/api/property/items': [keyItem], '/api/property/options': options,
      '/api/property/items/6/history': [loan], '/api/property/staff/10/history': [loan],
    });
    render(<MemoryRouter><PropertyPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'History of KY-7' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Ada Obi (UI/1)')).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Close' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await userEvent.click(screen.getByRole('tab', { name: 'By staff member' }));
    await userEvent.click(screen.getByLabelText('Staff member'));
    await userEvent.click(await screen.findByRole('option', { name: /Ada Obi/ }));
    expect(await screen.findByText('Holds 1 item now.')).toBeInTheDocument();
    expect(screen.getByText('Office key · KY-7')).toBeInTheDocument();
  });
});

describe('MyPropertyPage', () => {
  it('lists what the staff member holds and what they returned', async () => {
    const returned: Assignment = {
      ...loan, id: 71, itemName: 'Projector', tagNumber: 'PJ-1', returnedOn: '2026-12-01', conditionIn: 'GOOD',
      returnOutcome: 'IN_STORE', receivedBy: 'Hauwa Bello', overdue: false,
    };
    serve({ '/api/property/mine': [loan, returned] });
    render(<MemoryRouter><MyPropertyPage /></MemoryRouter>);

    expect(await screen.findByRole('heading', { name: 'Office key' })).toBeInTheDocument();
    expect(screen.getByText('Overdue')).toBeInTheDocument();
    expect(screen.getByText(/Key · Tag KY-7/)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Returned' })).toBeInTheDocument();
    expect(screen.getByText('Projector · PJ-1')).toBeInTheDocument();
  });

  it('says so when the staff member holds nothing', async () => {
    serve({ '/api/property/mine': [] });
    render(<MemoryRouter><MyPropertyPage /></MemoryRouter>);
    expect(await screen.findByText('You hold no university property')).toBeInTheDocument();
  });
});

describe('returnSummary', () => {
  it('describes each way a loan can end', () => {
    expect(returnSummary(loan)).toBe('Overdue');
    expect(returnSummary({ ...loan, overdue: false })).toBe('Still held');
    expect(returnSummary({ ...loan, returnedOn: '2026-12-01', conditionIn: 'POOR', returnOutcome: 'UNDER_REPAIR' }))
      .toBe('Returned 1 Dec 2026 · Poor · sent for repair');
    expect(returnSummary({ ...loan, returnedOn: '2026-12-01', returnOutcome: 'LOST' })).toBe('Recorded lost 1 Dec 2026');
  });
});
