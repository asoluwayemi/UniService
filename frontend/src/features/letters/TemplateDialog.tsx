import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, Grid, Stack, Switch,
  TextField, Tooltip, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { errorMessage, type LetterTemplate, type Placeholder } from './types';

const EMPTY = { code: '', name: '', heading: '', addressee: '', body: '', closing: 'Yours faithfully,', selfService: false, active: true };

interface Props {
  open: boolean;
  template: LetterTemplate | null;
  placeholders: Placeholder[];
  onClose: () => void;
  onSaved: () => void;
}

export function TemplateDialog({ open, template, placeholders, onClose, onSaved }: Props) {
  const [form, setForm] = useState(EMPTY);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setForm(template ? { ...template, addressee: template.addressee ?? '' } : EMPTY);
  }, [open, template]);

  async function save() {
    setSaving(true);
    setError(null);
    const body = { ...form, addressee: form.addressee.trim() || null };
    try {
      if (template) await httpClient.put(`/api/letters/templates/${template.id}`, body);
      else await httpClient.post('/api/letters/templates', body);
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the template.'));
    } finally {
      setSaving(false);
    }
  }

  function insert(key: string) {
    setForm((f) => ({ ...f, body: `${f.body}{{${key}}}` }));
  }

  const valid = form.code.trim() && form.name.trim() && form.heading.trim() && form.body.trim() && form.closing.trim();

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{template ? `Edit “${template.name}”` : 'New letter template'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Grid container spacing={2}>
            <Grid size={{ xs: 12, md: 4 }}>
              <TextField fullWidth required label="Code" value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value.toUpperCase() })} helperText="e.g. SALARY_LETTER" />
            </Grid>
            <Grid size={{ xs: 12, md: 8 }}>
              <TextField fullWidth required label="Name" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} helperText="As staff and HR see it in lists" />
            </Grid>
          </Grid>
          <TextField required label="Heading" value={form.heading} onChange={(e) => setForm({ ...form, heading: e.target.value })} helperText="Printed in capitals above the letter" />
          <TextField label="Addressed to" multiline minRows={2} value={form.addressee} onChange={(e) => setForm({ ...form, addressee: e.target.value })} helperText="Default addressee; a staff member's own choice replaces it" />
          <TextField required label="Letter" multiline minRows={9} value={form.body} onChange={(e) => setForm({ ...form, body: e.target.value })} helperText="Leave a blank line between paragraphs." />
          <Box>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>Click to add a detail from the staff record:</Typography>
            <Stack direction="row" sx={{ flexWrap: 'wrap', gap: 0.75 }}>
              {placeholders.map((p) => (
                <Tooltip key={p.key} title={p.description}>
                  <Chip size="small" variant="outlined" label={`{{${p.key}}}`} onClick={() => insert(p.key)} sx={{ fontFamily: 'monospace' }} />
                </Tooltip>
              ))}
            </Stack>
          </Box>
          <TextField required label="Closing" value={form.closing} onChange={(e) => setForm({ ...form, closing: e.target.value })} sx={{ maxWidth: 280 }} />
          <Stack direction="row" spacing={3}>
            <FormControlLabel control={<Switch checked={form.selfService} onChange={(e) => setForm({ ...form, selfService: e.target.checked })} />} label="Staff can request it" />
            <FormControlLabel control={<Switch checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />} label="In use" />
          </Stack>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !valid}>Save template</Button>
      </DialogActions>
    </Dialog>
  );
}
