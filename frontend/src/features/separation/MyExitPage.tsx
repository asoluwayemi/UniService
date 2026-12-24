import { EmptyState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, List, ListItem,
  ListItemText, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { ExitInterviewPrompt } from '../exitinterviews/ExitInterviewPrompt';
import {
  SELF_SERVICE_TYPES, STATUS_COLOR, errorMessage, typeLabel, type ClearanceTask, type Separation,
} from './types';

export function MyExitPage() {
  const confirm = useConfirm();
  const [items, setItems] = useState<Separation[]>([]);
  const [clearance, setClearance] = useState<Record<number, ClearanceTask[]>>({});
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ separationType: 'RESIGNATION', lastWorkingDay: '', reason: '' });

  const load = useCallback(() => {
    httpClient.get<Separation[]>('/api/separations/mine').then((r) => {
      setItems(r.data);
      r.data.filter((s) => s.status === 'APPROVED' || s.status === 'COMPLETED').forEach((s) => {
        httpClient.get<ClearanceTask[]>(`/api/separations/mine/${s.id}/clearance`)
          .then((c) => setClearance((prev) => ({ ...prev, [s.id]: c.data }))).catch(() => {});
      });
    }).catch(() => setError('Could not load your exit requests.'));
  }, []);

  useEffect(load, [load]);

  const hasOpen = items.some((s) => s.status === 'SUBMITTED' || s.status === 'APPROVED');

  async function submit() {
    setError(null);
    try {
      await httpClient.post('/api/separations/mine', { ...form, reason: form.reason || null });
      setOpen(false);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not submit your request.'));
    }
  }

  async function withdraw(s: Separation) {
    if (!(await confirm({ title: `Withdraw your ${typeLabel(s.separationType).toLowerCase()} request?`, message: 'HR will stop processing it. You can submit a new request later.', confirmText: 'Withdraw', tone: 'danger' }))) return;
    try {
      await httpClient.post(`/api/separations/mine/${s.id}/withdraw`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  return (
    <Box>
      <PageHeader title="Resignation & retirement" subtitle="Give notice of resignation or retirement, and follow your exit clearance." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      <ExitInterviewPrompt />
      {!hasOpen && (
        <Button variant="outlined" sx={{ mb: 3 }} onClick={() => { setForm({ separationType: 'RESIGNATION', lastWorkingDay: '', reason: '' }); setOpen(true); }}>
          Submit resignation or retirement notice
        </Button>
      )}
      <Stack spacing={2}>
        {items.map((s) => (
          <Card key={s.id}>
            <CardContent>
              <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                <Typography variant="h6">{typeLabel(s.separationType)}</Typography>
                <Chip size="small" label={s.status} color={STATUS_COLOR[s.status]} />
              </Stack>
              <Typography variant="body2">Last working day: {s.lastWorkingDay}</Typography>
              {s.reason && <Typography variant="body2">Reason: {s.reason}</Typography>}
              {s.reviewComment && <Typography variant="body2">HR comment: {s.reviewComment}</Typography>}
              {s.status === 'SUBMITTED' && <Button size="small" sx={{ mt: 1 }} onClick={() => withdraw(s)}>Withdraw</Button>}
              {clearance[s.id] && (
                <Box sx={{ mt: 2 }}>
                  <Typography variant="subtitle2">Exit clearance ({s.clearanceDone} of {s.clearanceTotal} cleared)</Typography>
                  <List dense>
                    {clearance[s.id].map((t) => (
                      <ListItem key={t.id} secondaryAction={<Chip size="small" label={t.status === 'CLEARED' ? 'Cleared' : 'Pending'} color={t.status === 'CLEARED' ? 'success' : 'default'} />}>
                        <ListItemText primary={t.title}
                          secondary={(t.outstandingProperty?.length ?? 0) > 0
                            ? `${t.department} · Still with you: ${t.outstandingProperty!.join(", ")}`
                            : t.department} />
                      </ListItem>
                    ))}
                  </List>
                </Box>
              )}
            </CardContent>
          </Card>
        ))}
        {items.length === 0 && <EmptyState title="You have no exit requests." />}
      </Stack>

      <Dialog open={open} onClose={() => setOpen(false)} fullWidth maxWidth="xs">
        <DialogTitle>Submit notice</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <TextField select label="Type" value={form.separationType} onChange={(e) => setForm({ ...form, separationType: e.target.value })}>
              {SELF_SERVICE_TYPES.map((t) => <MenuItem key={t} value={t}>{typeLabel(t)}</MenuItem>)}
            </TextField>
            <TextField type="date" label="Last working day" value={form.lastWorkingDay} onChange={(e) => setForm({ ...form, lastWorkingDay: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Reason (optional)" multiline minRows={3} value={form.reason} onChange={(e) => setForm({ ...form, reason: e.target.value })} />
            <Alert severity="info">HR will review your notice. You can withdraw it until it has been reviewed.</Alert>
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setOpen(false)}>Cancel</Button>
          <Button variant="contained" disabled={!form.lastWorkingDay} onClick={submit}>Submit</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
