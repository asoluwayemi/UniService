import { useEffect, useState } from 'react';
import {
  Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, Stack, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { errorMessage, type MeetingView } from './types';

interface Props {
  open: boolean;
  committeeId: number;
  meeting?: MeetingView | null;
  onClose: () => void;
  onSaved: (m: MeetingView) => void;
}

/** Schedules a meeting (members are notified) or changes its time, venue and agenda. */
export function MeetingDialog({ open, committeeId, meeting, onClose, onSaved }: Props) {
  const [form, setForm] = useState({ title: '', startsAt: '', venue: '', agenda: '' });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setForm({
      title: meeting?.title ?? 'Regular meeting',
      startsAt: meeting?.startsAt.slice(0, 16) ?? '',
      venue: meeting?.venue ?? '',
      agenda: meeting?.agenda ?? '',
    });
  }, [open, meeting]);

  async function save() {
    setSaving(true);
    setError(null);
    const body = {
      title: form.title.trim(),
      startsAt: form.startsAt.length === 16 ? `${form.startsAt}:00` : form.startsAt,
      venue: form.venue.trim() || null,
      agenda: form.agenda.trim() || null,
    };
    try {
      const res = meeting
        ? await httpClient.put<MeetingView>(`/api/committees/meetings/${meeting.id}`, body)
        : await httpClient.post<MeetingView>(`/api/committees/${committeeId}/meetings`, body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the meeting.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{meeting ? 'Edit meeting' : 'Schedule a meeting'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Title" required value={form.title} inputProps={{ maxLength: 200 }}
            onChange={(e) => setForm({ ...form, title: e.target.value })} />
          <TextField type="datetime-local" label="Date and time" required value={form.startsAt}
            InputLabelProps={{ shrink: true }} onChange={(e) => setForm({ ...form, startsAt: e.target.value })} />
          <TextField label="Venue" value={form.venue} inputProps={{ maxLength: 200 }}
            onChange={(e) => setForm({ ...form, venue: e.target.value })} />
          <TextField label="Agenda" multiline minRows={5} value={form.agenda}
            onChange={(e) => setForm({ ...form, agenda: e.target.value })} />
          {!meeting && <Alert severity="info">Every current member is notified when you schedule the meeting.</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.title.trim() || !form.startsAt}>
          {meeting ? 'Save' : 'Schedule'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
