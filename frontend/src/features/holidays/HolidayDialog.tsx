import { useState } from 'react';
import {
  Alert, Autocomplete, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem,
  Stack, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { HOLIDAY_TYPES, errorMessage, type HolidayRequest, type ManagedHoliday, type UnitOption } from './types';

interface Props {
  /** The day being edited, or null to add one. */
  holiday: ManagedHoliday | null;
  defaultDate: string;
  units: UnitOption[];
  onClose: () => void;
  onSaved: (h: ManagedHoliday) => void;
}

export function HolidayDialog({ holiday, defaultDate, units, onClose, onSaved }: Props) {
  const [form, setForm] = useState<HolidayRequest>(() => ({
    date: holiday?.date ?? defaultDate,
    name: holiday?.name ?? '',
    type: holiday?.type ?? 'PUBLIC_HOLIDAY',
    fixedDate: holiday?.fixedDate ?? false,
    notes: holiday?.notes ?? '',
    unitIds: holiday?.units.map((u) => u.id) ?? [],
  }));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function save() {
    if (!form.date || !form.name.trim()) {
      setError('Give the day a date and a name.');
      return;
    }
    setSaving(true);
    try {
      const body = { ...form, name: form.name.trim(), notes: form.notes?.trim() || null };
      const res = holiday
        ? await httpClient.put<ManagedHoliday>(`/api/holidays/manage/${holiday.id}`, body)
        : await httpClient.post<ManagedHoliday>('/api/holidays/manage', body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the day.'));
    } finally {
      setSaving(false);
    }
  }

  const selectedUnits = units.filter((u) => form.unitIds.includes(u.id));

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{holiday ? 'Edit day off' : 'Add a day off'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Date" type="date" value={form.date} onChange={(e) => setForm({ ...form, date: e.target.value })}
            slotProps={{ inputLabel: { shrink: true } }} required />
          <TextField label="Name" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })}
            placeholder="e.g. Eid-el-Fitr" required slotProps={{ htmlInput: { maxLength: 150 } }} />
          <TextField select label="Type" value={form.type}
            onChange={(e) => setForm({ ...form, type: e.target.value as HolidayRequest['type'] })}>
            {HOLIDAY_TYPES.map((t) => <MenuItem key={t.value} value={t.value}>{t.label}</MenuItem>)}
          </TextField>
          <Autocomplete
            multiple
            options={units}
            value={selectedUnits}
            getOptionLabel={(u) => u.name}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            onChange={(_, v) => setForm({ ...form, unitIds: v.map((u) => u.id) })}
            renderInput={(params) => (
              <TextField {...params} label="Applies to" placeholder={selectedUnits.length ? '' : 'Whole university'}
                helperText="Leave empty for the whole university. A unit includes its sub-units." />
            )}
          />
          <FormControlLabel
            control={<Checkbox checked={form.fixedDate} onChange={(e) => setForm({ ...form, fixedDate: e.target.checked })} />}
            label="Same date every year (copied by “Copy last year”)"
          />
          <TextField label="Notes" value={form.notes ?? ''} onChange={(e) => setForm({ ...form, notes: e.target.value })}
            multiline minRows={2} slotProps={{ htmlInput: { maxLength: 500 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving}>{holiday ? 'Save' : 'Add'}</Button>
      </DialogActions>
    </Dialog>
  );
}
