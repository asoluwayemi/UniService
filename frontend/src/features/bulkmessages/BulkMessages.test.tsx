import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { BulkMessagesPage } from './BulkMessagesPage';
import { ComposeMessage } from './ComposeMessage';
import { smsSegments, type MessageDetail, type MessageSummary, type Preview, type Settings } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const settings = (over: Partial<Settings> = {}): Settings => ({
  emailConfigured: true,
  smsProvider: 'http',
  smsDelivers: true,
  smsMaxSegments: 3,
  placeholders: ['firstName', 'lastName', 'fullName', 'staffNumber', 'unit', 'designation'],
  maxAttachmentBytes: 5 * 1024 * 1024,
  ...over,
});

const preview: Preview = {
  audienceLabel: 'All serving staff',
  recipients: 5,
  withEmail: 3,
  missingEmail: 1,
  withPhone: 2,
  missingPhone: 2,
  optedOut: 1,
  sms: { characters: 17, segments: 1, unicode: false, perSegment: 160, maxSegments: 3 },
  sample: {
    staffId: 10, staffName: 'Ada Obi', email: 'ada@uni.edu', phone: '08031234567',
    subject: 'Hello Ada', body: 'Dear Ada Obi', smsText: 'Hi Ada, see email',
  },
};

const summary = (over: Partial<MessageSummary> = {}): MessageSummary => ({
  id: 7, subject: 'Staff census', sendEmail: true, sendSms: false, audienceLabel: 'All serving staff', status: 'SENT',
  scheduledFor: null, createdAt: '2026-12-24T09:00:00Z', startedAt: '2026-12-24T09:00:05Z', finishedAt: '2026-12-24T09:01:00Z',
  requestedBy: 'Hauwa Bello', attachmentName: null, smsProvider: null,
  email: { total: 4, pending: 0, sent: 2, failed: 1, skipped: 1 }, sms: null, ...over,
});

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  vi.restoreAllMocks();
});

describe('smsSegments', () => {
  it('counts 160-character segments, then 153, and Unicode at 70', () => {
    expect(smsSegments('').segments).toBe(0);
    expect(smsSegments('a'.repeat(160))).toMatchObject({ segments: 1, perSegment: 160, unicode: false });
    expect(smsSegments('a'.repeat(161))).toMatchObject({ segments: 2, perSegment: 153 });
    expect(smsSegments('a'.repeat(158) + '{').characters).toBe(160);
    expect(smsSegments('\u1EB8' + 'a'.repeat(70))).toMatchObject({ segments: 2, unicode: true, perSegment: 67 });
  });
});

describe('ComposeMessage', () => {
  it('says clearly when email is not set up and SMS only goes to the log', () => {
    render(<ComposeMessage settings={settings({ emailConfigured: false, smsDelivers: false, smsProvider: 'log' })} units={[]} onSent={vi.fn()} />);
    expect(screen.getByText(/Email is not set up on this server/)).toBeInTheDocument();
    expect(screen.getByText(/SMS is in log-only mode/)).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Email (not set up)' })).toBeDisabled();
    expect(screen.getByRole('checkbox', { name: 'SMS' })).toBeChecked();
  });

  it('shows the SMS segment count and refuses one that is too long', async () => {
    render(<ComposeMessage settings={settings({ smsMaxSegments: 1 })} units={[]} onSent={vi.fn()} />);
    await userEvent.click(screen.getByRole('checkbox', { name: 'SMS' }));
    const sms = screen.getByLabelText('SMS text');
    fireEvent.change(sms, { target: { value: 'Hello there' } });
    expect(screen.getByText(/11 characters, 1 segment of 160/)).toBeInTheDocument();
    fireEvent.change(sms, { target: { value: 'Hello there' + 'x'.repeat(150) } });
    expect(screen.getByText(/Too long: the most allowed is 1 segments/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Preview' })).toBeDisabled();
  });

  it('previews the recipients and one copy, then sends only after confirming', async () => {
    mockedPost.mockImplementation((url: string) =>
      Promise.resolve({ data: url.endsWith('/preview') ? preview : summary({ status: 'QUEUED' }) }),
    );
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
    const onSent = vi.fn();
    render(<ComposeMessage settings={settings()} units={[]} onSent={onSent} />);

    await userEvent.click(screen.getByRole('checkbox', { name: 'SMS' }));
    fireEvent.change(screen.getByLabelText('Subject'), { target: { value: 'Hello' } });
    fireEvent.change(screen.getByLabelText('Email message'), { target: { value: 'Dear ' } });
    await userEvent.click(screen.getByText('{fullName}'));
    fireEvent.change(screen.getByLabelText('SMS text'), { target: { value: 'Hi, see email' } });
    expect(screen.getByRole('button', { name: 'Send' })).toBeDisabled();

    await userEvent.click(screen.getByRole('button', { name: 'Preview' }));

    const card = await screen.findByTestId('preview');
    expect(within(card).getByText('5 recipients: All serving staff')).toBeInTheDocument();
    expect(within(card).getByText('1 without an email address')).toBeInTheDocument();
    expect(within(card).getByText('2 without a phone number')).toBeInTheDocument();
    expect(within(card).getByText('1 turned notifications off (skipped)')).toBeInTheDocument();
    expect(within(card).getByText('Dear Ada Obi')).toBeInTheDocument();
    const [, body] = mockedPost.mock.calls[0];
    expect(body).toMatchObject({ subject: 'Hello', body: 'Dear {fullName}', smsText: 'Hi, see email', sendEmail: true, sendSms: true });

    await userEvent.click(screen.getByRole('button', { name: 'Send' }));

    expect(confirmSpy).toHaveBeenCalledWith(expect.stringContaining('Send to 5 people?'));
    expect(mockedPost).toHaveBeenLastCalledWith('/api/bulk-messages', expect.objectContaining({ subject: 'Hello' }));
    expect(onSent).toHaveBeenCalledWith(expect.objectContaining({ status: 'QUEUED' }));
  });

  it('asks for a new preview after the message changes, and sends nothing when not confirmed', async () => {
    mockedPost.mockResolvedValue({ data: preview });
    vi.spyOn(window, 'confirm').mockReturnValue(false);
    render(<ComposeMessage settings={settings()} units={[]} onSent={vi.fn()} />);
    fireEvent.change(screen.getByLabelText('Subject'), { target: { value: 'Hello' } });
    fireEvent.change(screen.getByLabelText('Email message'), { target: { value: 'Body' } });
    await userEvent.click(screen.getByRole('button', { name: 'Preview' }));
    await screen.findByTestId('preview');

    await userEvent.click(screen.getByRole('button', { name: 'Send' }));
    expect(mockedPost).toHaveBeenCalledTimes(1);

    fireEvent.change(screen.getByLabelText('Subject'), { target: { value: 'Hello!' } });
    expect(screen.getByText(/preview it again before sending/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send' })).toBeDisabled();
  });
});

describe('BulkMessagesPage', () => {
  it('lists sent messages and retries the failed deliveries from the log', async () => {
    const detail: MessageDetail = {
      summary: summary(),
      body: 'Please update your records',
      smsText: null,
      deliveries: [
        { id: 1, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', channel: 'EMAIL', address: 'ada@uni.edu',
          status: 'SENT', reason: null, segments: null, attempts: 1, lastAttemptAt: '2026-12-24T09:00:10Z', sentAt: '2026-12-24T09:00:10Z' },
        { id: 2, staffName: 'Chi Eke', staffNumber: 'UI/3', unitName: null, channel: 'EMAIL', address: 'chi@uni.edu',
          status: 'FAILED', reason: '550 mailbox unavailable', segments: null, attempts: 1, lastAttemptAt: '2026-12-24T09:00:11Z', sentAt: null },
        { id: 3, staffName: 'Bayo Ade', staffNumber: 'UI/2', unitName: null, channel: 'EMAIL', address: null,
          status: 'SKIPPED', reason: 'No email address', segments: null, attempts: 0, lastAttemptAt: null, sentAt: null },
      ],
    };
    mockedGet.mockImplementation((url: string) => {
      if (url === '/api/bulk-messages/settings') return Promise.resolve({ data: settings() });
      if (url === '/api/bulk-messages/units') return Promise.resolve({ data: [] });
      if (url === '/api/bulk-messages') return Promise.resolve({ data: [summary()] });
      return Promise.resolve({ data: detail });
    });
    mockedPost.mockResolvedValue({ data: summary({ status: 'SENDING' }) });
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    render(<MemoryRouter><BulkMessagesPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: 'Sent and scheduled' }));
    expect(await screen.findByText('Staff census')).toBeInTheDocument();
    expect(screen.getByText('1 failed')).toBeInTheDocument();

    await userEvent.click(screen.getByText('Staff census'));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('550 mailbox unavailable')).toBeInTheDocument();
    expect(within(dialog).getByText('No email address')).toBeInTheDocument();

    await userEvent.click(within(dialog).getByRole('button', { name: 'Retry failed (1)' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/bulk-messages/7/retry');
    expect(await screen.findByText('Retrying the failed deliveries.')).toBeInTheDocument();
  });
});
