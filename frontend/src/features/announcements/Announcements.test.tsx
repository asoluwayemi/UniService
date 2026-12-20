import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { AnnouncementsPage } from './AnnouncementsPage';
import { AnnouncementsCard } from './AnnouncementsCard';
import { AnnouncementDialog } from './AnnouncementDialog';
import { ManageAnnouncementsPage } from './ManageAnnouncementsPage';
import type { Feed, FeedItem, ManagedAnnouncement } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const item = (over: Partial<FeedItem>): FeedItem => ({
  id: 1, title: 'Notice', body: 'Body text', category: 'GENERAL', audienceLabel: 'All staff', pinned: false,
  requiresAcknowledgement: false, publishedAt: '2026-12-18T09:00:00Z', publishedBy: 'Hauwa Bello', expiresOn: null,
  read: false, acknowledgedAt: null, ...over,
});

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

describe('AnnouncementsPage', () => {
  it('marks new announcements read and records a confirmation', async () => {
    const policy = item({ id: 2, title: 'New leave policy', requiresAcknowledgement: true, category: 'CIRCULAR' });
    const feed: Feed = { items: [policy, item({ id: 1, title: 'Old news', read: true })], unread: 1, toAcknowledge: 1 };
    mockedGet.mockResolvedValue({ data: feed });
    mockedPost.mockImplementation((url: string) =>
      Promise.resolve({
        data: url.endsWith('/acknowledge')
          ? { ...feed, items: [{ ...policy, read: true, acknowledgedAt: '2026-12-19T10:00:00Z' }, feed.items[1]], toAcknowledge: 0 }
          : feed,
      }),
    );
    render(<MemoryRouter><AnnouncementsPage /></MemoryRouter>);

    expect(await screen.findByText('New leave policy')).toBeInTheDocument();
    expect(screen.getByText(/One announcement asks you to confirm/)).toBeInTheDocument();
    expect(mockedPost).toHaveBeenCalledWith('/api/announcements/feed/read');
    expect(screen.getAllByText('New')).toHaveLength(1);

    await userEvent.click(screen.getByRole('button', { name: 'I have read this' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/announcements/feed/2/acknowledge');
    expect(await screen.findByText(/You confirmed reading this on/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'I have read this' })).not.toBeInTheDocument();
  });

  it('does not mark anything read when everything has been seen', async () => {
    mockedGet.mockResolvedValue({ data: { items: [item({ read: true })], unread: 0, toAcknowledge: 0 } });
    render(<MemoryRouter><AnnouncementsPage /></MemoryRouter>);

    expect(await screen.findByText('Notice')).toBeInTheDocument();
    expect(mockedPost).not.toHaveBeenCalled();
  });
});

describe('AnnouncementsCard', () => {
  it('stays hidden when there are no announcements', async () => {
    mockedGet.mockResolvedValue({ data: { items: [], unread: 0, toAcknowledge: 0 } });
    const { container } = render(<MemoryRouter><AnnouncementsCard /></MemoryRouter>);
    await vi.waitFor(() => expect(mockedGet).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });

  it('shows the latest three and flags ones to confirm', async () => {
    const items = [1, 2, 3, 4].map((id) => item({ id, title: `Notice ${id}`, requiresAcknowledgement: id === 2 }));
    mockedGet.mockResolvedValue({ data: { items, unread: 4, toAcknowledge: 1 } });
    render(<MemoryRouter><AnnouncementsCard /></MemoryRouter>);

    expect(await screen.findByText('Notice 3')).toBeInTheDocument();
    expect(screen.queryByText('Notice 4')).not.toBeInTheDocument();
    expect(screen.getByText('Please confirm')).toBeInTheDocument();
  });
});

describe('AnnouncementDialog', () => {
  it('publishes to chosen units with a confirmation request', async () => {
    const saved = { id: 5, title: 'Exam week' } as ManagedAnnouncement;
    mockedPost.mockResolvedValue({ data: saved });
    const onSaved = vi.fn();
    render(
      <AnnouncementDialog
        announcement={null}
        units={[{ id: 1, name: 'Faculty of Science', type: 'FACULTY' }, { id: 2, name: 'Bursary', type: 'UNIT' }]}
        onClose={() => {}}
        onSaved={onSaved}
      />,
    );

    await userEvent.type(screen.getByLabelText(/Title/), 'Exam week');
    await userEvent.type(screen.getByLabelText(/Message/), 'Exams start on Monday.');
    await userEvent.click(screen.getByLabelText('Units'));
    await userEvent.click(await screen.findByRole('option', { name: 'Faculty of Science' }));
    await userEvent.click(screen.getByLabelText('Ask staff to confirm they have read it'));
    await userEvent.click(screen.getByRole('button', { name: 'Publish now' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/announcements', {
      title: 'Exam week', body: 'Exams start on Monday.', category: 'GENERAL', audienceCategory: null, unitIds: [1],
      requiresAcknowledgement: true, pinned: false, expiresOn: null, publish: true,
    });
    expect(onSaved).toHaveBeenCalledWith(saved, true);
  }, 20000);
});

describe('ManageAnnouncementsPage', () => {
  it('shows read counts and who has not confirmed', async () => {
    const managed: ManagedAnnouncement = {
      id: 9, title: 'Leave policy', body: 'b', category: 'CIRCULAR', audienceCategory: null, units: [],
      audienceLabel: 'All staff', requiresAcknowledgement: true, pinned: false, status: 'PUBLISHED', expiresOn: null,
      expired: false, createdAt: '2026-12-18T09:00:00Z', publishedAt: '2026-12-18T09:00:00Z', publishedBy: 'HR',
      withdrawnAt: null, withdrawnBy: null, readCount: 2, acknowledgedCount: 1,
    };
    mockedGet.mockImplementation((url: string) => {
      if (url === '/api/announcements') return Promise.resolve({ data: [managed] });
      if (url === '/api/announcements/units') return Promise.resolve({ data: [] });
      return Promise.resolve({
        data: {
          announcementId: 9, title: 'Leave policy', requiresAcknowledgement: true, audienceSize: 3, readCount: 2,
          acknowledgedCount: 1,
          readers: [
            { staffName: 'Bayo Ade', staffNumber: 'UI/2', unitName: 'Bursary', readAt: null, acknowledgedAt: null },
            { staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', readAt: '2026-12-18T10:00:00Z', acknowledgedAt: '2026-12-18T10:00:00Z' },
          ],
        },
      });
    });
    render(<MemoryRouter><ManageAnnouncementsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: '2 read · 1 confirmed' }));

    expect(await screen.findByText(/2 of 3 staff have opened it; 1 have confirmed/)).toBeInTheDocument();
    const bayo = screen.getByText('Bayo Ade').closest('tr')!;
    expect(within(bayo).getAllByText('Not yet')).toHaveLength(2);
  });
});
