import { useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton,
  MenuItem, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import ArrowUpwardIcon from '@mui/icons-material/ArrowUpward';
import { httpClient } from '../../app/httpClient';
import {
  CATEGORY_LABELS, FUNDER_LABELS, GRANT_STATUS_LABELS, ROLE_LABELS, errorMessage,
  type AuthorInput, type FunderType, type Grant, type GrantInput, type GrantReport, type GrantStatus, type ImportPreview,
  type ImportResult, type InvestigatorRole, type Publication, type PublicationCategory, type PublicationInput, type StaffOption,
} from './types';

function text(v: string): string | null {
  return v.trim() === '' ? null : v;
}

function StaffPicker({ staff, value, onChange, label }: { staff: StaffOption[]; value: number | null; onChange: (id: number | null) => void; label: string }) {
  return (
    <Autocomplete
      size="small"
      options={staff}
      value={staff.find((s) => s.id === value) ?? null}
      onChange={(_, s) => onChange(s ? s.id : null)}
      getOptionLabel={(s) => `${s.name} (${s.department})`}
      isOptionEqualToValue={(a, b) => a.id === b.id}
      renderInput={(params) => <TextField {...params} label={label} />}
      sx={{ minWidth: 220, flex: 1 }}
    />
  );
}

// ---------------------------------------------------------------- publication

export function PublicationDialog({ initial, editing, staff, onClose, onSaved }: {
  initial: PublicationInput; editing: Publication | null; staff: StaffOption[]; onClose: () => void; onSaved: (p: Publication) => void;
}) {
  const [form, setForm] = useState<PublicationInput>(initial);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const set = <K extends keyof PublicationInput>(k: K, v: PublicationInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const setAuthor = (i: number, a: Partial<AuthorInput>) => set('authors', form.authors.map((x, j) => (j === i ? { ...x, ...a } : x)));
  const moveUp = (i: number) => {
    if (i === 0) return;
    const list = [...form.authors];
    [list[i - 1], list[i]] = [list[i], list[i - 1]];
    set('authors', list);
  };

  async function upload(file: File) {
    const data = new FormData();
    data.append('file', file);
    try {
      const res = await httpClient.post<{ fileUrl: string }>('/api/uploads', data);
      set('documentUrl', res.data.fileUrl);
    } catch (e) {
      setError(errorMessage(e, 'Could not upload the PDF.'));
    }
  }

  async function save() {
    setBusy(true);
    setError(null);
    try {
      const body = { ...form, authors: form.authors.filter((a) => a.name.trim() !== '' || a.staffProfileId !== null) };
      const res = editing
        ? await httpClient.put<Publication>(`/api/research/publications/${editing.id}`, body)
        : await httpClient.post<Publication>('/api/research/publications', body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the publication.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>{editing ? 'Edit publication' : 'Add a publication'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {editing?.verified && <Alert severity="info">Saving a change removes the research office’s verification until they check it again.</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Type" value={form.category} onChange={(e) => set('category', e.target.value as PublicationCategory)} sx={{ minWidth: 200 }}>
              {Object.entries(CATEGORY_LABELS).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
            <TextField label="Year" type="number" value={form.year ?? ''} onChange={(e) => set('year', e.target.value === '' ? null : Number(e.target.value))} sx={{ width: 120 }} />
          </Stack>
          <TextField label="Title" value={form.title} onChange={(e) => set('title', e.target.value)} fullWidth required />
          <Box>
            <Typography variant="subtitle2" sx={{ mb: 1 }}>Authors, in order</Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
              Link authors who are university staff: they will see this publication on their own list without entering it again.
            </Typography>
            <Stack spacing={1}>
              {form.authors.map((a, i) => (
                <Stack key={i} direction={{ xs: 'column', sm: 'row' }} spacing={1} sx={{ alignItems: { sm: 'center' } }}>
                  <Typography sx={{ width: 24 }} color="text.secondary">{i + 1}.</Typography>
                  <TextField size="small" label={`Author ${i + 1}`} value={a.name} onChange={(e) => setAuthor(i, { name: e.target.value })} sx={{ flex: 1 }} />
                  <StaffPicker staff={staff} value={a.staffProfileId} label="University staff (optional)"
                    onChange={(id) => setAuthor(i, { staffProfileId: id, name: a.name || staff.find((s) => s.id === id)?.name || '' })} />
                  <IconButton aria-label={`Move author ${i + 1} up`} onClick={() => moveUp(i)} disabled={i === 0}><ArrowUpwardIcon fontSize="small" /></IconButton>
                  <IconButton aria-label={`Remove author ${i + 1}`} onClick={() => set('authors', form.authors.filter((_, j) => j !== i))}><DeleteIcon fontSize="small" /></IconButton>
                </Stack>
              ))}
            </Stack>
            <Button size="small" sx={{ mt: 1 }} onClick={() => set('authors', [...form.authors, { name: '', staffProfileId: null }])}>Add author</Button>
          </Box>
          <TextField label={form.category === 'JOURNAL' ? 'Journal' : 'Publisher, book or conference'} value={form.venue ?? ''} onChange={(e) => set('venue', text(e.target.value))} fullWidth />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Volume" value={form.volume ?? ''} onChange={(e) => set('volume', text(e.target.value))} />
            <TextField label="Issue" value={form.issue ?? ''} onChange={(e) => set('issue', text(e.target.value))} />
            <TextField label="Pages" value={form.pages ?? ''} onChange={(e) => set('pages', text(e.target.value))} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="DOI" value={form.doi ?? ''} onChange={(e) => set('doi', text(e.target.value))} sx={{ flex: 1 }} />
            <TextField label="URL" value={form.url ?? ''} onChange={(e) => set('url', text(e.target.value))} sx={{ flex: 1 }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ alignItems: { sm: 'center' } }}>
            <Typography variant="subtitle2">Indexed in</Typography>
            <FormControlLabel control={<Checkbox checked={form.indexedScopus} onChange={(e) => set('indexedScopus', e.target.checked)} />} label="Scopus" />
            <FormControlLabel control={<Checkbox checked={form.indexedWos} onChange={(e) => set('indexedWos', e.target.checked)} />} label="Web of Science" />
            <TextField size="small" label="Other index" value={form.indexedOther ?? ''} onChange={(e) => set('indexedOther', text(e.target.value))} />
          </Stack>
          <Stack direction="row" spacing={2} sx={{ alignItems: 'center' }}>
            <Button component="label" variant="outlined" size="small">
              {form.documentUrl ? 'Replace PDF' : 'Upload PDF (optional)'}
              <input hidden type="file" accept="application/pdf" onChange={(e) => e.target.files?.[0] && upload(e.target.files[0])} />
            </Button>
            {form.documentUrl && <Chip size="small" label="PDF attached" onDelete={() => set('documentUrl', null)} />}
          </Stack>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={busy || !form.title.trim() || !form.year}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

// ---------------------------------------------------------------- import

export function ImportDialog({ staff, onClose, onSaved }: { staff: StaffOption[]; onClose: () => void; onSaved: (r: ImportResult) => void }) {
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [rows, setRows] = useState<PublicationInput[]>([]);
  const [keep, setKeep] = useState<boolean[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function read(file: File) {
    setError(null);
    setBusy(true);
    const data = new FormData();
    data.append('file', file);
    try {
      const res = await httpClient.post<ImportPreview>('/api/research/publications/import/preview', data);
      setPreview(res.data);
      setRows(res.data.rows.map((r) => r.publication));
      setKeep(res.data.rows.map((r) => !r.duplicate));
    } catch (e) {
      setError(errorMessage(e, 'Could not read the file.'));
    } finally {
      setBusy(false);
    }
  }

  async function save() {
    setBusy(true);
    setError(null);
    try {
      const res = await httpClient.post<ImportResult>('/api/research/publications/import', { publications: rows.filter((_, i) => keep[i]) });
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not import the publications.'));
    } finally {
      setBusy(false);
    }
  }

  const setAuthorStaff = (row: number, author: number, id: number | null) =>
    setRows((rs) => rs.map((r, i) => (i !== row ? r : { ...r, authors: r.authors.map((a, j) => (j === author ? { ...a, staffProfileId: id } : a)) })));
  const chosen = keep.filter(Boolean).length;

  return (
    <Dialog open onClose={onClose} maxWidth="lg" fullWidth>
      <DialogTitle>Import from BibTeX or RIS</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">
            Export your references from Google Scholar, Scopus, Mendeley, Zotero or EndNote as a .bib or .ris file. You can check
            each entry before it is saved. Entries already on your list (same DOI, or same title and year) are left out.
          </Typography>
          <Box>
            <Button component="label" variant="outlined" disabled={busy}>
              {preview ? 'Choose another file' : 'Choose a file'}
              <input hidden type="file" accept=".bib,.ris,.txt" aria-label="Reference file" onChange={(e) => e.target.files?.[0] && read(e.target.files[0])} />
            </Button>
          </Box>
          {preview && (
            <>
              <Alert severity="info">
                {preview.rows.length} {preview.rows.length === 1 ? 'reference' : 'references'} read from the {preview.format} file
                {preview.duplicates > 0 && `; ${preview.duplicates} already on your list`}.
              </Alert>
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell padding="checkbox">Import</TableCell>
                      <TableCell>Reference</TableCell>
                      <TableCell>Authors (link staff)</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {preview.rows.map((r, i) => (
                      <TableRow key={r.index}>
                        <TableCell padding="checkbox">
                          <Checkbox checked={keep[i] ?? false} inputProps={{ 'aria-label': `Import ${r.publication.title}` }}
                            onChange={(e) => setKeep((k) => k.map((x, j) => (j === i ? e.target.checked : x)))} />
                        </TableCell>
                        <TableCell sx={{ maxWidth: 380 }}>
                          <Typography variant="body2" fontWeight={600}>{r.publication.title}</Typography>
                          <Typography variant="caption" color="text.secondary" display="block">
                            {CATEGORY_LABELS[r.publication.category]} · {r.publication.year ?? 'no year'}{r.publication.venue ? ` · ${r.publication.venue}` : ''}
                            {r.publication.doi ? ` · DOI ${r.publication.doi}` : ''}
                          </Typography>
                          {r.duplicate && <Chip size="small" color="warning" label="Already on your list" title={r.duplicateReason ?? ''} sx={{ mt: 0.5 }} />}
                          {r.problems.map((p) => <Chip key={p} size="small" variant="outlined" label={p} sx={{ mt: 0.5, ml: 0.5 }} />)}
                        </TableCell>
                        <TableCell>
                          <Stack spacing={0.5}>
                            {rows[i]?.authors.map((a, j) => (
                              <Stack key={j} direction="row" spacing={1} sx={{ alignItems: 'center' }}>
                                <Typography variant="body2" sx={{ minWidth: 140 }}>{a.name}</Typography>
                                <StaffPicker staff={staff} value={a.staffProfileId} label="Staff" onChange={(id) => setAuthorStaff(i, j, id)} />
                              </Stack>
                            ))}
                          </Stack>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={busy || !preview || chosen === 0 || rows.some((r, i) => keep[i] && !r.year)}>
          Import {chosen > 0 ? chosen : ''}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

// ---------------------------------------------------------------- grant

export function emptyGrant(): GrantInput {
  return {
    title: '', funder: '', funderType: 'TETFUND', amount: null, currency: 'NGN', rateToNaira: null, startDate: null, endDate: null,
    status: 'APPLIED', myRole: 'PRINCIPAL_INVESTIGATOR', piStaffProfileId: null, externalPiName: null, coInvestigatorIds: [], description: null,
  };
}

export function grantToInput(g: Grant): GrantInput {
  const pi = g.investigators.find((i) => i.role === 'PRINCIPAL_INVESTIGATOR');
  const myRole: InvestigatorRole = g.myRole ?? 'CO_INVESTIGATOR';
  return {
    title: g.title, funder: g.funder, funderType: g.funderType, amount: g.amount, currency: g.currency, rateToNaira: g.rateToNaira,
    startDate: g.startDate, endDate: g.endDate, status: g.status, myRole,
    piStaffProfileId: myRole === 'CO_INVESTIGATOR' && pi ? pi.staffProfileId : null, externalPiName: g.externalPiName,
    coInvestigatorIds: g.investigators.filter((i) => i.role === 'CO_INVESTIGATOR').map((i) => i.staffProfileId),
    description: g.description,
  };
}

export function GrantDialog({ initial, editing, staff, onClose, onSaved }: {
  initial: GrantInput; editing: Grant | null; staff: StaffOption[]; onClose: () => void; onSaved: (g: Grant) => void;
}) {
  const [form, setForm] = useState<GrantInput>(initial);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const set = <K extends keyof GrantInput>(k: K, v: GrantInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const foreign = form.currency.trim().toUpperCase() !== 'NGN';

  async function save() {
    setBusy(true);
    setError(null);
    try {
      const res = editing
        ? await httpClient.put<Grant>(`/api/research/grants/${editing.id}`, form)
        : await httpClient.post<Grant>('/api/research/grants', form);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the grant.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>{editing ? 'Edit grant' : 'Record a grant or research project'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Title" value={form.title} onChange={(e) => set('title', e.target.value)} required fullWidth />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Funder" value={form.funder} onChange={(e) => set('funder', e.target.value)} required sx={{ flex: 1 }} />
            <TextField select label="Funder type" value={form.funderType} onChange={(e) => set('funderType', e.target.value as FunderType)} sx={{ minWidth: 180 }}>
              {Object.entries(FUNDER_LABELS).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
            <TextField select label="Status" value={form.status} onChange={(e) => set('status', e.target.value as GrantStatus)} sx={{ minWidth: 160 }}>
              {Object.entries(GRANT_STATUS_LABELS).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Amount" type="number" value={form.amount ?? ''} onChange={(e) => set('amount', e.target.value === '' ? null : Number(e.target.value))} required />
            <TextField label="Currency" value={form.currency} onChange={(e) => set('currency', e.target.value.toUpperCase().slice(0, 3))} sx={{ width: 110 }} />
            {foreign && (
              <TextField label="Rate to naira" type="number" value={form.rateToNaira ?? ''} helperText={`₦ per 1 ${form.currency || 'unit'}, as on the award`}
                onChange={(e) => set('rateToNaira', e.target.value === '' ? null : Number(e.target.value))} required />
            )}
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Start date" type="date" value={form.startDate ?? ''} onChange={(e) => set('startDate', text(e.target.value))} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="End date" type="date" value={form.endDate ?? ''} onChange={(e) => set('endDate', text(e.target.value))} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Your role" value={form.myRole} onChange={(e) => set('myRole', e.target.value as InvestigatorRole)} sx={{ minWidth: 220 }}>
              {Object.entries(ROLE_LABELS).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
            {form.myRole === 'CO_INVESTIGATOR' && (
              <>
                <StaffPicker staff={staff} value={form.piStaffProfileId} label="Principal investigator (staff)" onChange={(id) => set('piStaffProfileId', id)} />
                {form.piStaffProfileId === null && (
                  <TextField label="Or PI from outside the university" value={form.externalPiName ?? ''} onChange={(e) => set('externalPiName', text(e.target.value))} sx={{ flex: 1 }} />
                )}
              </>
            )}
          </Stack>
          <Autocomplete
            multiple
            options={staff}
            value={staff.filter((s) => form.coInvestigatorIds.includes(s.id))}
            onChange={(_, list) => set('coInvestigatorIds', list.map((s) => s.id))}
            getOptionLabel={(s) => `${s.name} (${s.department})`}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            renderInput={(params) => <TextField {...params} label="Co-investigators from staff" />}
          />
          <TextField label="Description (optional)" value={form.description ?? ''} onChange={(e) => set('description', text(e.target.value))} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={busy || !form.title.trim() || !form.funder.trim() || !form.amount}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

// ---------------------------------------------------------------- report

export function ReportDialog({ grant, report, onClose, onSaved }: { grant: Grant; report: GrantReport; onClose: () => void; onSaved: (g: Grant) => void }) {
  const [summary, setSummary] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function save() {
    if (!file) return;
    setBusy(true);
    setError(null);
    const data = new FormData();
    data.append('summary', summary);
    data.append('file', file);
    try {
      const res = await httpClient.post<Grant>(`/api/research/grants/${grant.id}/reports/${report.id}`, data);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not file the report.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>File the {report.kind === 'FINAL' ? 'final' : 'interim'} report</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">{grant.title} · {grant.funder} · due {report.dueDate}</Typography>
          <TextField label="Summary (optional)" value={summary} onChange={(e) => setSummary(e.target.value)} multiline minRows={3} />
          <Box>
            <Button component="label" variant="outlined">
              {file ? file.name : 'Attach the report'}
              <input hidden type="file" aria-label="Report document" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </Button>
          </Box>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={busy || !file}>File report</Button>
      </DialogActions>
    </Dialog>
  );
}
