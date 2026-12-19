import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper, Rating, Stack, Table,
  TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  ENROLLMENT_COLOR, PROGRAM_COLOR, TRAINING_TYPES, dates, errorMessage, label, seats,
  type Enrollment, type ProgramStatus, type TrainingProgram,
} from './types';

interface StaffSummary { id: number; staffNumber: string; firstName: string; lastName: string }

const EMPTY_FORM = {
  title: '', trainingType: 'WORKSHOP', provider: '', description: '', location: '', startDate: '', endDate: '',
  durationHours: '', capacity: '', costPerParticipant: '',
};

type ProgramForm = typeof EMPTY_FORM;

function toForm(p: TrainingProgram): ProgramForm {
  return {
    title: p.title, trainingType: p.trainingType, provider: p.provider ?? '', description: p.description ?? '',
    location: p.location ?? '', startDate: p.startDate, endDate: p.endDate, durationHours: String(p.durationHours),
    capacity: p.capacity === null ? '' : String(p.capacity),
    costPerParticipant: p.costPerParticipant === null ? '' : String(p.costPerParticipant),
  };
}

export function TrainingPage() {
  const [filter, setFilter] = useState<ProgramStatus | ''>('OPEN');
  const [programs, setPrograms] = useState<TrainingProgram[]>([]);
  const [staff, setStaff] = useState<StaffSummary[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [selected, setSelected] = useState<TrainingProgram | null>(null);
  const [participants, setParticipants] = useState<Enrollment[]>([]);

  const [editing, setEditing] = useState<{ id: number | null; form: ProgramForm } | null>(null);
  const [review, setReview] = useState<{ item: Enrollment; approve: boolean } | null>(null);
  const [comment, setComment] = useState('');
  const [nominateOpen, setNominateOpen] = useState(false);
  const [nominees, setNominees] = useState<string[]>([]);

  const load = useCallback(() => {
    httpClient.get<TrainingProgram[]>('/api/training/programs', { params: filter ? { status: filter } : {} })
      .then((r) => setPrograms(r.data)).catch((e) => setError(errorMessage(e, 'Could not load programmes.')));
  }, [filter]);

  const loadParticipants = useCallback((p: TrainingProgram) => {
    httpClient.get<Enrollment[]>(`/api/training/programs/${p.id}/participants`)
      .then((r) => setParticipants(r.data)).catch(() => setParticipants([]));
  }, []);

  useEffect(load, [load]);
  useEffect(() => {
    httpClient.get<StaffSummary[]>('/api/staff').then((r) => setStaff(r.data)).catch(() => {});
  }, []);

  async function run<T>(request: () => Promise<{ data: T }>, success: string): Promise<T | null> {
    setError(null);
    try {
      const res = await request();
      setInfo(success);
      load();
      if (selected) loadParticipants(selected);
      return res.data;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return null;
    }
  }

  function open(p: TrainingProgram) {
    setSelected(p);
    loadParticipants(p);
  }

  async function saveProgram() {
    if (!editing) return;
    const f = editing.form;
    const body = {
      title: f.title, trainingType: f.trainingType, provider: f.provider || null, description: f.description || null,
      location: f.location || null, startDate: f.startDate, endDate: f.endDate, durationHours: Number(f.durationHours),
      capacity: f.capacity ? Number(f.capacity) : null,
      costPerParticipant: f.costPerParticipant ? Number(f.costPerParticipant) : null,
    };
    const saved = await run<TrainingProgram>(
      () => editing.id === null ? httpClient.post('/api/training/programs', body) : httpClient.put(`/api/training/programs/${editing.id}`, body),
      editing.id === null ? 'Programme created.' : 'Programme updated.');
    if (saved) {
      setEditing(null);
      if (selected?.id === saved.id) setSelected(saved);
    }
  }

  async function submitReview() {
    if (!review) return;
    const path = review.approve ? 'approve' : 'reject';
    const ok = await run(() => httpClient.post(`/api/training/enrollments/${review.item.id}/${path}`, { comment: comment || null }),
      review.approve ? 'Place approved.' : 'Request rejected.');
    if (ok) { setReview(null); setComment(''); }
  }

  async function submitNominations() {
    if (!selected) return;
    const ok = await run(() => httpClient.post(`/api/training/programs/${selected.id}/nominate`, { staffProfileIds: nominees.map(Number) }),
      `${nominees.length} staff member(s) nominated.`);
    if (ok) setNominateOpen(false);
  }

  async function cancelProgram(p: TrainingProgram) {
    const reason = window.prompt(`Cancel "${p.title}"? Everyone with a place or pending request will be told. Reason (optional):`);
    if (reason === null) return;
    const updated = await run<TrainingProgram>(() => httpClient.post(`/api/training/programs/${p.id}/cancel`, { comment: reason || null }), 'Programme cancelled.');
    if (updated && selected?.id === p.id) setSelected(updated);
  }

  async function completeProgram(p: TrainingProgram) {
    const updated = await run<TrainingProgram>(() => httpClient.post(`/api/training/programs/${p.id}/complete`), 'Programme completed.');
    if (updated && selected?.id === p.id) setSelected(updated);
  }

  function attendance(e: Enrollment, attended: boolean) {
    const certificateNumber = attended ? (window.prompt('Certificate number (optional)', e.certificateNumber ?? '') ?? '') : '';
    run(() => httpClient.post(`/api/training/enrollments/${e.id}/attendance`, { attended, certificateNumber: certificateNumber || null }),
      attended ? `${e.staffName} marked as attended.` : `${e.staffName} marked as a no-show.`);
  }

  const form = editing?.form;
  const setForm = (patch: Partial<ProgramForm>) => editing && setEditing({ ...editing, form: { ...editing.form, ...patch } });
  const formValid = !!form && !!form.title.trim() && !!form.startDate && !!form.endDate && Number(form.durationHours) > 0;
  const enrolledIds = new Set(participants.filter((e) => ['REQUESTED', 'APPROVED', 'ATTENDED', 'NO_SHOW'].includes(e.status)).map((e) => e.staffProfileId));
  const today = new Date().toISOString().slice(0, 10);

  return (
    <Box>
      <PageHeader title="Training & development" subtitle="Training programmes, who has enrolled, and attendance." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Stack direction="row" spacing={2} sx={{ mb: 2 }}>
        <TextField select size="small" label="Status" value={filter} onChange={(e) => setFilter(e.target.value as ProgramStatus | '')} sx={{ minWidth: 180 }}>
          <MenuItem value="">All</MenuItem>
          {(['OPEN', 'COMPLETED', 'CANCELLED'] as ProgramStatus[]).map((s) => <MenuItem key={s} value={s}>{label(s)}</MenuItem>)}
        </TextField>
        <Button variant="contained" onClick={() => setEditing({ id: null, form: { ...EMPTY_FORM } })}>New programme</Button>
      </Stack>

      <TableContainer component={Paper} sx={{ mb: 3 }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Programme</TableCell><TableCell>Type</TableCell><TableCell>Dates</TableCell><TableCell>Hours</TableCell>
              <TableCell>Places</TableCell><TableCell>Pending</TableCell><TableCell>Rating</TableCell><TableCell>Status</TableCell><TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {programs.map((p) => (
              <TableRow key={p.id} hover selected={selected?.id === p.id}>
                <TableCell>{p.title}{p.provider && <Typography variant="caption" display="block">{p.provider}</Typography>}</TableCell>
                <TableCell>{label(p.trainingType)}</TableCell>
                <TableCell>{dates(p)}</TableCell>
                <TableCell>{p.durationHours}</TableCell>
                <TableCell>{seats(p)}</TableCell>
                <TableCell>{p.pendingRequests > 0 ? <Chip size="small" color="warning" label={p.pendingRequests} /> : '—'}</TableCell>
                <TableCell>{p.averageRating !== null ? p.averageRating.toFixed(1) : '—'}</TableCell>
                <TableCell><Chip size="small" label={label(p.status)} color={PROGRAM_COLOR[p.status]} /></TableCell>
                <TableCell align="right">
                  <Button size="small" onClick={() => open(p)}>Participants</Button>
                  {p.status === 'OPEN' && <Button size="small" onClick={() => setEditing({ id: p.id, form: toForm(p) })}>Edit</Button>}
                </TableCell>
              </TableRow>
            ))}
            {programs.length === 0 && <TableRow><TableCell colSpan={9}>No programmes.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>

      {selected && (
        <Box>
          <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
            <Typography variant="h6">{selected.title}</Typography>
            <Chip size="small" label={label(selected.status)} color={PROGRAM_COLOR[selected.status]} />
          </Stack>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
            {dates(selected)} · {selected.durationHours} hours{selected.location ? ` · ${selected.location}` : ''} · {seats(selected)}
          </Typography>
          {selected.status === 'OPEN' && (
            <Stack direction="row" spacing={1} sx={{ mb: 2 }}>
              <Button variant="outlined" size="small" onClick={() => { setNominees([]); setNominateOpen(true); }}>Nominate staff</Button>
              <Button variant="outlined" size="small" disabled={selected.endDate > today} onClick={() => completeProgram(selected)}>
                {selected.endDate > today ? 'Complete (after it ends)' : 'Mark completed'}
              </Button>
              <Button variant="outlined" size="small" color="error" onClick={() => cancelProgram(selected)}>Cancel programme</Button>
            </Stack>
          )}
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Reason</TableCell><TableCell>Status</TableCell>
                  <TableCell>Certificate</TableCell><TableCell>Feedback</TableCell><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {participants.map((e) => (
                  <TableRow key={e.id}>
                    <TableCell>{e.staffName} ({e.staffNumber}){e.nominatedByHr && <Chip size="small" label="Nominated" sx={{ ml: 1 }} />}</TableCell>
                    <TableCell>{e.orgUnitName ?? '—'}</TableCell>
                    <TableCell>{e.justification ?? '—'}</TableCell>
                    <TableCell><Chip size="small" label={label(e.status)} color={ENROLLMENT_COLOR[e.status]} /></TableCell>
                    <TableCell>{e.certificateNumber ?? '—'}</TableCell>
                    <TableCell>
                      {e.rating !== null ? <Rating size="small" value={e.rating} readOnly /> : '—'}
                      {e.feedback && <Typography variant="caption" display="block">{e.feedback}</Typography>}
                    </TableCell>
                    <TableCell align="right">
                      {selected.status === 'OPEN' && e.status === 'REQUESTED' && (
                        <>
                          <Button size="small" onClick={() => { setComment(''); setReview({ item: e, approve: true }); }}>Approve</Button>
                          <Button size="small" color="error" onClick={() => { setComment(''); setReview({ item: e, approve: false }); }}>Reject</Button>
                        </>
                      )}
                      {selected.status === 'OPEN' && ['APPROVED', 'ATTENDED', 'NO_SHOW'].includes(e.status) && selected.startDate <= today && (
                        <>
                          {e.status !== 'ATTENDED' && <Button size="small" onClick={() => attendance(e, true)}>Attended</Button>}
                          {e.status !== 'NO_SHOW' && <Button size="small" color="warning" onClick={() => attendance(e, false)}>No-show</Button>}
                        </>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
                {participants.length === 0 && <TableRow><TableCell colSpan={7}>No participants yet.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        </Box>
      )}

      <Dialog open={!!editing} onClose={() => setEditing(null)} fullWidth maxWidth="sm">
        <DialogTitle>{editing?.id === null ? 'New programme' : 'Edit programme'}</DialogTitle>
        <DialogContent>
          {form && (
            <Stack spacing={2} sx={{ mt: 1 }}>
              <TextField label="Title" value={form.title} onChange={(e) => setForm({ title: e.target.value })} />
              <Stack direction="row" spacing={2}>
                <TextField select fullWidth label="Type" value={form.trainingType} onChange={(e) => setForm({ trainingType: e.target.value })}>
                  {TRAINING_TYPES.map((t) => <MenuItem key={t} value={t}>{label(t)}</MenuItem>)}
                </TextField>
                <TextField fullWidth label="Provider / facilitator" value={form.provider} onChange={(e) => setForm({ provider: e.target.value })} />
              </Stack>
              <TextField label="Location" value={form.location} onChange={(e) => setForm({ location: e.target.value })} />
              <Stack direction="row" spacing={2}>
                <TextField fullWidth type="date" label="Start date" value={form.startDate} onChange={(e) => setForm({ startDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                <TextField fullWidth type="date" label="End date" value={form.endDate} onChange={(e) => setForm({ endDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
              </Stack>
              <Stack direction="row" spacing={2}>
                <TextField fullWidth type="number" label="Duration (hours)" value={form.durationHours} onChange={(e) => setForm({ durationHours: e.target.value })} />
                <TextField fullWidth type="number" label="Capacity (blank = unlimited)" value={form.capacity} onChange={(e) => setForm({ capacity: e.target.value })} />
                <TextField fullWidth type="number" label="Cost per participant" value={form.costPerParticipant} onChange={(e) => setForm({ costPerParticipant: e.target.value })} />
              </Stack>
              <TextField label="Description" multiline minRows={3} value={form.description} onChange={(e) => setForm({ description: e.target.value })} />
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setEditing(null)}>Cancel</Button>
          <Button variant="contained" disabled={!formValid} onClick={saveProgram}>Save</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!review} onClose={() => setReview(null)} fullWidth maxWidth="xs">
        <DialogTitle>{review?.approve ? 'Approve' : 'Reject'} — {review?.item.staffName}</DialogTitle>
        <DialogContent>
          <TextField fullWidth label="Comment (optional)" multiline minRows={2} value={comment} onChange={(e) => setComment(e.target.value)} sx={{ mt: 1 }} />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setReview(null)}>Cancel</Button>
          <Button variant="contained" color={review?.approve ? 'primary' : 'error'} onClick={submitReview}>{review?.approve ? 'Approve' : 'Reject'}</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={nominateOpen} onClose={() => setNominateOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>Nominate staff — {selected?.title}</DialogTitle>
        <DialogContent>
          <TextField select fullWidth label="Staff members" value={nominees} sx={{ mt: 1 }}
            onChange={(e) => setNominees(typeof e.target.value === 'string' ? e.target.value.split(',') : e.target.value as string[])}
            slotProps={{ select: { multiple: true } }}>
            {staff.filter((s) => !enrolledIds.has(s.id)).map((s) => (
              <MenuItem key={s.id} value={String(s.id)}>{s.firstName} {s.lastName} ({s.staffNumber})</MenuItem>
            ))}
          </TextField>
          <Alert severity="info" sx={{ mt: 2 }}>Nominated staff get an approved place straight away and are notified.</Alert>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setNominateOpen(false)}>Cancel</Button>
          <Button variant="contained" disabled={nominees.length === 0} onClick={submitNominations}>Nominate</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
