import { useState } from 'react';
import {
  Alert, Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  DOCUMENT_LABEL, errorMessage, type DocumentType, type ExerciseRequest, type ManagedExercise, type StaffCategory,
  type UnitOption,
} from './types';

interface Props {
  exercise: ManagedExercise | null;
  units: UnitOption[];
  onClose: () => void;
  onSaved: (e: ManagedExercise, opened: boolean) => void;
}

const DOCUMENT_TYPES = Object.keys(DOCUMENT_LABEL) as DocumentType[];

function today(): string {
  return new Date().toISOString().slice(0, 10);
}

/** Writes or edits a draft verification exercise: who it is for, when it runs and which documents must be on file. */
export function ExerciseEditorDialog({ exercise, units, onClose, onSaved }: Props) {
  const [form, setForm] = useState<ExerciseRequest>({
    title: exercise?.title ?? '',
    instructions: exercise?.instructions ?? '',
    audienceCategory: exercise?.audienceCategory ?? null,
    unitIds: exercise?.units.map((u) => u.id) ?? [],
    opensOn: exercise?.opensOn ?? today(),
    closesOn: exercise?.closesOn ?? '',
    requiredDocuments: exercise?.requiredDocuments ?? ['APPOINTMENT_LETTER'],
    open: false,
  });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const chosenUnits = units.filter((u) => form.unitIds.includes(u.id));
  const valid = form.title.trim() !== '' && form.opensOn !== '' && form.closesOn !== '' && form.closesOn >= form.opensOn;

  async function save(open: boolean) {
    setSaving(true);
    setError(null);
    try {
      const body = { ...form, open };
      const res = exercise
        ? await httpClient.put<ManagedExercise>(`/api/verification/exercises/${exercise.id}`, body)
        : await httpClient.post<ManagedExercise>('/api/verification/exercises', body);
      onSaved(res.data, open);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the exercise.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{exercise ? 'Edit verification exercise' : 'New verification exercise'}</DialogTitle>
      <DialogContent dividers>
        <Stack spacing={2}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField
            label="Title"
            value={form.title}
            onChange={(e) => setForm({ ...form, title: e.target.value })}
            required
            fullWidth
            slotProps={{ htmlInput: { maxLength: 200 } }}
          />
          <TextField
            label="Instructions to staff"
            value={form.instructions}
            onChange={(e) => setForm({ ...form, instructions: e.target.value })}
            multiline
            minRows={2}
            fullWidth
            slotProps={{ htmlInput: { maxLength: 4000 } }}
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              select
              label="Staff"
              value={form.audienceCategory ?? ''}
              onChange={(e) => setForm({ ...form, audienceCategory: (e.target.value || null) as StaffCategory | null })}
              slotProps={{ select: { displayEmpty: true }, inputLabel: { shrink: true } }}
              sx={{ minWidth: 220 }}
            >
              <MenuItem value="">All serving staff</MenuItem>
              <MenuItem value="ACADEMIC">Academic staff only</MenuItem>
              <MenuItem value="NON_ACADEMIC">Non-academic staff only</MenuItem>
            </TextField>
            <Autocomplete
              multiple
              fullWidth
              options={units}
              value={chosenUnits}
              getOptionLabel={(u) => u.name}
              isOptionEqualToValue={(a, b) => a.id === b.id}
              onChange={(_, value) => setForm({ ...form, unitIds: value.map((u) => u.id) })}
              renderInput={(params) => (
                <TextField
                  {...params}
                  label="Units"
                  placeholder={chosenUnits.length ? '' : 'Whole university'}
                  helperText="Leave empty for the whole university. A unit includes every unit under it."
                />
              )}
            />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              type="date"
              label="Opens"
              value={form.opensOn}
              onChange={(e) => setForm({ ...form, opensOn: e.target.value })}
              slotProps={{ inputLabel: { shrink: true } }}
            />
            <TextField
              type="date"
              label="Closes"
              value={form.closesOn}
              onChange={(e) => setForm({ ...form, closesOn: e.target.value })}
              slotProps={{ inputLabel: { shrink: true } }}
              error={form.closesOn !== '' && form.closesOn < form.opensOn}
              helperText="Staff are reminded 3 days before."
            />
          </Stack>
          <Autocomplete
            multiple
            options={DOCUMENT_TYPES}
            value={form.requiredDocuments}
            getOptionLabel={(t) => DOCUMENT_LABEL[t]}
            onChange={(_, value) => setForm({ ...form, requiredDocuments: value })}
            renderInput={(params) => (
              <TextField {...params} label="Documents that must be on file" helperText="Staff see whether each one is on file." />
            )}
          />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button onClick={() => save(false)} disabled={!valid || saving}>Save draft</Button>
        <Button variant="contained" onClick={() => save(true)} disabled={!valid || saving}>Open exercise</Button>
      </DialogActions>
    </Dialog>
  );
}
