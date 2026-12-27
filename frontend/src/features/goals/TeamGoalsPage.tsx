import { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  Typography,
} from '@mui/material';
import FlagIcon from '@mui/icons-material/FlagOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { GoalPlanView, NoteDialog } from './GoalPlanView';
import { STATUS_COLOR, STATUS_LABEL, errorMessage, type GoalPlan } from './types';

/** The supervisor's view: goals to agree, and the year's progress for each staff member. */
export function TeamGoalsPage() {
  const [plans, setPlans] = useState<GoalPlan[] | null>(null);
  const [open, setOpen] = useState<GoalPlan | null>(null);
  const [sendingBack, setSendingBack] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<GoalPlan[]>('/api/goals/team')
      .then((r) => setPlans(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your team\'s goals.')));
  }, []);

  useEffect(load, [load]);

  function replace(p: GoalPlan) {
    setOpen(p);
    setPlans((ps) => (ps ?? []).map((x) => (x.id === p.id ? p : x)));
  }

  async function agree(p: GoalPlan) {
    try {
      const r = await httpClient.post<GoalPlan>(`/api/goals/${p.id}/decide`, { agree: true });
      replace(r.data);
      setNotice(`${p.staffName}'s goals are agreed.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not agree the goals.'));
    }
  }

  return (
    <Box>
      <PageHeader title="Team goals" subtitle="Agree your staff's goals, follow their progress and rate them at year end" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {plans === null && !error && <LoadingState />}
      {plans && plans.length === 0 && (
        <EmptyState icon={<FlagIcon />} title="No goals yet" description="Goals your staff submit to you will appear here." />
      )}
      {plans && plans.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff member</TableCell>
                  <TableCell>Year</TableCell>
                  <TableCell>Goals</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell>Score</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {plans.map((p) => (
                  <TableRow key={p.id} hover selected={open?.id === p.id}>
                    <TableCell>{p.staffName}</TableCell>
                    <TableCell>{p.year}</TableCell>
                    <TableCell>{p.goals.length}</TableCell>
                    <TableCell><Chip size="small" label={STATUS_LABEL[p.status]} color={STATUS_COLOR[p.status]} /></TableCell>
                    <TableCell>{p.finalScore !== null ? Number(p.finalScore).toFixed(2) : '—'}</TableCell>
                    <TableCell align="right"><Button size="small" onClick={() => setOpen(p)}>Open</Button></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {open && (
        <Card>
          <CardContent>
            <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
              <Typography variant="h6">{open.staffName} · {open.year} goals</Typography>
              {open.status === 'SUBMITTED' && (
                <Stack direction="row" spacing={1}>
                  <Button variant="outlined" color="warning" onClick={() => setSendingBack(true)}>Send back</Button>
                  <Button variant="contained" onClick={() => agree(open)}>Agree goals</Button>
                </Stack>
              )}
            </Stack>
            <GoalPlanView plan={open} onChange={replace} />
          </CardContent>
        </Card>
      )}
      {sendingBack && open && (
        <NoteDialog title={`Send ${open.staffName}'s goals back`} label="What should change" url={`/api/goals/${open.id}/decide`}
          body={(note) => ({ agree: false, comment: note })} onClose={() => setSendingBack(false)}
          onDone={(p) => { setSendingBack(false); replace(p); setNotice('Goals sent back with your comments.'); }} />
      )}
    </Box>
  );
}
