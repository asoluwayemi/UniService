import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Paper, Table, TableBody, TableCell, TableContainer, TableHead, TableRow,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { CompleteDialog } from './OnboardingParts';
import { formatDate, type OnboardingTask } from './types';

/** Open onboarding tasks a unit (ICT, Bursary, Works...) or a department head does for new staff. */
export function OnboardingTasksPage({ endpoint = '/api/onboarding/tasks', embedded = false }: { endpoint?: string; embedded?: boolean }) {
  const [tasks, setTasks] = useState<OnboardingTask[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [ticking, setTicking] = useState<OnboardingTask | null>(null);

  const load = useCallback(() => {
    httpClient.get<OnboardingTask[]>(endpoint).then((r) => setTasks(r.data))
      .catch(() => setError('Could not load onboarding tasks.'));
  }, [endpoint]);

  useEffect(() => { load(); }, [load]);

  return (
    <Box>
      {!embedded && <PageHeader title="Onboarding tasks" subtitle="Things your unit does for new staff. Tick each one off with a note when it is done." />}
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {tasks === null && !error && <LoadingState />}
      {tasks && tasks.length === 0 && <EmptyState bare title="No open onboarding tasks" description="Nothing is waiting for you." />}
      {tasks && tasks.length > 0 && (
        <TableContainer component={Paper}>
          <Table size="small" aria-label="Open onboarding tasks">
            <TableHead>
              <TableRow>
                <TableCell>Task</TableCell><TableCell>New staff member</TableCell><TableCell>Owner</TableCell>
                <TableCell>Due</TableCell><TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {tasks.map((t) => (
                <TableRow key={t.id}>
                  <TableCell>{t.title}</TableCell>
                  <TableCell>{t.staffName} ({t.staffNumber})</TableCell>
                  <TableCell>{t.ownerLabel}</TableCell>
                  <TableCell>
                    {formatDate(t.dueDate)}{' '}
                    {t.overdue && <Chip size="small" color="error" label="Overdue" />}
                  </TableCell>
                  <TableCell align="right">
                    <Button size="small" variant="outlined" onClick={() => setTicking(t)}>Mark done</Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
      <CompleteDialog task={ticking} onClose={() => setTicking(null)}
        onDone={(t) => { setTicking(null); setNotice(`Done: ${t.title} for ${t.staffName}.`); load(); }} />
    </Box>
  );
}
