import { EmptyState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Paper, Rating, Stack,
  Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  ENROLLMENT_COLOR, dates, errorMessage, label, seats, type Enrollment, type TrainingProgram,
} from './types';

const ACTIVE = ['REQUESTED', 'APPROVED', 'ATTENDED', 'NO_SHOW'];

export function MyTrainingPage() {
  const confirm = useConfirm();
  const [programs, setPrograms] = useState<TrainingProgram[]>([]);
  const [mine, setMine] = useState<Enrollment[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [requesting, setRequesting] = useState<TrainingProgram | null>(null);
  const [justification, setJustification] = useState('');

  const [rating, setRating] = useState<{ item: Enrollment; value: number | null; feedback: string } | null>(null);

  const load = useCallback(() => {
    httpClient.get<TrainingProgram[]>('/api/training/programs/upcoming').then((r) => setPrograms(r.data))
      .catch(() => setError('Could not load upcoming training.'));
    httpClient.get<Enrollment[]>('/api/training/mine').then((r) => setMine(r.data))
      .catch(() => setError('Could not load your training.'));
  }, []);

  useEffect(load, [load]);

  async function run(request: () => Promise<unknown>, success: string): Promise<boolean> {
    setError(null);
    try {
      await request();
      setInfo(success);
      load();
      return true;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return false;
    }
  }

  async function submitRequest() {
    if (!requesting) return;
    const ok = await run(() => httpClient.post(`/api/training/programs/${requesting.id}/request`, { justification: justification || null }),
      'Request sent. HR will review it.');
    if (ok) setRequesting(null);
  }

  async function submitRating() {
    if (!rating || rating.value === null) return;
    const ok = await run(() => httpClient.post(`/api/training/mine/${rating.item.id}/feedback`, { rating: rating.value, feedback: rating.feedback || null }),
      'Thank you for your feedback.');
    if (ok) setRating(null);
  }

  function myStatus(p: TrainingProgram): Enrollment | undefined {
    return mine.find((e) => e.programId === p.id && ACTIVE.includes(e.status));
  }

  const attended = mine.filter((e) => e.status === 'ATTENDED');
  const totalHours = attended.reduce((sum, e) => sum + e.durationHours, 0);

  return (
    <Box>
      <PageHeader title="Training & development" subtitle="Programmes you can join, and training you have asked for or attended." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Typography variant="h6" gutterBottom>Upcoming programmes</Typography>
      <Stack spacing={2} sx={{ mb: 4 }}>
        {programs.map((p) => {
          const current = myStatus(p);
          const full = p.capacity !== null && p.seatsTaken >= p.capacity;
          return (
            <Card key={p.id} variant="outlined">
              <CardContent>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                  <Typography variant="subtitle1" sx={{ fontWeight: 600 }}>{p.title}</Typography>
                  <Chip size="small" label={label(p.trainingType)} />
                  {current && <Chip size="small" label={label(current.status)} color={ENROLLMENT_COLOR[current.status]} />}
                </Stack>
                <Typography variant="body2" color="text.secondary">
                  {dates(p)} · {p.durationHours} hours{p.location ? ` · ${p.location}` : ''}{p.provider ? ` · ${p.provider}` : ''} · {seats(p)}
                </Typography>
                {p.description && <Typography variant="body2" sx={{ mt: 1 }}>{p.description}</Typography>}
                {!current && (
                  <Button size="small" variant="outlined" sx={{ mt: 1 }} disabled={full}
                    onClick={() => { setJustification(''); setRequesting(p); }}>
                    {full ? 'Full' : 'Request a place'}
                  </Button>
                )}
              </CardContent>
            </Card>
          );
        })}
        {programs.length === 0 && <EmptyState title="No upcoming programmes at the moment." />}
      </Stack>

      <Stack direction="row" spacing={2} alignItems="baseline" sx={{ mb: 1 }}>
        <Typography variant="h6">My training</Typography>
        <Typography variant="body2" color="text.secondary">{attended.length} attended · {totalHours} hours in total</Typography>
      </Stack>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Programme</TableCell><TableCell>Dates</TableCell><TableCell>Hours</TableCell>
              <TableCell>Status</TableCell><TableCell>Certificate</TableCell><TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {mine.map((e) => (
              <TableRow key={e.id}>
                <TableCell>
                  {e.programTitle}{e.nominatedByHr && <Chip size="small" label="Nominated" sx={{ ml: 1 }} />}
                  {e.reviewComment && <Typography variant="caption" display="block">HR: {e.reviewComment}</Typography>}
                </TableCell>
                <TableCell>{dates(e)}</TableCell>
                <TableCell>{e.durationHours}</TableCell>
                <TableCell><Chip size="small" label={label(e.status)} color={ENROLLMENT_COLOR[e.status]} /></TableCell>
                <TableCell>{e.certificateNumber ?? '—'}</TableCell>
                <TableCell align="right">
                  {(e.status === 'REQUESTED' || e.status === 'APPROVED') && (
                    <Button size="small" onClick={async () => {
                      if (await confirm({ title: `Withdraw from "${e.programTitle}"?`, message: 'Your place will be released for someone else.', confirmText: 'Withdraw', tone: 'danger' })) {
                        run(() => httpClient.post(`/api/training/mine/${e.id}/withdraw`), 'Withdrawn.');
                      }
                    }}>Withdraw</Button>
                  )}
                  {e.status === 'ATTENDED' && (e.rating !== null
                    ? <Rating size="small" value={e.rating} readOnly />
                    : <Button size="small" onClick={() => setRating({ item: e, value: null, feedback: '' })}>Rate</Button>)}
                </TableCell>
              </TableRow>
            ))}
            {mine.length === 0 && <TableRow><TableCell colSpan={6}>You have no training yet.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>

      <Dialog open={!!requesting} onClose={() => setRequesting(null)} fullWidth maxWidth="xs">
        <DialogTitle>Request a place — {requesting?.title}</DialogTitle>
        <DialogContent>
          <TextField fullWidth label="Why would this help you? (optional)" multiline minRows={3} value={justification}
            onChange={(e) => setJustification(e.target.value)} sx={{ mt: 1 }} />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setRequesting(null)}>Cancel</Button>
          <Button variant="contained" onClick={submitRequest}>Send request</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!rating} onClose={() => setRating(null)} fullWidth maxWidth="xs">
        <DialogTitle>Rate — {rating?.item.programTitle}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <Rating value={rating?.value ?? null} onChange={(_, value) => rating && setRating({ ...rating, value })} />
            <TextField label="Comments (optional)" multiline minRows={3} value={rating?.feedback ?? ''}
              onChange={(e) => rating && setRating({ ...rating, feedback: e.target.value })} />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setRating(null)}>Cancel</Button>
          <Button variant="contained" disabled={!rating?.value} onClick={submitRating}>Submit</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
