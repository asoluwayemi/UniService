import { EmptyState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useEffect, useState } from 'react';
import { Alert, Box, Chip, List, ListItem, ListItemText, Paper, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import type { OnboardingTask } from './types';

export function MyOnboardingPage() {
  const [tasks, setTasks] = useState<OnboardingTask[] | null>(null);
  const [error, setError] = useState(false);

  useEffect(() => {
    httpClient.get<OnboardingTask[]>('/api/onboarding/mine').then((r) => setTasks(r.data)).catch(() => setError(true));
  }, []);

  const done = tasks?.filter((t) => t.status === 'DONE').length ?? 0;

  return (
    <Box>
      <PageHeader title="My onboarding" subtitle="Tasks to complete in your first weeks. Tick each one off as you finish it." />
      {error && <Alert severity="error">Could not load your onboarding checklist.</Alert>}
      {tasks && tasks.length === 0 && <EmptyState title="You have no onboarding tasks." description="If you have just joined, HR will add your first-week tasks here." />}
      {tasks && tasks.length > 0 && (
        <Paper>
          <Typography sx={{ p: 2 }}>{done} of {tasks.length} tasks complete</Typography>
          <List>
            {tasks.map((t) => (
              <ListItem key={t.id} divider secondaryAction={<Chip size="small" label={t.status === 'DONE' ? 'Done' : 'Pending'} color={t.status === 'DONE' ? 'success' : 'default'} />}>
                <ListItemText primary={t.title} secondary={t.dueDate ? `Due ${t.dueDate}` : undefined} />
              </ListItem>
            ))}
          </List>
        </Paper>
      )}
    </Box>
  );
}
