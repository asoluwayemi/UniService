import { useEffect, useState } from 'react';
import {
  Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import type { OrgUnit } from '../organization/types';
import { errorMessage, type PostRow, type StaffCategory } from './types';

interface Props {
  open: boolean;
  post: PostRow | null;
  orgUnits: OrgUnit[];
  defaultUnitId?: number | null;
  onClose: () => void;
  onSaved: (row: PostRow) => void;
}

/** Add an approved post, or change one (usually its approved number). */
export function PostDialog({ open, post, orgUnits, defaultUnitId, onClose, onSaved }: Props) {
  const [form, setForm] = useState({ orgUnitId: '', category: 'ACADEMIC' as StaffCategory, designation: '', gradeLevel: '', approvedCount: '1', notes: '' });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setForm(post ? {
      orgUnitId: String(post.orgUnitId), category: post.category, designation: post.designation,
      gradeLevel: post.gradeLevel == null ? '' : String(post.gradeLevel), approvedCount: String(post.approved), notes: post.notes ?? '',
    } : {
      orgUnitId: defaultUnitId ? String(defaultUnitId) : '', category: 'ACADEMIC', designation: '', gradeLevel: '', approvedCount: '1', notes: '',
    });
  }, [open, post, defaultUnitId]);

  const approved = Number(form.approvedCount);
  const valid = form.orgUnitId !== '' && form.designation.trim() !== '' && form.approvedCount !== '' && Number.isInteger(approved) && approved >= 0;
  const belowFilled = post != null && approved < post.filled;

  async function save() {
    setSaving(true);
    setError(null);
    const body = {
      orgUnitId: Number(form.orgUnitId), category: form.category, designation: form.designation.trim(),
      gradeLevel: form.gradeLevel ? Number(form.gradeLevel) : null, approvedCount: approved, notes: form.notes.trim() || null,
    };
    try {
      const res = post
        ? await httpClient.put<PostRow>(`/api/establishment/posts/${post.id}`, body)
        : await httpClient.post<PostRow>('/api/establishment/posts', body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the post.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{post ? `Change ${post.designation}, ${post.orgUnitName}` : 'Add an approved post'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select label="Department / unit" value={form.orgUnitId} onChange={(e) => setForm({ ...form, orgUnitId: e.target.value })} required>
            {orgUnits.map((u) => <MenuItem key={u.id} value={String(u.id)}>{u.name}</MenuItem>)}
          </TextField>
          <TextField
            label="Rank / designation"
            value={form.designation}
            onChange={(e) => setForm({ ...form, designation: e.target.value })}
            helperText="Spell it as on staff records (e.g. Lecturer I). Staff with this designation in the unit fill the post."
            required
          />
          <Stack direction="row" spacing={2}>
            <TextField select label="Category" value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value as StaffCategory })} sx={{ flex: 1 }}>
              <MenuItem value="ACADEMIC">Academic</MenuItem>
              <MenuItem value="NON_ACADEMIC">Non-academic</MenuItem>
            </TextField>
            <TextField type="number" label="Grade level" value={form.gradeLevel} onChange={(e) => setForm({ ...form, gradeLevel: e.target.value })} slotProps={{ htmlInput: { min: 1, max: 20 } }} sx={{ flex: 1 }} />
            <TextField type="number" label="Approved posts" value={form.approvedCount} onChange={(e) => setForm({ ...form, approvedCount: e.target.value })} slotProps={{ htmlInput: { min: 0 } }} sx={{ flex: 1 }} required />
          </Stack>
          {belowFilled && (
            <Alert severity="warning">
              {post.filled} staff already hold this post. Lowering it to {approved} will show the unit as over its establishment; nobody is removed.
            </Alert>
          )}
          <TextField label="Notes" multiline minRows={2} value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} helperText="For example, the council approval reference." />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!valid || saving}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
