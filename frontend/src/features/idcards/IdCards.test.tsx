import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeAll, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyIdCardPage } from './MyIdCardPage';
import { IdCardsPage } from './IdCardsPage';
import { VerifyCardPage } from './VerifyCardPage';
import type { CardRequest, CardVerification, IdCard, MyCards, StaffOption } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

beforeAll(() => {
  URL.createObjectURL = vi.fn(() => 'blob:photo');
  URL.revokeObjectURL = vi.fn();
});

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

const card: IdCard = {
  id: 70, cardNumber: 'UI/ID/2026/00001', verificationCode: 'ABCDEFGHJKMN', staffProfileId: 10, staffName: 'Ada Obi',
  staffNumber: 'UI/1', designation: 'Lecturer', unitName: 'Physics', category: 'ACADEMIC', issuedOn: '2026-12-20',
  expiresOn: '2031-12-20', status: 'ACTIVE', displayStatus: 'ACTIVE', issuedBy: 'HR', endedAt: null, endReason: null,
};

function mine(data: MyCards) {
  mockedGet.mockImplementation((url: string) =>
    url === '/api/id-cards/mine' ? Promise.resolve({ data }) : Promise.resolve({ data: new Blob() }),
  );
}

describe('MyIdCardPage', () => {
  it('asks for a first card and needs a photo when HR has none', async () => {
    mine({ cards: [], requests: [], hasPhoto: false });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyIdCardPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Request a card' }));
    const send = screen.getByRole('button', { name: 'Send request' });
    expect(send).toBeDisabled();

    const file = new File(['img'], 'me.png', { type: 'image/png' });
    await userEvent.upload(screen.getByLabelText('Passport photo'), file);
    await userEvent.click(send);

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/id-cards/mine/requests');
    expect((form as FormData).get('reason')).toBe('FIRST_CARD');
    expect((form as FormData).get('photo')).toBe(file);
    expect(await screen.findByText(/HR will tell you when your card is ready/)).toBeInTheDocument();
  });

  it('reports a valid card lost', async () => {
    mine({ cards: [card], requests: [], hasPhoto: true });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyIdCardPage /></MemoryRouter>);

    expect(await screen.findByRole('heading', { name: 'Card UI/ID/2026/00001' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Report it lost' }));
    expect(screen.getByText(/will stop working as soon as you send this/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Report lost and ask for a new card' }));

    expect((mockedPost.mock.calls[0][1] as FormData).get('reason')).toBe('LOST');
    expect(await screen.findByText(/Your card has been stopped/)).toBeInTheDocument();
  });
});

describe('VerifyCardPage', () => {
  function renderAt(path: string) {
    return render(
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route path="/card/:code" element={<VerifyCardPage />} />
        </Routes>
      </MemoryRouter>,
    );
  }

  const base: CardVerification = {
    status: 'VALID', valid: true, cardNumber: 'UI/ID/2026/00001', staffName: 'Ada Obi', staffNumber: 'UI/1',
    designation: 'Lecturer', unitName: 'Physics', expiresOn: '2031-12-20', institution: 'University of Ibadan', hasPhoto: true,
  };

  it('shows a valid card with its photo', async () => {
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url.endsWith('/photo') ? new Blob() : base }),
    );
    renderAt('/card/ABCDEFGHJKMN');

    expect(await screen.findByText('Valid staff ID card')).toBeInTheDocument();
    expect(screen.getByText('Ada Obi')).toBeInTheDocument();
    expect(await screen.findByAltText('Photo of Ada Obi')).toBeInTheDocument();
  });

  it('warns about a lost card', async () => {
    mockedGet.mockResolvedValue({ data: { ...base, status: 'LOST', valid: false, hasPhoto: false } });
    renderAt('/card/ABCDEFGHJKMN');

    expect(await screen.findByText('This card has been reported lost')).toBeInTheDocument();
    expect(screen.getByText(/should not be accepted/)).toBeInTheDocument();
  });
});

describe('IdCardsPage', () => {
  it('issues a card from a request with the suggested expiry', async () => {
    const request: CardRequest = {
      id: 30, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', reason: 'DAMAGED',
      note: 'Cracked', hasPhoto: false, status: 'REQUESTED', decisionComment: null, createdAt: '2026-12-19T09:00:00Z',
      decidedAt: null, issuedCardId: null,
    };
    const staff: StaffOption[] = [{
      id: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', designation: 'Lecturer', unitName: 'Physics', hasPhoto: true,
      activeCardNumber: 'UI/ID/2025/00009', suggestedExpiry: '2031-12-20',
    }];
    mockedGet.mockImplementation((url: string) => {
      if (url === '/api/id-cards/requests') return Promise.resolve({ data: [request] });
      if (url === '/api/id-cards') return Promise.resolve({ data: [] });
      if (url === '/api/id-cards/staff') return Promise.resolve({ data: staff });
      return Promise.resolve({ data: new Blob() });
    });
    mockedPost.mockResolvedValue({ data: card });
    render(<MemoryRouter><IdCardsPage /></MemoryRouter>);

    const row = (await screen.findByText('Cracked')).closest('tr')!;
    await userEvent.click(within(row).getByRole('button', { name: 'Issue card' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/UI\/ID\/2025\/00009 will be marked as replaced/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Valid until')).toHaveValue('2031-12-20');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Issue card' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/id-cards', { staffProfileId: 10, requestId: 30, expiresOn: '2031-12-20' });
    expect(await screen.findByText(/Issued card UI\/ID\/2026\/00001 to Ada Obi/)).toBeInTheDocument();
  });
});
