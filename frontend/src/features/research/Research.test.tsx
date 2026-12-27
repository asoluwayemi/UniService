import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyResearchPage } from './MyResearchPage';
import { ResearchManagePage } from './ResearchManagePage';
import { ResearchOutputCard } from './ResearchOutputCard';
import type { Grant, GrantTotals, ImportPreview, Publication, PublicationStats, StaffOption } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

const staff: StaffOption[] = [
  { id: 10, name: 'Ada Obi', staffNumber: 'UI/10', department: 'Physics' },
  { id: 11, name: 'Tunde Bello', staffNumber: 'UI/11', department: 'Chemistry' },
];

function pub(over: Partial<Publication>): Publication {
  return {
    id: 1, category: 'JOURNAL', title: 'Malaria vectors in Ibadan',
    authors: [{ position: 1, name: 'Obi, Ada', staffProfileId: 10, staffName: 'Ada Obi' }, { position: 2, name: 'Bello, T.', staffProfileId: 11, staffName: 'Tunde Bello' }],
    venue: 'African Journal of Medicine', year: 2024, volume: '13', issue: '2', pages: '101-115', doi: '10.1/abc', url: null, documentUrl: null,
    indexedScopus: true, indexedWos: false, indexedOther: null, verified: true, verifiedAt: '2026-12-01T10:00:00Z', verifiedByName: 'Research Officer',
    showOnProfile: false, ownerId: 10, ownerName: 'Ada Obi', department: 'Physics', recordedByMe: true, ...over,
  };
}

function grant(over: Partial<Grant>): Grant {
  return {
    id: 300, title: 'Cassava drying', funder: 'TETFund', funderType: 'TETFUND', amount: 10000, currency: 'USD', rateToNaira: 1500, amountNaira: 15000000,
    startDate: '2026-01-01', endDate: '2027-12-31', status: 'AWARDED', piName: 'Ada Obi', externalPiName: null, description: null,
    recordedById: 10, recordedByName: 'Ada Obi', department: 'Physics',
    investigators: [{ staffProfileId: 10, name: 'Ada Obi', role: 'PRINCIPAL_INVESTIGATOR' }, { staffProfileId: 11, name: 'Tunde Bello', role: 'CO_INVESTIGATOR' }],
    reports: [{ id: 700, kind: 'INTERIM', dueDate: '2026-12-01', state: 'OVERDUE', submittedAt: null, summary: null, hasDocument: false }],
    canEdit: true, reportingLead: true, myRole: 'PRINCIPAL_INVESTIGATOR', ...over,
  };
}

function routes(map: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) => {
    const key = Object.keys(map).sort((a, b) => b.length - a.length).find((k) => url.startsWith(k));
    if (!key) return Promise.reject(new Error(`unexpected GET ${url}`));
    return Promise.resolve({ data: map[key] });
  });
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

describe('MyResearchPage', () => {
  it('lists own and co-authored publications with their verification', async () => {
    routes({
      '/api/research/publications/mine': [pub({}), pub({ id: 2, title: 'Soil carbon', verified: false, recordedByMe: false, ownerName: 'Tunde Bello', indexedScopus: false })],
      '/api/research/grants/mine': [],
      '/api/research/staff': staff,
    });
    render(<MemoryRouter><MyResearchPage /></MemoryRouter>);

    expect(await screen.findByText('Malaria vectors in Ibadan')).toBeInTheDocument();
    expect(screen.getByText('Verified')).toBeInTheDocument();
    expect(screen.getByText('Not verified yet')).toBeInTheDocument();
    expect(screen.getByText('Scopus')).toBeInTheDocument();
    expect(screen.getByText(/Recorded by Tunde Bello; you are a linked co-author/)).toBeInTheDocument();
    expect(screen.getByText('Obi, Ada, Bello, T. (2024). Malaria vectors in Ibadan. African Journal of Medicine 13(2), 101-115.')).toBeInTheDocument();
    // Only the one the user recorded can be edited.
    expect(screen.getAllByRole('button', { name: 'Edit' })).toHaveLength(1);

    mockedPut.mockResolvedValueOnce({ data: pub({ showOnProfile: true }) });
    await userEvent.click(screen.getByRole('switch', { name: 'Show Malaria vectors in Ibadan on my profile' }));
    expect(mockedPut).toHaveBeenCalledWith('/api/research/publications/1/profile', { show: true });
  }, 30000);

  it('adds a publication with ordered authors linked to staff', async () => {
    routes({ '/api/research/publications/mine': [], '/api/research/grants/mine': [], '/api/research/staff': staff });
    render(<MemoryRouter><MyResearchPage /></MemoryRouter>);
    expect(await screen.findByText('No publications yet')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Add publication' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText(/^Title/), 'Solar drying');
    await userEvent.type(within(dialog).getByLabelText('Author 1'), 'Ada Obi');
    await userEvent.click(within(dialog).getByRole('checkbox', { name: 'Scopus' }));
    mockedPost.mockResolvedValueOnce({ data: pub({ title: 'Solar drying' }) });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/research/publications', expect.objectContaining({
      title: 'Solar drying', category: 'JOURNAL', indexedScopus: true, authors: [{ name: 'Ada Obi', staffProfileId: null }],
    })));
  }, 30000);

  it('previews a BibTeX import and leaves out duplicates', async () => {
    routes({ '/api/research/publications/mine': [], '/api/research/grants/mine': [], '/api/research/staff': staff });
    render(<MemoryRouter><MyResearchPage /></MemoryRouter>);
    await screen.findByText('No publications yet');
    await userEvent.click(screen.getByRole('button', { name: 'Import BibTeX / RIS' }));
    const dialog = await screen.findByRole('dialog');

    const base = { category: 'JOURNAL' as const, year: 2024, venue: 'J', volume: null, issue: null, pages: null, doi: null, url: null, documentUrl: null,
      indexedScopus: false, indexedWos: false, indexedOther: null };
    const preview: ImportPreview = {
      format: 'BibTeX', duplicates: 1,
      rows: [
        { index: 0, publication: { ...base, title: 'Already there', authors: [{ name: 'Obi, A.', staffProfileId: 10 }] }, duplicate: true, duplicateReason: 'Same DOI', problems: [] },
        { index: 1, publication: { ...base, title: 'New paper', authors: [{ name: 'Obi, A.', staffProfileId: 10 }, { name: 'Bello, T.', staffProfileId: 11 }] }, duplicate: false, duplicateReason: null, problems: [] },
      ],
    };
    mockedPost.mockResolvedValueOnce({ data: preview });
    await userEvent.upload(within(dialog).getByLabelText('Reference file'), new File(['@article{x}'], 'refs.bib'));

    expect(await within(dialog).findByText('Already on your list')).toBeInTheDocument();
    expect(mockedPost).toHaveBeenCalledWith('/api/research/publications/import/preview', expect.any(FormData));
    expect(within(dialog).getByRole('checkbox', { name: 'Import Already there' })).not.toBeChecked();
    expect(within(dialog).getByRole('checkbox', { name: 'Import New paper' })).toBeChecked();

    mockedPost.mockResolvedValueOnce({ data: { saved: 1, skipped: 0, skippedTitles: [] } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Import 1' }));
    await waitFor(() => expect(mockedPost).toHaveBeenLastCalledWith('/api/research/publications/import', {
      publications: [preview.rows[1].publication],
    }));
    expect(await screen.findByText('1 publication imported.')).toBeInTheDocument();
  }, 30000);

  it('shows grants and lets the PI file a due report', async () => {
    routes({ '/api/research/publications/mine': [], '/api/research/grants/mine': [grant({})], '/api/research/staff': staff });
    render(<MemoryRouter><MyResearchPage /></MemoryRouter>);
    expect(await screen.findByText('A grant report is due. Open the Grants tab to file it.')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('tab', { name: /Grants/ }));
    expect(screen.getByText('Cassava drying')).toBeInTheDocument();
    expect(screen.getByText(/USD 10,000.00/)).toBeInTheDocument();
    expect(screen.getByText('Overdue')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'File report' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.upload(within(dialog).getByLabelText('Report document'), new File(['%PDF'], 'interim.pdf', { type: 'application/pdf' }));
    mockedPost.mockResolvedValueOnce({ data: grant({}) });
    await userEvent.click(within(dialog).getByRole('button', { name: 'File report' }));
    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/research/grants/300/reports/700', expect.any(FormData)));
  }, 30000);
});

describe('ResearchManagePage', () => {
  const totals: GrantTotals = {
    year: null, count: 2, totalNaira: 20000000,
    byFunder: [{ key: 'Wellcome Trust', count: 1, naira: 15000000 }, { key: 'TETFund', count: 1, naira: 5000000 }],
    byFunderType: [{ key: 'INTERNATIONAL', count: 1, naira: 15000000 }, { key: 'TETFUND', count: 1, naira: 5000000 }],
    byDepartment: [{ key: 'Physics', count: 2, naira: 20000000 }],
    byYear: [{ key: '2026', count: 2, naira: 20000000 }],
    byCurrency: [{ currency: 'NGN', count: 1, amount: 5000000, naira: 5000000 }, { currency: 'USD', count: 1, amount: 10000, naira: 15000000 }],
  };
  const stats: PublicationStats = {
    total: 4, verified: 3, indexed: 2, indexedShare: 50, years: [2024],
    byDepartment: [{ department: 'Physics', staffProfileId: null, staffName: null, year: 2024, count: 3, indexed: 2 }],
    byStaff: [{ department: 'Physics', staffProfileId: 10, staffName: 'Ada Obi', year: 2024, count: 3, indexed: 2 }],
  };

  it('verifies publications', async () => {
    routes({ '/api/research/office/publications': [pub({ verified: false })] });
    render(<MemoryRouter><ResearchManagePage /></MemoryRouter>);
    expect(await screen.findByText('Malaria vectors in Ibadan')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/research/office/publications?verified=false');

    mockedPost.mockResolvedValueOnce({ data: pub({ verified: true }) });
    await userEvent.click(screen.getByRole('button', { name: 'Verify' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/research/office/publications/1/verify', { verified: true });
    expect(await screen.findByText('Nothing to verify')).toBeInTheDocument();
  }, 30000);

  it('sets a reporting date on an awarded grant', async () => {
    routes({ '/api/research/office/publications': [], '/api/research/office/grants': [grant({ reports: [] })] });
    render(<MemoryRouter><ResearchManagePage /></MemoryRouter>);
    await userEvent.click(await screen.findByRole('tab', { name: 'Grants & reports' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Set reporting date' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Due date'), { target: { value: '2027-03-31' } });
    mockedPost.mockResolvedValueOnce({ data: grant({}) });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/research/office/grants/300/reports', { kind: 'INTERIM', dueDate: '2027-03-31' });
  }, 30000);

  it('shows totals in naira and exports CSV', async () => {
    routes({
      '/api/research/office/publications/stats': stats,
      '/api/research/office/publications.csv': new Blob(['Title']),
      '/api/research/office/publications': [],
      '/api/research/office/grants/totals': totals,
    });
    URL.createObjectURL = vi.fn(() => 'blob:x');
    URL.revokeObjectURL = vi.fn();
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    render(<MemoryRouter><ResearchManagePage /></MemoryRouter>);
    await userEvent.click(await screen.findByRole('tab', { name: 'Totals' }));

    expect((await screen.findAllByText('₦20,000,000.00')).length).toBeGreaterThan(0);
    expect(screen.getByText('Wellcome Trust')).toBeInTheDocument();
    expect(screen.getByText('International')).toBeInTheDocument();
    expect(await screen.findByText('50%')).toBeInTheDocument();
    expect(screen.getByText('Ada Obi (Physics)')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Export publications (CSV)' }));
    expect(mockedGet).toHaveBeenCalledWith('/api/research/office/publications.csv', { responseType: 'blob' });
    expect(click).toHaveBeenCalled();
    click.mockRestore();
  }, 30000);
});

describe('ResearchOutputCard', () => {
  it('shows verified publications since the last promotion on request', async () => {
    routes({ '/api/research/promotions/77/publications': { since: '2022-10-01', count: 1, indexed: 1, publications: [pub({})] } });
    render(<ResearchOutputCard applicationId={77} />);
    expect(mockedGet).not.toHaveBeenCalled();
    await userEvent.click(screen.getByRole('button', { name: 'Show verified publications' }));
    expect(await screen.findByText(/1 verified publication since .*2022; 1 indexed/)).toBeInTheDocument();
    expect(screen.getByText('Malaria vectors in Ibadan')).toBeInTheDocument();
  });
});
