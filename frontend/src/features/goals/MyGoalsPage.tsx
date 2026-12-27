import { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  Grid,
  IconButton,
  MenuItem,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { LoadingState } from '../../components/PageStates';
import { GoalPlanView } from './GoalPlanView';
import {
  MAX_GOALS,
  STATUS_COLOR,
  STATUS_LABEL,
  errorMessage,
  goalListProblem,
  type GoalInput,
  type GoalPlan,
} from './types';

function toInputs(plan: GoalPlan): GoalInput[] {
  return plan.goals.map((g) => ({ title: g.title, description: g.description ?? '', measure: g.measure, weight: g.weight, dueDate: g.dueDate }));
}

function blankGoal(year: number): GoalInput {
  return { title: '', description: '', measure: '', weight: 0, dueDate: `${year}-12-31` };
}

/** The staff member's goals for one year: drafting and submitting, then progress through the year. */
export function MyGoalsPage() {
  const thisYear = new Date().getFullYear();
  const [year, setYear] = useState(thisYear);
  const [plan, setPlan] = useState<GoalPlan | null>(null);
  const [goals, setGoals] = useState<GoalInput[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const show = useCallback((p: GoalPlan) => {
    setPlan(p);
    setGoals(toInputs(p));
  }, []);

  useEffect(() => {
    setPlan(null);
    setError(null);
    httpClient.get<GoalPlan>('/api/goals/mine', { params: { year } })
      .then((r) => show(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your goals.')));
  }, [year, show]);

  const editable = plan !== null && (plan.status === 'DRAFT' || plan.status === 'RETURNED');
  const total = goals.reduce((s, g) => s + (Number(g.weight) || 0), 0);
  const problem = goalListProblem(goals);

  function update(i: number, patch: Partial<GoalInput>) {
    setGoals((gs) => gs.map((g, j) => (j === i ? { ...g, ...patch } : g)));
  }

  async function save(submit: boolean) {
    if (!plan) return;
    setBusy(true);
    setError(null);
    try {
      const saved = await httpClient.put<GoalPlan>(`/api/goals/mine/${plan.id}`, {
        goals: goals.map((g) => ({ ...g, weight: Number(g.weight), description: g.description || null })),
      });
      if (submit) {
        const r = await httpClient.post<GoalPlan>(`/api/goals/mine/${plan.id}/submit`);
        show(r.data);
        setNotice('Your goals have been sent to your supervisor.');
      } else {
        show(saved.data);
        setNotice('Draft saved.');
      }
    } catch (e) {
      setError(errorMessage(e, 'Could not save your goals.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Box>
      <PageHeader
        title="My goals"
        subtitle="Agree 3 to 8 goals with your supervisor each year and record how they are going"
        actions={
          <TextField select size="small" label="Year" value={year} onChange={(e) => setYear(Number(e.target.value))} sx={{ minWidth: 110 }}>
            {[thisYear + 1, thisYear, thisYear - 1].map((y) => <MenuItem key={y} value={y}>{y}</MenuItem>)}
          </TextField>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {plan === null && !error && <LoadingState variant="detail" />}
      {plan && (
        <Stack spacing={2}>
          <Stack direction="row" spacing={1} alignItems="center">
            <Chip label={STATUS_LABEL[plan.status]} color={STATUS_COLOR[plan.status]} />
            {plan.supervisorName && <Typography color="text.secondary">Supervisor: {plan.supervisorName}</Typography>}
          </Stack>
          {plan.status === 'RETURNED' && plan.supervisorComment && (
            <Alert severity="warning">Your supervisor sent these back: {plan.supervisorComment}</Alert>
          )}
          {plan.status === 'AGREED' && plan.supervisorComment && (
            <Alert severity="info">Supervisor's note: {plan.supervisorComment}</Alert>
          )}

          {editable ? (
            <>
              {goals.map((g, i) => (
                <Card key={i} variant="outlined">
                  <CardContent>
                    <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
                      <Typography variant="subtitle1" fontWeight={600}>Goal {i + 1}</Typography>
                      <IconButton aria-label={`Remove goal ${i + 1}`} onClick={() => setGoals((gs) => gs.filter((_, j) => j !== i))}>
                        <DeleteIcon />
                      </IconButton>
                    </Stack>
                    <Grid container spacing={2}>
                      <Grid size={{ xs: 12, md: 8 }}>
                        <TextField label="Title" value={g.title} onChange={(e) => update(i, { title: e.target.value })} fullWidth required />
                      </Grid>
                      <Grid size={{ xs: 6, md: 2 }}>
                        <TextField label="Weight %" type="number" value={g.weight}
                          onChange={(e) => update(i, { weight: Number(e.target.value) })} fullWidth
                          slotProps={{ htmlInput: { min: 1, max: 100 } }} />
                      </Grid>
                      <Grid size={{ xs: 6, md: 2 }}>
                        <TextField label="Due date" type="date" value={g.dueDate} onChange={(e) => update(i, { dueDate: e.target.value })}
                          fullWidth slotProps={{ inputLabel: { shrink: true } }} />
                      </Grid>
                      <Grid size={{ xs: 12, md: 6 }}>
                        <TextField label="Description" value={g.description} onChange={(e) => update(i, { description: e.target.value })}
                          fullWidth multiline minRows={2} />
                      </Grid>
                      <Grid size={{ xs: 12, md: 6 }}>
                        <TextField label="Measure of success" value={g.measure} onChange={(e) => update(i, { measure: e.target.value })}
                          fullWidth multiline minRows={2} required />
                      </Grid>
                    </Grid>
                  </CardContent>
                </Card>
              ))}
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
                <Button startIcon={<AddIcon />} disabled={goals.length >= MAX_GOALS} onClick={() => setGoals((gs) => [...gs, blankGoal(year)])}>
                  Add goal
                </Button>
                <Typography color={total === 100 ? 'success.main' : 'text.secondary'}>Total weight: {total}%</Typography>
                <Box sx={{ flex: 1 }} />
                <Button variant="outlined" disabled={busy} onClick={() => save(false)}>Save draft</Button>
                <Button variant="contained" disabled={busy || problem !== null} onClick={() => save(true)}>Submit to supervisor</Button>
              </Stack>
              {problem && goals.length > 0 && <Typography variant="body2" color="text.secondary">{problem}</Typography>}
            </>
          ) : (
            <GoalPlanView plan={plan} onChange={show} />
          )}
        </Stack>
      )}
    </Box>
  );
}
