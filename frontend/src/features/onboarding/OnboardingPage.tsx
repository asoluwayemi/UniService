import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton, LinearProgress,
  MenuItem, Paper, Stack, Switch, Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField,
  Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/Delete';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { ChecklistTasks, CompleteDialog, WelcomePack } from './OnboardingParts';
import { OnboardingTasksPage } from './OnboardingTasksPage';
import {
  CATEGORY_LABEL, CHECKLIST_STATUS, EMPLOYMENT_LABEL, OWNER_TYPES, dueText, errorMessage, formatDate, today,
  type ChecklistDetail, type ChecklistSummary, type EmploymentType, type OnboardingTask, type OwnerType,
  type StaffCategory, type StaffOption, type Template, type TemplateTask, type UnitOption,
} from './types';

type TabKey = 'progress' | 'tasks' | 'templates';

/** HR: progress across all new hires, HR's own onboarding tasks, and the templates checklists are made from. */
export function OnboardingPage() {
  const [tab, setTab] = useState<TabKey>('progress');
  const [rows, setRows] = useState<ChecklistSummary[] | null>(null);
  const [templates, setTemplates] = useState<Template[] | null>(null);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [openId, setOpenId] = useState<number | null>(null);
  const [starting, setStarting] = useState(false);
  const [editing, setEditing] = useState<Template | 'new' | null>(null);
  const [showClosed, setShowClosed] = useState(false);

  const load = useCallback(() => {
    Promise.all([
      httpClient.get<ChecklistSummary[]>('/api/onboarding/admin/checklists'),
      httpClient.get<Template[]>('/api/onboarding/admin/templates'),
      httpClient.get<UnitOption[]>('/api/onboarding/admin/units'),
    ]).then(([c, t, u]) => { setRows(c.data); setTemplates(t.data); setUnits(u.data); })
      .catch((e) => setError(errorMessage(e, 'Could not load onboarding.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function done(message: string) {
    setError(null);
    setNotice(message);
    load();
  }

  const running = rows?.filter((r) => r.status === 'IN_PROGRESS') ?? [];
  const shown = showClosed ? rows ?? [] : running;
  const overdue = running.reduce((n, r) => n + r.overdueTasks, 0);

  return (
    <Box>
      <PageHeader title="Onboarding" subtitle="Checklists for new staff, made from templates of tasks for HR, units, departments and the new hire"
        actions={<Button variant="contained" onClick={() => setStarting(true)}>Start onboarding</Button>} />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {rows === null && !error && <LoadingState />}

      {rows && templates && (
        <>
          <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }}>
            <Tab value="progress" label={`New hires (${running.length} in progress${overdue ? `, ${overdue} overdue tasks` : ''})`} />
            <Tab value="tasks" label="HR tasks" />
            <Tab value="templates" label={`Templates (${templates.length})`} />
          </Tabs>

          {tab === 'progress' && (
            <>
              <FormControlLabel sx={{ mb: 1 }} control={<Switch checked={showClosed} onChange={(e) => setShowClosed(e.target.checked)} />}
                label="Show completed and cancelled" />
              {shown.length === 0 && <EmptyState bare title="No onboarding in progress" description="Checklists start when a candidate is hired, or with Start onboarding." />}
              {shown.length > 0 && (
                <TableContainer component={Paper}>
                  <Table size="small" aria-label="Onboarding progress">
                    <TableHead>
                      <TableRow>
                        <TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Template</TableCell>
                        <TableCell>Resumed</TableCell><TableCell>Progress</TableCell><TableCell>Status</TableCell><TableCell />
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {shown.map((r) => (
                        <TableRow key={r.id} hover>
                          <TableCell>{r.staffName}<Typography variant="caption" display="block" color="text.secondary">{r.staffNumber}</Typography></TableCell>
                          <TableCell>{r.orgUnitName ?? '—'}</TableCell>
                          <TableCell>{r.templateName ?? '—'}</TableCell>
                          <TableCell>{formatDate(r.startDate)}</TableCell>
                          <TableCell sx={{ minWidth: 160 }}>
                            {r.doneTasks} / {r.totalTasks}
                            {r.overdueTasks > 0 && <Chip size="small" color="error" label={`${r.overdueTasks} overdue`} sx={{ ml: 1 }} />}
                            <LinearProgress variant="determinate" value={r.totalTasks ? (r.doneTasks / r.totalTasks) * 100 : 0} sx={{ mt: 0.5 }} />
                          </TableCell>
                          <TableCell><Chip size="small" label={CHECKLIST_STATUS[r.status].label} color={CHECKLIST_STATUS[r.status].color} /></TableCell>
                          <TableCell align="right"><Button size="small" onClick={() => setOpenId(r.id)}>Open</Button></TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TableContainer>
              )}
            </>
          )}

          {tab === 'tasks' && <OnboardingTasksPage endpoint="/api/onboarding/admin/tasks" embedded />}

          {tab === 'templates' && (
            <Stack spacing={2}>
              <Box><Button variant="outlined" onClick={() => setEditing('new')}>New template</Button></Box>
              {templates.map((t) => (
                <Paper key={t.id} sx={{ p: 2 }}>
                  <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap">
                    <Typography variant="subtitle1">{t.name}</Typography>
                    {!t.active && <Chip size="small" label="Inactive" />}
                    <Chip size="small" variant="outlined" label={t.staffCategory ? CATEGORY_LABEL[t.staffCategory] : 'Any category'} />
                    <Chip size="small" variant="outlined" label={t.employmentType ? EMPLOYMENT_LABEL[t.employmentType] : 'Any employment type'} />
                    <Box sx={{ flexGrow: 1 }} />
                    <Button size="small" onClick={() => setEditing(t)}>Edit</Button>
                  </Stack>
                  <Typography variant="body2" color="text.secondary">
                    {t.tasks.length} tasks · {t.pack.length} welcome pack items · used {t.timesUsed} times
                  </Typography>
                </Paper>
              ))}
            </Stack>
          )}
        </>
      )}

      {openId !== null && <ChecklistDialog id={openId} units={units} onClose={() => { setOpenId(null); load(); }} onError={setError} />}
      {starting && templates && <StartDialog templates={templates} onClose={() => setStarting(false)}
        onDone={(c) => { setStarting(false); done(`Onboarding started for ${c.summary.staffName}.`); setOpenId(c.summary.id); }} />}
      {editing && <TemplateDialog template={editing === 'new' ? null : editing} units={units} onClose={() => { setEditing(null); load(); }}
        onSaved={(m) => done(m)} />}
    </Box>
  );
}

function ChecklistDialog({ id, units, onClose, onError }: {
  id: number; units: UnitOption[]; onClose: () => void; onError: (m: string) => void;
}) {
  const [detail, setDetail] = useState<ChecklistDetail | null>(null);
  const [ticking, setTicking] = useState<OnboardingTask | null>(null);
  const [adding, setAdding] = useState(false);
  const [task, setTask] = useState({ title: '', ownerType: 'HR' as OwnerType, ownerUnitId: '' as number | '', dueDate: '' });

  const load = useCallback(() => {
    httpClient.get<ChecklistDetail>(`/api/onboarding/admin/checklists/${id}`).then((r) => setDetail(r.data))
      .catch((e) => onError(errorMessage(e, 'Could not load the checklist.')));
  }, [id, onError]);

  useEffect(() => { load(); }, [load]);

  async function act(run: () => Promise<{ data: ChecklistDetail } | unknown>, fallback: string) {
    try {
      await run();
      load();
    } catch (e) {
      onError(errorMessage(e, fallback));
    }
  }

  async function addTask() {
    await act(() => httpClient.post(`/api/onboarding/admin/checklists/${id}/tasks`, {
      title: task.title, ownerType: task.ownerType, ownerUnitId: task.ownerUnitId || null, dueDate: task.dueDate || null,
    }), 'Could not add the task.');
    setAdding(false);
    setTask({ title: '', ownerType: 'HR', ownerUnitId: '', dueDate: '' });
  }

  const s = detail?.summary;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{s ? `${s.staffName} (${s.staffNumber})` : 'Checklist'}</DialogTitle>
      <DialogContent>
        {!detail && <LoadingState />}
        {detail && s && (
          <Stack spacing={2}>
            <Typography variant="body2" color="text.secondary">
              {s.templateName ?? 'No template'} · resumed {formatDate(s.startDate)} · {s.doneTasks} of {s.totalTasks} done
              {' · '}{CHECKLIST_STATUS[s.status].label}
            </Typography>
            <Paper variant="outlined">
              <ChecklistTasks tasks={detail.tasks} onTick={setTicking}
                onReopen={(t) => act(() => httpClient.post(`/api/onboarding/tasks/${t.id}/reopen`), 'Could not reopen the task.')} />
            </Paper>
            {adding && (
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
                <TextField label="Task" size="small" value={task.title} onChange={(e) => setTask({ ...task, title: e.target.value })} sx={{ flex: 2 }} />
                <TextField select label="Done by" size="small" value={task.ownerType} sx={{ flex: 1, minWidth: 160 }}
                  onChange={(e) => setTask({ ...task, ownerType: e.target.value as OwnerType })}>
                  {OWNER_TYPES.map((o) => <MenuItem key={o.value} value={o.value}>{o.label}</MenuItem>)}
                </TextField>
                {task.ownerType === 'UNIT' && (
                  <TextField select label="Unit" size="small" value={task.ownerUnitId} sx={{ flex: 1, minWidth: 140 }}
                    onChange={(e) => setTask({ ...task, ownerUnitId: Number(e.target.value) })}>
                    {units.map((u) => <MenuItem key={u.id} value={u.id}>{u.name}</MenuItem>)}
                  </TextField>
                )}
                <TextField type="date" label="Due" size="small" value={task.dueDate} InputLabelProps={{ shrink: true }}
                  onChange={(e) => setTask({ ...task, dueDate: e.target.value })} />
                <Button onClick={addTask} disabled={!task.title.trim()}>Add</Button>
              </Stack>
            )}
            <WelcomePack items={detail.pack} onError={onError} />
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        {s?.status !== 'CANCELLED' && !adding && <Button onClick={() => setAdding(true)}>Add a task</Button>}
        {s?.status === 'IN_PROGRESS' && <Button color="error"
          onClick={() => act(() => httpClient.post(`/api/onboarding/admin/checklists/${id}/cancel`), 'Could not cancel.')}>Cancel onboarding</Button>}
        <Box sx={{ flexGrow: 1 }} />
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
      <CompleteDialog task={ticking} onClose={() => setTicking(null)} onDone={() => { setTicking(null); load(); }} />
    </Dialog>
  );
}

function StartDialog({ templates, onClose, onDone }: {
  templates: Template[]; onClose: () => void; onDone: (c: ChecklistDetail) => void;
}) {
  const [staff, setStaff] = useState<StaffOption[] | null>(null);
  const [staffId, setStaffId] = useState<number | ''>('');
  const [templateId, setTemplateId] = useState<number | ''>('');
  const [startDate, setStartDate] = useState(today());
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<StaffOption[]>('/api/onboarding/admin/staff').then((r) => setStaff(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the staff list.')));
  }, []);

  async function submit() {
    try {
      const res = await httpClient.post<ChecklistDetail>('/api/onboarding/admin/checklists', {
        staffProfileId: staffId, templateId: templateId || null, startDate,
      });
      onDone(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not start onboarding.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Start onboarding</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField select label="Staff member" value={staffId} onChange={(e) => {
            const id = Number(e.target.value);
            setStaffId(id);
            const hired = staff?.find((s) => s.id === id)?.dateOfHire;
            if (hired) setStartDate(hired);
          }}>
            {(staff ?? []).map((s) => (
              <MenuItem key={s.id} value={s.id} disabled={s.hasActiveChecklist}>
                {s.staffName} ({s.staffNumber}){s.hasActiveChecklist ? ' · onboarding in progress' : ''}
              </MenuItem>
            ))}
          </TextField>
          <TextField select label="Template" value={templateId} onChange={(e) => setTemplateId(e.target.value === '' ? '' : Number(e.target.value))}
            helperText="Leave on 'Best match' to pick by staff category and employment type.">
            <MenuItem value="">Best match</MenuItem>
            {templates.filter((t) => t.active).map((t) => <MenuItem key={t.id} value={t.id}>{t.name}</MenuItem>)}
          </TextField>
          <TextField type="date" label="Resumption date" value={startDate} onChange={(e) => setStartDate(e.target.value)}
            InputLabelProps={{ shrink: true }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={staffId === '' || !startDate}>Start</Button>
      </DialogActions>
    </Dialog>
  );
}

const BLANK_TASK: TemplateTask = { title: '', description: null, ownerType: 'HR', ownerUnitId: null, dueOffsetDays: 0 };

function TemplateDialog({ template, units, onClose, onSaved }: {
  template: Template | null; units: UnitOption[]; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [current, setCurrent] = useState<Template | null>(template);
  const [name, setName] = useState(template?.name ?? '');
  const [description, setDescription] = useState(template?.description ?? '');
  const [category, setCategory] = useState<StaffCategory | ''>(template?.staffCategory ?? '');
  const [employment, setEmployment] = useState<EmploymentType | ''>(template?.employmentType ?? '');
  const [welcome, setWelcome] = useState(template?.welcomeMessage ?? '');
  const [active, setActive] = useState(template?.active ?? true);
  const [tasks, setTasks] = useState<TemplateTask[]>(template?.tasks.length ? template.tasks : [{ ...BLANK_TASK }]);
  const [link, setLink] = useState({ title: '', url: '' });
  const [docTitle, setDocTitle] = useState('');
  const [error, setError] = useState<string | null>(null);

  function setTaskAt(i: number, patch: Partial<TemplateTask>) {
    setTasks(tasks.map((t, j) => (j === i ? { ...t, ...patch } : t)));
  }

  async function save() {
    const body = {
      name, description: description || null, staffCategory: category || null, employmentType: employment || null,
      welcomeMessage: welcome || null, active,
      tasks: tasks.map((t) => ({ title: t.title, description: t.description || null, ownerType: t.ownerType,
        ownerUnitId: t.ownerType === 'UNIT' ? t.ownerUnitId : null, dueOffsetDays: t.dueOffsetDays })),
    };
    try {
      const res = current
        ? await httpClient.put<Template>(`/api/onboarding/admin/templates/${current.id}`, body)
        : await httpClient.post<Template>('/api/onboarding/admin/templates', body);
      setCurrent(res.data);
      setError(null);
      onSaved(`Template "${res.data.name}" saved.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the template.'));
    }
  }

  async function pack(run: () => Promise<{ data: Template }>, fallback: string) {
    try {
      setCurrent((await run()).data);
      setError(null);
    } catch (e) {
      setError(errorMessage(e, fallback));
    }
  }

  async function remove() {
    if (!current) return;
    try {
      await httpClient.delete(`/api/onboarding/admin/templates/${current.id}`);
      onSaved(`Template "${current.name}" deleted.`);
      onClose();
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the template.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{current ? `Template: ${current.name}` : 'New onboarding template'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField label="Name" value={name} onChange={(e) => setName(e.target.value)} required inputProps={{ maxLength: 150 }} />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Staff category" value={category} onChange={(e) => setCategory(e.target.value as StaffCategory | '')} fullWidth>
              <MenuItem value="">Any</MenuItem>
              {(Object.keys(CATEGORY_LABEL) as StaffCategory[]).map((c) => <MenuItem key={c} value={c}>{CATEGORY_LABEL[c]}</MenuItem>)}
            </TextField>
            <TextField select label="Employment type" value={employment} onChange={(e) => setEmployment(e.target.value as EmploymentType | '')} fullWidth>
              <MenuItem value="">Any</MenuItem>
              {(Object.keys(EMPLOYMENT_LABEL) as EmploymentType[]).map((c) => <MenuItem key={c} value={c}>{EMPLOYMENT_LABEL[c]}</MenuItem>)}
            </TextField>
            <FormControlLabel control={<Switch checked={active} onChange={(e) => setActive(e.target.checked)} />} label="Active" />
          </Stack>
          <TextField label="Description" value={description} onChange={(e) => setDescription(e.target.value)} multiline />
          <TextField label="Welcome message for the new hire" value={welcome} onChange={(e) => setWelcome(e.target.value)} multiline minRows={2} />

          <Typography variant="subtitle1">Tasks</Typography>
          {tasks.map((t, i) => (
            <Stack key={i} direction={{ xs: 'column', md: 'row' }} spacing={1} alignItems={{ md: 'center' }}>
              <TextField label={`Task ${i + 1}`} size="small" value={t.title} onChange={(e) => setTaskAt(i, { title: e.target.value })} sx={{ flex: 2 }} />
              <TextField select label="Done by" size="small" value={t.ownerType} sx={{ flex: 1, minWidth: 170 }}
                onChange={(e) => setTaskAt(i, { ownerType: e.target.value as OwnerType })}>
                {OWNER_TYPES.map((o) => <MenuItem key={o.value} value={o.value}>{o.label}</MenuItem>)}
              </TextField>
              {t.ownerType === 'UNIT' && (
                <TextField select label="Unit" size="small" value={t.ownerUnitId ?? ''} sx={{ flex: 1, minWidth: 140 }}
                  onChange={(e) => setTaskAt(i, { ownerUnitId: Number(e.target.value) })}>
                  {units.map((u) => <MenuItem key={u.id} value={u.id}>{u.name}</MenuItem>)}
                </TextField>
              )}
              <TextField label="Due (days after resumption)" size="small" type="number" value={t.dueOffsetDays} sx={{ width: 190 }}
                helperText={dueText(t.dueOffsetDays)} onChange={(e) => setTaskAt(i, { dueOffsetDays: Number(e.target.value) || 0 })} />
              <IconButton aria-label={`Remove task ${i + 1}`} disabled={tasks.length === 1}
                onClick={() => setTasks(tasks.filter((_, j) => j !== i))}><DeleteIcon fontSize="small" /></IconButton>
            </Stack>
          ))}
          <Box><Button size="small" onClick={() => setTasks([...tasks, { ...BLANK_TASK }])}>Add a task</Button></Box>

          <Typography variant="subtitle1">Welcome pack</Typography>
          {!current && <Typography variant="body2" color="text.secondary">Save the template first, then attach documents and links.</Typography>}
          {current && (
            <>
              {current.pack.map((p) => (
                <Stack key={p.id} direction="row" spacing={1} alignItems="center">
                  <Typography sx={{ flexGrow: 1 }}>{p.title}{p.url ? ` (${p.url})` : p.fileName ? ` (${p.fileName})` : ''}</Typography>
                  <IconButton aria-label={`Remove ${p.title}`} onClick={() => pack(
                    () => httpClient.delete<Template>(`/api/onboarding/admin/templates/${current.id}/pack/${p.id}`), 'Could not remove it.')}>
                    <DeleteIcon fontSize="small" />
                  </IconButton>
                </Stack>
              ))}
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
                <TextField label="Link title" size="small" value={link.title} onChange={(e) => setLink({ ...link, title: e.target.value })} />
                <TextField label="https://..." size="small" value={link.url} onChange={(e) => setLink({ ...link, url: e.target.value })} sx={{ flex: 1 }} />
                <Button disabled={!link.title.trim() || !link.url.trim()} onClick={async () => {
                  await pack(() => httpClient.post<Template>(`/api/onboarding/admin/templates/${current.id}/links`, link), 'Could not add the link.');
                  setLink({ title: '', url: '' });
                }}>Add link</Button>
              </Stack>
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
                <TextField label="Document title (optional)" size="small" value={docTitle} onChange={(e) => setDocTitle(e.target.value)} />
                <Button component="label">
                  Attach a document
                  <input hidden type="file" aria-label="Attach a document" onChange={async (e) => {
                    const file = e.target.files?.[0];
                    if (!file) return;
                    const form = new FormData();
                    form.append('file', file);
                    if (docTitle.trim()) form.append('title', docTitle.trim());
                    await pack(() => httpClient.post<Template>(`/api/onboarding/admin/templates/${current.id}/documents`, form), 'Could not attach the document.');
                    setDocTitle('');
                    e.target.value = '';
                  }} />
                </Button>
              </Stack>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        {current && current.timesUsed === 0 && <Button color="error" onClick={remove}>Delete</Button>}
        <Box sx={{ flexGrow: 1 }} />
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={save} disabled={!name.trim() || tasks.some((t) => !t.title.trim())}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
