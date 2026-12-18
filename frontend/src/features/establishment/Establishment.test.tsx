import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import { EstablishmentPage } from './EstablishmentPage';
import type { EstablishmentOverview, PostRow } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));
vi.mock('../../app/AuthContext', () => ({
  useAuth: vi.fn(),
}));

const mockedGet = httpClient.get as Mock;
const mockedPut = httpClient.put as Mock;

function post(overrides: Partial<PostRow>): PostRow {
  return {
    id: 1, orgUnitId: 10, orgUnitName: 'Computer Science', category: 'ACADEMIC', designation: 'Lecturer I',
    gradeLevel: 12, approved: 4, filled: 2, inRecruitment: 1, free: 1, over: 0, notes: null, ...overrides,
  };
}

const overview: EstablishmentOverview = {
  totals: { approved: 6, filled: 5, inRecruitment: 1, free: 1, postsOver: 1, notOnEstablishment: 1 },
  units: [{ orgUnitId: 10, orgUnitName: 'Computer Science', approved: 6, filled: 5, inRecruitment: 1, free: 1, postsOver: 1, notOnEstablishment: 1 }],
  posts: [post({}), post({ id: 2, designation: 'Professor', gradeLevel: 15, approved: 2, filled: 3, inRecruitment: 0, free: 0, over: 1 })],
  notOnEstablishment: [{ staffProfileId: 7, staffName: 'Bola Ade', staffNumber: 'S-7', designation: 'Reader', orgUnitId: 10, orgUnitName: 'Computer Science' }],
};

function auth(permissions: string[]) {
  (useAuth as Mock).mockReturnValue({ hasPermission: (p: string) => permissions.includes(p) });
}

function respond() {
  mockedGet.mockImplementation((url: string) => {
    if (url === '/api/establishment') return Promise.resolve({ data: overview });
    if (url === '/api/org/units') return Promise.resolve({ data: [{ id: 10, name: 'Computer Science', status: 'ACTIVE' }] });
    if (url === '/api/establishment/posts/1/staff') {
      return Promise.resolve({ data: [{ staffProfileId: 3, staffName: 'Ada Obi', staffNumber: 'S-3', employmentType: 'FULL_TIME' }] });
    }
    return Promise.reject(new Error(url));
  });
}

function renderPage() {
  return render(<MemoryRouter><EstablishmentPage /></MemoryRouter>);
}

describe('EstablishmentPage', () => {
  beforeEach(() => { mockedGet.mockReset(); mockedPut.mockReset(); respond(); });

  it('shows totals, warns about posts over establishment, and lists units', async () => {
    auth(['STAFF_READ']);
    renderPage();

    expect(await screen.findByText('Approved posts')).toBeInTheDocument();
    expect(screen.getByText(/1 post has more staff than approved/)).toBeInTheDocument();
    const row = screen.getByRole('row', { name: /Computer Science/ });
    expect(within(row).getByText('1 over')).toBeInTheDocument();
    expect(within(row).getByText('1 not on establishment')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add post' })).not.toBeInTheDocument();
  });

  it('opens a unit to see its posts and who holds them', async () => {
    const user = userEvent.setup();
    auth(['STAFF_READ']);
    renderPage();

    await user.click(await screen.findByRole('button', { name: 'Computer Science' }));
    const professor = screen.getByRole('row', { name: /Professor/ });
    expect(within(professor).getByText('1 over')).toBeInTheDocument();
    const lecturer = screen.getByRole('row', { name: /Lecturer I/ });
    expect(within(lecturer).getByText('1 free')).toBeInTheDocument();
    expect(within(lecturer).queryByRole('button', { name: 'Change' })).not.toBeInTheDocument();

    await user.click(within(lecturer).getByRole('button', { name: 'Staff' }));
    expect(await screen.findByText('Ada Obi')).toBeInTheDocument();
  });

  it('lists staff who are not in an approved post', async () => {
    const user = userEvent.setup();
    auth(['STAFF_READ']);
    renderPage();

    await user.click(await screen.findByRole('tab', { name: /Not on the establishment/ }));
    expect(screen.getByRole('link', { name: 'Bola Ade' })).toHaveAttribute('href', '/staff/7');
    expect(screen.getByText('Reader')).toBeInTheDocument();
  });

  it('lets HR change the approved number, warning when it drops below the staff in post', async () => {
    const user = userEvent.setup();
    auth(['STAFF_READ', 'STAFF_WRITE']);
    mockedPut.mockResolvedValue({ data: post({ approved: 1 }) });
    renderPage();

    await user.click(await screen.findByRole('tab', { name: /Posts/ }));
    const lecturer = screen.getByRole('row', { name: /Lecturer I/ });
    await user.click(within(lecturer).getByRole('button', { name: 'Change' }));

    const approved = screen.getByRole('spinbutton', { name: /Approved posts/ });
    await user.clear(approved);
    await user.type(approved, '1');
    expect(screen.getByText(/2 staff already hold this post/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(mockedPut).toHaveBeenCalledWith('/api/establishment/posts/1', expect.objectContaining({
      orgUnitId: 10, designation: 'Lecturer I', approvedCount: 1, gradeLevel: 12, category: 'ACADEMIC',
    }));
    expect(await screen.findByText('Saved Lecturer I, Computer Science: 1 approved.')).toBeInTheDocument();
  }, 20000);
});
