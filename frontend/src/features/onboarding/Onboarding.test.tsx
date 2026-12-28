import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyOnboardingPage } from './MyOnboardingPage';
import { OnboardingPage } from './OnboardingPage';
import { OnboardingTasksPage } from './OnboardingTasksPage';
import type { ChecklistDetail, ChecklistSummary, OnboardingTask, Template } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

function serve(routes: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) =>
    url in routes ? Promise.resolve({ data: routes[url] }) : Promise.reject(new Error(`unexpected GET ${url}`)),
  );
}

function task(over: Partial<OnboardingTask>): OnboardingTask {
  return {
    id: 1, checklistId: 500, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/9', title: 'Sign contract',
    description: null, ownerType: 'NEW_HIRE', ownerUnitId: null, ownerLabel: 'New staff member', dueDate: '2027-02-01',
    overdue: false, status: 'PENDING', completedAt: null, completedBy: null, completionNote: null, canComplete: false,
    ...over,
  };
}

const summary: ChecklistSummary = {
  id: 500, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/9', orgUnitName: 'Physics',
  templateName: 'Academic staff', startDate: '2027-02-01', status: 'IN_PROGRESS', totalTasks: 3, doneTasks: 1, overdueTasks: 1,
};

const detail: ChecklistDetail = {
  summary,
  welcomeMessage: 'Welcome to the University of Ibadan.',
  tasks: [
    task({ id: 1, title: 'Sign contract', canComplete: true, overdue: true }),
    task({ id: 2, title: 'Create email account', ownerType: 'UNIT', ownerLabel: 'ICT', status: 'DONE',
      completedAt: '2027-02-02T10:00:00Z', completedBy: 'ict', completionNote: 'ada@ui.edu.ng' }),
    task({ id: 3, title: 'Issue ID card', ownerType: 'HR', ownerLabel: 'HR' }),
  ],
  pack: [
    { id: 70, title: 'Staff handbook', url: null, document: true, fileName: 'handbook.pdf' },
    { id: 71, title: 'Staff portal', url: 'https://ui.edu.ng/staff', document: false, fileName: null },
  ],
};

const template: Template = {
  id: 101, name: 'Academic staff', description: null, staffCategory: 'ACADEMIC', employmentType: null,
  welcomeMessage: 'Welcome', active: true, timesUsed: 2, pack: [],
  tasks: [{ id: 1, title: 'Sign contract', description: null, ownerType: 'NEW_HIRE', ownerUnitId: null, dueOffsetDays: 0 }],
};

describe('MyOnboardingPage', () => {
  it('shows the welcome message, progress, owners, overdue flags and the welcome pack', async () => {
    serve({ '/api/onboarding/mine': [detail] });
    render(<MemoryRouter><MyOnboardingPage /></MemoryRouter>);

    expect(await screen.findByText('Welcome to the University of Ibadan.')).toBeInTheDocument();
    expect(screen.getByText(/1 of 3 tasks done · 1 overdue/)).toBeInTheDocument();
    expect(screen.getByText('Overdue')).toBeInTheDocument();
    expect(screen.getByText(/ICT/)).toBeInTheDocument();
    expect(screen.getByText(/ada@ui.edu.ng/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Staff portal' })).toHaveAttribute('href', 'https://ui.edu.ng/staff');
    expect(screen.getByRole('button', { name: 'Staff handbook' })).toBeInTheDocument();
    // Only the new hire's own task can be ticked here.
    expect(screen.getAllByRole('button', { name: 'Mark done' })).toHaveLength(1);
  });

  it('lets the new hire tick their own task off with a note', async () => {
    serve({ '/api/onboarding/mine': [detail] });
    mockedPost.mockResolvedValue({ data: task({ status: 'DONE' }) });
    render(<MemoryRouter><MyOnboardingPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Mark done' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('Note (optional)'), 'Signed at registry');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Mark as done' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/onboarding/tasks/1/complete', { note: 'Signed at registry' }));
  });

  it('explains when there is no checklist yet', async () => {
    serve({ '/api/onboarding/mine': [] });
    render(<MemoryRouter><MyOnboardingPage /></MemoryRouter>);
    expect(await screen.findByText('You have no onboarding checklist.')).toBeInTheDocument();
  });
});

describe('OnboardingTasksPage', () => {
  it('lists open tasks for the unit and ticks one off', async () => {
    serve({ '/api/onboarding/tasks': [task({ id: 2, title: 'Create email account', ownerType: 'UNIT', ownerLabel: 'ICT', overdue: true, canComplete: true })] });
    mockedPost.mockResolvedValue({ data: task({ id: 2, title: 'Create email account', status: 'DONE' }) });
    render(<MemoryRouter><OnboardingTasksPage /></MemoryRouter>);

    const row = (await screen.findByText('Create email account')).closest('tr')!;
    expect(within(row).getByText('Ada Obi (UI/9)')).toBeInTheDocument();
    expect(within(row).getByText('Overdue')).toBeInTheDocument();
    await userEvent.click(within(row).getByRole('button', { name: 'Mark done' }));
    await userEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Mark as done' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/onboarding/tasks/2/complete', { note: null }));
    expect(await screen.findByText('Done: Create email account for Ada Obi.')).toBeInTheDocument();
  });
});

describe('OnboardingPage', () => {
  const adminRoutes = {
    '/api/onboarding/admin/checklists': [summary, { ...summary, id: 501, staffName: 'Bola Ade', status: 'COMPLETED', overdueTasks: 0 }],
    '/api/onboarding/admin/templates': [template],
    '/api/onboarding/admin/units': [{ id: 30, name: 'ICT' }],
    '/api/onboarding/admin/checklists/500': detail,
    '/api/onboarding/admin/staff': [
      { id: 10, staffName: 'Ada Obi', staffNumber: 'UI/9', category: 'ACADEMIC', dateOfHire: '2027-02-01', hasActiveChecklist: true },
      { id: 12, staffName: 'Chidi Eze', staffNumber: 'UI/12', category: 'NON_ACADEMIC', dateOfHire: '2027-03-01', hasActiveChecklist: false },
    ],
  };

  it('shows progress for new hires in progress and opens a checklist', async () => {
    serve(adminRoutes);
    render(<MemoryRouter><OnboardingPage /></MemoryRouter>);

    expect(await screen.findByRole('tab', { name: /New hires \(1 in progress, 1 overdue tasks\)/ })).toBeInTheDocument();
    expect(screen.getByText('Ada Obi')).toBeInTheDocument();
    expect(screen.queryByText('Bola Ade')).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Open' }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Issue ID card')).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Cancel onboarding' })).toBeInTheDocument();
  });

  it('starts onboarding for an existing staff member with their hire date', async () => {
    serve(adminRoutes);
    mockedPost.mockResolvedValue({ data: { ...detail, summary: { ...summary, id: 502, staffName: 'Chidi Eze' } } });
    render(<MemoryRouter><OnboardingPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Start onboarding' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByLabelText('Staff member'));
    expect(await screen.findByRole('option', { name: /Ada Obi.*onboarding in progress/ })).toHaveAttribute('aria-disabled', 'true');
    await userEvent.click(screen.getByRole('option', { name: 'Chidi Eze (UI/12)' }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Start' }));

    await waitFor(() => expect(mockedPost).toHaveBeenCalledWith('/api/onboarding/admin/checklists',
      { staffProfileId: 12, templateId: null, startDate: '2027-03-01' }));
  });

  it('edits a template, giving a task to a unit', async () => {
    serve(adminRoutes);
    mockedPut.mockResolvedValue({ data: template });
    render(<MemoryRouter><OnboardingPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: /Templates/ }));
    await userEvent.click(screen.getByRole('button', { name: 'Edit' }));
    const dialog = await screen.findByRole('dialog');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add a task' }));
    await userEvent.type(within(dialog).getByLabelText('Task 2'), 'Create email account');
    const doneBy = within(dialog).getAllByLabelText('Done by');
    await userEvent.click(doneBy[1]);
    await userEvent.click(await screen.findByRole('option', { name: /A unit/ }));
    await userEvent.click(within(dialog).getByLabelText('Unit'));
    await userEvent.click(await screen.findByRole('option', { name: 'ICT' }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(mockedPut).toHaveBeenCalled());
    const [url, body] = mockedPut.mock.calls[0];
    expect(url).toBe('/api/onboarding/admin/templates/101');
    expect(body.tasks[1]).toEqual({ title: 'Create email account', description: null, ownerType: 'UNIT', ownerUnitId: 30, dueOffsetDays: 0 });
  });
});
