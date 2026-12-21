import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Divider, IconButton, MenuItem, Stack, Table, TableBody, TableCell, TableHead, TableRow,
  TextField, Tooltip, Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import { httpClient } from '../../app/httpClient';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  ATTENDANCE, downloadMinutes, errorMessage, formatDate, type ActionView, type AttendanceStatus, type MeetingView,
} from './types';

export interface PersonOption { staffId: number; staffName: string }

interface Props {
  meeting: MeetingView;
  canManage: boolean;
  /** Members whose attendance can be taken. */
  attendees: PersonOption[];
  /** Current members and the secretary: the people an action can be given to. */
  owners: PersonOption[];
  onChanged: (m: MeetingView) => void;
  onEdit: () => void;
}

/** A meeting's agenda, minutes, attendance and action items, with the secretary's tools to record them. */
export function MeetingPanel({ meeting, canManage, attendees, owners, onChanged, onEdit }: Props) {
  const confirm = useConfirm();
  const [error, setError] = useState<string | null>(null);
  const [minutes, setMinutes] = useState(meeting.minutes ?? '');
  const [editingMinutes, setEditingMinutes] = useState(false);
  const [marks, setMarks] = useState<Record<number, AttendanceStatus | ''>>({});
  const [editingAttendance, setEditingAttendance] = useState(false);
  const [action, setAction] = useState({ description: '', ownerId: '', dueOn: '' });

  useEffect(() => {
    setMinutes(meeting.minutes ?? '');
    const m: Record<number, AttendanceStatus | ''> = {};
    attendees.forEach((a) => { m[a.staffId] = ''; });
    meeting.attendance.forEach((a) => { m[a.staffId] = a.status; });
    setMarks(m);
  }, [meeting, attendees]);

  const started = new Date(meeting.startsAt) <= new Date();
  const live = meeting.status !== 'CANCELLED';

  async function run(call: () => Promise<{ data: MeetingView }>, fallback: string): Promise<boolean> {
    setError(null);
    try {
      const res = await call();
      onChanged(res.data);
      return true;
    } catch (e) {
      setError(errorMessage(e, fallback));
      return false;
    }
  }

  async function saveMinutes() {
    const ok = await run(() => httpClient.put<MeetingView>(`/api/committees/meetings/${meeting.id}/minutes`, { minutes }),
      'Could not save the minutes.');
    if (ok) setEditingMinutes(false);
  }

  async function upload(file: File) {
    const form = new FormData();
    form.append('file', file);
    await run(() => httpClient.post<MeetingView>(`/api/committees/meetings/${meeting.id}/minutes-file`, form),
      'Could not upload the minutes.');
  }

  async function saveAttendance() {
    const entries = Object.entries(marks).filter(([, s]) => s).map(([id, s]) => ({ staffId: Number(id), status: s }));
    const ok = await run(() => httpClient.put<MeetingView>(`/api/committees/meetings/${meeting.id}/attendance`, { entries }),
      'Could not save the attendance.');
    if (ok) setEditingAttendance(false);
  }

  async function addAction() {
    const ok = await run(() => httpClient.post<MeetingView>(`/api/committees/meetings/${meeting.id}/actions`, {
      description: action.description.trim(), ownerId: Number(action.ownerId), dueOn: action.dueOn || null,
    }), 'Could not add the action.');
    if (ok) setAction({ description: '', ownerId: '', dueOn: '' });
  }

  async function removeAction(a: ActionView) {
    const ok = await confirm({ title: 'Delete this action?', message: a.description, confirmText: 'Delete', tone: 'danger' });
    if (ok) await run(() => httpClient.delete<MeetingView>(`/api/committees/actions/${a.id}`), 'Could not delete the action.');
  }

  async function toggleAction(a: ActionView) {
    setError(null);
    try {
      await httpClient.post(`/api/committees/actions/${a.id}/${a.status === 'OPEN' ? 'done' : 'reopen'}`);
      const res = await httpClient.get<MeetingView>(`/api/committees/meetings/${meeting.id}`);
      onChanged(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not update the action.'));
    }
  }

  async function cancel() {
    const ok = await confirm({
      title: 'Cancel this meeting?', message: 'Members will be told the meeting is cancelled.',
      confirmText: 'Cancel meeting', tone: 'danger',
    });
    if (ok) await run(() => httpClient.post<MeetingView>(`/api/committees/meetings/${meeting.id}/cancel`), 'Could not cancel the meeting.');
  }

  return (
    <Stack spacing={2}>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {canManage && meeting.status === 'SCHEDULED' && (
        <Stack direction="row" spacing={1}>
          <Button size="small" variant="outlined" onClick={onEdit}>Edit meeting</Button>
          <Button size="small" color="error" onClick={cancel}>Cancel meeting</Button>
        </Stack>
      )}

      <Box>
        <Typography variant="subtitle2">Agenda</Typography>
        <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }} color={meeting.agenda ? 'text.primary' : 'text.secondary'}>
          {meeting.agenda ?? 'No agenda yet.'}
        </Typography>
      </Box>
      <Divider />

      <Box>
        <Stack direction="row" alignItems="center" spacing={1}>
          <Typography variant="subtitle2">Minutes</Typography>
          {meeting.minutesFileName && (
            <Chip size="small" variant="outlined" icon={<DownloadIcon fontSize="small" />} label={meeting.minutesFileName}
              onClick={() => downloadMinutes(meeting).catch((e) => setError(errorMessage(e, 'Could not download the minutes.')))} />
          )}
        </Stack>
        {editingMinutes ? (
          <Stack spacing={1} sx={{ mt: 1 }}>
            <TextField multiline minRows={6} label="Minutes" value={minutes} onChange={(e) => setMinutes(e.target.value)} />
            <Stack direction="row" spacing={1}>
              <Button size="small" variant="contained" onClick={saveMinutes}>Save minutes</Button>
              <Button size="small" onClick={() => setEditingMinutes(false)}>Cancel</Button>
            </Stack>
          </Stack>
        ) : (
          <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }} color={meeting.minutes ? 'text.primary' : 'text.secondary'}>
            {meeting.minutes ?? (meeting.minutesFileName ? 'See the attached file.' : 'No minutes recorded yet.')}
          </Typography>
        )}
        {canManage && live && started && !editingMinutes && (
          <Stack direction="row" spacing={1} sx={{ mt: 1 }}>
            <Button size="small" onClick={() => setEditingMinutes(true)}>{meeting.minutes ? 'Edit minutes' : 'Write minutes'}</Button>
            <Button size="small" component="label">
              Upload minutes file
              <input hidden type="file" aria-label="Minutes file"
                onChange={(e) => { const f = e.target.files?.[0]; if (f) upload(f); e.target.value = ''; }} />
            </Button>
            {meeting.minutesFileName && (
              <Button size="small" color="error"
                onClick={() => run(() => httpClient.delete<MeetingView>(`/api/committees/meetings/${meeting.id}/minutes-file`), 'Could not remove the file.')}>
                Remove file
              </Button>
            )}
          </Stack>
        )}
      </Box>
      <Divider />

      <Box>
        <Typography variant="subtitle2">Attendance</Typography>
        {editingAttendance ? (
          <Stack spacing={1} sx={{ mt: 1 }}>
            {attendees.map((p) => (
              <Stack key={p.staffId} direction="row" spacing={2} alignItems="center">
                <Typography variant="body2" sx={{ flex: 1 }}>{p.staffName}</Typography>
                <TextField select size="small" sx={{ minWidth: 160 }} label={`Attendance of ${p.staffName}`}
                  value={marks[p.staffId] ?? ''}
                  onChange={(e) => setMarks({ ...marks, [p.staffId]: e.target.value as AttendanceStatus | '' })}>
                  <MenuItem value="">Not recorded</MenuItem>
                  {Object.entries(ATTENDANCE).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
                </TextField>
              </Stack>
            ))}
            <Stack direction="row" spacing={1}>
              <Button size="small" variant="contained" onClick={saveAttendance}>Save attendance</Button>
              <Button size="small" onClick={() => setEditingAttendance(false)}>Cancel</Button>
            </Stack>
          </Stack>
        ) : meeting.attendance.length === 0 ? (
          <Typography variant="body2" color="text.secondary">Not recorded.</Typography>
        ) : (
          <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap" sx={{ mt: 0.5 }}>
            {meeting.attendance.map((a) => (
              <Chip key={a.staffId} size="small" variant="outlined"
                color={a.status === 'PRESENT' ? 'success' : a.status === 'APOLOGIES' ? 'warning' : 'default'}
                label={`${a.staffName}: ${ATTENDANCE[a.status]}`} />
            ))}
          </Stack>
        )}
        {canManage && live && started && !editingAttendance && (
          <Button size="small" sx={{ mt: 1 }} onClick={() => setEditingAttendance(true)}>Take attendance</Button>
        )}
      </Box>
      <Divider />

      <Box>
        <Typography variant="subtitle2">Decisions and action items</Typography>
        {meeting.actions.length === 0 ? (
          <Typography variant="body2" color="text.secondary">None recorded.</Typography>
        ) : (
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Action</TableCell><TableCell>Owner</TableCell><TableCell>Due</TableCell><TableCell>Status</TableCell>
                {canManage && <TableCell align="right" />}
              </TableRow>
            </TableHead>
            <TableBody>
              {meeting.actions.map((a) => (
                <TableRow key={a.id}>
                  <TableCell>{a.description}</TableCell>
                  <TableCell>{a.ownerName}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{a.dueOn ? formatDate(a.dueOn) : '—'}</TableCell>
                  <TableCell>
                    {a.status === 'DONE'
                      ? <Tooltip title={a.completedBy ? `By ${a.completedBy}` : ''}><Chip size="small" color="success" variant="outlined" label="Done" /></Tooltip>
                      : <Chip size="small" color={a.overdue ? 'error' : 'default'} variant="outlined" label={a.overdue ? 'Overdue' : 'Open'} />}
                  </TableCell>
                  {canManage && (
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => toggleAction(a)}>{a.status === 'OPEN' ? 'Mark done' : 'Reopen'}</Button>
                      <IconButton size="small" aria-label={`Delete action ${a.description}`} onClick={() => removeAction(a)}>
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </TableCell>
                  )}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
        {canManage && live && (
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} sx={{ mt: 1.5 }}>
            <TextField size="small" label="New action" value={action.description} sx={{ flex: 2 }} inputProps={{ maxLength: 1000 }}
              onChange={(e) => setAction({ ...action, description: e.target.value })} />
            <TextField select size="small" label="Owner" value={action.ownerId} sx={{ flex: 1, minWidth: 160 }}
              onChange={(e) => setAction({ ...action, ownerId: e.target.value })}>
              {owners.map((o) => <MenuItem key={o.staffId} value={String(o.staffId)}>{o.staffName}</MenuItem>)}
            </TextField>
            <TextField size="small" type="date" label="Due" value={action.dueOn} InputLabelProps={{ shrink: true }}
              onChange={(e) => setAction({ ...action, dueOn: e.target.value })} />
            <Button variant="outlined" onClick={addAction} disabled={!action.description.trim() || !action.ownerId}>Add action</Button>
          </Stack>
        )}
      </Box>
    </Stack>
  );
}
