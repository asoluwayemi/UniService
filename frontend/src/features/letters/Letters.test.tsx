import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyLettersPage } from './MyLettersPage';
import { VerifyLetterPage } from './VerifyLetterPage';
import { IssueLetterDialog } from './IssueLetterDialog';
import type { IssuedLetter, LetterTemplate, MyLetters, Verification } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const letter: IssuedLetter = {
  id: 7, referenceNo: 'UI/HR/2026/00007', verificationCode: 'ABCDEFGHJKMN', staffProfileId: 10, staffName: 'Ada Obi',
  staffNumber: 'UI/1', templateName: 'Letter of introduction', heading: 'LETTER OF INTRODUCTION',
  addressee: 'The Consul\nBritish High Commission', body: 'Text', closing: 'Yours faithfully,', signatoryName: 'Hauwa Bello',
  signatoryTitle: 'Registrar', issuedBy: 'hr', issuedAt: '2026-12-18T09:00:00Z', revokedAt: null, revokeReason: null,
};

describe('MyLettersPage', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  it('lists issued letters and sends a request for a new one', async () => {
    const data: MyLetters = {
      letters: [letter],
      requests: [],
      requestable: [{ id: 3, name: 'Letter of introduction', heading: 'LETTER OF INTRODUCTION' }],
    };
    mockedGet.mockResolvedValue({ data });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyLettersPage /></MemoryRouter>);

    const row = (await screen.findByText('UI/HR/2026/00007')).closest('tr')!;
    expect(within(row).getByText('To: The Consul')).toBeInTheDocument();
    expect(within(row).getByText('Valid')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Request a letter' }));
    await userEvent.type(screen.getByLabelText(/What is it for/), 'a UK visa application');
    await userEvent.click(screen.getByRole('button', { name: 'Send request' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/letters/mine/requests', {
      templateId: 3, purpose: 'a UK visa application', addressee: null,
    });
    expect(await screen.findByText(/Request sent/)).toBeInTheDocument();
  });
});

describe('VerifyLetterPage', () => {
  beforeEach(() => { mockedGet.mockReset(); });

  function renderAt(path: string) {
    return render(
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/verify" element={<VerifyLetterPage />} />
          <Route path="/verify/:code" element={<VerifyLetterPage />} />
        </Routes>
      </MemoryRouter>,
    );
  }

  it('confirms a genuine letter', async () => {
    const v: Verification = {
      valid: true, status: 'VALID', referenceNo: 'UI/HR/2026/00007', heading: 'LETTER OF INTRODUCTION', staffName: 'Ada Obi',
      issuedAt: '2026-12-18T09:00:00Z', revokedAt: null, institution: 'University of Ibadan',
    };
    mockedGet.mockResolvedValue({ data: v });
    renderAt('/verify/ABCDEFGHJKMN');

    expect(await screen.findByText('Genuine letter')).toBeInTheDocument();
    expect(screen.getByText(/Letter of introduction for Ada Obi, issued by University of Ibadan/)).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/letters/verify/ABCDEFGHJKMN');
  });

  it('warns about a withdrawn letter', async () => {
    mockedGet.mockResolvedValue({ data: {
      valid: false, status: 'REVOKED', referenceNo: 'UI/HR/2026/00007', heading: 'X', staffName: 'Ada Obi',
      issuedAt: '2026-12-18T09:00:00Z', revokedAt: '2026-12-19T09:00:00Z', institution: 'University of Ibadan',
    } });
    renderAt('/verify/ABCDEFGHJKMN');
    expect(await screen.findByText('This letter has been withdrawn')).toBeInTheDocument();
  });

  it('cleans up a typed code before checking it', async () => {
    mockedGet.mockResolvedValue({ data: {
      valid: false, status: 'NOT_FOUND', referenceNo: null, heading: null, staffName: null, issuedAt: null, revokedAt: null,
      institution: 'University of Ibadan',
    } });
    renderAt('/verify');
    await userEvent.type(screen.getByLabelText('Verification code'), 'abcd-efgh-jkmn');
    await userEvent.click(screen.getByRole('button', { name: 'Check letter' }));
    expect(await screen.findByText('No letter has this code')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/letters/verify/ABCDEFGHJKMN');
  });
});

describe('IssueLetterDialog', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); localStorage.clear(); });

  const template: LetterTemplate = {
    id: 3, code: 'INTRODUCTION', name: 'Letter of introduction', heading: 'LETTER OF INTRODUCTION', addressee: null,
    body: 'x', closing: 'Yours faithfully,', selfService: true, active: true,
  };

  it('will not issue until every placeholder is filled in, then issues with the signatory', async () => {
    mockedPost.mockResolvedValueOnce({ data: {
      heading: 'LETTER OF INTRODUCTION', addressee: 'To whom it may concern', body: 'Step {{gradeStep}}.',
      closing: 'Yours faithfully,', missing: ['gradeStep'],
    } });
    const onIssued = vi.fn();
    render(
      <IssueLetterDialog
        open onClose={() => {}} onIssued={onIssued} templates={[template]}
        staff={[{ id: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', orgUnitName: null }]}
        request={{
          id: 40, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', orgUnitName: null, templateId: 3,
          templateName: 'Letter of introduction', purpose: 'visa', addressee: null, status: 'REQUESTED',
          decisionComment: null, createdAt: '2026-12-18T09:00:00Z', decidedAt: null, issuedLetterId: null,
        }}
      />,
    );

    await userEvent.click(screen.getByRole('button', { name: 'Fill in from staff record' }));
    expect(await screen.findByText(/no value for \{\{gradeStep\}\}/)).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText(/Signed by/), 'Hauwa Bello');
    const issue = screen.getByRole('button', { name: 'Issue letter' });
    expect(issue).toBeDisabled();

    const body = screen.getByLabelText('Letter', { selector: 'textarea' });
    await userEvent.clear(body);
    await userEvent.type(body, 'Step 2.');
    expect(issue).toBeEnabled();

    mockedPost.mockResolvedValueOnce({ data: letter });
    await userEvent.click(issue);
    expect(mockedPost).toHaveBeenLastCalledWith('/api/letters', expect.objectContaining({
      staffProfileId: 10, requestId: 40, body: 'Step 2.', signatoryName: 'Hauwa Bello', signatoryTitle: 'Registrar',
    }));
    expect(onIssued).toHaveBeenCalledWith(letter);
  });
});
