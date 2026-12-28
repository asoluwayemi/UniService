import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { ConfirmProvider } from '../../components/ConfirmDialog';
import { MyDeclarationsPage } from './MyDeclarationsPage';
import { ComplianceDialog, DeclarationReviewDialog } from './ManageDeclarationsPage';
import {
  EMPTY_CONTENT, contentProblems, looksLikeAccountNumber, type Compliance, type DeclarationView, type ManagedPeriod,
  type MyDeclaration, type MyPeriod,
} from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

const period = (over: Partial<MyPeriod> = {}): MyPeriod => ({
  id: 1, title: '2026 declaration', instructions: 'Declare everything', opensOn: '2026-12-01', deadline: '2026-12-31',
  giftThreshold: 50000, open: true, pastDeadline: false, status: 'NOT_STARTED', submittedAt: null, submittedVersions: 0,
  late: false, ...over,
});

const mine = (over: Partial<MyDeclaration> = {}): MyDeclaration => ({
  period: period(), declarationId: null, version: 1, status: 'DRAFT', editable: true, content: EMPTY_CONTENT, versions: [],
  ...over,
});

const managed: ManagedPeriod = {
  id: 1, title: '2026 declaration', instructions: null, categories: [], audienceLabel: 'All serving staff',
  opensOn: '2026-12-01', deadline: '2026-12-31', giftThreshold: 50000, status: 'OPEN', live: true, pastDeadline: false,
  counts: { audience: 2, submitted: 1, late: 0, notSubmitted: 1, reviewed: 0, followUp: 0 },
};

function renderWithProviders(ui: React.ReactElement) {
  return render(<MemoryRouter><ConfirmProvider>{ui}</ConfirmProvider></MemoryRouter>);
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

describe('declaration rules', () => {
  it('spots account numbers and missing required fields', () => {
    expect(looksLikeAccountNumber('First Bank')).toBe(false);
    expect(looksLikeAccountNumber('GTB 0123456789')).toBe(true);
    const problems = contentProblems({ ...EMPTY_CONTENT, bankAccounts: [{ accountType: 'SAVINGS', bankName: '0123 4567 89' }] });
    expect(problems).toEqual(['Bank accounts, entry 1: Do not enter an account number']);
    expect(contentProblems({ ...EMPTY_CONTENT, vehicles: [{ makeAndModel: '' }] })[0]).toContain('Make and model is required');
  });
});

describe('MyDeclarationsPage', () => {
  it('lets staff fill in, confirm and submit their declaration', async () => {
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/declarations/mine' ? [period()] : mine() }));
    mockedPost.mockResolvedValue({ data: mine({ status: 'SUBMITTED', editable: false, declarationId: 7 }) });
    const user = userEvent.setup();
    renderWithProviders(<MyDeclarationsPage />);

    await user.click(await screen.findByRole('button', { name: 'Start my declaration' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Add to bank accounts' }));
    await user.click(within(dialog).getByRole('combobox', { name: /Account type/ }));
    await user.click(await screen.findByRole('option', { name: 'Savings' }));
    await user.type(within(dialog).getByRole('textbox', { name: /Bank/ }), 'First Bank');

    const submit = within(dialog).getByRole('button', { name: 'Submit declaration' });
    expect(submit).toBeDisabled();
    await user.click(within(dialog).getByRole('checkbox'));
    await user.click(submit);

    expect(mockedPost).toHaveBeenCalledWith('/api/declarations/mine/1/submit', {
      confirmed: true,
      content: expect.objectContaining({ bankAccounts: [{ accountType: 'SAVINGS', bankName: 'First Bank' }] }),
    });
    expect(await screen.findByText(/has been submitted/)).toBeInTheDocument();
  });

  it('shows a submitted declaration read-only, with an amend button while the period is open', async () => {
    const submitted = mine({
      status: 'SUBMITTED', editable: false, declarationId: 7, period: period({ status: 'SUBMITTED' }),
      content: { ...EMPTY_CONTENT, bankAccounts: [{ accountType: 'CURRENT', bankName: 'Zenith Bank' }] },
      versions: [{ id: 7, version: 1, status: 'SUBMITTED', submittedAt: '2026-12-10T09:00:00Z', late: false }],
    });
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/declarations/mine' ? [period({ status: 'SUBMITTED' })] : submitted }));
    mockedPost.mockResolvedValue({ data: mine({ version: 2, declarationId: 8, content: submitted.content }) });
    const user = userEvent.setup();
    renderWithProviders(<MyDeclarationsPage />);

    await user.click(await screen.findByRole('button', { name: 'View my declaration' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Zenith Bank')).toBeInTheDocument();
    expect(within(dialog).queryByRole('button', { name: 'Submit declaration' })).not.toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Amend declaration' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/declarations/mine/1/amend');
    expect(await within(dialog).findByRole('button', { name: 'Submit declaration' })).toBeInTheDocument();
  });

  it('saves a draft', async () => {
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/declarations/mine' ? [period()] : mine() }));
    mockedPut.mockResolvedValue({ data: mine({ declarationId: 3 }) });
    const user = userEvent.setup();
    renderWithProviders(<MyDeclarationsPage />);

    await user.click(await screen.findByRole('button', { name: 'Start my declaration' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Save draft' }));

    expect(mockedPut).toHaveBeenCalledWith('/api/declarations/mine/1/draft', { content: EMPTY_CONTENT });
    expect(await within(dialog).findByText('Draft saved.')).toBeInTheDocument();
  });
});

describe('compliance', () => {
  const compliance: Compliance = {
    period: managed,
    rows: [
      {
        staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', status: 'SUBMITTED',
        declarationId: 7, version: 1, submittedAt: '2026-12-10T09:00:00Z', draftStarted: false, reviewStatus: 'PENDING',
        reviewNote: null, reviewedBy: null,
      },
      {
        staffProfileId: 20, staffName: 'Bayo Ade', staffNumber: 'UI/2', unitName: 'Bursary', status: 'NOT_SUBMITTED',
        declarationId: null, version: null, submittedAt: null, draftStarted: true, reviewStatus: null, reviewNote: null,
        reviewedBy: null,
      },
    ],
  };

  it('lists who has and has not submitted, and filters', async () => {
    mockedGet.mockResolvedValue({ data: compliance });
    const user = userEvent.setup();
    renderWithProviders(<ComplianceDialog periodId={1} onClose={() => {}} />);

    expect(await screen.findByText('Ada Obi')).toBeInTheDocument();
    expect(screen.getByText('Bayo Ade')).toBeInTheDocument();
    expect(screen.getByText('Draft started')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Not submitted' }));
    expect(screen.queryByText('Ada Obi')).not.toBeInTheDocument();
    expect(screen.getByText('Bayo Ade')).toBeInTheDocument();
  });

  it('lets a reviewer flag a declaration for follow-up with a note', async () => {
    const view: DeclarationView = {
      id: 7, periodId: 1, periodTitle: '2026 declaration', giftThreshold: 50000, staffProfileId: 10, staffName: 'Ada Obi',
      staffNumber: 'UI/1', unitName: 'Physics', version: 1, status: 'SUBMITTED', submittedAt: '2026-12-10T09:00:00Z',
      late: false, reviewStatus: 'PENDING', reviewNote: null, reviewedAt: null, reviewedBy: null,
      content: { ...EMPTY_CONTENT, supplierInterests: [{ supplier: 'Campus Supplies Ltd', nature: 'Brother is a director' }] },
      versions: [{ id: 7, version: 1, status: 'SUBMITTED', submittedAt: '2026-12-10T09:00:00Z', late: false }],
    };
    mockedGet.mockResolvedValue({ data: view });
    mockedPost.mockResolvedValue({ data: { ...view, reviewStatus: 'FOLLOW_UP', reviewNote: 'Ask about supplier', reviewedBy: 'Chidi Eze' } });
    const onChanged = vi.fn();
    const user = userEvent.setup();
    renderWithProviders(<DeclarationReviewDialog declarationId={7} onClose={() => {}} onChanged={onChanged} />);

    expect(await screen.findByText('Campus Supplies Ltd')).toBeInTheDocument();
    expect(screen.getByText(/recorded in the audit log/)).toBeInTheDocument();
    const flag = screen.getByRole('button', { name: 'Flag for follow-up' });
    expect(flag).toBeDisabled();
    await user.type(screen.getByRole('textbox', { name: /Review note/ }), 'Ask about supplier');
    await user.click(flag);

    expect(mockedPost).toHaveBeenCalledWith('/api/declarations/7/flag', { note: 'Ask about supplier' });
    expect(onChanged).toHaveBeenCalled();
    expect(await screen.findByText(/Review: Follow-up/)).toBeInTheDocument();
  });
});
