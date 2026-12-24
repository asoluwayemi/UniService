import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem,
  Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  ALL_TYPES, STATUS_COLOR, errorMessage, typeLabel, type ClearanceTask, type Separation, type SeparationStatus,
} from './types';

interface StaffSummary { id: number; staffNumber: string; firstName: string; lastName: string }

export function OffboardingPage() {
  const [filter, setFilter] = useState<SeparationStatus | ''>('');
  const [items, setItems] = useState<Separation[]>([]);
  const [staff, setStaff] = useState<StaffSummary[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [selected, setSelected] = useState<Separation | null>(null);
  const [tasks, setTasks] = useState<ClearanceTask[]>([]);

  const [initiateOpen, setInitiateOpen] = useState(false);
  const [initiate, setInitiate] = useState({ staffProfileId: '', separationType: 'CONTRACT_END', lastWorkingDay: '', reason: '' });

  const [review, setReview] = useState<{ item: Separation; approve: boolean } | null>(null);
  const [comment, setComment] = useState('');

  const [completeOpen, setCompleteOpen] = useState(false);
  const [completion, setCompletion] = useState({ settlementAmount: '', settlementNotes: '', exitInterviewNotes: '', disableAccount: true });

  const load = useCallback(() => {
    httpClient.get<Separation[]>('/api/separations', { params: filter ? { status: filter } : {} })
      .then((r) => setItems(r.data)).catch((e) => setError(errorMessage(e, 'Could not load exit requests.')));
  }, [filter]);

  const loadTasks = useCallback((s: Separation) => {
    httpClient.get<ClearanceTask[]>(`/api/separations/${s.id}/clearance`).then((r) => setTasks(r.data)).catch(() => setTasks([]));
  }, []);

  useEffect(load, [load]);
  useEffect(() => {
    httpClient.get<StaffSummary[]>('/api/staff').then((r) => setStaff(r.data)).catch(() => {});
  }, []);

  async function run(request: () => Promise<{ data: unknown }>, success: string): Promise<boolean> {
    setError(null);
    try {
      const res = await request();
      setInfo(success);
      load();
      if (selected) {
        const updated = res.data as Partial<Separation>;
        if (updated && updated.id === selected.id) setSelected(updated as Separation);
        loadTasks(selected);
      }
      return true;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return false;
    }
  }

  function open(s: Separation) {
    setSelected(s);
    loadTasks(s);
  }

  async function submitReview() {
    if (!review) return;
    const path = review.approve ? 'approve' : 'reject';
    const ok = await run(() => httpClient.post(`/api/separations/${review.item.id}/${path}`, { comment: comment || null }),
      review.approve ? 'Approved. The exit clearance checklist has been created.' : 'Request rejected.');
    if (ok) { setReview(null); setComment(''); }
  }

  async function submitInitiate() {
    const ok = await run(() => httpClient.post(`/api/separations/staff/${initiate.staffProfileId}`, {
      separationType: initiate.separationType, lastWorkingDay: initiate.lastWorkingDay, reason: initiate.reason || null,
    }), 'Exit recorded and clearance started.');
    if (ok) setInitiateOpen(false);
  }

  async function submitComplete() {
    if (!selected) return;
    const ok = await run(() => httpClient.post(`/api/separations/${selected.id}/complete`, {
      settlementAmount: completion.settlementAmount ? Number(completion.settlementAmount) : null,
      settlementNotes: completion.settlementNotes || null,
      exitInterviewNotes: completion.exitInterviewNotes || null,
      disableAccount: completion.disableAccount,
    }), 'Exit completed. The staff member is now marked as separated.');
    if (ok) setCompleteOpen(false);
  }

  const allCleared = tasks.length > 0 && tasks.every((t) => t.status === 'CLEARED');

  return (
    <Box>
      <PageHeader title="Exit & offboarding" subtitle="Staff leaving the university, their clearance and final settlement." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Stack direction="row" spacing={2} sx={{ mb: 2 }}>
        <TextField select size="small" label="Status" value={filter} onChange={(e) => setFilter(e.target.value as SeparationStatus | '')} sx={{ minWidth: 180 }}>
          <MenuItem value="">All</MenuItem>
          {(['SUBMITTED', 'APPROVED', 'COMPLETED', 'REJECTED', 'WITHDRAWN'] as SeparationStatus[]).map((s) => <MenuItem key={s} value={s}>{s}</MenuItem>)}
        </TextField>
        <Button variant="outlined" onClick={() => { setInitiate({ staffProfileId: '', separationType: 'CONTRACT_END', lastWorkingDay: '', reason: '' }); setInitiateOpen(true); }}>
          Record an exit
        </Button>
      </Stack>

      <TableContainer component={Paper} sx={{ mb: 3 }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Type</TableCell><TableCell>Last day</TableCell>
              <TableCell>Status</TableCell><TableCell>Clearance</TableCell><TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {items.map((s) => (
              <TableRow key={s.id} hover selected={selected?.id === s.id}>
                <TableCell>{s.staffName} ({s.staffNumber})</TableCell>
                <TableCell>{s.orgUnitName ?? '—'}</TableCell>
                <TableCell>{typeLabel(s.separationType)}{s.initiatedByHr && <Chip size="small" label="HR" sx={{ ml: 1 }} />}</TableCell>
                <TableCell>{s.lastWorkingDay}</TableCell>
                <TableCell><Chip size="small" label={s.status} color={STATUS_COLOR[s.status]} /></TableCell>
                <TableCell>{s.clearanceTotal > 0 ? `${s.clearanceDone}/${s.clearanceTotal}` : '—'}</TableCell>
                <TableCell align="right">
                  {s.status === 'SUBMITTED' && (
                    <>
                      <Button size="small" onClick={() => { setComment(''); setReview({ item: s, approve: true }); }}>Approve</Button>
                      <Button size="small" color="error" onClick={() => { setComment(''); setReview({ item: s, approve: false }); }}>Reject</Button>
                    </>
                  )}
                  {(s.status === 'APPROVED' || s.status === 'COMPLETED') && <Button size="small" onClick={() => open(s)}>Clearance</Button>}
                </TableCell>
              </TableRow>
            ))}
            {items.length === 0 && <TableRow><TableCell colSpan={7}>No exit requests.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>

      {selected && (selected.status === 'APPROVED' || selected.status === 'COMPLETED') && (
        <Box>
          <Typography variant="h6" gutterBottom>Clearance — {selected.staffName}</Typography>
          {selected.reason && <Typography variant="body2" sx={{ mb: 1 }}>Reason: {selected.reason}</Typography>}
          <TableContainer component={Paper} sx={{ mb: 2 }}>
            <Table size="small">
              <TableHead><TableRow><TableCell>Department</TableCell><TableCell>Item</TableCell><TableCell>Status</TableCell><TableCell>By</TableCell><TableCell /></TableRow></TableHead>
              <TableBody>
                {tasks.map((t) => (
                  <TableRow key={t.id}>
                    <TableCell>{t.department}</TableCell>
                    <TableCell>
                      {t.title}{t.notes && <Typography variant="caption" display="block">{t.notes}</Typography>}
                      {(t.outstandingProperty?.length ?? 0) > 0 && (
                        <Typography variant="caption" display="block" color="warning.main">
                          {t.title === 'Return of university quarters'
                            ? <>Still occupies: {t.outstandingProperty!.join(", ")}. Record their vacating under Housing before clearing.</>
                            : <>Still held: {t.outstandingProperty!.join(", ")}. Record their return under University property before clearing.</>}
                        </Typography>
                      )}
                    </TableCell>
                    <TableCell><Chip size="small" label={t.status === 'CLEARED' ? 'Cleared' : 'Pending'} color={t.status === 'CLEARED' ? 'success' : 'default'} /></TableCell>
                    <TableCell>{t.completedBy ?? '—'}</TableCell>
                    <TableCell align="right">
                      {selected.status === 'APPROVED' && (t.status === 'PENDING'
                        ? <Button size="small" disabled={(t.outstandingProperty?.length ?? 0) > 0} onClick={() => {
                            const notes = window.prompt('Notes (optional)') ?? '';
                            run(() => httpClient.post(`/api/separations/clearance/${t.id}/clear`, { notes: notes || null }), `${t.department} cleared.`);
                          }}>Clear</Button>
                        : <Button size="small" onClick={() => run(() => httpClient.post(`/api/separations/clearance/${t.id}/reopen`), 'Item reopened.')}>Reopen</Button>)}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
          {selected.status === 'APPROVED' && (
            <Button variant="contained" disabled={!allCleared}
              onClick={() => { setCompletion({ settlementAmount: '', settlementNotes: '', exitInterviewNotes: '', disableAccount: true }); setCompleteOpen(true); }}>
              {allCleared ? 'Complete exit' : 'Complete exit (clear all items first)'}
            </Button>
          )}
          {selected.status === 'COMPLETED' && (
            <Alert severity="success">
              Completed by {selected.completedBy}{selected.settlementAmount !== null ? ` · final settlement ${selected.settlementAmount.toLocaleString()}` : ''}
              {selected.settlementNotes ? ` · ${selected.settlementNotes}` : ''}
            </Alert>
          )}
        </Box>
      )}

      <Dialog open={!!review} onClose={() => setReview(null)} fullWidth maxWidth="xs">
        <DialogTitle>{review?.approve ? 'Approve' : 'Reject'} {review && typeLabel(review.item.separationType).toLowerCase()} — {review?.item.staffName}</DialogTitle>
        <DialogContent>
          <TextField fullWidth label="Comment (optional)" multiline minRows={2} value={comment} onChange={(e) => setComment(e.target.value)} sx={{ mt: 1 }} />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setReview(null)}>Cancel</Button>
          <Button variant="contained" color={review?.approve ? 'primary' : 'error'} onClick={submitReview}>{review?.approve ? 'Approve' : 'Reject'}</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={initiateOpen} onClose={() => setInitiateOpen(false)} fullWidth maxWidth="xs">
        <DialogTitle>Record an exit</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <TextField select label="Staff member" value={initiate.staffProfileId} onChange={(e) => setInitiate({ ...initiate, staffProfileId: e.target.value })}>
              {staff.map((s) => <MenuItem key={s.id} value={String(s.id)}>{s.firstName} {s.lastName} ({s.staffNumber})</MenuItem>)}
            </TextField>
            <TextField select label="Type" value={initiate.separationType} onChange={(e) => setInitiate({ ...initiate, separationType: e.target.value })}>
              {ALL_TYPES.map((t) => <MenuItem key={t} value={t}>{typeLabel(t)}</MenuItem>)}
            </TextField>
            <TextField type="date" label="Last working day" value={initiate.lastWorkingDay} onChange={(e) => setInitiate({ ...initiate, lastWorkingDay: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Reason" multiline minRows={2} value={initiate.reason} onChange={(e) => setInitiate({ ...initiate, reason: e.target.value })} />
            <Alert severity="info">Exits recorded by HR are approved immediately and the clearance checklist starts.</Alert>
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setInitiateOpen(false)}>Cancel</Button>
          <Button variant="contained" disabled={!initiate.staffProfileId || !initiate.lastWorkingDay} onClick={submitInitiate}>Record</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={completeOpen} onClose={() => setCompleteOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>Complete exit — {selected?.staffName}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <TextField type="number" label="Final settlement amount (optional)" value={completion.settlementAmount} onChange={(e) => setCompletion({ ...completion, settlementAmount: e.target.value })} />
            <TextField label="Settlement notes" multiline minRows={2} value={completion.settlementNotes} onChange={(e) => setCompletion({ ...completion, settlementNotes: e.target.value })} />
            <TextField label="Exit interview notes" multiline minRows={3} value={completion.exitInterviewNotes} onChange={(e) => setCompletion({ ...completion, exitInterviewNotes: e.target.value })} />
            <FormControlLabel control={<Checkbox checked={completion.disableAccount} onChange={(e) => setCompletion({ ...completion, disableAccount: e.target.checked })} />} label="Disable their login and sign them out" />
            <Alert severity="warning">The staff member will be marked as separated and removed from payroll and attendance. This cannot be undone here.</Alert>
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setCompleteOpen(false)}>Cancel</Button>
          <Button variant="contained" color="warning" onClick={submitComplete}>Complete exit</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
