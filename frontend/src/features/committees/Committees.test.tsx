import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyCommitteesPage } from './MyCommitteesPage';
import { CommitteeDetailPage } from './CommitteeDetailPage';
import { CommitteesPage } from './CommitteesPage';
import type { ActionView, CommitteeDetail, CommitteeSummary, MeetingView, MyCommittees, TermEnding } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

const action: ActionView = {
  id: 450, meetingId: 300, committeeId: 100, committeeName: 'Senate', meetingTitle: 'Regular meeting',
  meetingDate: '2026-12-01T10:00:00', description: 'Draft the report', ownerId: 10, ownerName: 'Ada Obi',
  dueOn: '2026-12-10', status: 'OPEN', completedAt: null, completedBy: null, overdue: true,
};

const meeting: MeetingView = {
  id: 300, committeeId: 100, committeeName: 'Senate', title: 'Regular meeting', startsAt: '2026-12-01T10:00:00',
  venue: 'Senate Chamber', agenda: '1. Results', minutes: 'Results approved', minutesFileName: 'minutes.pdf',
  status: 'HELD', attendance: [{ staffId: 10, staffName: 'Ada Obi', status: 'PRESENT' }], actions: [action],
};

function detail(over: Partial<CommitteeDetail> = {}): CommitteeDetail {
  return {
    id: 100, name: 'Senate', type: 'SENATE', orgUnitId: null, unitName: null, termsOfReference: 'Academic matters',
    secretaryId: 11, secretaryName: 'Bayo Ade', status: 'ACTIVE', dissolvedOn: null, canManageMeetings: false,
    canManageMembers: false,
    members: [{
      id: 200, staffId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', role: 'CHAIR', basis: 'ELECTED',
      termStart: '2025-12-19', termEnd: '2027-01-18', endedOn: null, current: true, endingSoon: true,
    }],
    meetings: [meeting],
    ...over,
  };
}

function renderDetail(path = '/committees/100?meeting=300') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes><Route path="/committees/:id" element={<CommitteeDetailPage />} /></Routes>
    </MemoryRouter>,
  );
}

describe('MyCommitteesPage', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  it('lists seats, coming meetings and my actions, and marks an action done', async () => {
    const data: MyCommittees = {
      memberships: [{
        committeeId: 100, committeeName: 'Senate', type: 'SENATE', role: 'CHAIR', basis: 'ELECTED',
        termStart: '2025-12-19', termEnd: '2027-01-18', secretary: false,
      }],
      upcoming: [{ id: 301, committeeId: 100, committeeName: 'Senate', title: 'Special meeting', startsAt: '2027-01-10T14:00:00', venue: 'Senate Chamber', status: 'SCHEDULED', hasMinutes: false }],
      recent: [],
      actions: [action],
    };
    mockedGet.mockResolvedValue({ data });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><MyCommitteesPage /></MemoryRouter>);

    const row = (await screen.findByText('Draft the report')).closest('tr')!;
    expect(within(row).getByText('Overdue')).toBeInTheDocument();
    expect(screen.getByText('Senate: Special meeting')).toBeInTheDocument();
    expect(screen.getByText('Chair (elected)')).toBeInTheDocument();

    await userEvent.click(within(row).getByRole('button', { name: 'Mark done' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/committees/actions/450/done');
  });

  it('explains when the person is on no committee', async () => {
    mockedGet.mockResolvedValue({ data: { memberships: [], upcoming: [], recent: [], actions: [] } });
    render(<MemoryRouter><MyCommitteesPage /></MemoryRouter>);
    expect(await screen.findByText('You are not on any committee')).toBeInTheDocument();
  });
});

describe('CommitteeDetailPage', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPost.mockReset(); });

  it('shows a member the minutes but none of the tools to change them', async () => {
    mockedGet.mockResolvedValue({ data: detail() });
    renderDetail();

    expect(await screen.findByText('Results approved')).toBeInTheDocument();
    expect(screen.getByText('Academic matters')).toBeInTheDocument();
    expect(screen.getByText('Ending soon')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Schedule meeting' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add member' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit minutes' })).not.toBeInTheDocument();
  });

  it('lets the secretary run meetings and give out actions, but not change membership', async () => {
    mockedGet.mockResolvedValue({ data: detail({ canManageMeetings: true }) });
    mockedPost.mockResolvedValue({ data: meeting });
    renderDetail();

    expect(await screen.findByRole('button', { name: 'Schedule meeting' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add member' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Edit minutes' })).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('New action'), { target: { value: 'Circulate the results' } });
    await userEvent.click(screen.getByLabelText('Owner'));
    await userEvent.click(await screen.findByRole('option', { name: 'Bayo Ade' }));
    await userEvent.click(screen.getByRole('button', { name: 'Add action' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/committees/meetings/300/actions', {
      description: 'Circulate the results', ownerId: 11, dueOn: null,
    });
  }, 15000);

  it('reports when a non-member opens a committee', async () => {
    mockedGet.mockRejectedValue({ response: { status: 403, data: { message: 'Only members of this committee can open it' } } });
    renderDetail();
    expect(await screen.findByText('Only members of this committee can open it')).toBeInTheDocument();
  });
});

describe('CommitteesPage', () => {
  beforeEach(() => { mockedGet.mockReset(); });

  it('lists committees and the terms ending soon', async () => {
    const list: CommitteeSummary[] = [{
      id: 100, name: 'Senate', type: 'SENATE', unitName: null, secretaryName: 'Bayo Ade', status: 'ACTIVE',
      dissolvedOn: null, memberCount: 12, termsEndingSoon: 1, nextMeeting: null,
    }];
    const ending: TermEnding[] = [{
      memberId: 200, committeeId: 100, committeeName: 'Senate', staffName: 'Ada Obi', role: 'CHAIR',
      termEnd: '2027-01-18', daysLeft: 30,
    }];
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/api/committees/terms-ending' ? ending : list }));
    render(<MemoryRouter><CommitteesPage /></MemoryRouter>);

    expect(await screen.findByText('Bayo Ade')).toBeInTheDocument();
    expect(screen.getByText('1 ending')).toBeInTheDocument();
    expect(await screen.findByText('Terms ending within 60 days')).toBeInTheDocument();
    expect(screen.getByText('Ada Obi')).toBeInTheDocument();
  });
});
