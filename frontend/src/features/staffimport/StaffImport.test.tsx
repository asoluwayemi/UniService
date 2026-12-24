import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { StaffImportPage } from './StaffImportPage';
import type { ImportSummary, Preview } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedDelete = httpClient.delete as Mock;

function preview(over: Partial<Preview> = {}): Preview {
  return {
    id: 7, fileName: 'staff.csv', totalRows: 3, newRows: 1, updateRows: 1, unchangedRows: 0, errorRows: 1,
    ignoredColumns: ['Notes'], setPasswordLinksAvailable: true,
    rows: [
      { rowNumber: 2, staffNumber: 'UNI/002', name: 'Bola Bello', action: 'NEW', changes: [], errors: [] },
      { rowNumber: 3, staffNumber: 'UNI/001', name: 'Ada Obi', action: 'UPDATE', changes: ['Unit', 'Designation'], errors: [] },
      {
        rowNumber: 4, staffNumber: 'UNI/003', name: 'Chi', action: 'ERROR', changes: [],
        errors: [{ column: 'Email', message: 'Same email as row 2' }, { column: 'Unit', message: 'Unknown unit "XYZ"' }],
      },
    ],
    ...over,
  };
}

function summary(over: Partial<ImportSummary> = {}): ImportSummary {
  return {
    id: 7, fileName: 'staff.csv', status: 'IMPORTED', mode: 'SKIP_ERRORS', totalRows: 3, newRows: 1, updateRows: 1,
    unchangedRows: 0, errorRows: 1, createdCount: 1, updatedCount: 1, skippedCount: 1, linksSent: 1,
    uploadedBy: 'Hauwa Rufai', uploadedAt: '2026-12-24T09:00:00Z', importedBy: 'Hauwa Rufai',
    importedAt: '2026-12-24T09:05:00Z', hasErrorReport: true, ...over,
  };
}

async function uploadFile() {
  const input = screen.getByLabelText('CSV file') as HTMLInputElement;
  fireEvent.change(input, { target: { files: [new File(['Staff number\nUNI/002\n'], 'staff.csv', { type: 'text/csv' })] } });
  await userEvent.click(screen.getByRole('button', { name: 'Check file' }));
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedDelete.mockReset();
  vi.spyOn(window, 'confirm').mockReturnValue(true);
});

afterEach(() => vi.restoreAllMocks());

describe('StaffImportPage', () => {
  it('previews an upload with every problem listed, and starts on the problem rows', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    mockedPost.mockResolvedValue({ data: preview() });
    render(<MemoryRouter><StaffImportPage /></MemoryRouter>);

    expect(await screen.findByText('No imports yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Check file' })).toBeDisabled();
    await uploadFile();

    expect(mockedPost).toHaveBeenCalledWith('/api/staff-imports/preview', expect.any(FormData));
    expect(await screen.findByText('Preview of staff.csv')).toBeInTheDocument();
    expect(screen.getByText('1 with problems')).toBeInTheDocument();
    expect(screen.getByText(/were ignored: Notes/)).toBeInTheDocument();
    expect(screen.getByText(/email with a link to set their password/)).toBeInTheDocument();
    expect(screen.getByText('Same email as row 2')).toBeInTheDocument();
    expect(screen.getByText('Unknown unit "XYZ"')).toBeInTheDocument();
    expect(screen.queryByText('Bola Bello')).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'All' }));
    expect(screen.getByText('Bola Bello')).toBeInTheDocument();
    expect(screen.getByText('Changes: Unit, Designation')).toBeInTheDocument();
  });

  it('cannot import all-or-nothing while rows have problems', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    mockedPost.mockResolvedValue({ data: preview() });
    render(<MemoryRouter><StaffImportPage /></MemoryRouter>);
    await uploadFile();
    await screen.findByText('Preview of staff.csv');

    const importButton = screen.getByRole('button', { name: 'Import 2 rows' });
    expect(importButton).toBeEnabled();
    await userEvent.click(screen.getByLabelText(/All or nothing/));
    expect(importButton).toBeDisabled();
    expect(screen.getByText(/Fix the rows with problems/)).toBeInTheDocument();
  });

  it('imports the valid rows and shows the result and history', async () => {
    mockedGet.mockResolvedValueOnce({ data: [] }).mockResolvedValue({ data: [summary()] });
    mockedPost.mockResolvedValueOnce({ data: preview() }).mockResolvedValueOnce({ data: summary() });
    render(<MemoryRouter><StaffImportPage /></MemoryRouter>);
    await uploadFile();
    await screen.findByText('Preview of staff.csv');

    await userEvent.click(screen.getByRole('button', { name: 'Import 2 rows' }));

    await waitFor(() => expect(mockedPost).toHaveBeenLastCalledWith('/api/staff-imports/7/apply', { mode: 'SKIP_ERRORS' }));
    expect(await screen.findByText(/1 added, 1 updated, 1 left out\. 1 new staff were emailed/)).toBeInTheDocument();
    expect(screen.queryByText('Preview of staff.csv')).not.toBeInTheDocument();
    const historyRow = (await screen.findByText('Imported (valid rows)')).closest('tr')!;
    expect(within(historyRow).getByRole('button', { name: 'Problems (1)' })).toBeInTheDocument();
  });

  it('shows why an import was refused', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    mockedPost.mockResolvedValueOnce({ data: preview({ errorRows: 0, rows: preview().rows.slice(0, 2) }) })
      .mockRejectedValueOnce({ response: { data: { message: 'A staff number was taken meanwhile' } } });
    render(<MemoryRouter><StaffImportPage /></MemoryRouter>);
    await uploadFile();
    await screen.findByText('Preview of staff.csv');

    expect(screen.queryByRole('button', { name: 'Download problem report' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Import 2 rows' }));
    await waitFor(() => expect(mockedPost).toHaveBeenLastCalledWith('/api/staff-imports/7/apply', { mode: 'ALL_OR_NOTHING' }));
    expect(await screen.findByText('A staff number was taken meanwhile')).toBeInTheDocument();
    expect(screen.getByText('Preview of staff.csv')).toBeInTheDocument();
  });

  it('warns when no set-password link can be sent, and discards a preview', async () => {
    mockedGet.mockResolvedValue({ data: [] });
    mockedPost.mockResolvedValue({ data: preview({ setPasswordLinksAvailable: false }) });
    mockedDelete.mockResolvedValue({});
    render(<MemoryRouter><StaffImportPage /></MemoryRouter>);
    await uploadFile();

    expect(await screen.findByText(/email is not set up/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Discard' }));
    expect(mockedDelete).toHaveBeenCalledWith('/api/staff-imports/7');
    await waitFor(() => expect(screen.queryByText('Preview of staff.csv')).not.toBeInTheDocument());
  });

  it('downloads the template through the API', async () => {
    mockedGet.mockImplementation((url: string) => Promise.resolve({ data: url.endsWith('/template') ? new Blob(['x']) : [] }));
    const createUrl = vi.fn(() => 'blob:template');
    Object.assign(URL, { createObjectURL: createUrl, revokeObjectURL: vi.fn() });
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    render(<MemoryRouter><StaffImportPage /></MemoryRouter>);

    await userEvent.click(screen.getByRole('button', { name: 'Download template' }));
    await waitFor(() => expect(click).toHaveBeenCalled());
    expect(mockedGet).toHaveBeenCalledWith('/api/staff-imports/template', { responseType: 'blob' });
  });
});
