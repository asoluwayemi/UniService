import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { AppraisalGoalsSection } from './AppraisalGoalsSection';
import { MyGoalsPage } from './MyGoalsPage';
import { TeamGoalsPage } from './TeamGoalsPage';
import { goalListProblem, type Goal, type GoalInput, type GoalPlan } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

function goal(id: number, over: Partial<Goal> = {}): Goal {
  return {
    id, title: `Goal ${id}`, description: null, measure: 'Done well', weight: 50, dueDate: '2026-12-01', progressPercent: 0,
    supervisorRating: null, updates: [], ...over,
  };
}

function plan(over: Partial<GoalPlan> = {}): GoalPlan {
  return {
    id: 40, year: 2026, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', status: 'DRAFT', supervisorName: null,
    supervisorComment: null, submittedAt: null, agreedAt: null, midYearStaffNote: null, midYearStaffAt: null,
    midYearSupervisorNote: null, midYearSupervisorAt: null, finalScore: null, scoredAt: null, carriedToAppraisalAt: null,
    totalWeight: 0, goals: [], viewerIsOwner: true, viewerIsSupervisor: false, ...over,
  };
}

const input = (weight: number): GoalInput => ({ title: 'T', description: '', measure: 'M', weight, dueDate: '2026-12-01' });

describe('goal rules', () => {
  it('needs 3 to 8 complete goals adding up to 100%', () => {
    expect(goalListProblem([input(50), input(50)])).toMatch(/between 3 and 8/);
    expect(goalListProblem([input(40), input(30), input(20)])).toMatch(/now 90%/);
    expect(goalListProblem([input(40), input(30), { ...input(30), measure: ' ' }])).toMatch(/measure of success/);
    expect(goalListProblem([input(40), input(30), input(30)])).toBeNull();
  });
});

describe('MyGoalsPage', () => {
  it('drafts goals, keeps submit off until the weights add up, then submits', async () => {
    mockedGet.mockResolvedValue({ data: plan() });
    mockedPut.mockResolvedValue({ data: plan() });
    mockedPost.mockResolvedValue({ data: plan({ status: 'SUBMITTED', supervisorName: 'Bayo Ade', goals: [goal(1), goal(2), goal(3)] }) });
    render(<MemoryRouter><MyGoalsPage /></MemoryRouter>);

    const add = await screen.findByRole('button', { name: 'Add goal' });
    fireEvent.click(add);
    fireEvent.click(add);
    fireEvent.click(add);
    const titles = screen.getAllByLabelText(/^Title/);
    const measures = screen.getAllByLabelText(/^Measure of success/);
    const weights = screen.getAllByLabelText('Weight %');
    [50, 30, 10].forEach((w, i) => {
      fireEvent.change(titles[i]!, { target: { value: `Goal ${i + 1}` } });
      fireEvent.change(measures[i]!, { target: { value: 'Measured' } });
      fireEvent.change(weights[i]!, { target: { value: String(w) } });
    });

    expect(screen.getByText('Total weight: 90%')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Submit to supervisor' })).toBeDisabled();

    fireEvent.change(weights[2]!, { target: { value: '20' } });
    expect(screen.getByText('Total weight: 100%')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Submit to supervisor' }));

    await screen.findByText('Your goals have been sent to your supervisor.');
    expect(mockedPut).toHaveBeenCalledWith('/api/goals/mine/40', {
      goals: [
        expect.objectContaining({ title: 'Goal 1', weight: 50 }),
        expect.objectContaining({ title: 'Goal 2', weight: 30 }),
        expect.objectContaining({ title: 'Goal 3', weight: 20 }),
      ],
    });
    expect(mockedPost).toHaveBeenCalledWith('/api/goals/mine/40/submit');
    expect(screen.getByText('Waiting for supervisor')).toBeInTheDocument();
  });

  it('shows the supervisor\'s comments when goals are sent back', async () => {
    mockedGet.mockResolvedValue({ data: plan({ status: 'RETURNED', supervisorComment: 'Make goal 2 measurable', goals: [goal(1)] }) });
    render(<MemoryRouter><MyGoalsPage /></MemoryRouter>);

    expect(await screen.findByText(/Make goal 2 measurable/)).toBeInTheDocument();
    expect(screen.getByDisplayValue('Goal 1')).toBeInTheDocument();
  });

  it('records progress on agreed goals', async () => {
    mockedGet.mockResolvedValue({ data: plan({ status: 'AGREED', goals: [goal(1, { progressPercent: 20 })] }) });
    mockedPost.mockResolvedValue({ data: plan({ status: 'AGREED', goals: [goal(1, { progressPercent: 60 })] }) });
    render(<MemoryRouter><MyGoalsPage /></MemoryRouter>);

    fireEvent.click(await screen.findByRole('button', { name: 'Record progress' }));
    fireEvent.change(screen.getByLabelText('Percent complete'), { target: { value: '60' } });
    fireEvent.change(screen.getByLabelText('What has been done'), { target: { value: 'Half done' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save progress' }));

    await waitFor(() => expect(screen.getByText('60%')).toBeInTheDocument());
    const [url, body] = mockedPost.mock.calls[0]!;
    expect(url).toBe('/api/goals/mine/40/goals/1/progress');
    expect((body as FormData).get('percent')).toBe('60');
    expect((body as FormData).get('note')).toBe('Half done');
  });
});

describe('TeamGoalsPage', () => {
  it('lets the supervisor agree submitted goals', async () => {
    const submitted = plan({ status: 'SUBMITTED', viewerIsOwner: false, viewerIsSupervisor: true, goals: [goal(1), goal(2)] });
    mockedGet.mockResolvedValue({ data: [submitted] });
    mockedPost.mockResolvedValue({ data: { ...submitted, status: 'AGREED' } });
    render(<MemoryRouter><TeamGoalsPage /></MemoryRouter>);

    fireEvent.click(await screen.findByRole('button', { name: 'Open' }));
    fireEvent.click(screen.getByRole('button', { name: 'Agree goals' }));

    await screen.findByText("Ada Obi's goals are agreed.");
    expect(mockedPost).toHaveBeenCalledWith('/api/goals/40/decide', { agree: true });
  });
});

describe('AppraisalGoalsSection', () => {
  it('shows the agreed goals read-only inside the appraisal, with the carried score', async () => {
    mockedGet.mockResolvedValue({
      data: {
        plan: plan({ status: 'AGREED', viewerIsOwner: true, finalScore: 3.8, goals: [goal(1, { progressPercent: 80, supervisorRating: 4 })] }),
        appraisalGoalScore: 3.8,
      },
    });
    render(<AppraisalGoalsSection formId={90} />);

    expect(await screen.findByText('Performance Goals')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/goals/appraisal/90');
    expect(screen.getByText('80%')).toBeInTheDocument();
    expect(screen.getByText(/Goal score carried into this appraisal/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Record progress' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Record check-in' })).not.toBeInTheDocument();
  });
});
