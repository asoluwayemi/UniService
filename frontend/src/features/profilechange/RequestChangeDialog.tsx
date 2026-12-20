import { useState } from 'react';
import {
  Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import type { StaffProfile } from '../staff/types';
import { CHANGE_TYPES, errorMessage, type ChangeType } from './types';

/** The record's current value for a field, used to pre-fill the form. */
function currentValue(profile: StaffProfile, key: string): string {
  const value = (profile as unknown as Record<string, unknown>)[key];
  return value === null || value === undefined ? '' : String(value);
}

interface Props {
  profile: StaffProfile;
  onClose: () => void;
  onCreated: () => void;
}

export function RequestChangeDialog({ profile, onClose, onCreated }: Props) {
  const [type, setType] = useState<ChangeType>('BANK_DETAILS');
  const spec = CHANGE_TYPES.find((t) => t.type === type)!;
  const [values, setValues] = useState<Record<string, string>>(() => prefill('BANK_DETAILS'));
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  function prefill(t: ChangeType): Record<string, string> {
    const fields = CHANGE_TYPES.find((x) => x.type === t)!.fields;
    return Object.fromEntries(fields.map((f) => [f.key, currentValue(profile, f.key)]));
  }

  function changeType(t: ChangeType) {
    setType(t);
    setValues(prefill(t));
    setError(null);
  }

  async function submit() {
    setError(null);
    if (spec.fields.some((f) => !values[f.key]?.trim())) {
      setError('Fill in every detail.');
      return;
    }
    if (!reason.trim()) {
      setError('Say briefly why the change is needed.');
      return;
    }
    setSaving(true);
    try {
      await httpClient.post('/api/profile-changes', { changeType: type, values, reason });
      onCreated();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request. Please try again.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle sx={{ fontWeight: 800 }}>Request a change to your record</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">
            HR checks these changes before they reach your record. You will get a notification when they decide.
          </Typography>
          <TextField select label="What needs changing?" value={type} onChange={(e) => changeType(e.target.value as ChangeType)} fullWidth>
            {CHANGE_TYPES.map((t) => <MenuItem key={t.type} value={t.type}>{t.label}</MenuItem>)}
          </TextField>
          {spec.fields.map((f) => (
            <TextField
              key={`${type}-${f.key}`}
              label={`New ${f.label.charAt(0).toLowerCase()}${f.label.slice(1)}`}
              value={values[f.key] ?? ''}
              onChange={(e) => setValues((v) => ({ ...v, [f.key]: e.target.value }))}
              type={f.kind === 'date' ? 'date' : 'text'}
              select={f.kind === 'gender'}
              helperText={f.hint}
              slotProps={f.kind === 'date' ? { inputLabel: { shrink: true } } : undefined}
              fullWidth
            >
              {f.kind === 'gender' && ['MALE', 'FEMALE', 'OTHER'].map((g) => (
                <MenuItem key={g} value={g}>{g.charAt(0) + g.slice(1).toLowerCase()}</MenuItem>
              ))}
            </TextField>
          ))}
          <TextField
            label="Reason for the change"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            multiline
            minRows={2}
            fullWidth
            slotProps={{ htmlInput: { maxLength: 1000 } }}
          />
          {spec.evidence && <Alert severity="info">{spec.evidence}</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ p: 2.5 }}>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={saving}>{saving ? 'Sending…' : 'Send to HR'}</Button>
      </DialogActions>
    </Dialog>
  );
}
