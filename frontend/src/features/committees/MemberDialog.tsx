import { useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  BASES, ROLES, errorMessage, type CommitteeDetail, type MemberRole, type MemberView, type MembershipBasis,
  type StaffOption,
} from './types';

interface Props {
  open: boolean;
  committeeId: number;
  member?: MemberView | null;
  onClose: () => void;
  onSaved: (c: CommitteeDetail) => void;
}

/** Adds a member to a committee, or changes a seat's role, basis and term. */
export function MemberDialog({ open, committeeId, member, onClose, onSaved }: Props) {
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [form, setForm] = useState({
    staffId: null as number | null, role: 'MEMBER' as MemberRole, basis: 'APPOINTED' as MembershipBasis,
    termStart: '', termEnd: '',
  });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setForm({
      staffId: member?.staffId ?? null,
      role: member?.role ?? 'MEMBER',
      basis: member?.basis ?? 'APPOINTED',
      termStart: member?.termStart ?? new Date().toISOString().slice(0, 10),
      termEnd: member?.termEnd ?? '',
    });
    if (!member) {
      httpClient.get<StaffOption[]>('/api/committees/staff').then((r) => setStaff(r.data)).catch(() => setStaff([]));
    }
  }, [open, member]);

  async function save() {
    setSaving(true);
    setError(null);
    const body = { ...form, termEnd: form.termEnd || null };
    try {
      const res = member
        ? await httpClient.put<CommitteeDetail>(`/api/committees/members/${member.id}`, body)
        : await httpClient.post<CommitteeDetail>(`/api/committees/${committeeId}/members`, body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the member.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{member ? `Edit ${member.staffName}'s seat` : 'Add a member'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {!member && (
            <Autocomplete
              options={staff}
              value={staff.find((s) => s.id === form.staffId) ?? null}
              onChange={(_, v) => setForm({ ...form, staffId: v?.id ?? null })}
              getOptionLabel={(s) => `${s.staffName} (${s.staffNumber})`}
              isOptionEqualToValue={(a, b) => a.id === b.id}
              renderInput={(params) => <TextField {...params} label="Staff member" required />}
            />
          )}
          <Stack direction="row" spacing={2}>
            <TextField select fullWidth label="Role" value={form.role}
              onChange={(e) => setForm({ ...form, role: e.target.value as MemberRole })}>
              {Object.entries(ROLES).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
            <TextField select fullWidth label="How they joined" value={form.basis}
              onChange={(e) => setForm({ ...form, basis: e.target.value as MembershipBasis })}>
              {Object.entries(BASES).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
          </Stack>
          <Stack direction="row" spacing={2}>
            <TextField fullWidth type="date" label="Term starts" required value={form.termStart}
              InputLabelProps={{ shrink: true }} onChange={(e) => setForm({ ...form, termStart: e.target.value })} />
            <TextField fullWidth type="date" label="Term ends" value={form.termEnd} helperText="Leave blank if open-ended"
              InputLabelProps={{ shrink: true }} onChange={(e) => setForm({ ...form, termEnd: e.target.value })} />
          </Stack>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.staffId || !form.termStart}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
