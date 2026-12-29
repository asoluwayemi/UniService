import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Chip, LinearProgress, Paper, Stack, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { ChecklistTasks, CompleteDialog, WelcomePack } from './OnboardingParts';
import { CHECKLIST_STATUS, formatDate, type ChecklistDetail, type OnboardingTask } from './types';

/** The new staff member's own checklist, with the welcome pack HR attached to it. */
export function MyOnboardingPage() {
  const [lists, setLists] = useState<ChecklistDetail[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [ticking, setTicking] = useState<OnboardingTask | null>(null);

  const load = useCallback(() => {
    httpClient.get<ChecklistDetail[]>('/api/onboarding/mine').then((r) => setLists(r.data))
      .catch(() => setError('Could not load your onboarding checklist.'));
  }, []);

  useEffect(() => { load(); }, [load]);

  return (
    <Box>
      <PageHeader title="My onboarding" subtitle="What you and the offices that support you will do in your first weeks." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {lists === null && !error && <LoadingState />}
      {lists && lists.length === 0 && <EmptyState title="You have no onboarding checklist."
        description="If you have just joined, HR will start your checklist here." />}
      {lists?.map((c) => {
        const pct = c.summary.totalTasks === 0 ? 0 : Math.round((c.summary.doneTasks / c.summary.totalTasks) * 100);
        return (
          <Stack key={c.summary.id} spacing={2} sx={{ mb: 3 }}>
            {c.welcomeMessage && <Alert severity="info" icon={false}>{c.welcomeMessage}</Alert>}
            <Paper>
              <Box sx={{ p: 2 }}>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                  <Typography variant="subtitle1">Resumed {formatDate(c.summary.startDate)}</Typography>
                  <Chip size="small" label={CHECKLIST_STATUS[c.summary.status].label} color={CHECKLIST_STATUS[c.summary.status].color} />
                </Stack>
                <Typography variant="body2" color="text.secondary">
                  {c.summary.doneTasks} of {c.summary.totalTasks} tasks done
                  {c.summary.overdueTasks > 0 ? ` · ${c.summary.overdueTasks} overdue` : ''}
                </Typography>
                <LinearProgress variant="determinate" value={pct} sx={{ mt: 1 }} aria-label="Checklist progress" />
              </Box>
              <ChecklistTasks tasks={c.tasks} onTick={setTicking} />
            </Paper>
            <WelcomePack items={c.pack} onError={setError} />
          </Stack>
        );
      })}
      <CompleteDialog task={ticking} onClose={() => setTicking(null)} onDone={() => { setTicking(null); load(); }} />
    </Box>
  );
}
