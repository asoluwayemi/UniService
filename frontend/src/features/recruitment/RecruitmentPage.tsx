import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper, Stack,
  Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import type { OrgUnit } from '../organization/types';
import type { PostRow } from '../establishment/types';
import {
  errorMessage, type ApplicationStatus, type HireResult, type JobApplication, type OnboardingTask, type Vacancy,
} from './types';

const STATUS_COLORS: Record<string, 'default' | 'primary' | 'success' | 'warning' | 'error' | 'info'> = {
  DRAFT: 'default', OPEN: 'success', CLOSED: 'warning', FILLED: 'primary',
  APPLIED: 'default', SHORTLISTED: 'info', INTERVIEW_SCHEDULED: 'info', OFFERED: 'warning',
  OFFER_ACCEPTED: 'success', HIRED: 'primary', REJECTED: 'error', WITHDRAWN: 'default',
};

const EMPTY_VACANCY = {
  title: '', description: '', requirements: '', orgUnitId: '', category: 'ACADEMIC',
  employmentType: 'FULL_TIME', positions: 1, closingDate: '', establishmentPostId: '',
};

type ApplicationAction = 'interview' | 'feedback' | 'offer' | 'reject' | 'hire';

export function RecruitmentPage() {
  const [tab, setTab] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [vacancies, setVacancies] = useState<Vacancy[]>([]);
  const [orgUnits, setOrgUnits] = useState<OrgUnit[]>([]);
  const [selected, setSelected] = useState<Vacancy | null>(null);
  const [applications, setApplications] = useState<JobApplication[]>([]);
  const [tasks, setTasks] = useState<OnboardingTask[]>([]);

  const [vacancyDialog, setVacancyDialog] = useState<{ id: number | null } | null>(null);
  const [vacancyForm, setVacancyForm] = useState(EMPTY_VACANCY);
  const [unitPosts, setUnitPosts] = useState<PostRow[]>([]);

  const [actionDialog, setActionDialog] = useState<{ action: ApplicationAction; application: JobApplication } | null>(null);
  const [actionForm, setActionForm] = useState({ interviewAt: '', notes: '', rating: '3', offerDetails: '', reason: '', staffNumber: '', dateOfHire: '', designation: '' });

  const loadVacancies = useCallback(() => {
    httpClient.get<Vacancy[]>('/api/recruitment/vacancies').then((r) => setVacancies(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load vacancies.')));
  }, []);

  const loadTasks = useCallback(() => {
    httpClient.get<OnboardingTask[]>('/api/recruitment/onboarding/open').then((r) => setTasks(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load onboarding tasks.')));
  }, []);

  const loadApplications = useCallback((vacancyId: number) => {
    httpClient.get<JobApplication[]>(`/api/recruitment/vacancies/${vacancyId}/applications`).then((r) => setApplications(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load applications.')));
  }, []);

  useEffect(() => {
    loadVacancies();
    loadTasks();
    httpClient.get<OrgUnit[]>('/api/org/units').then((r) => setOrgUnits(r.data)).catch(() => {});
  }, [loadVacancies, loadTasks]);

  async function run(request: () => Promise<unknown>, success?: string) {
    setError(null);
    try {
      await request();
      if (success) setInfo(success);
      loadVacancies();
      if (selected) loadApplications(selected.id);
      return true;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return false;
    }
  }

  // Approved posts in the chosen unit, so a vacancy can be raised against one of them.
  useEffect(() => {
    const unitId = vacancyDialog ? vacancyForm.orgUnitId : '';
    if (!unitId) { setUnitPosts([]); return; }
    httpClient.get<PostRow[]>('/api/establishment/posts', { params: { orgUnitId: unitId } })
      .then((r) => setUnitPosts(Array.isArray(r.data) ? r.data : []))
      .catch(() => setUnitPosts([]));
  }, [vacancyDialog, vacancyForm.orgUnitId]);

  function openVacancyDialog(v: Vacancy | null) {
    setVacancyForm(v ? {
      title: v.title, description: v.description ?? '', requirements: v.requirements ?? '',
      orgUnitId: v.orgUnitId ? String(v.orgUnitId) : '', category: v.category, employmentType: v.employmentType,
      positions: v.positions, closingDate: v.closingDate ?? '',
      establishmentPostId: v.establishmentPostId ? String(v.establishmentPostId) : '',
    } : EMPTY_VACANCY);
    setVacancyDialog({ id: v?.id ?? null });
  }

  async function saveVacancy() {
    if (!vacancyDialog) return;
    const body = {
      ...vacancyForm,
      orgUnitId: vacancyForm.orgUnitId ? Number(vacancyForm.orgUnitId) : null,
      positions: Number(vacancyForm.positions),
      closingDate: vacancyForm.closingDate || null,
      establishmentPostId: vacancyForm.establishmentPostId ? Number(vacancyForm.establishmentPostId) : null,
    };
    const ok = await run(() => vacancyDialog.id
      ? httpClient.put(`/api/recruitment/vacancies/${vacancyDialog.id}`, body)
      : httpClient.post('/api/recruitment/vacancies', body), 'Vacancy saved.');
    if (ok) setVacancyDialog(null);
  }

  function openAction(action: ApplicationAction, application: JobApplication) {
    setActionForm({
      interviewAt: '', notes: application.interviewNotes ?? '', rating: String(application.rating ?? 3),
      offerDetails: '', reason: '', staffNumber: '', dateOfHire: '', designation: '',
    });
    setActionDialog({ action, application });
  }

  async function submitAction() {
    if (!actionDialog) return;
    const { action, application } = actionDialog;
    const base = `/api/recruitment/applications/${application.id}`;
    let ok = false;
    if (action === 'interview') {
      ok = await run(() => httpClient.post(`${base}/interview`, {
        interviewAt: new Date(actionForm.interviewAt).toISOString(), notes: actionForm.notes,
      }));
    } else if (action === 'feedback') {
      ok = await run(() => httpClient.post(`${base}/feedback`, { rating: Number(actionForm.rating), notes: actionForm.notes }));
    } else if (action === 'offer') {
      ok = await run(() => httpClient.post(`${base}/offer`, { offerDetails: actionForm.offerDetails }));
    } else if (action === 'reject') {
      ok = await run(() => httpClient.post(`${base}/reject`, { reason: actionForm.reason }));
    } else {
      ok = await run(async () => {
        const res = await httpClient.post<HireResult>(`${base}/hire`, {
          staffNumber: actionForm.staffNumber, dateOfHire: actionForm.dateOfHire, designation: actionForm.designation || null,
        });
        setInfo(`Hired. Login: ${res.data.username} / temporary password: ${res.data.temporaryPassword} (shown once, share securely).`);
        loadTasks();
      });
    }
    if (ok) setActionDialog(null);
  }

  function selectVacancy(v: Vacancy) {
    setSelected(v);
    loadApplications(v.id);
  }

  function nextActions(a: JobApplication): { label: string; onClick: () => void }[] {
    const base = `/api/recruitment/applications/${a.id}`;
    const items: { label: string; onClick: () => void }[] = [];
    const s: ApplicationStatus = a.status;
    if (s === 'APPLIED') items.push({ label: 'Shortlist', onClick: () => run(() => httpClient.post(`${base}/shortlist`)) });
    if (s === 'SHORTLISTED' || s === 'INTERVIEW_SCHEDULED') items.push({ label: s === 'SHORTLISTED' ? 'Schedule interview' : 'Reschedule', onClick: () => openAction('interview', a) });
    if (s === 'INTERVIEW_SCHEDULED') {
      items.push({ label: 'Record feedback', onClick: () => openAction('feedback', a) });
      items.push({ label: 'Make offer', onClick: () => openAction('offer', a) });
    }
    if (s === 'OFFERED') {
      items.push({ label: 'Offer accepted', onClick: () => run(() => httpClient.post(`${base}/offer-response`, { accepted: true })) });
      items.push({ label: 'Offer declined', onClick: () => run(() => httpClient.post(`${base}/offer-response`, { accepted: false })) });
    }
    if (s === 'OFFER_ACCEPTED') items.push({ label: 'Hire', onClick: () => openAction('hire', a) });
    if (s !== 'HIRED' && s !== 'REJECTED' && s !== 'WITHDRAWN') items.push({ label: 'Reject', onClick: () => openAction('reject', a) });
    return items;
  }

  return (
    <Box>
      <PageHeader title="Recruitment & onboarding" subtitle="Vacancies, applications and onboarding for new staff." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Tabs value={tab} onChange={(_, v: number) => setTab(v)} sx={{ mb: 2 }}>
        <Tab label="Vacancies" />
        <Tab label={`Onboarding (${tasks.length} open)`} />
      </Tabs>

      {tab === 0 && (
        <Stack spacing={3}>
          <Box><Button variant="contained" onClick={() => openVacancyDialog(null)}>New vacancy</Button></Box>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Title</TableCell><TableCell>Unit</TableCell><TableCell>Category</TableCell>
                  <TableCell>Closes</TableCell><TableCell>Status</TableCell><TableCell>Applications</TableCell>
                  <TableCell>Hired / Positions</TableCell><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {vacancies.map((v) => (
                  <TableRow key={v.id} hover selected={selected?.id === v.id}>
                    <TableCell>
                      {v.title}
                      {v.establishmentPostLabel && (
                        <Typography variant="caption" color="text.secondary" display="block">Post: {v.establishmentPostLabel}</Typography>
                      )}
                    </TableCell>
                    <TableCell>{v.orgUnitName ?? '—'}</TableCell>
                    <TableCell>{v.category}</TableCell>
                    <TableCell>{v.closingDate ?? '—'}</TableCell>
                    <TableCell><Chip size="small" label={v.status} color={STATUS_COLORS[v.status]} /></TableCell>
                    <TableCell>{v.applicationCount}</TableCell>
                    <TableCell>{v.hiredCount} / {v.positions}</TableCell>
                    <TableCell align="right">
                      <Stack direction="row" spacing={1} justifyContent="flex-end">
                        <Button size="small" onClick={() => selectVacancy(v)}>Applications</Button>
                        {v.status !== 'FILLED' && <Button size="small" onClick={() => openVacancyDialog(v)}>Edit</Button>}
                        {(v.status === 'DRAFT' || v.status === 'CLOSED') && (
                          <Button size="small" onClick={() => run(() => httpClient.post(`/api/recruitment/vacancies/${v.id}/publish`), 'Vacancy published.')}>Publish</Button>
                        )}
                        {v.status === 'OPEN' && (
                          <Button size="small" onClick={() => run(() => httpClient.post(`/api/recruitment/vacancies/${v.id}/close`), 'Vacancy closed.')}>Close</Button>
                        )}
                      </Stack>
                    </TableCell>
                  </TableRow>
                ))}
                {vacancies.length === 0 && <TableRow><TableCell colSpan={8}>No vacancies yet.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>

          {selected && (
            <Box>
              <Typography variant="h6" gutterBottom>Applications for {selected.title}</Typography>
              <TableContainer component={Paper}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Candidate</TableCell><TableCell>Contact</TableCell><TableCell>Status</TableCell>
                      <TableCell>Interview</TableCell><TableCell>Rating</TableCell><TableCell />
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {applications.map((a) => (
                      <TableRow key={a.id}>
                        <TableCell>
                          {a.firstName} {a.lastName}
                          {a.cvUrl && <> · <a href={a.cvUrl} target="_blank" rel="noreferrer noopener">CV</a></>}
                        </TableCell>
                        <TableCell>{a.email}{a.phone ? ` · ${a.phone}` : ''}</TableCell>
                        <TableCell>
                          <Chip size="small" label={a.status.replace(/_/g, ' ')} color={STATUS_COLORS[a.status]} />
                          {a.rejectionReason && <Typography variant="caption" display="block">{a.rejectionReason}</Typography>}
                        </TableCell>
                        <TableCell>{a.interviewAt ? new Date(a.interviewAt).toLocaleString() : '—'}</TableCell>
                        <TableCell>{a.rating ?? '—'}</TableCell>
                        <TableCell align="right">
                          <Stack direction="row" spacing={1} justifyContent="flex-end" flexWrap="wrap">
                            {nextActions(a).map((n) => <Button key={n.label} size="small" onClick={n.onClick}>{n.label}</Button>)}
                          </Stack>
                        </TableCell>
                      </TableRow>
                    ))}
                    {applications.length === 0 && <TableRow><TableCell colSpan={6}>No applications yet.</TableCell></TableRow>}
                  </TableBody>
                </Table>
              </TableContainer>
            </Box>
          )}
        </Stack>
      )}

      {tab === 1 && (
        <TableContainer component={Paper}>
          <Table size="small">
            <TableHead>
              <TableRow><TableCell>Staff</TableCell><TableCell>Task</TableCell><TableCell>Due</TableCell><TableCell /></TableRow>
            </TableHead>
            <TableBody>
              {tasks.map((t) => (
                <TableRow key={t.id}>
                  <TableCell>{t.staffName} ({t.staffNumber})</TableCell>
                  <TableCell>{t.title}</TableCell>
                  <TableCell>{t.dueDate ?? '—'}</TableCell>
                  <TableCell align="right">
                    <Button size="small" onClick={async () => {
                      try { await httpClient.post(`/api/recruitment/onboarding/tasks/${t.id}/complete`); loadTasks(); }
                      catch (e) { setError(errorMessage(e, 'Could not complete task.')); }
                    }}>Mark done</Button>
                  </TableCell>
                </TableRow>
              ))}
              {tasks.length === 0 && <TableRow><TableCell colSpan={4}>No open onboarding tasks.</TableCell></TableRow>}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      <Dialog open={!!vacancyDialog} onClose={() => setVacancyDialog(null)} fullWidth maxWidth="sm">
        <DialogTitle>{vacancyDialog?.id ? 'Edit vacancy' : 'New vacancy'}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <TextField label="Title" value={vacancyForm.title} onChange={(e) => setVacancyForm({ ...vacancyForm, title: e.target.value })} required />
            <TextField label="Description" multiline minRows={3} value={vacancyForm.description} onChange={(e) => setVacancyForm({ ...vacancyForm, description: e.target.value })} />
            <TextField label="Requirements" multiline minRows={3} value={vacancyForm.requirements} onChange={(e) => setVacancyForm({ ...vacancyForm, requirements: e.target.value })} />
            <TextField select label="Department / unit" value={vacancyForm.orgUnitId} onChange={(e) => setVacancyForm({ ...vacancyForm, orgUnitId: e.target.value, establishmentPostId: '' })}>
              <MenuItem value="">None</MenuItem>
              {orgUnits.map((u) => <MenuItem key={u.id} value={String(u.id)}>{u.name}</MenuItem>)}
            </TextField>
            {unitPosts.length > 0 && (
              <TextField
                select
                label="Approved post"
                value={vacancyForm.establishmentPostId}
                helperText="Publishing checks that enough of these posts are free."
                onChange={(e) => {
                  const post = unitPosts.find((p) => String(p.id) === e.target.value);
                  setVacancyForm({ ...vacancyForm, establishmentPostId: e.target.value, category: post ? post.category : vacancyForm.category });
                }}
              >
                <MenuItem value="">Not against an approved post</MenuItem>
                {unitPosts.map((p) => (
                  <MenuItem key={p.id} value={String(p.id)}>
                    {p.designation}: {p.free} of {p.approved} free
                  </MenuItem>
                ))}
              </TextField>
            )}
            <TextField select label="Category" value={vacancyForm.category} onChange={(e) => setVacancyForm({ ...vacancyForm, category: e.target.value })}>
              <MenuItem value="ACADEMIC">Academic</MenuItem>
              <MenuItem value="NON_ACADEMIC">Non-academic</MenuItem>
            </TextField>
            <TextField select label="Employment type" value={vacancyForm.employmentType} onChange={(e) => setVacancyForm({ ...vacancyForm, employmentType: e.target.value })}>
              {['FULL_TIME', 'PART_TIME', 'CONTRACT', 'ADJUNCT'].map((t) => <MenuItem key={t} value={t}>{t.replace('_', ' ')}</MenuItem>)}
            </TextField>
            <TextField type="number" label="Positions" value={vacancyForm.positions} onChange={(e) => setVacancyForm({ ...vacancyForm, positions: Number(e.target.value) })} slotProps={{ htmlInput: { min: 1 } }} />
            <TextField type="date" label="Closing date" value={vacancyForm.closingDate} onChange={(e) => setVacancyForm({ ...vacancyForm, closingDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setVacancyDialog(null)}>Cancel</Button>
          <Button variant="contained" onClick={saveVacancy} disabled={!vacancyForm.title.trim()}>Save</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!actionDialog} onClose={() => setActionDialog(null)} fullWidth maxWidth="sm">
        <DialogTitle>
          {actionDialog && ({ interview: 'Schedule interview', feedback: 'Interview feedback', offer: 'Make offer', reject: 'Reject application', hire: 'Hire candidate' }[actionDialog.action])}
          {actionDialog && ` — ${actionDialog.application.firstName} ${actionDialog.application.lastName}`}
        </DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {actionDialog?.action === 'interview' && (
              <TextField type="datetime-local" label="Interview date & time" value={actionForm.interviewAt} onChange={(e) => setActionForm({ ...actionForm, interviewAt: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            )}
            {(actionDialog?.action === 'interview' || actionDialog?.action === 'feedback') && (
              <TextField label="Notes" multiline minRows={2} value={actionForm.notes} onChange={(e) => setActionForm({ ...actionForm, notes: e.target.value })} />
            )}
            {actionDialog?.action === 'feedback' && (
              <TextField select label="Rating (1-5)" value={actionForm.rating} onChange={(e) => setActionForm({ ...actionForm, rating: e.target.value })}>
                {[1, 2, 3, 4, 5].map((n) => <MenuItem key={n} value={String(n)}>{n}</MenuItem>)}
              </TextField>
            )}
            {actionDialog?.action === 'offer' && (
              <TextField label="Offer details (grade, salary, start terms)" multiline minRows={3} value={actionForm.offerDetails} onChange={(e) => setActionForm({ ...actionForm, offerDetails: e.target.value })} />
            )}
            {actionDialog?.action === 'reject' && (
              <TextField label="Reason" multiline minRows={2} value={actionForm.reason} onChange={(e) => setActionForm({ ...actionForm, reason: e.target.value })} />
            )}
            {actionDialog?.action === 'hire' && (
              <>
                <Alert severity="info">This creates the staff account (login = the candidate's email), the staff profile and the onboarding checklist.</Alert>
                <TextField label="Staff number" value={actionForm.staffNumber} onChange={(e) => setActionForm({ ...actionForm, staffNumber: e.target.value })} required />
                <TextField type="date" label="Date of hire" value={actionForm.dateOfHire} onChange={(e) => setActionForm({ ...actionForm, dateOfHire: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} required />
                <TextField label="Designation (defaults to vacancy title)" value={actionForm.designation} onChange={(e) => setActionForm({ ...actionForm, designation: e.target.value })} />
              </>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setActionDialog(null)}>Cancel</Button>
          <Button variant="contained" onClick={submitAction}>Confirm</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
