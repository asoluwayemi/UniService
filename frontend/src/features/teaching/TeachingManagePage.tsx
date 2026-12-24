import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, Tab, Table,
  TableBody, TableCell, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import EventNoteIcon from '@mui/icons-material/EventNoteOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { RollUpView } from './TeachingRollUpPage';
import { CatalogueCard } from './TeachingParts';
import { errorMessage, formatDate, type Norm, type Scope, type Semester, type Session } from './types';

type TabKey = 'sessions' | 'norms' | 'catalogue' | 'rollup';

interface DatesForm {
  kind: 'session' | 'semester';
  id: number | null;
  parentId: number | null;
  name: string;
  startDate: string;
  endDate: string;
}

/** The academic planning office: sessions and semesters, load norms, department catalogues and the university roll-up. */
export function TeachingManagePage() {
  const [tab, setTab] = useState<TabKey>('sessions');
  const [sessions, setSessions] = useState<Session[] | null>(null);
  const [norms, setNorms] = useState<Norm[] | null>(null);
  const [normEdits, setNormEdits] = useState<Record<string, number>>({});
  const [scope, setScope] = useState<Scope | null>(null);
  const [departmentId, setDepartmentId] = useState<number | ''>('');
  const [form, setForm] = useState<DatesForm | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const loadSessions = useCallback(() => {
    httpClient.get<Session[]>('/api/teaching/sessions').then((r) => setSessions(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the sessions.')));
  }, []);

  useEffect(() => {
    loadSessions();
    httpClient.get<Norm[]>('/api/teaching/norms').then((r) => setNorms(r.data)).catch((e) => setError(errorMessage(e, 'Could not load the norms.')));
    httpClient.get<Scope>('/api/teaching/scope').then((r) => {
      setScope(r.data);
      if (r.data.departments.length > 0) setDepartmentId(r.data.departments[0].id);
    }).catch((e) => setError(errorMessage(e, 'Could not load the departments.')));
  }, [loadSessions]);

  async function saveDates() {
    if (!form) return;
    const body = { name: form.name, startDate: form.startDate, endDate: form.endDate };
    try {
      if (form.kind === 'session') {
        if (form.id) await httpClient.put(`/api/teaching/sessions/${form.id}`, body);
        else await httpClient.post('/api/teaching/sessions', body);
      } else if (form.id) {
        await httpClient.put(`/api/teaching/semesters/${form.id}`, body);
      } else {
        await httpClient.post(`/api/teaching/sessions/${form.parentId}/semesters`, body);
      }
      setNotice(`${form.name} saved.`);
      setForm(null);
      loadSessions();
    } catch (e) {
      setError(errorMessage(e, 'Could not save.'));
    }
  }

  async function makeCurrent(s: Semester) {
    try {
      await httpClient.post(`/api/teaching/semesters/${s.id}/current`);
      setNotice(`${s.label} is now the current semester.`);
      loadSessions();
    } catch (e) {
      setError(errorMessage(e, 'Could not change the current semester.'));
    }
  }

  async function saveNorms() {
    try {
      const r = await httpClient.put<Norm[]>('/api/teaching/norms', { hours: normEdits });
      setNorms(r.data);
      setNormEdits({});
      setNotice('Load norms saved.');
    } catch (e) {
      setError(errorMessage(e, 'Could not save the norms.'));
    }
  }

  return (
    <Box>
      <PageHeader title="Teaching & timetable" subtitle="Academic sessions, semesters, course catalogues and teaching-load norms." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab value="sessions" label="Sessions & semesters" />
        <Tab value="norms" label="Load norms" />
        <Tab value="catalogue" label="Course catalogues" />
        <Tab value="rollup" label="University roll-up" />
      </Tabs>

      {tab === 'sessions' && (
        <Stack spacing={2}>
          <Box>
            <Button variant="contained" onClick={() => setForm({ kind: 'session', id: null, parentId: null, name: '', startDate: '', endDate: '' })}>
              New session
            </Button>
          </Box>
          {sessions === null && !error && <LoadingState variant="cards" rows={2} />}
          {sessions && sessions.length === 0 && (
            <EmptyState icon={<EventNoteIcon />} title="No sessions yet" description="Create the academic session, e.g. 2026/2027, then its semesters." />
          )}
          {sessions?.map((s) => (
            <Card key={s.id}>
              <CardContent>
                <Stack direction="row" spacing={1} sx={{ mb: 1, alignItems: 'center' }}>
                  <Typography variant="h6" sx={{ flexGrow: 1 }}>
                    {s.name} <Typography component="span" variant="body2" color="text.secondary">{formatDate(s.startDate)} – {formatDate(s.endDate)}</Typography>
                  </Typography>
                  <Button size="small" onClick={() => setForm({ kind: 'session', id: s.id, parentId: null, name: s.name, startDate: s.startDate, endDate: s.endDate })}>Edit</Button>
                  <Button size="small" variant="outlined" onClick={() => setForm({ kind: 'semester', id: null, parentId: s.id, name: s.semesters.length === 0 ? 'First Semester' : 'Second Semester', startDate: '', endDate: '' })}>
                    Add semester
                  </Button>
                </Stack>
                {s.semesters.length === 0 ? (
                  <Typography variant="body2" color="text.secondary">No semesters yet.</Typography>
                ) : (
                  <Table size="small">
                    <TableBody>
                      {s.semesters.map((m) => (
                        <TableRow key={m.id}>
                          <TableCell>{m.name}{m.current && <Chip size="small" color="primary" label="Current" sx={{ ml: 1 }} />}</TableCell>
                          <TableCell>{formatDate(m.startDate)} – {formatDate(m.endDate)}</TableCell>
                          <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                            <Button size="small" onClick={() => setForm({ kind: 'semester', id: m.id, parentId: s.id, name: m.name, startDate: m.startDate, endDate: m.endDate })}>Edit</Button>
                            {!m.current && <Button size="small" onClick={() => makeCurrent(m)}>Make current</Button>}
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

      {tab === 'norms' && (
        <Card>
          <CardContent>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
              Weekly contact hours expected of each rank. Heads of department or unit get the reduction off their norm. A lecturer above the norm is
              flagged as overloaded; more than the margin below it, as underloaded.
            </Typography>
            {norms === null && !error && <LoadingState rows={6} />}
            {norms && (
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Rank or setting</TableCell>
                    <TableCell align="right">Hours / week</TableCell>
                    <TableCell align="right">Default</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {norms.map((n) => (
                    <TableRow key={n.key}>
                      <TableCell>{n.label}</TableCell>
                      <TableCell align="right">
                        <TextField size="small" type="number" sx={{ width: 90 }} value={normEdits[n.key] ?? n.hours}
                          slotProps={{ htmlInput: { min: 0, max: 40, 'aria-label': `${n.label} hours` } }}
                          onChange={(e) => setNormEdits({ ...normEdits, [n.key]: Number(e.target.value) })} />
                      </TableCell>
                      <TableCell align="right">{n.defaultHours}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            )}
            <Button variant="contained" sx={{ mt: 2 }} disabled={Object.keys(normEdits).length === 0} onClick={saveNorms}>Save norms</Button>
          </CardContent>
        </Card>
      )}

      {tab === 'catalogue' && scope && (
        <Stack spacing={2}>
          <TextField select size="small" label="Department" value={departmentId} onChange={(e) => setDepartmentId(Number(e.target.value))} sx={{ maxWidth: 360 }}>
            {scope.departments.map((d) => <MenuItem key={d.id} value={d.id}>{d.name}{d.facultyName ? ` (${d.facultyName})` : ''}</MenuItem>)}
          </TextField>
          {departmentId && <CatalogueCard departmentId={departmentId} canEdit />}
        </Stack>
      )}

      {tab === 'rollup' && <RollUpView faculties={[]} />}

      {form && (
        <Dialog open onClose={() => setForm(null)} fullWidth maxWidth="xs">
          <DialogTitle>{form.id ? 'Edit' : 'New'} {form.kind}</DialogTitle>
          <DialogContent>
            <Stack spacing={2} sx={{ mt: 1 }}>
              <TextField label={form.kind === 'session' ? 'Session (e.g. 2026/2027)' : 'Semester name'} value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })} required />
              <TextField label="Starts" type="date" value={form.startDate} onChange={(e) => setForm({ ...form, startDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
              <TextField label="Ends" type="date" value={form.endDate} onChange={(e) => setForm({ ...form, endDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            </Stack>
          </DialogContent>
          <DialogActions>
            <Button onClick={() => setForm(null)}>Cancel</Button>
            <Button variant="contained" onClick={saveDates} disabled={!form.name.trim() || !form.startDate || !form.endDate}>Save</Button>
          </DialogActions>
        </Dialog>
      )}
    </Box>
  );
}
