import { useState } from 'react';
import {
  Alert, Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Stack,
  Switch, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  CATEGORY, errorMessage, type AnnouncementCategory, type AnnouncementForm, type ManagedAnnouncement, type StaffCategory,
  type UnitOption,
} from './types';

interface Props {
  announcement: ManagedAnnouncement | null;
  units: UnitOption[];
  onClose: () => void;
  onSaved: (saved: ManagedAnnouncement, published: boolean) => void;
}

/** Writes or edits an announcement and chooses who it goes to. */
export function AnnouncementDialog({ announcement, units, onClose, onSaved }: Props) {
  const [form, setForm] = useState<AnnouncementForm>(() => ({
    title: announcement?.title ?? '',
    body: announcement?.body ?? '',
    category: announcement?.category ?? 'GENERAL',
    audienceCategory: announcement?.audienceCategory ?? null,
    unitIds: announcement?.units.map((u) => u.id) ?? [],
    requiresAcknowledgement: announcement?.requiresAcknowledgement ?? false,
    pinned: announcement?.pinned ?? false,
    expiresOn: announcement?.expiresOn ?? null,
    publish: false,
  }));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const isDraft = !announcement || announcement.status === 'DRAFT';
  const chosenUnits = units.filter((u) => form.unitIds.includes(u.id));
  const ready = form.title.trim() !== '' && form.body.trim() !== '';

  async function save(publish: boolean) {
    setSaving(true);
    setError(null);
    try {
      const payload = { ...form, publish };
      const res = announcement
        ? await httpClient.put<ManagedAnnouncement>(`/api/announcements/${announcement.id}`, payload)
        : await httpClient.post<ManagedAnnouncement>('/api/announcements', payload);
      onSaved(res.data, publish);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the announcement.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{announcement ? 'Edit announcement' : 'New announcement'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {!isDraft && (
            <Alert severity="info">
              This announcement is already published. Your changes show straight away; nobody is notified again.
            </Alert>
          )}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              label="Title"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              required
              fullWidth
              slotProps={{ htmlInput: { maxLength: 200 } }}
            />
            <TextField
              select
              label="Type"
              value={form.category}
              onChange={(e) => setForm({ ...form, category: e.target.value as AnnouncementCategory })}
              sx={{ minWidth: 160 }}
            >
              {(Object.keys(CATEGORY) as AnnouncementCategory[]).map((c) => (
                <MenuItem key={c} value={c}>
                  {CATEGORY[c].label}
                </MenuItem>
              ))}
            </TextField>
          </Stack>
          <TextField
            label="Message"
            value={form.body}
            onChange={(e) => setForm({ ...form, body: e.target.value })}
            required
            multiline
            minRows={6}
            fullWidth
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              select
              label="Staff"
              value={form.audienceCategory ?? ''}
              onChange={(e) => setForm({ ...form, audienceCategory: (e.target.value || null) as StaffCategory | null })}
              slotProps={{ select: { displayEmpty: true }, inputLabel: { shrink: true } }}
              sx={{ minWidth: 200 }}
            >
              <MenuItem value="">All staff</MenuItem>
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
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
            <TextField
              type="date"
              label="Show until"
              value={form.expiresOn ?? ''}
              onChange={(e) => setForm({ ...form, expiresOn: e.target.value || null })}
              slotProps={{ inputLabel: { shrink: true } }}
              helperText="Optional"
              sx={{ minWidth: 200 }}
            />
            <FormControlLabel
              control={
                <Switch
                  checked={form.requiresAcknowledgement}
                  onChange={(e) => setForm({ ...form, requiresAcknowledgement: e.target.checked })}
                />
              }
              label="Ask staff to confirm they have read it"
            />
            <FormControlLabel
              control={<Switch checked={form.pinned} onChange={(e) => setForm({ ...form, pinned: e.target.checked })} />}
              label="Pin to the top"
            />
          </Stack>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>
          Cancel
        </Button>
        {isDraft ? (
          <>
            <Button onClick={() => save(false)} disabled={saving || !ready}>
              Save draft
            </Button>
            <Button variant="contained" onClick={() => save(true)} disabled={saving || !ready}>
              Publish now
            </Button>
          </>
        ) : (
          <Button variant="contained" onClick={() => save(false)} disabled={saving || !ready}>
            Save changes
          </Button>
        )}
      </DialogActions>
    </Dialog>
  );
}
