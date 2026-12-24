import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import MenuBookIcon from '@mui/icons-material/MenuBookOutlined';
import { httpClient } from '../../app/httpClient';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  STATUS, download, errorMessage, formatDate, time, titleCase,
  type Clash, type Course, type CourseInput, type ImportResult, type LecturerLoad, type LoadStatus, type Semester, type Slot,
} from './types';

/** Loads the semesters once and offers a picker that starts on the current semester. */
export function useSemesters(): { semesters: Semester[] | null; semesterId: number | ''; setSemesterId: (id: number | '') => void; error: string | null } {
  const [semesters, setSemesters] = useState<Semester[] | null>(null);
  const [semesterId, setSemesterId] = useState<number | ''>('');
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    httpClient
      .get<Semester[]>('/api/teaching/semesters')
      .then((r) => {
        setSemesters(r.data);
        const current = r.data.find((s) => s.current) ?? r.data[0];
        if (current) setSemesterId(current.id);
      })
      .catch((e) => setError(errorMessage(e, 'Could not load the semesters.')));
  }, []);
  return { semesters, semesterId, setSemesterId, error };
}

export function SemesterSelect({ semesters, value, onChange }: { semesters: Semester[]; value: number | ''; onChange: (id: number) => void }) {
  return (
    <TextField select size="small" label="Semester" value={value} onChange={(e) => onChange(Number(e.target.value))} sx={{ minWidth: 260 }}>
      {semesters.map((s) => (
        <MenuItem key={s.id} value={s.id}>{s.label}{s.current ? ' (current)' : ''}</MenuItem>
      ))}
    </TextField>
  );
}

export function LoadStatusChip({ status }: { status: LoadStatus }) {
  const s = STATUS[status];
  return <Chip size="small" label={s.label} color={s.color} variant={status === 'OK' ? 'outlined' : 'filled'} />;
}

export function LoadTable({ lecturers }: { lecturers: LecturerLoad[] }) {
  if (lecturers.length === 0) {
    return <EmptyState bare title="No academic staff" description="Academic staff placed in this department will appear here." />;
  }
  return (
    <Box sx={{ overflowX: 'auto' }}>
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Lecturer</TableCell>
            <TableCell>Rank</TableCell>
            <TableCell>Courses</TableCell>
            <TableCell align="right">Hours / week</TableCell>
            <TableCell align="right">Norm</TableCell>
            <TableCell>Status</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {lecturers.map((l) => (
            <TableRow key={l.staffProfileId} hover>
              <TableCell>
                {l.name}
                <Typography variant="caption" display="block" color="text.secondary">{l.staffNumber}</Typography>
              </TableCell>
              <TableCell>
                {l.rankLabel}
                {l.head && <Typography variant="caption" display="block" color="text.secondary">Head (reduced norm)</Typography>}
              </TableCell>
              <TableCell>{l.courses.join(', ') || '—'}</TableCell>
              <TableCell align="right">{l.hours}</TableCell>
              <TableCell align="right">{l.norm}</TableCell>
              <TableCell>
                <LoadStatusChip status={l.status} />
                {l.absences.map((a) => (
                  <Typography key={a.kind + a.startDate} variant="caption" display="block" color="text.secondary">
                    {a.kind}: {formatDate(a.startDate)} – {formatDate(a.endDate)}
                  </Typography>
                ))}
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Box>
  );
}

export function ClashList({ clashes }: { clashes: Clash[] }) {
  if (clashes.length === 0) return null;
  return (
    <Alert severity="warning" sx={{ mb: 2 }}>
      <Typography variant="subtitle2">{clashes.length === 1 ? '1 clash' : `${clashes.length} clashes`}</Typography>
      {clashes.map((c, i) => (
        <Typography key={i} variant="body2">
          {c.message} ({time(c.first.startTime)}–{time(c.first.endTime)} and {time(c.second.startTime)}–{time(c.second.endTime)})
        </Typography>
      ))}
    </Alert>
  );
}

export function SlotTable({ slots, onRemove }: { slots: Slot[]; onRemove?: (slot: Slot) => void }) {
  return (
    <Box sx={{ overflowX: 'auto' }}>
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Day</TableCell>
            <TableCell>Time</TableCell>
            <TableCell>Course</TableCell>
            <TableCell>Class</TableCell>
            <TableCell>Venue</TableCell>
            <TableCell>Lecturers</TableCell>
            {onRemove && <TableCell />}
          </TableRow>
        </TableHead>
        <TableBody>
          {slots.map((s) => (
            <TableRow key={s.id} hover>
              <TableCell>{titleCase(s.dayOfWeek)}</TableCell>
              <TableCell>{time(s.startTime)}–{time(s.endTime)}</TableCell>
              <TableCell>
                <Tooltip title={s.courseTitle}><span>{s.courseCode}</span></Tooltip>
              </TableCell>
              <TableCell>{titleCase(s.kind)}</TableCell>
              <TableCell>{s.venue}</TableCell>
              <TableCell>{s.lecturers.join(', ') || '—'}</TableCell>
              {onRemove && (
                <TableCell align="right">
                  <Button size="small" color="error" onClick={() => onRemove(s)}>Remove</Button>
                </TableCell>
              )}
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Box>
  );
}

const EMPTY_COURSE: CourseInput = {
  code: '', title: '', creditUnits: 3, level: 100, lectureHours: 2, tutorialHours: 0, practicalHours: 0, expectedClassSize: 0, active: true,
};

/** A department's course catalogue: the list, adding or editing a course, and a CSV upload. */
export function CatalogueCard({ departmentId, canEdit }: { departmentId: number; canEdit: boolean }) {
  const [courses, setCourses] = useState<Course[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<{ id: number | null; form: CourseInput } | null>(null);
  const [importResult, setImportResult] = useState<ImportResult | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  const load = useCallback(() => {
    setCourses(null);
    httpClient
      .get<Course[]>(`/api/teaching/departments/${departmentId}/courses`)
      .then((r) => setCourses(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the catalogue.')));
  }, [departmentId]);
  useEffect(load, [load]);

  async function save() {
    if (!editing) return;
    try {
      if (editing.id) await httpClient.put(`/api/teaching/courses/${editing.id}`, editing.form);
      else await httpClient.post(`/api/teaching/departments/${departmentId}/courses`, editing.form);
      setNotice(`${editing.form.code.toUpperCase()} saved.`);
      setEditing(null);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the course.'));
    }
  }

  async function upload(file: File) {
    const form = new FormData();
    form.append('file', file);
    setError(null);
    try {
      const r = await httpClient.post<ImportResult>(`/api/teaching/departments/${departmentId}/courses/import`, form);
      setImportResult(r.data);
      if (r.data.errors.length === 0) {
        setNotice(`Catalogue uploaded: ${r.data.created} added, ${r.data.updated} updated.`);
        load();
      }
    } catch (e) {
      setError(errorMessage(e, 'Could not read the file.'));
    } finally {
      if (fileRef.current) fileRef.current.value = '';
    }
  }

  const set = (k: keyof CourseInput, v: string) =>
    setEditing((cur) => cur && { ...cur, form: { ...cur.form, [k]: k === 'code' || k === 'title' ? v : Number(v) } });

  return (
    <Card>
      <CardContent>
        <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: 'wrap', alignItems: 'center' }} useFlexGap>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>Course catalogue</Typography>
          {canEdit && (
            <>
              <Button size="small" onClick={() => download('/api/teaching/courses/template.csv', 'course-catalogue-template.csv')}>CSV template</Button>
              <Button size="small" variant="outlined" onClick={() => fileRef.current?.click()}>Upload CSV</Button>
              <input ref={fileRef} type="file" accept=".csv,text/csv" hidden aria-label="Catalogue CSV file"
                onChange={(e) => e.target.files?.[0] && upload(e.target.files[0])} />
              <Button size="small" variant="contained" onClick={() => setEditing({ id: null, form: { ...EMPTY_COURSE } })}>Add course</Button>
            </>
          )}
        </Stack>
        {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
        {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
        {importResult && importResult.errors.length > 0 && (
          <Alert severity="error" sx={{ mb: 2 }} onClose={() => setImportResult(null)}>
            Nothing was saved. Correct these rows and upload the file again:
            {importResult.errors.map((x) => <Typography key={x.line} variant="body2">Line {x.line}: {x.message}</Typography>)}
          </Alert>
        )}
        {courses === null && !error && <LoadingState rows={3} />}
        {courses && courses.length === 0 && (
          <EmptyState bare icon={<MenuBookIcon />} title="No courses yet" description="Add courses one by one or upload the catalogue as CSV." />
        )}
        {courses && courses.length > 0 && (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Code</TableCell>
                  <TableCell>Title</TableCell>
                  <TableCell align="right">Level</TableCell>
                  <TableCell align="right">Units</TableCell>
                  <TableCell align="right">L / T / P hours</TableCell>
                  <TableCell align="right">Class size</TableCell>
                  {canEdit && <TableCell />}
                </TableRow>
              </TableHead>
              <TableBody>
                {courses.map((c) => (
                  <TableRow key={c.id} hover sx={{ opacity: c.active ? 1 : 0.6 }}>
                    <TableCell>{c.code}</TableCell>
                    <TableCell>{c.title}{!c.active && ' (no longer taught)'}</TableCell>
                    <TableCell align="right">{c.level}</TableCell>
                    <TableCell align="right">{c.creditUnits}</TableCell>
                    <TableCell align="right">{c.lectureHours} / {c.tutorialHours} / {c.practicalHours}</TableCell>
                    <TableCell align="right">{c.expectedClassSize}</TableCell>
                    {canEdit && (
                      <TableCell align="right">
                        <Button size="small" onClick={() => setEditing({ id: c.id, form: {
                          code: c.code, title: c.title, creditUnits: c.creditUnits, level: c.level, lectureHours: c.lectureHours,
                          tutorialHours: c.tutorialHours, practicalHours: c.practicalHours, expectedClassSize: c.expectedClassSize, active: c.active,
                        } })}>Edit</Button>
                      </TableCell>
                    )}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </CardContent>
      {editing && (
        <Dialog open onClose={() => setEditing(null)} fullWidth maxWidth="sm">
          <DialogTitle>{editing.id ? `Edit ${editing.form.code}` : 'Add a course'}</DialogTitle>
          <DialogContent>
            <Stack spacing={2} sx={{ mt: 1 }}>
              <Stack direction="row" spacing={2}>
                <TextField label="Code" value={editing.form.code} onChange={(e) => set('code', e.target.value)} required sx={{ width: 160 }} />
                <TextField label="Title" value={editing.form.title} onChange={(e) => set('title', e.target.value)} required fullWidth />
              </Stack>
              <Stack direction="row" spacing={2}>
                <TextField label="Level" type="number" value={editing.form.level} onChange={(e) => set('level', e.target.value)} />
                <TextField label="Credit units" type="number" value={editing.form.creditUnits} onChange={(e) => set('creditUnits', e.target.value)} />
                <TextField label="Expected class size" type="number" value={editing.form.expectedClassSize} onChange={(e) => set('expectedClassSize', e.target.value)} />
              </Stack>
              <Stack direction="row" spacing={2}>
                <TextField label="Lecture hours / week" type="number" value={editing.form.lectureHours} onChange={(e) => set('lectureHours', e.target.value)} />
                <TextField label="Tutorial hours / week" type="number" value={editing.form.tutorialHours} onChange={(e) => set('tutorialHours', e.target.value)} />
                <TextField label="Practical hours / week" type="number" value={editing.form.practicalHours} onChange={(e) => set('practicalHours', e.target.value)} />
              </Stack>
              {editing.id && (
                <TextField select label="Status" value={editing.form.active ? 'yes' : 'no'}
                  onChange={(e) => setEditing({ ...editing, form: { ...editing.form, active: e.target.value === 'yes' } })}>
                  <MenuItem value="yes">Taught</MenuItem>
                  <MenuItem value="no">No longer taught</MenuItem>
                </TextField>
              )}
            </Stack>
          </DialogContent>
          <DialogActions>
            <Button onClick={() => setEditing(null)}>Cancel</Button>
            <Button variant="contained" onClick={save} disabled={!editing.form.code.trim() || !editing.form.title.trim()}>Save course</Button>
          </DialogActions>
        </Dialog>
      )}
    </Card>
  );
}
