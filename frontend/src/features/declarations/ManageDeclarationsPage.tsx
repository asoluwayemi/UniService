import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Button, Card, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  FormGroup, IconButton, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, ToggleButton,
  ToggleButtonGroup, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import BalanceIcon from '@mui/icons-material/BalanceOutlined';
import EditIcon from '@mui/icons-material/EditOutlined';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { DeclarationContentView } from './DeclarationForm';
import {
  COMPLIANCE_LABEL, REVIEW_LABEL, downloadComplianceCsv, errorMessage, formatDate, formatMoney,
  type Compliance, type ComplianceRow, type DeclarationView, type ManagedPeriod, type StaffCategory,
} from './types';

function statusChip(p: ManagedPeriod): { label: string; color: 'default' | 'success' | 'warning' | 'info' | 'error' } {
  if (p.status === 'DRAFT') return { label: 'Draft', color: 'warning' };
  if (p.status === 'CLOSED') return { label: 'Closed', color: 'default' };
  if (!p.live) return { label: 'Scheduled', color: 'info' };
  if (p.pastDeadline) return { label: 'Past deadline', color: 'error' };
  return { label: 'Open', color: 'success' };
}

/** Compliance runs declaration periods, sees who has declared, and reviews declarations. */
export function ManageDeclarationsPage() {
  const confirm = useConfirm();
  const [list, setList] = useState<ManagedPeriod[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<{ period: ManagedPeriod | null } | null>(null);
  const [viewing, setViewing] = useState<number | null>(null);

  const load = useCallback(() => {
    httpClient.get<ManagedPeriod[]>('/api/declarations/periods').then((r) => setList(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load declaration periods.')));
  }, []);

  useEffect(load, [load]);

  async function act(p: ManagedPeriod, action: 'open' | 'close' | 'delete') {
    const options = {
      open: {
        title: 'Open this period?',
        message: `${p.audienceLabel} will be asked to declare by ${formatDate(p.deadline)}, with reminders before the deadline.`,
        confirmText: 'Open period', tone: 'primary' as const,
      },
      close: {
        title: 'Close this period?',
        message: 'Staff will no longer be able to submit or amend. Submitted declarations and reviews are kept.',
        confirmText: 'Close period', tone: 'danger' as const,
      },
      delete: { title: 'Delete this draft?', message: 'This cannot be undone.', confirmText: 'Delete draft', tone: 'danger' as const },
    }[action];
    if (!(await confirm(options))) return;
    setError(null);
    try {
      if (action === 'delete') await httpClient.delete(`/api/declarations/periods/${p.id}`);
      else await httpClient.post(`/api/declarations/periods/${p.id}/${action}`);
      setNotice(action === 'open' ? `Opened "${p.title}".` : action === 'close' ? `Closed "${p.title}".` : 'Draft deleted.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not update the period.'));
    }
  }

  return (
    <Box>
      <PageHeader
        title="Asset declarations"
        subtitle="Declaration periods and compliance. Declarations are confidential: every one you open is recorded in the audit log."
        actions={<Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing({ period: null })}>New period</Button>}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {list === null && !error && <LoadingState />}
      {list?.length === 0 && (
        <Card>
          <EmptyState icon={<BalanceIcon />} title="No declaration periods yet"
            description="Open a period to ask staff to declare their assets and interests." />
        </Card>
      )}
      {list && list.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Period</TableCell>
                  <TableCell>For</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell>Compliance</TableCell>
                  <TableCell align="right">Actions</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {list.map((p) => {
                  const chip = statusChip(p);
                  const c = p.counts;
                  return (
                    <TableRow key={p.id} hover>
                      <TableCell>
                        <Typography variant="body2" fontWeight={600}>{p.title}</Typography>
                        <Typography variant="caption" color="text.secondary">
                          {formatDate(p.opensOn)} to {formatDate(p.deadline)}
                        </Typography>
                      </TableCell>
                      <TableCell><Typography variant="body2">{p.audienceLabel}</Typography></TableCell>
                      <TableCell><Chip size="small" label={chip.label} color={chip.color} /></TableCell>
                      <TableCell>
                        {p.status === 'DRAFT' ? (
                          <Typography variant="body2" color="text.secondary">{c.audience} staff</Typography>
                        ) : (
                          <Button size="small" onClick={() => setViewing(p.id)}>
                            {c.submitted + c.late} of {c.audience} submitted
                          </Button>
                        )}
                      </TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        {p.status !== 'CLOSED' && (
                          <Tooltip title="Edit">
                            <IconButton size="small" aria-label="Edit" onClick={() => setEditing({ period: p })}>
                              <EditIcon fontSize="small" />
                            </IconButton>
                          </Tooltip>
                        )}
                        {p.status === 'DRAFT' && (
                          <>
                            <Button size="small" onClick={() => act(p, 'open')}>Open</Button>
                            <Tooltip title="Delete draft">
                              <IconButton size="small" aria-label="Delete draft" onClick={() => act(p, 'delete')}>
                                <DeleteIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          </>
                        )}
                        {p.status === 'OPEN' && <Button size="small" color="error" onClick={() => act(p, 'close')}>Close</Button>}
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {editing && (
        <PeriodEditorDialog
          period={editing.period}
          onClose={() => setEditing(null)}
          onSaved={(p) => { setEditing(null); setNotice(`Saved "${p.title}".`); load(); }}
        />
      )}
      {viewing !== null && <ComplianceDialog periodId={viewing} onClose={() => { setViewing(null); load(); }} />}
    </Box>
  );
}

const CATEGORIES: { value: StaffCategory; label: string }[] = [
  { value: 'ACADEMIC', label: 'Academic staff' },
  { value: 'NON_ACADEMIC', label: 'Non-academic staff' },
];

function PeriodEditorDialog({ period, onClose, onSaved }: {
  period: ManagedPeriod | null;
  onClose: () => void;
  onSaved: (p: ManagedPeriod) => void;
}) {
  const [title, setTitle] = useState(period?.title ?? `${new Date().getFullYear()} asset declaration`);
  const [instructions, setInstructions] = useState(period?.instructions ?? '');
  const [categories, setCategories] = useState<StaffCategory[]>(period?.categories ?? []);
  const [opensOn, setOpensOn] = useState(period?.opensOn ?? new Date().toISOString().slice(0, 10));
  const [deadline, setDeadline] = useState(period?.deadline ?? '');
  const [threshold, setThreshold] = useState(period?.giftThreshold != null ? String(period.giftThreshold) : '');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const audienceLocked = period?.status === 'OPEN';
  const valid = title.trim() !== '' && opensOn !== '' && deadline !== '' && deadline >= opensOn;

  async function save() {
    setSaving(true);
    setError(null);
    const body = {
      title: title.trim(), instructions: instructions.trim() || null, categories, opensOn, deadline,
      giftThreshold: threshold === '' ? null : Number(threshold),
    };
    try {
      const r = period
        ? await httpClient.put<ManagedPeriod>(`/api/declarations/periods/${period.id}`, body)
        : await httpClient.post<ManagedPeriod>('/api/declarations/periods', body);
      onSaved(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the period.'));
    } finally {
      setSaving(false);
    }
  }

  function toggle(c: StaffCategory, on: boolean) {
    setCategories((now) => (on ? [...now, c] : now.filter((x) => x !== c)));
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{period ? 'Edit declaration period' : 'New declaration period'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField label="Title" value={title} onChange={(e) => setTitle(e.target.value)} required fullWidth
            slotProps={{ htmlInput: { maxLength: 200 } }} />
          <TextField label="Instructions for staff" value={instructions} onChange={(e) => setInstructions(e.target.value)}
            fullWidth multiline minRows={3} slotProps={{ htmlInput: { maxLength: 5000 } }} />
          <Box>
            <Typography variant="body2" color="text.secondary">Who must declare (none ticked means all serving staff)</Typography>
            <FormGroup row>
              {CATEGORIES.map((c) => (
                <FormControlLabel key={c.value} label={c.label} disabled={audienceLocked}
                  control={<Checkbox checked={categories.includes(c.value)} onChange={(e) => toggle(c.value, e.target.checked)} />} />
              ))}
            </FormGroup>
          </Box>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Opens on" type="date" value={opensOn} onChange={(e) => setOpensOn(e.target.value)} required fullWidth
              slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Deadline" type="date" value={deadline} onChange={(e) => setDeadline(e.target.value)} required fullWidth
              slotProps={{ inputLabel: { shrink: true } }} error={deadline !== '' && deadline < opensOn} />
          </Stack>
          <TextField label="Declare gifts worth more than (₦)" type="number" value={threshold}
            onChange={(e) => setThreshold(e.target.value)} fullWidth slotProps={{ htmlInput: { min: 0 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!valid || saving} onClick={save}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

type Filter = 'ALL' | 'NOT_SUBMITTED' | 'LATE' | 'TO_REVIEW' | 'FOLLOW_UP';

export function ComplianceDialog({ periodId, onClose }: { periodId: number; onClose: () => void }) {
  const [data, setData] = useState<Compliance | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<Filter>('ALL');
  const [search, setSearch] = useState('');
  const [opened, setOpened] = useState<number | null>(null);

  const load = useCallback(() => {
    httpClient.get<Compliance>(`/api/declarations/periods/${periodId}/compliance`).then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the compliance list.')));
  }, [periodId]);

  useEffect(load, [load]);

  const rows = useMemo(() => {
    const q = search.trim().toLowerCase();
    return (data?.rows ?? []).filter((r: ComplianceRow) => {
      if (filter === 'NOT_SUBMITTED' && r.status !== 'NOT_SUBMITTED') return false;
      if (filter === 'LATE' && r.status !== 'LATE') return false;
      if (filter === 'TO_REVIEW' && r.reviewStatus !== 'PENDING') return false;
      if (filter === 'FOLLOW_UP' && r.reviewStatus !== 'FOLLOW_UP') return false;
      return !q || r.staffName.toLowerCase().includes(q) || r.staffNumber.toLowerCase().includes(q)
        || (r.unitName ?? '').toLowerCase().includes(q);
    });
  }, [data, filter, search]);

  const c = data?.period.counts;

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="lg">
      <DialogTitle>{data?.period.title ?? 'Compliance'}</DialogTitle>
      <DialogContent dividers>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {!data && !error && <LoadingState />}
        {data && c && (
          <>
            <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: 'wrap', rowGap: 1 }}>
              <Chip label={`${c.audience} staff`} />
              <Chip color="success" label={`${c.submitted} on time`} />
              <Chip color="warning" label={`${c.late} late`} />
              <Chip color="error" label={`${c.notSubmitted} not submitted`} />
              <Chip variant="outlined" label={`${c.reviewed} reviewed`} />
              <Chip variant="outlined" color="error" label={`${c.followUp} follow-up`} />
            </Stack>
            <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} sx={{ mb: 2 }} alignItems={{ md: 'center' }}>
              <ToggleButtonGroup size="small" exclusive value={filter} onChange={(_, v) => v && setFilter(v)}>
                <ToggleButton value="ALL">All</ToggleButton>
                <ToggleButton value="NOT_SUBMITTED">Not submitted</ToggleButton>
                <ToggleButton value="LATE">Late</ToggleButton>
                <ToggleButton value="TO_REVIEW">To review</ToggleButton>
                <ToggleButton value="FOLLOW_UP">Follow-up</ToggleButton>
              </ToggleButtonGroup>
              <TextField size="small" label="Search staff" value={search} onChange={(e) => setSearch(e.target.value)} />
              <Button startIcon={<DownloadIcon />} onClick={() => downloadComplianceCsv(data.period).catch((e) =>
                setError(errorMessage(e, 'Could not download the list.')))}>
                Export CSV
              </Button>
            </Stack>
            <Box sx={{ overflowX: 'auto' }}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Staff</TableCell>
                    <TableCell>Unit</TableCell>
                    <TableCell>Status</TableCell>
                    <TableCell>Submitted</TableCell>
                    <TableCell>Review</TableCell>
                    <TableCell />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {rows.map((r) => (
                    <TableRow key={r.staffProfileId}>
                      <TableCell>
                        <Typography variant="body2" fontWeight={600}>{r.staffName}</Typography>
                        <Typography variant="caption" color="text.secondary">{r.staffNumber}</Typography>
                      </TableCell>
                      <TableCell>{r.unitName ?? '—'}</TableCell>
                      <TableCell>
                        <Chip size="small" label={COMPLIANCE_LABEL[r.status]}
                          color={r.status === 'SUBMITTED' ? 'success' : r.status === 'LATE' ? 'warning' : 'error'} />
                        {r.status === 'NOT_SUBMITTED' && r.draftStarted && (
                          <Typography variant="caption" color="text.secondary" display="block">Draft started</Typography>
                        )}
                      </TableCell>
                      <TableCell>
                        {r.submittedAt ? `${formatDate(r.submittedAt)}${r.version && r.version > 1 ? ` (v${r.version})` : ''}` : '—'}
                      </TableCell>
                      <TableCell>
                        {r.reviewStatus ? (
                          <Tooltip title={r.reviewNote ?? ''}>
                            <Chip size="small" variant="outlined" label={REVIEW_LABEL[r.reviewStatus]}
                              color={r.reviewStatus === 'FOLLOW_UP' ? 'error' : r.reviewStatus === 'REVIEWED' ? 'success' : 'default'} />
                          </Tooltip>
                        ) : '—'}
                      </TableCell>
                      <TableCell align="right">
                        {r.declarationId && <Button size="small" onClick={() => setOpened(r.declarationId)}>Open</Button>}
                      </TableCell>
                    </TableRow>
                  ))}
                  {rows.length === 0 && (
                    <TableRow><TableCell colSpan={6}><Typography variant="body2" color="text.secondary">No staff match.</Typography></TableCell></TableRow>
                  )}
                </TableBody>
              </Table>
            </Box>
          </>
        )}
      </DialogContent>
      <DialogActions><Button onClick={onClose}>Close</Button></DialogActions>
      {opened !== null && <DeclarationReviewDialog declarationId={opened} onClose={() => setOpened(null)} onChanged={load} />}
    </Dialog>
  );
}

export function DeclarationReviewDialog({ declarationId, onClose, onChanged }: {
  declarationId: number;
  onClose: () => void;
  onChanged: () => void;
}) {
  const [id, setId] = useState(declarationId);
  const [data, setData] = useState<DeclarationView | null>(null);
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    setData(null);
    httpClient.get<DeclarationView>(`/api/declarations/${id}`).then((r) => { setData(r.data); setNote(r.data.reviewNote ?? ''); })
      .catch((e) => setError(errorMessage(e, 'Could not open the declaration.')));
  }, [id]);

  async function decide(action: 'review' | 'flag') {
    setBusy(true);
    setError(null);
    try {
      const r = await httpClient.post<DeclarationView>(`/api/declarations/${id}/${action}`, { note: note.trim() || null });
      setData(r.data);
      onChanged();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the review.'));
    } finally {
      setBusy(false);
    }
  }

  const current = data?.status === 'SUBMITTED';

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="lg">
      <DialogTitle>
        {data ? `${data.staffName} (${data.staffNumber})` : 'Declaration'}
        {data && (
          <Typography variant="body2" color="text.secondary">
            {data.periodTitle} · version {data.version} · submitted {formatDate(data.submittedAt)}{data.late ? ' (late)' : ''}
            {data.unitName ? ` · ${data.unitName}` : ''}
          </Typography>
        )}
      </DialogTitle>
      <DialogContent dividers>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {!data && !error && <LoadingState />}
        {data && (
          <>
            <Alert severity="info" sx={{ mb: 2 }}>Confidential. Your opening of this declaration has been recorded in the audit log.</Alert>
            {data.versions.length > 1 && (
              <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: 'wrap', rowGap: 1 }} alignItems="center">
                <Typography variant="body2">Versions:</Typography>
                {data.versions.map((v) => (
                  <Chip key={v.id} size="small" label={`v${v.version}, ${formatDate(v.submittedAt)}`}
                    color={v.id === data.id ? 'primary' : 'default'} onClick={() => setId(v.id)} />
                ))}
              </Stack>
            )}
            {!current && <Alert severity="warning" sx={{ mb: 2 }}>This is an earlier version, replaced by a later amendment.</Alert>}
            <DeclarationContentView content={data.content} giftThreshold={data.giftThreshold} />
            {current && (
              <Box sx={{ mt: 3 }}>
                <Typography variant="subtitle1" fontWeight={600}>
                  Review: {REVIEW_LABEL[data.reviewStatus]}
                  {data.reviewedBy && (
                    <Typography component="span" variant="caption" color="text.secondary">
                      {' '}by {data.reviewedBy}, {formatDate(data.reviewedAt)}
                    </Typography>
                  )}
                </Typography>
                <TextField label="Review note (required to flag for follow-up)" value={note} onChange={(e) => setNote(e.target.value)}
                  fullWidth multiline minRows={2} sx={{ mt: 1 }} slotProps={{ htmlInput: { maxLength: 1000 } }} />
              </Box>
            )}
            {data.giftThreshold != null && (
              <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>
                Gift threshold for this period: {formatMoney(data.giftThreshold)}
              </Typography>
            )}
          </>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        {current && (
          <>
            <Button color="error" disabled={busy || !note.trim()} onClick={() => decide('flag')}>Flag for follow-up</Button>
            <Button variant="contained" disabled={busy} onClick={() => decide('review')}>Mark reviewed</Button>
          </>
        )}
      </DialogActions>
    </Dialog>
  );
}
