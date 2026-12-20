import { useState } from 'react';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, Stack, TextField, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { errorMessage, todayIso, type DecisionKind, type TenureSummary } from './types';

const COPY: Record<DecisionKind, { title: string; dateLabel: string; button: string; commentLabel: string; help: string }> = {
  confirm: {
    title: 'Confirm appointment',
    dateLabel: 'Confirmed with effect from',
    button: 'Confirm appointment',
    commentLabel: 'Comment (optional)',
    help: 'Usually the day probation ended. The staff member is notified.',
  },
  'extend-probation': {
    title: 'Extend probation',
    dateLabel: 'New probation end date',
    button: 'Extend probation',
    commentLabel: 'Reason (the staff member will see it)',
    help: 'Use when performance or conduct needs more time to assess.',
  },
  probation: {
    title: 'Set probation end date',
    dateLabel: 'Probation ends on',
    button: 'Save',
    commentLabel: 'Comment (optional)',
    help: 'Normally two years from first appointment.',
  },
  'renew-contract': {
    title: 'Renew contract',
    dateLabel: 'New contract end date',
    button: 'Renew contract',
    commentLabel: 'Comment (optional)',
    help: 'The staff member is notified of the new end date.',
  },
};

interface Props {
  kind: DecisionKind;
  staffProfileId: number;
  staffName: string;
  initialDate?: string | null;
  onClose: () => void;
  onDone: (summary: TenureSummary) => void;
}

export function DecisionDialog({ kind, staffProfileId, staffName, initialDate, onClose, onDone }: Props) {
  const copy = COPY[kind];
  const [date, setDate] = useState(initialDate ?? (kind === 'confirm' ? todayIso() : ''));
  const [comment, setComment] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function save() {
    setError(null);
    if (!date) {
      setError('Choose a date.');
      return;
    }
    if (kind === 'extend-probation' && !comment.trim()) {
      setError('Give the reason for extending probation.');
      return;
    }
    setSaving(true);
    try {
      const body = kind === 'confirm' ? { effectiveDate: date, comment: comment.trim() || null } : { newDate: date, comment: comment.trim() || null };
      const res = await httpClient.post<TenureSummary>(`/api/tenure/staff/${staffProfileId}/${kind}`, body);
      onDone(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save. Please try again.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle sx={{ fontWeight: 800 }}>{copy.title}: {staffName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">{copy.help}</Typography>
          <TextField label={copy.dateLabel} type="date" value={date} onChange={(e) => setDate(e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }} fullWidth />
          <TextField label={copy.commentLabel} value={comment} onChange={(e) => setComment(e.target.value)}
            multiline minRows={2} fullWidth slotProps={{ htmlInput: { maxLength: 1000 } }} />
        </Stack>
      </DialogContent>
      <DialogActions sx={{ p: 2.5 }}>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving}>{saving ? 'Saving…' : copy.button}</Button>
      </DialogActions>
    </Dialog>
  );
}
