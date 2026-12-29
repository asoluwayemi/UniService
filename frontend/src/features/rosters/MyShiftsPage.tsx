import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Link, MenuItem, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  ATTENDANCE_COLOR, ATTENDANCE_LABEL, SWAP_COLOR, SWAP_LABEL, dayLabel, errorMessage, minutesLabel, overtimeLink, shiftLabel,
  shiftTimes, time, type ColleagueOption, type MyShifts, type Shift, type Swap,
} from './types';

const OPEN = ['PENDING_COLLEAGUE', 'PENDING_SUPERVISOR'];

export function Warnings({ warnings }: { warnings: string[] }) {
  if (warnings.length === 0) return null;
  return (
    <Tooltip title={<>{warnings.map((w) => <div key={w}>{w}</div>)}</>}>
      <WarningAmberIcon color="warning" fontSize="small" aria-label={`Clashes: ${warnings.join('; ')}`} sx={{ verticalAlign: 'middle', ml: 0.5 }} />
    </Tooltip>
  );
}

/** A staff member's published shifts, how recent ones compare with their attendance, and shift swaps. */
export function MyShiftsPage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyShifts | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [swapFor, setSwapFor] = useState<Shift | null>(null);
  const [answering, setAnswering] = useState<{ swap: Swap; accept: boolean } | null>(null);

  const load = useCallback(() => {
    httpClient.get<MyShifts>('/api/rosters/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your shifts.')));
  }, []);
  useEffect(() => { load(); }, [load]);

  const myId = data?.staffProfileId;
  const toAnswer = (data?.swaps ?? []).filter((w) => w.status === 'PENDING_COLLEAGUE' && w.colleagueId === myId);
  const openFor = (s: Shift) => (data?.swaps ?? []).find((w) => OPEN.includes(w.status) && (w.shift.id === s.id || w.colleagueShift?.id === s.id));

  async function cancel(w: Swap) {
    const ok = await confirm({ title: 'Cancel this swap request?', message: `${w.colleagueName} will be told.`, confirmText: 'Cancel request', tone: 'danger' });
    if (!ok) return;
    try {
      await httpClient.post(`/api/rosters/swaps/${w.id}/cancel`);
      setNotice('Swap request cancelled.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not cancel the request.'));
    }
  }

  return (
    <Stack spacing={3}>
      <PageHeader title="My shifts" subtitle="Your duty roster, how your recent shifts match your attendance, and shift swaps." mb={0} />
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      {!data && !error && <LoadingState rows={4} />}
      {data && !data.hasProfile && <Alert severity="info">You have no staff record yet, so there is no roster for you.</Alert>}

      {data && toAnswer.length > 0 && (
        <Card><CardContent>
          <Typography variant="h6" gutterBottom>Swap requests for you</Typography>
          <Stack spacing={1.5}>
            {toAnswer.map((w) => (
              <Stack key={w.id} direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }} justifyContent="space-between">
                <Typography>
                  <strong>{w.requesterName}</strong> asks you to take their {shiftLabel(w.shift)}
                  {w.colleagueShift && <> in exchange for your {shiftLabel(w.colleagueShift)}</>}. “{w.reason}”
                  <Warnings warnings={w.warnings} />
                </Typography>
                <Stack direction="row" spacing={1}>
                  <Button size="small" variant="contained" onClick={() => setAnswering({ swap: w, accept: true })}>Accept</Button>
                  <Button size="small" onClick={() => setAnswering({ swap: w, accept: false })}>Decline</Button>
                </Stack>
              </Stack>
            ))}
          </Stack>
        </CardContent></Card>
      )}

      {data?.hasProfile && (
        <Card><CardContent>
          <Typography variant="h6" gutterBottom>Upcoming shifts</Typography>
          {data.upcoming.length === 0 && <EmptyState title="No upcoming shifts on a published roster." bare />}
          {data.upcoming.length > 0 && (
            <Table size="small">
              <TableHead><TableRow><TableCell>Day</TableCell><TableCell>Shift</TableCell><TableCell>Time</TableCell><TableCell>Unit</TableCell><TableCell /></TableRow></TableHead>
              <TableBody>
                {data.upcoming.map((s) => {
                  const open = openFor(s);
                  return (
                    <TableRow key={s.id}>
                      <TableCell>{dayLabel(s.shiftDate)}</TableCell>
                      <TableCell>{s.shiftName}<Warnings warnings={s.warnings} /></TableCell>
                      <TableCell>{shiftTimes(s)}</TableCell>
                      <TableCell>{s.unitName}</TableCell>
                      <TableCell align="right">
                        {open ? <Chip size="small" label={SWAP_LABEL[open.status]} color={SWAP_COLOR[open.status]} />
                          : <Button size="small" onClick={() => setSwapFor(s)}>Ask to swap</Button>}
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          )}
        </CardContent></Card>
      )}

      {data?.hasProfile && data.recent.length > 0 && (
        <Card><CardContent>
          <Typography variant="h6" gutterBottom>Last two weeks: rostered vs clocked</Typography>
          <Table size="small">
            <TableHead><TableRow><TableCell>Day</TableCell><TableCell>Shift</TableCell><TableCell>Clocked</TableCell><TableCell>Status</TableCell><TableCell>After shift</TableCell></TableRow></TableHead>
            <TableBody>
              {data.recent.map((a) => {
                const link = overtimeLink(a);
                return (
                  <TableRow key={a.shiftId}>
                    <TableCell>{dayLabel(a.shiftDate)}</TableCell>
                    <TableCell>{a.shiftName} <Typography component="span" variant="caption" color="text.secondary">{shiftTimes(a)}</Typography></TableCell>
                    <TableCell>{a.clockIn ? `${time(a.clockIn)}–${time(a.clockOut) || '?'}` : '—'}</TableCell>
                    <TableCell>
                      <Chip size="small" label={ATTENDANCE_LABEL[a.status]} color={ATTENDANCE_COLOR[a.status]} />
                      {a.status === 'LATE' && <Typography variant="caption" sx={{ ml: 1 }}>{minutesLabel(a.lateMinutes)} late</Typography>}
                      {a.earlyLeaveMinutes > 0 && <Typography variant="caption" sx={{ ml: 1 }}>left {minutesLabel(a.earlyLeaveMinutes)} early</Typography>}
                    </TableCell>
                    <TableCell>
                      {a.extraMinutes > 0 ? minutesLabel(a.extraMinutes) : '—'}
                      {link && <Link component={RouterLink} to={link} sx={{ ml: 1 }}>Claim overtime</Link>}
                    </TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
        </CardContent></Card>
      )}

      {data?.hasProfile && data.swaps.length > 0 && (
        <Card><CardContent>
          <Typography variant="h6" gutterBottom>Swap history</Typography>
          <Table size="small">
            <TableHead><TableRow><TableCell>Shift</TableCell><TableCell>Between</TableCell><TableCell>Status</TableCell><TableCell /></TableRow></TableHead>
            <TableBody>
              {data.swaps.map((w) => (
                <TableRow key={w.id}>
                  <TableCell>{shiftLabel(w.shift)}{w.colleagueShift && <Typography variant="caption" display="block">for {shiftLabel(w.colleagueShift)}</Typography>}</TableCell>
                  <TableCell>{w.requesterName} → {w.colleagueName}</TableCell>
                  <TableCell>
                    <Chip size="small" label={SWAP_LABEL[w.status]} color={SWAP_COLOR[w.status]} />
                    {w.decisionComment && <Typography variant="caption" display="block">{w.decisionComment}</Typography>}
                  </TableCell>
                  <TableCell align="right">
                    {OPEN.includes(w.status) && w.requesterId === myId && <Button size="small" color="error" onClick={() => cancel(w)}>Cancel</Button>}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent></Card>
      )}

      {swapFor && (
        <SwapDialog shift={swapFor} onClose={() => setSwapFor(null)}
          onDone={() => { setSwapFor(null); setNotice('Swap request sent to your colleague.'); load(); }} />
      )}
      {answering && (
        <AnswerDialog swap={answering.swap} accept={answering.accept} onClose={() => setAnswering(null)}
          onDone={(msg) => { setAnswering(null); setNotice(msg); load(); }} />
      )}
    </Stack>
  );
}

function SwapDialog({ shift, onClose, onDone }: { shift: Shift; onClose: () => void; onDone: () => void }) {
  const [colleagues, setColleagues] = useState<ColleagueOption[] | null>(null);
  const [colleagueId, setColleagueId] = useState('');
  const [theirShift, setTheirShift] = useState('');
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    httpClient.get<ColleagueOption[]>(`/api/rosters/mine/${shift.id}/colleagues`)
      .then((r) => setColleagues(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your colleagues.')));
  }, [shift.id]);

  const chosen = colleagues?.find((c) => String(c.staffProfileId) === colleagueId);

  async function send() {
    setSaving(true);
    setError(null);
    try {
      await httpClient.post(`/api/rosters/mine/${shift.id}/swap`, {
        colleagueStaffProfileId: Number(colleagueId), colleagueShiftId: theirShift ? Number(theirShift) : null, reason: reason.trim(),
      });
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the swap request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Ask to swap a shift</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography>Your {shiftLabel(shift)}. The colleague accepts first, then your supervisor approves.</Typography>
          <TextField select label="Colleague" value={colleagueId} onChange={(e) => { setColleagueId(e.target.value); setTheirShift(''); }} disabled={!colleagues}>
            {(colleagues ?? []).map((c) => <MenuItem key={c.staffProfileId} value={String(c.staffProfileId)}>{c.name} ({c.staffNumber})</MenuItem>)}
          </TextField>
          {chosen && chosen.warnings.length > 0 && (
            <Alert severity="warning">If {chosen.name} took this shift: {chosen.warnings.join('; ')}</Alert>
          )}
          {chosen && (
            <TextField select label="Take one of their shifts in exchange (optional)" value={theirShift} onChange={(e) => setTheirShift(e.target.value)}>
              <MenuItem value="">No, just hand mine over</MenuItem>
              {chosen.shifts.map((s) => <MenuItem key={s.id} value={String(s.id)}>{shiftLabel(s)}</MenuItem>)}
            </TextField>
          )}
          <TextField label="Reason" required multiline minRows={2} value={reason} onChange={(e) => setReason(e.target.value)} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={send} disabled={saving || !colleagueId || reason.trim() === ''}>Send request</Button>
      </DialogActions>
    </Dialog>
  );
}

function AnswerDialog({ swap, accept, onClose, onDone }: { swap: Swap; accept: boolean; onClose: () => void; onDone: (msg: string) => void }) {
  const [comment, setComment] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function send() {
    setSaving(true);
    try {
      await httpClient.post(`/api/rosters/swaps/${swap.id}/answer`, { accept, comment: comment.trim() || null });
      onDone(accept ? 'Accepted. Your supervisor will now decide.' : 'Swap declined.');
    } catch (e) {
      setError(errorMessage(e, 'Could not send your answer.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{accept ? 'Accept the swap' : 'Decline the swap'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography>{swap.requesterName}: {shiftLabel(swap.shift)}</Typography>
          {accept && swap.warnings.length > 0 && <Alert severity="warning">{swap.warnings.join('; ')}</Alert>}
          <TextField label="Comment (optional)" multiline minRows={2} value={comment} onChange={(e) => setComment(e.target.value)} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" color={accept ? 'primary' : 'inherit'} onClick={send} disabled={saving}>{accept ? 'Accept' : 'Decline'}</Button>
      </DialogActions>
    </Dialog>
  );
}
