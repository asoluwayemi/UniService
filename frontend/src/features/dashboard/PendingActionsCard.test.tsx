import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { PendingActionsCard, type PendingAction } from './PendingActionsCard';
import { httpClient } from '../../app/httpClient';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;

function action(overrides: Partial<PendingAction>): PendingAction {
  return { category: 'Conduct', title: 'Respond to query #3', detail: null, link: '/my-cases', dueDate: null, overdue: false, count: 1, ...overrides };
}

function renderCard() {
  return render(
    <MemoryRouter initialEntries={['/dashboard']}>
      <Routes>
        <Route path="/dashboard" element={<PendingActionsCard />} />
        <Route path="/my-cases" element={<div>My cases page</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('PendingActionsCard', () => {
  beforeEach(() => mockedGet.mockReset());

  it('lists pending actions and marks overdue ones', async () => {
    mockedGet.mockResolvedValue({ data: [
      action({ overdue: true, dueDate: '2026-05-30' }),
      action({ category: 'Training', title: 'Training requests to review', link: '/training', count: 4 }),
    ] });

    renderCard();

    expect(await screen.findByText('Respond to query #3')).toBeInTheDocument();
    expect(screen.getByText('Overdue')).toBeInTheDocument();
    expect(screen.getByText('Training requests to review')).toBeInTheDocument();
    expect(screen.getByText('4')).toBeInTheDocument();
  });

  it('opens the linked page when an action is clicked', async () => {
    mockedGet.mockResolvedValue({ data: [action({})] });

    renderCard();
    await userEvent.click(await screen.findByText('Respond to query #3'));

    expect(screen.getByText('My cases page')).toBeInTheDocument();
  });

  it('says so when nothing is pending', async () => {
    mockedGet.mockResolvedValue({ data: [] });

    renderCard();

    expect(await screen.findByText('Nothing needs your attention right now.')).toBeInTheDocument();
  });

  it('hides itself when the list cannot load', async () => {
    mockedGet.mockRejectedValueOnce(new Error('network'));

    const { container } = renderCard();

    await vi.waitFor(() => expect(container).toBeEmptyDOMElement());
  });
});
