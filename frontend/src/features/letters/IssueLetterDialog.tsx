import { useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, Grid, MenuItem, Stack, TextField,
  Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { errorMessage, type IssuedLetter, type LetterRequest, type LetterTemplate, type Preview, type StaffOption } from './types';

const SIGNATORY_KEY = 'uniservice.letters.signatory';

interface Props {
  open: boolean;
  onClose: () => void;
  onIssued: (letter: IssuedLetter) => void;
  templates: LetterTemplate[];
  staff: StaffOption[];
  /** Set when preparing a letter a staff member asked for. */
  request?: LetterRequest | null;
}

function savedSignatory(): { name: string; title: string } {
  try {
    const raw = localStorage.getItem(SIGNATORY_KEY);
    if (raw) return JSON.parse(raw) as { name: string; title: string };
  } catch { /* ignore */ }
  return { name: '', title: 'Registrar' };
}

/** Pick a staff member and template, fill the letter from their record, adjust the wording, then issue it. */
export function IssueLetterDialog({ open, onClose, onIssued, templates, staff, request }: Props) {
  const [staffId, setStaffId] = useState<number | null>(null);
  const [templateId, setTemplateId] = useState<string>('');
  const [purpose, setPurpose] = useState('');
  const [draft, setDraft] = useState<Preview | null>(null);
  const [signatory, setSignatory] = useState(savedSignatory);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!open) return;
    setStaffId(request?.staffProfileId ?? null);
    setTemplateId(request ? String(request.templateId) : '');
    setPurpose(request?.purpose ?? '');
    setDraft(null);
    setError(null);
    setSignatory(savedSignatory());
  }, [open, request]);

  async function fill() {
    if (!staffId || !templateId) return;
    setBusy(true);
    setError(null);
    try {
      const r = await httpClient.post<Preview>('/api/letters/preview', {
        staffProfileId: staffId, templateId: Number(templateId), requestId: request?.id ?? null, purpose: purpose.trim() || null,
      });
      setDraft(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not fill in the letter.'));
    } finally {
      setBusy(false);
    }
  }

  async function issue() {
    if (!draft || !staffId) return;
    setBusy(true);
    setError(null);
    try {
      const r = await httpClient.post<IssuedLetter>('/api/letters', {
        staffProfileId: staffId, templateId: Number(templateId) || null, requestId: request?.id ?? null,
        heading: draft.heading, addressee: draft.addressee, body: draft.body, closing: draft.closing,
        signatoryName: signatory.name.trim(), signatoryTitle: signatory.title.trim(),
      });
      localStorage.setItem(SIGNATORY_KEY, JSON.stringify(signatory));
      onIssued(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not issue the letter.'));
    } finally {
      setBusy(false);
    }
  }

  const unfilled = draft ? [draft.heading, draft.addressee ?? '', draft.body].join(' ').match(/\{\{\s*[A-Za-z]+\s*}}/g) : null;
  const selectedStaff = staff.find((s) => s.id === staffId) ?? null;
  const activeTemplates = templates.filter((t) => t.active || String(t.id) === templateId);

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{request ? `Prepare ${request.templateName.toLowerCase()} for ${request.staffName}` : 'Issue a letter'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Grid container spacing={2}>
            <Grid size={{ xs: 12, md: 6 }}>
              <Autocomplete
                options={staff}
                value={selectedStaff}
                disabled={!!request}
                onChange={(_, v) => { setStaffId(v?.id ?? null); setDraft(null); }}
                getOptionLabel={(o) => `${o.staffName} (${o.staffNumber})`}
                isOptionEqualToValue={(a, b) => a.id === b.id}
                renderInput={(params) => <TextField {...params} label="Staff member" />}
              />
            </Grid>
            <Grid size={{ xs: 12, md: 6 }}>
              <TextField
                select fullWidth label="Letter" value={templateId} disabled={!!request}
                onChange={(e) => { setTemplateId(e.target.value); setDraft(null); }}
              >
                {activeTemplates.map((t) => <MenuItem key={t.id} value={String(t.id)}>{t.name}</MenuItem>)}
              </TextField>
            </Grid>
            {!request && (
              <Grid size={{ xs: 12 }}>
                <TextField
                  fullWidth label="Purpose (optional)" value={purpose} onChange={(e) => setPurpose(e.target.value)}
                  helperText="Fills {{purpose}} in letters that mention it."
                />
              </Grid>
            )}
          </Grid>
          {!draft && (
            <Button variant="outlined" onClick={fill} disabled={busy || !staffId || !templateId} sx={{ alignSelf: 'flex-start' }}>
              Fill in from staff record
            </Button>
          )}
          {draft && (
            <>
              {unfilled && unfilled.length > 0 && (
                <Alert severity="warning">
                  The staff record has no value for {Array.from(new Set(unfilled)).join(', ')}. Type the details in, or
                  remove them, before issuing.
                </Alert>
              )}
              <TextField label="Heading" value={draft.heading} onChange={(e) => setDraft({ ...draft, heading: e.target.value })} />
              <TextField
                label="Addressed to" multiline minRows={2} value={draft.addressee ?? ''}
                onChange={(e) => setDraft({ ...draft, addressee: e.target.value })}
              />
              <TextField
                label="Letter" multiline minRows={10} value={draft.body}
                onChange={(e) => setDraft({ ...draft, body: e.target.value })}
                helperText="Leave a blank line between paragraphs."
              />
              <Grid container spacing={2}>
                <Grid size={{ xs: 12, md: 4 }}>
                  <TextField fullWidth label="Closing" value={draft.closing} onChange={(e) => setDraft({ ...draft, closing: e.target.value })} />
                </Grid>
                <Grid size={{ xs: 12, md: 4 }}>
                  <TextField fullWidth required label="Signed by" value={signatory.name} onChange={(e) => setSignatory({ ...signatory, name: e.target.value })} />
                </Grid>
                <Grid size={{ xs: 12, md: 4 }}>
                  <TextField fullWidth required label="Their title" value={signatory.title} onChange={(e) => setSignatory({ ...signatory, title: e.target.value })} />
                </Grid>
              </Grid>
              <Typography variant="body2" color="text.secondary">
                Issuing gives the letter a reference number and a verification code, and tells the staff member it is ready.
                The text cannot be changed afterwards; a mistake is corrected by withdrawing the letter and issuing a new one.
              </Typography>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        {draft && (
          <Button
            variant="contained" onClick={issue}
            disabled={busy || !!(unfilled && unfilled.length) || !draft.body.trim() || !signatory.name.trim() || !signatory.title.trim()}
          >
            Issue letter
          </Button>
        )}
      </DialogActions>
    </Dialog>
  );
}
