import { useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  COMMITTEE_TYPES, errorMessage, type CommitteeDetail, type CommitteeType, type StaffOption, type UnitOption,
} from './types';

interface Props {
  open: boolean;
  committee?: CommitteeDetail | null;
  onClose: () => void;
  onSaved: (c: CommitteeDetail) => void;
}

/** Creates a committee or changes its name, type, unit, terms of reference and secretary. */
export function CommitteeDialog({ open, committee, onClose, onSaved }: Props) {
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [form, setForm] = useState({
    name: '', type: 'STANDING' as CommitteeType, orgUnitId: '', termsOfReference: '', secretaryId: null as number | null,
  });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setForm({
      name: committee?.name ?? '',
      type: committee?.type ?? 'STANDING',
      orgUnitId: committee?.orgUnitId ? String(committee.orgUnitId) : '',
      termsOfReference: committee?.termsOfReference ?? '',
      secretaryId: committee?.secretaryId ?? null,
    });
    httpClient.get<StaffOption[]>('/api/committees/staff').then((r) => setStaff(r.data)).catch(() => setStaff([]));
    httpClient.get<UnitOption[]>('/api/committees/units').then((r) => setUnits(r.data)).catch(() => setUnits([]));
  }, [open, committee]);

  async function save() {
    setSaving(true);
    setError(null);
    const body = {
      name: form.name.trim(),
      type: form.type,
      orgUnitId: form.orgUnitId ? Number(form.orgUnitId) : null,
      termsOfReference: form.termsOfReference.trim() || null,
      secretaryId: form.secretaryId,
    };
    try {
      const res = committee
        ? await httpClient.put<CommitteeDetail>(`/api/committees/${committee.id}`, body)
        : await httpClient.post<CommitteeDetail>('/api/committees', body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the committee.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{committee ? 'Edit committee' : 'New committee'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Name" required value={form.name} inputProps={{ maxLength: 200 }}
            onChange={(e) => setForm({ ...form, name: e.target.value })} />
          <TextField select label="Type" value={form.type}
            onChange={(e) => setForm({ ...form, type: e.target.value as CommitteeType })}>
            {Object.entries(COMMITTEE_TYPES).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
          </TextField>
          <TextField select label="Parent unit (optional)" value={form.orgUnitId}
            onChange={(e) => setForm({ ...form, orgUnitId: e.target.value })}>
            <MenuItem value="">None (university-wide)</MenuItem>
            {units.map((u) => <MenuItem key={u.id} value={String(u.id)}>{u.name}</MenuItem>)}
          </TextField>
          <Autocomplete
            options={staff}
            value={staff.find((s) => s.id === form.secretaryId) ?? null}
            onChange={(_, v) => setForm({ ...form, secretaryId: v?.id ?? null })}
            getOptionLabel={(s) => `${s.staffName} (${s.staffNumber})`}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            renderInput={(params) => (
              <TextField {...params} label="Secretary"
                helperText="The secretary can schedule meetings and record minutes for this committee." />
            )}
          />
          <TextField label="Terms of reference" multiline minRows={4} value={form.termsOfReference}
            onChange={(e) => setForm({ ...form, termsOfReference: e.target.value })} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.name.trim()}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
