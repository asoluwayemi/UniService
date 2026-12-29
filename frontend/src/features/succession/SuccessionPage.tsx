import { useCallback, useEffect, useState, type ReactNode } from 'react';
import {
  Alert, Autocomplete, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle,
  FormControlLabel, IconButton, MenuItem, Stack, Switch, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs,
  TextField, Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  ACTION_STATUS, ACTION_TYPE, FLAG_LABEL, READINESS, RISK_COLOR, errorMessage, formatDate, humanize, staffLabel,
  type ActionStatus, type ActionType, type Criticality, type DevAction, type KeyPost, type Options, type Overview,
  type Pool, type Readiness, type Retirement, type RiskRow, type StaffRef, type StaffSummary, type Successor,
} from './types';

type TabKey = 'risks' | 'posts' | 'pools';

/** HR's succession desk: key posts at risk, key posts with their successors, and talent pools. */
export function SuccessionPage() {
  const [tab, setTab] = useState<TabKey>('risks');
  const [overview, setOverview] = useState<Overview | null>(null);
  const [options, setOptions] = useState<Options | null>(null);
  const [openPost, setOpenPost] = useState<number | null>(null);
  const [summaryOf, setSummaryOf] = useState<number | null>(null);
  const [version, setVersion] = useState(0);

  const loadOverview = useCallback(() => {
    httpClient.get<Overview>('/api/succession/overview').then((r) => setOverview(r.data)).catch(() => setOverview(null));
  }, []);
  useEffect(loadOverview, [loadOverview, version]);
  useEffect(() => {
    httpClient.get<Options>('/api/succession/options').then((r) => setOptions(r.data)).catch(() => setOptions(null));
  }, []);
  const changed = () => setVersion((v) => v + 1);

  return (
    <Box>
      <PageHeader title="Succession planning" subtitle="Key posts, who could take them over and how ready they are, and the talent pools being prepared for leadership." />
      {overview && (
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }}>
          <Stat label="Key posts" value={overview.keyPosts} />
          <Stat label="High risk" value={overview.highRisk} tone={overview.highRisk > 0 ? 'error.main' : undefined} />
          <Stat label={`Incumbent retiring within ${overview.windowMonths} months`} value={overview.retiringSoon} />
          <Stat label="No successor ready now" value={overview.withoutReadySuccessor} />
          <Stat label="Talent pool members" value={overview.poolMembers} />
        </Stack>
      )}
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab value="risks" label="Risk" />
        <Tab value="posts" label="Key posts" />
        <Tab value="pools" label="Talent pools" />
      </Tabs>
      {tab === 'risks' && <RiskPanel version={version} onOpen={setOpenPost} />}
      {tab === 'posts' && <KeyPostsPanel version={version} options={options} onOpen={setOpenPost} onChanged={changed} />}
      {tab === 'pools' && <PoolsPanel options={options} onSummary={setSummaryOf} onChanged={changed} />}
      {openPost !== null && (
        <KeyPostDialog id={openPost} options={options} onClose={() => setOpenPost(null)} onSummary={setSummaryOf} onChanged={changed} />
      )}
      {summaryOf !== null && <SummaryDialog staffProfileId={summaryOf} onClose={() => setSummaryOf(null)} />}
    </Box>
  );
}

function Stat({ label, value, tone }: { label: string; value: number; tone?: string }) {
  return (
    <Card variant="outlined" sx={{ flex: 1 }}>
      <CardContent>
        <Typography variant="h5" sx={{ color: tone }}>{value}</Typography>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
      </CardContent>
    </Card>
  );
}

function RiskChip({ level }: { level: 'HIGH' | 'MEDIUM' | 'LOW' }) {
  return <Chip size="small" color={RISK_COLOR[level]} label={`${humanize(level)} risk`} />;
}

function retirementText(r: Retirement | null): string {
  if (!r) return '—';
  return `${formatDate(r.date)} (${r.monthsLeft} months)`;
}

// ---- risk ----

function RiskPanel({ version, onOpen }: { version: number; onOpen: (id: number) => void }) {
  const [rows, setRows] = useState<RiskRow[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    httpClient.get<RiskRow[]>('/api/succession/risks').then((r) => setRows(r.data))
      .catch((e) => { setError(errorMessage(e, 'Could not load the risk view.')); setRows([]); });
  }, [version]);

  if (rows === null) return <LoadingState />;
  if (error) return <Alert severity="error">{error}</Alert>;
  if (rows.length === 0) {
    return <EmptyState title="No key post at risk" description="Every active key post has an incumbent who is not retiring soon and a successor ready now." />;
  }
  return (
    <Card variant="outlined">
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Key post</TableCell>
            <TableCell>Incumbent</TableCell>
            <TableCell>Retires</TableCell>
            <TableCell>Successors</TableCell>
            <TableCell>Why</TableCell>
            <TableCell>Risk</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((r) => (
            <TableRow key={r.keyPostId} hover sx={{ cursor: 'pointer' }} onClick={() => onOpen(r.keyPostId)}>
              <TableCell>
                {r.title}
                {r.orgUnitName && <Typography variant="body2" color="text.secondary">{r.orgUnitName}</Typography>}
              </TableCell>
              <TableCell>{r.incumbent?.name ?? 'Vacant'}</TableCell>
              <TableCell>{retirementText(r.incumbentRetirement)}</TableCell>
              <TableCell>{r.risk.readyNow} ready now of {r.risk.successorCount}</TableCell>
              <TableCell>{r.risk.flags.map((f) => FLAG_LABEL[f] ?? f).join('; ')}</TableCell>
              <TableCell><RiskChip level={r.risk.level} /></TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Card>
  );
}

// ---- key posts ----

function KeyPostsPanel({
  version, options, onOpen, onChanged,
}: { version: number; options: Options | null; onOpen: (id: number) => void; onChanged: () => void }) {
  const [posts, setPosts] = useState<KeyPost[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState<KeyPost | 'new' | null>(null);
  useEffect(() => {
    httpClient.get<KeyPost[]>('/api/succession/key-posts').then((r) => setPosts(r.data))
      .catch((e) => { setError(errorMessage(e, 'Could not load the key posts.')); setPosts([]); });
  }, [version]);

  return (
    <Box>
      <Stack direction="row" justifyContent="flex-end" sx={{ mb: 1 }}>
        <Button variant="contained" onClick={() => setEditing('new')}>Add key post</Button>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
      {posts === null ? <LoadingState /> : posts.length === 0 ? (
        <EmptyState title="No key posts yet" description="Mark the posts the university cannot leave empty, such as the Registrar, the Bursar, Deans and heads of department." />
      ) : (
        <Card variant="outlined">
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Key post</TableCell>
                <TableCell>Criticality</TableCell>
                <TableCell>Incumbent</TableCell>
                <TableCell>Successors</TableCell>
                <TableCell>Risk</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {posts.map((p) => (
                <TableRow key={p.id} hover sx={{ cursor: 'pointer' }} onClick={() => onOpen(p.id)}>
                  <TableCell>
                    {p.title}{!p.active && ' (inactive)'}
                    {p.orgUnitName && <Typography variant="body2" color="text.secondary">{p.orgUnitName}</Typography>}
                  </TableCell>
                  <TableCell>{humanize(p.criticality)}</TableCell>
                  <TableCell>{p.incumbent?.name ?? 'Vacant'}</TableCell>
                  <TableCell>
                    <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                      {p.successors.length === 0 ? '—' : p.successors.map((s) => (
                        <Chip key={s.id} size="small" color={READINESS[s.readiness].color} label={`${s.staff.name} · ${READINESS[s.readiness].label}`} />
                      ))}
                    </Stack>
                  </TableCell>
                  <TableCell>{p.active ? <RiskChip level={p.risk.level} /> : '—'}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      {editing && (
        <KeyPostForm post={editing === 'new' ? null : editing} options={options} onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); onChanged(); }} />
      )}
    </Box>
  );
}

function KeyPostForm({
  post, options, onClose, onSaved,
}: { post: KeyPost | null; options: Options | null; onClose: () => void; onSaved: (p: KeyPost) => void }) {
  const [title, setTitle] = useState(post?.title ?? '');
  const [orgUnitId, setOrgUnitId] = useState<number | ''>(post?.orgUnitId ?? '');
  const [establishmentPostId, setEstablishmentPostId] = useState<number | ''>(post?.establishmentPostId ?? '');
  const [incumbentId, setIncumbentId] = useState<number | null>(post?.incumbent?.id ?? null);
  const [criticality, setCriticality] = useState<Criticality>(post?.criticality ?? 'HIGH');
  const [active, setActive] = useState(post?.active ?? true);
  const [notes, setNotes] = useState(post?.notes ?? '');
  const [error, setError] = useState<string | null>(null);
  const staff = options?.staff ?? [];
  const incumbent = staff.find((s) => s.id === incumbentId) ?? post?.incumbent ?? null;

  async function save() {
    setError(null);
    const body = {
      title, orgUnitId: orgUnitId === '' ? null : orgUnitId, establishmentPostId: establishmentPostId === '' ? null : establishmentPostId,
      incumbentStaffId: incumbentId, criticality, active, notes,
    };
    try {
      const r = post
        ? await httpClient.put<KeyPost>(`/api/succession/key-posts/${post.id}`, body)
        : await httpClient.post<KeyPost>('/api/succession/key-posts', body);
      onSaved(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the key post.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{post ? `Edit ${post.title}` : 'Add key post'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Post title" value={title} onChange={(e) => setTitle(e.target.value)} required placeholder="e.g. Registrar, Dean of Science, HOD Chemistry" />
          <TextField select label="Unit it leads" value={orgUnitId} onChange={(e) => setOrgUnitId(e.target.value === '' ? '' : Number(e.target.value))}>
            <MenuItem value="">None</MenuItem>
            {(options?.orgUnits ?? []).map((u) => <MenuItem key={u.id} value={u.id}>{u.label}</MenuItem>)}
          </TextField>
          <TextField select label="Post on the establishment" value={establishmentPostId}
            onChange={(e) => setEstablishmentPostId(e.target.value === '' ? '' : Number(e.target.value))}>
            <MenuItem value="">None</MenuItem>
            {(options?.establishmentPosts ?? []).map((p) => <MenuItem key={p.id} value={p.id}>{p.label}</MenuItem>)}
          </TextField>
          <Autocomplete
            options={staff}
            value={incumbent}
            getOptionLabel={staffLabel}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            onChange={(_, v) => setIncumbentId(v?.id ?? null)}
            renderInput={(params) => <TextField {...params} label="Incumbent (leave empty if vacant)" />}
          />
          <TextField select label="Criticality" value={criticality} onChange={(e) => setCriticality(e.target.value as Criticality)}>
            <MenuItem value="HIGH">High</MenuItem>
            <MenuItem value="MEDIUM">Medium</MenuItem>
            <MenuItem value="LOW">Low</MenuItem>
          </TextField>
          <TextField label="Notes" value={notes} onChange={(e) => setNotes(e.target.value)} multiline minRows={2} />
          <FormControlLabel control={<Switch checked={active} onChange={(e) => setActive(e.target.checked)} />} label="Active key post" />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!title.trim()}>Save key post</Button>
      </DialogActions>
    </Dialog>
  );
}

function KeyPostDialog({
  id, options, onClose, onSummary, onChanged,
}: { id: number; options: Options | null; onClose: () => void; onSummary: (staffProfileId: number) => void; onChanged: () => void }) {
  const [post, setPost] = useState<KeyPost | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);
  const [nominating, setNominating] = useState(false);
  const [actionFor, setActionFor] = useState<{ successor: Successor; action: DevAction | null } | null>(null);

  const load = useCallback(() => {
    httpClient.get<KeyPost>(`/api/succession/key-posts/${id}`).then((r) => setPost(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the key post.')));
  }, [id]);
  useEffect(load, [load]);
  const reload = () => { load(); onChanged(); };

  async function run(fn: () => Promise<unknown>, fallback: string) {
    setError(null);
    try { await fn(); reload(); } catch (e) { setError(errorMessage(e, fallback)); }
  }

  async function removePost() {
    if (!post || !window.confirm(`Delete the key post "${post.title}" with its successors and their development actions?`)) return;
    try {
      await httpClient.delete(`/api/succession/key-posts/${post.id}`);
      onChanged();
      onClose();
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the key post.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>
        {post?.title ?? 'Key post'}
        {post?.orgUnitName && <Typography variant="body2" color="text.secondary">{post.orgUnitName}{post.establishmentLabel ? ` · ${post.establishmentLabel}` : ''}</Typography>}
      </DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {!post ? <LoadingState variant="detail" /> : (
          <Stack spacing={2}>
            <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" useFlexGap>
              {post.active ? <RiskChip level={post.risk.level} /> : <Chip size="small" label="Inactive" />}
              {post.risk.flags.map((f) => <Chip key={f} size="small" variant="outlined" label={FLAG_LABEL[f] ?? f} />)}
              <Chip size="small" variant="outlined" label={`${humanize(post.criticality)} criticality`} />
            </Stack>
            <Box>
              <Typography variant="subtitle2">Incumbent</Typography>
              {post.incumbent ? (
                <Typography variant="body2">
                  <StaffLink staff={post.incumbent} onSummary={onSummary} />
                  {post.incumbent.designation ? ` · ${post.incumbent.designation}` : ''}
                  {' · '}Retires: {post.incumbentRetirement ? `${retirementText(post.incumbentRetirement)}, ${post.incumbentRetirement.label}` : 'no statutory date'}
                </Typography>
              ) : <Typography variant="body2">Vacant</Typography>}
              {post.notes && <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>{post.notes}</Typography>}
            </Box>
            <Stack direction="row" justifyContent="space-between" alignItems="center">
              <Typography variant="subtitle2">Successors</Typography>
              <Button size="small" onClick={() => setNominating(true)}>Nominate successor</Button>
            </Stack>
            {post.successors.length === 0 && <Typography variant="body2" color="text.secondary">Nobody has been nominated yet.</Typography>}
            {post.successors.map((s) => (
              <Card key={s.id} variant="outlined">
                <CardContent>
                  <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} justifyContent="space-between" alignItems={{ sm: 'center' }}>
                    <Box>
                      <Typography variant="body1"><StaffLink staff={s.staff} onSummary={onSummary} /></Typography>
                      <Typography variant="body2" color="text.secondary">
                        {[s.staff.designation, s.staff.unitName, s.staff.gradeLevel ? `GL ${s.staff.gradeLevel}` : null].filter(Boolean).join(' · ')}
                      </Typography>
                    </Box>
                    <Stack direction="row" spacing={1} alignItems="center">
                      <TextField select size="small" label="Readiness" value={s.readiness} sx={{ minWidth: 180 }}
                        onChange={(e) => run(() => httpClient.put(`/api/succession/successors/${s.id}`,
                          { staffProfileId: s.staff.id, readiness: e.target.value, notes: s.notes }), 'Could not change the readiness.')}>
                        {(Object.keys(READINESS) as Readiness[]).map((r) => <MenuItem key={r} value={r}>{READINESS[r].label}</MenuItem>)}
                      </TextField>
                      <IconButton aria-label={`Remove ${s.staff.name}`} onClick={() => {
                        if (window.confirm(`Remove ${s.staff.name} as a successor, with their development actions?`)) {
                          run(() => httpClient.delete(`/api/succession/successors/${s.id}`), 'Could not remove the successor.');
                        }
                      }}><DeleteIcon fontSize="small" /></IconButton>
                    </Stack>
                  </Stack>
                  {s.notes && <Typography variant="body2" sx={{ mt: 1 }}>{s.notes}</Typography>}
                  <Box sx={{ mt: 1 }}>
                    {s.actions.map((a) => (
                      <Stack key={a.id} direction="row" spacing={1} alignItems="center" sx={{ py: 0.5 }}>
                        <Chip size="small" label={ACTION_TYPE[a.type]} />
                        <Typography variant="body2" sx={{ flex: 1, cursor: 'pointer' }} onClick={() => setActionFor({ successor: s, action: a })}>
                          {a.description}
                          {a.trainingProgramTitle ? ` (${a.trainingProgramTitle})` : ''}
                          {a.dueDate ? ` · due ${formatDate(a.dueDate)}` : ''}
                        </Typography>
                        <Chip size="small" variant="outlined" color={a.overdue ? 'error' : a.status === 'DONE' ? 'success' : 'default'}
                          label={a.overdue ? 'Overdue' : ACTION_STATUS[a.status]} />
                      </Stack>
                    ))}
                    <Button size="small" onClick={() => setActionFor({ successor: s, action: null })}>Add development action</Button>
                  </Box>
                </CardContent>
              </Card>
            ))}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        {post && <Button color="error" onClick={removePost}>Delete key post</Button>}
        <Box sx={{ flex: 1 }} />
        {post && <Button onClick={() => setEditing(true)}>Edit key post</Button>}
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
      {editing && post && (
        <KeyPostForm post={post} options={options} onClose={() => setEditing(false)} onSaved={() => { setEditing(false); reload(); }} />
      )}
      {nominating && post && (
        <NominateDialog post={post} options={options} onClose={() => setNominating(false)} onSaved={() => { setNominating(false); reload(); }} />
      )}
      {actionFor && (
        <ActionDialog successor={actionFor.successor} action={actionFor.action} options={options}
          onClose={() => setActionFor(null)} onSaved={() => { setActionFor(null); reload(); }} />
      )}
    </Dialog>
  );
}

function StaffLink({ staff, onSummary }: { staff: StaffRef; onSummary: (id: number) => void }) {
  return (
    <Box component="button" type="button" onClick={() => onSummary(staff.id)}
      sx={{ background: 'none', border: 0, p: 0, color: 'primary.main', cursor: 'pointer', font: 'inherit', textDecoration: 'underline' }}>
      {staff.name}
    </Box>
  );
}

function NominateDialog({
  post, options, onClose, onSaved,
}: { post: KeyPost; options: Options | null; onClose: () => void; onSaved: () => void }) {
  const [staffId, setStaffId] = useState<number | null>(null);
  const [readiness, setReadiness] = useState<Readiness>('ONE_TO_TWO_YEARS');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState<string | null>(null);
  const taken = new Set([post.incumbent?.id, ...post.successors.map((s) => s.staff.id)]);
  const staff = (options?.staff ?? []).filter((s) => !taken.has(s.id));

  async function save() {
    setError(null);
    try {
      await httpClient.post(`/api/succession/key-posts/${post.id}/successors`, { staffProfileId: staffId, readiness, notes });
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not nominate the successor.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Nominate a successor for {post.title}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Autocomplete
            options={staff}
            value={staff.find((s) => s.id === staffId) ?? null}
            getOptionLabel={staffLabel}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            onChange={(_, v) => setStaffId(v?.id ?? null)}
            renderInput={(params) => <TextField {...params} label="Staff member" required />}
          />
          <TextField select label="Readiness" value={readiness} onChange={(e) => setReadiness(e.target.value as Readiness)}>
            {(Object.keys(READINESS) as Readiness[]).map((r) => <MenuItem key={r} value={r}>{READINESS[r].label}</MenuItem>)}
          </TextField>
          <TextField label="Notes" value={notes} onChange={(e) => setNotes(e.target.value)} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={staffId === null}>Nominate</Button>
      </DialogActions>
    </Dialog>
  );
}

function ActionDialog({
  successor, action, options, onClose, onSaved,
}: { successor: Successor; action: DevAction | null; options: Options | null; onClose: () => void; onSaved: () => void }) {
  const [type, setType] = useState<ActionType>(action?.type ?? 'TRAINING');
  const [description, setDescription] = useState(action?.description ?? '');
  const [programId, setProgramId] = useState<number | ''>(action?.trainingProgramId ?? '');
  const [startDate, setStartDate] = useState(action?.startDate ?? '');
  const [dueDate, setDueDate] = useState(action?.dueDate ?? '');
  const [status, setStatus] = useState<ActionStatus>(action?.status ?? 'PLANNED');
  const [error, setError] = useState<string | null>(null);

  async function save() {
    setError(null);
    const body = {
      type, description, trainingProgramId: type === 'TRAINING' && programId !== '' ? programId : null,
      startDate: startDate || null, dueDate: dueDate || null, status,
    };
    try {
      if (action) await httpClient.put(`/api/succession/actions/${action.id}`, body);
      else await httpClient.post(`/api/succession/successors/${successor.id}/actions`, body);
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the development action.'));
    }
  }

  async function remove() {
    if (!action) return;
    try {
      await httpClient.delete(`/api/succession/actions/${action.id}`);
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the development action.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{action ? 'Edit development action' : 'Add development action'} · {successor.staff.name}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select label="Kind" value={type} onChange={(e) => setType(e.target.value as ActionType)}>
            {(Object.keys(ACTION_TYPE) as ActionType[]).map((t) => <MenuItem key={t} value={t}>{ACTION_TYPE[t]}</MenuItem>)}
          </TextField>
          <TextField label="What" value={description} onChange={(e) => setDescription(e.target.value)} required
            placeholder="e.g. Act as HOD during the HOD's sabbatical" />
          {type === 'TRAINING' && (
            <TextField select label="Training programme" value={programId}
              onChange={(e) => setProgramId(e.target.value === '' ? '' : Number(e.target.value))}
              helperText="Dates are taken from the programme when left empty">
              <MenuItem value="">None</MenuItem>
              {(options?.trainingPrograms ?? []).map((p) => <MenuItem key={p.id} value={p.id}>{p.label}</MenuItem>)}
            </TextField>
          )}
          <Stack direction="row" spacing={2}>
            <TextField label="Starts" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} fullWidth slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Due" type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} fullWidth slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <TextField select label="Status" value={status} onChange={(e) => setStatus(e.target.value as ActionStatus)}>
            {(Object.keys(ACTION_STATUS) as ActionStatus[]).map((s) => <MenuItem key={s} value={s}>{ACTION_STATUS[s]}</MenuItem>)}
          </TextField>
        </Stack>
      </DialogContent>
      <DialogActions>
        {action && <Button color="error" onClick={remove}>Delete</Button>}
        <Box sx={{ flex: 1 }} />
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!description.trim()}>Save action</Button>
      </DialogActions>
    </Dialog>
  );
}

// ---- talent pools ----

function PoolsPanel({
  options, onSummary, onChanged,
}: { options: Options | null; onSummary: (id: number) => void; onChanged: () => void }) {
  const [pools, setPools] = useState<Pool[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState<Pool | 'new' | null>(null);
  const [adding, setAdding] = useState<Pool | null>(null);

  const load = useCallback(() => {
    httpClient.get<Pool[]>('/api/succession/pools').then((r) => setPools(r.data))
      .catch((e) => { setError(errorMessage(e, 'Could not load the talent pools.')); setPools([]); });
  }, []);
  useEffect(load, [load]);
  const reload = () => { load(); onChanged(); };

  async function run(fn: () => Promise<unknown>, fallback: string) {
    setError(null);
    try { await fn(); reload(); } catch (e) { setError(errorMessage(e, fallback)); }
  }

  return (
    <Box>
      <Stack direction="row" justifyContent="flex-end" sx={{ mb: 1 }}>
        <Button variant="contained" onClick={() => setEditing('new')}>Add talent pool</Button>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
      {pools === null ? <LoadingState variant="cards" /> : pools.length === 0 ? (
        <EmptyState title="No talent pools yet" description='Group staff being prepared for leadership, for example "Future HODs".' />
      ) : (
        <Stack spacing={2}>
          {pools.map((p) => (
            <Card key={p.id} variant="outlined">
              <CardContent>
                <Stack direction="row" justifyContent="space-between" alignItems="center">
                  <Box>
                    <Typography variant="h6">{p.name}</Typography>
                    {p.description && <Typography variant="body2" color="text.secondary">{p.description}</Typography>}
                  </Box>
                  <Stack direction="row" spacing={1}>
                    <Button size="small" onClick={() => setAdding(p)}>Add member</Button>
                    <Button size="small" onClick={() => setEditing(p)}>Edit</Button>
                    <Button size="small" color="error" onClick={() => {
                      if (window.confirm(`Delete the talent pool "${p.name}"?`)) run(() => httpClient.delete(`/api/succession/pools/${p.id}`), 'Could not delete the pool.');
                    }}>Delete</Button>
                  </Stack>
                </Stack>
                {p.members.length === 0 ? (
                  <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>No members yet.</Typography>
                ) : (
                  <Table size="small" sx={{ mt: 1 }}>
                    <TableBody>
                      {p.members.map((m) => (
                        <TableRow key={m.id}>
                          <TableCell><StaffLink staff={m.staff} onSummary={onSummary} /></TableCell>
                          <TableCell>{[m.staff.designation, m.staff.unitName].filter(Boolean).join(' · ')}</TableCell>
                          <TableCell>{m.notes}</TableCell>
                          <TableCell>Added {formatDate(m.addedOn)}</TableCell>
                          <TableCell align="right">
                            <IconButton aria-label={`Remove ${m.staff.name}`} size="small"
                              onClick={() => run(() => httpClient.delete(`/api/succession/pool-members/${m.id}`), 'Could not remove the member.')}>
                              <DeleteIcon fontSize="small" />
                            </IconButton>
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                )}
              </CardContent>
            </Card>
          ))}
        </Stack>
      )}
      {editing && <PoolForm pool={editing === 'new' ? null : editing} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); reload(); }} />}
      {adding && <MemberForm pool={adding} options={options} onClose={() => setAdding(null)} onSaved={() => { setAdding(null); reload(); }} />}
    </Box>
  );
}

function PoolForm({ pool, onClose, onSaved }: { pool: Pool | null; onClose: () => void; onSaved: () => void }) {
  const [name, setName] = useState(pool?.name ?? '');
  const [description, setDescription] = useState(pool?.description ?? '');
  const [error, setError] = useState<string | null>(null);

  async function save() {
    setError(null);
    try {
      if (pool) await httpClient.put(`/api/succession/pools/${pool.id}`, { name, description });
      else await httpClient.post('/api/succession/pools', { name, description });
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the talent pool.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{pool ? `Edit ${pool.name}` : 'Add talent pool'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Name" value={name} onChange={(e) => setName(e.target.value)} required placeholder="e.g. Future HODs" />
          <TextField label="Description" value={description} onChange={(e) => setDescription(e.target.value)} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!name.trim()}>Save pool</Button>
      </DialogActions>
    </Dialog>
  );
}

function MemberForm({ pool, options, onClose, onSaved }: { pool: Pool; options: Options | null; onClose: () => void; onSaved: () => void }) {
  const [staffId, setStaffId] = useState<number | null>(null);
  const [notes, setNotes] = useState('');
  const [error, setError] = useState<string | null>(null);
  const inPool = new Set(pool.members.map((m) => m.staff.id));
  const staff = (options?.staff ?? []).filter((s) => !inPool.has(s.id));

  async function save() {
    setError(null);
    try {
      await httpClient.post(`/api/succession/pools/${pool.id}/members`, { staffProfileId: staffId, notes });
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not add the member.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Add to {pool.name}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Autocomplete
            options={staff}
            value={staff.find((s) => s.id === staffId) ?? null}
            getOptionLabel={staffLabel}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            onChange={(_, v) => setStaffId(v?.id ?? null)}
            renderInput={(params) => <TextField {...params} label="Staff member" required />}
          />
          <TextField label="Notes" value={notes} onChange={(e) => setNotes(e.target.value)} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={staffId === null}>Add member</Button>
      </DialogActions>
    </Dialog>
  );
}

// ---- a staff member's summary ----

function SummaryDialog({ staffProfileId, onClose }: { staffProfileId: number; onClose: () => void }) {
  const [summary, setSummary] = useState<StaffSummary | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    httpClient.get<StaffSummary>(`/api/succession/staff/${staffProfileId}/summary`).then((r) => setSummary(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the summary.')));
  }, [staffProfileId]);

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>
        {summary?.staff.name ?? 'Staff summary'}
        {summary && (
          <Typography variant="body2" color="text.secondary">
            {[summary.staff.staffNumber, summary.staff.designation, summary.staff.unitName, summary.staff.gradeLevel ? `GL ${summary.staff.gradeLevel}` : null].filter(Boolean).join(' · ')}
          </Typography>
        )}
      </DialogTitle>
      <DialogContent>
        {error && <Alert severity="error">{error}</Alert>}
        {!summary && !error && <LoadingState variant="detail" />}
        {summary && (
          <Stack spacing={2}>
            <Typography variant="body2">
              Retires: {summary.retirement ? `${formatDate(summary.retirement.date)} (${summary.retirement.label})` : 'no statutory date'}
              {summary.lastPromotionDate && ` · Last promoted ${formatDate(summary.lastPromotionDate)}`}
              {summary.promotionDueDate && ` · Promotion due ${formatDate(summary.promotionDueDate)}`}
            </Typography>
            <Section title="Appraisals" empty="No appraisals on record.">
              {summary.appraisals.map((a, i) => (
                <div key={i}>{a.year ?? '—'}: {a.overallGrading ? humanize(a.overallGrading) : humanize(a.status)}{a.promotability ? ` · ${humanize(a.promotability)} for promotion` : ''}</div>
              ))}
            </Section>
            <Section title="Training" empty="No training on record.">
              {summary.training.map((t, i) => (
                <div key={i}>{t.title} ({humanize(t.type)}), {formatDate(t.startDate)}: {humanize(t.status)}</div>
              ))}
            </Section>
            <Section title="Promotion applications" empty="No promotion applications.">
              {summary.promotions.map((p, i) => (
                <div key={i}>GL {p.currentGradeLevel} → GL {p.requestedGradeLevel}, eligible {formatDate(p.eligibilityDate)}: {humanize(p.status)}</div>
              ))}
            </Section>
            <Section title="Nominated for" empty="Not nominated for any key post.">
              {summary.nominations.map((n) => <div key={n.keyPostId}>{n.keyPostTitle}: {READINESS[n.readiness].label}</div>)}
            </Section>
            <Section title="Talent pools" empty="Not in any talent pool.">
              {summary.talentPools.map((p) => <div key={p}>{p}</div>)}
            </Section>
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}

function Section({ title, empty, children }: { title: string; empty: string; children: ReactNode[] }) {
  return (
    <Box>
      <Typography variant="subtitle2">{title}</Typography>
      <Typography variant="body2" component="div" color={children.length ? 'text.primary' : 'text.secondary'}>
        {children.length ? children : empty}
      </Typography>
    </Box>
  );
}
