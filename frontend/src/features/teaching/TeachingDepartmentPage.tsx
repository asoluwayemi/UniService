import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, MenuItem, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs,
  TextField, Typography,
} from '@mui/material';
import SchoolIcon from '@mui/icons-material/SchoolOutlined';
import { httpClient } from '../../app/httpClient';
import { useConfirm } from '../../components/ConfirmDialog';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { AssignDialog, SlotDialog, type AssignmentValue, type SlotValue } from './AssignDialog';
import { CatalogueCard, ClashList, LoadTable, SemesterSelect, SlotTable, useSemesters } from './TeachingParts';
import {
  download, errorMessage, withSemester,
  type Clash, type Course, type DepartmentLoad, type Offering, type Scope, type Slot, type Timetable,
} from './types';

type TabKey = 'courses' | 'load' | 'timetable' | 'catalogue';

/** The head of department's teaching page: offer courses, share them between lecturers, check load, place the timetable. */
export function TeachingDepartmentPage() {
  const confirm = useConfirm();
  const { semesters, semesterId, setSemesterId, error: semError } = useSemesters();
  const [scope, setScope] = useState<Scope | null>(null);
  const [departmentId, setDepartmentId] = useState<number | ''>('');
  const [tab, setTab] = useState<TabKey>('courses');
  const [offerings, setOfferings] = useState<Offering[] | null>(null);
  const [load, setLoad] = useState<DepartmentLoad | null>(null);
  const [timetable, setTimetable] = useState<Timetable | null>(null);
  const [courses, setCourses] = useState<Course[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [clashes, setClashes] = useState<Clash[]>([]);
  const [assigning, setAssigning] = useState<Offering | 'new' | null>(null);
  const [placing, setPlacing] = useState<Offering | null>(null);

  useEffect(() => {
    httpClient
      .get<Scope>('/api/teaching/scope')
      .then((r) => {
        setScope(r.data);
        if (r.data.departments.length > 0) setDepartmentId(r.data.departments[0].id);
      })
      .catch((e) => setError(errorMessage(e, 'Could not load your departments.')));
  }, []);

  const refresh = useCallback(() => {
    if (!departmentId || !semesterId) return;
    const base = `/api/teaching/departments/${departmentId}`;
    Promise.all([
      httpClient.get<Offering[]>(withSemester(`${base}/offerings`, semesterId)),
      httpClient.get<DepartmentLoad>(withSemester(`${base}/load`, semesterId)),
      httpClient.get<Timetable>(withSemester(`${base}/timetable`, semesterId)),
      httpClient.get<Course[]>(`${base}/courses`),
    ])
      .then(([o, l, t, c]) => {
        setOfferings(o.data);
        setLoad(l.data);
        setTimetable(t.data);
        setCourses(c.data);
      })
      .catch((e) => setError(errorMessage(e, 'Could not load the department’s teaching.')));
  }, [departmentId, semesterId]);

  useEffect(() => {
    setOfferings(null);
    refresh();
  }, [refresh]);

  async function saveAssignment(target: Offering | 'new', v: AssignmentValue) {
    setError(null);
    try {
      if (target === 'new') {
        await httpClient.post(withSemester(`/api/teaching/departments/${departmentId}/offerings`, semesterId), v);
      } else {
        await httpClient.put(`/api/teaching/offerings/${target.id}`, { lecturers: v.lecturers, coordinatorId: v.coordinatorId });
      }
      setNotice('Saved.');
      setAssigning(null);
      refresh();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the lecturers.'));
    }
  }

  async function withdraw(o: Offering) {
    if (!(await confirm({ title: `Stop offering ${o.course.code} this semester?`, message: 'Its lecturers and timetable slots are removed.', confirmText: 'Stop offering', tone: 'danger' }))) return;
    try {
      await httpClient.delete(`/api/teaching/offerings/${o.id}`);
      refresh();
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the course.'));
    }
  }

  async function placeSlot(o: Offering, v: SlotValue) {
    setError(null);
    try {
      const r = await httpClient.post<{ clashes: Clash[] }>(`/api/teaching/offerings/${o.id}/slots`, v);
      setClashes(r.data.clashes);
      setNotice(r.data.clashes.length === 0 ? `Class placed for ${o.course.code}.` : `Class placed for ${o.course.code}, but it clashes.`);
      setPlacing(null);
      refresh();
    } catch (e) {
      setError(errorMessage(e, 'Could not place the class.'));
    }
  }

  async function removeSlot(s: Slot) {
    if (!(await confirm({ title: `Remove the ${s.courseCode} class?`, confirmText: 'Remove', tone: 'danger' }))) return;
    try {
      await httpClient.delete(`/api/teaching/slots/${s.id}`);
      setClashes([]);
      refresh();
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the class.'));
    }
  }

  const department = scope?.departments.find((d) => d.id === departmentId);
  const offered = new Set(offerings?.map((o) => o.course.id) ?? []);
  const canOffer = courses.filter((c) => c.active && !offered.has(c.id));

  if (scope && scope.departments.length === 0) {
    return (
      <Box>
        <PageHeader title="Teaching load" />
        <EmptyState icon={<SchoolIcon />} title="You do not head a department" description="Heads of department assign courses and place the timetable here." />
      </Box>
    );
  }

  return (
    <Box>
      <PageHeader
        title="Teaching load"
        subtitle={department ? `${department.name}${department.facultyName ? `, ${department.facultyName}` : ''}` : 'Assign courses, check each lecturer’s load and place the timetable.'}
        actions={
          <Stack direction="row" spacing={1}>
            {scope && scope.departments.length > 1 && (
              <TextField select size="small" label="Department" value={departmentId} onChange={(e) => setDepartmentId(Number(e.target.value))} sx={{ minWidth: 200 }}>
                {scope.departments.map((d) => <MenuItem key={d.id} value={d.id}>{d.name}</MenuItem>)}
              </TextField>
            )}
            {semesters && semesters.length > 0 && <SemesterSelect semesters={semesters} value={semesterId} onChange={setSemesterId} />}
          </Stack>
        }
      />
      {(error || semError) && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error || semError}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {semesters && semesters.length === 0 && (
        <Alert severity="info" sx={{ mb: 2 }}>No semesters are set up yet. The academic planning office sets them.</Alert>
      )}
      {load && (
        <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: 'wrap' }} useFlexGap>
          <Chip label={`${load.offerings} courses offered`} />
          {load.unassignedOfferings > 0 && <Chip color="warning" label={`${load.unassignedOfferings} without a lecturer`} />}
          <Chip label={`${load.totalHours} of ${load.totalNorm} norm hours`} />
          {load.overloaded > 0 && <Chip color="error" label={`${load.overloaded} overloaded`} />}
          {load.underloaded > 0 && <Chip color="warning" label={`${load.underloaded} underloaded`} />}
          {timetable && timetable.clashes.length > 0 && <Chip color="warning" label={`${timetable.clashes.length} timetable clashes`} />}
        </Stack>
      )}
      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab value="courses" label="Courses & lecturers" />
        <Tab value="load" label="Load" />
        <Tab value="timetable" label="Timetable" />
        <Tab value="catalogue" label="Catalogue" />
      </Tabs>

      {tab !== 'catalogue' && semesterId && offerings === null && !error && <LoadingState />}

      {tab === 'courses' && offerings && (
        <Card>
          <CardContent>
            <Stack direction="row" sx={{ mb: 1, alignItems: 'center' }}>
              <Typography variant="h6" sx={{ flexGrow: 1 }}>Courses this semester</Typography>
              <Button variant="contained" size="small" onClick={() => setAssigning('new')} disabled={canOffer.length === 0}>Offer a course</Button>
            </Stack>
            {offerings.length === 0 ? (
              <EmptyState bare title="No courses offered yet" description="Offer courses from the department’s catalogue and assign their lecturers." />
            ) : (
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Course</TableCell>
                      <TableCell align="right">Hours / week</TableCell>
                      <TableCell>Lecturers</TableCell>
                      <TableCell>Classes placed</TableCell>
                      <TableCell />
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {offerings.map((o) => (
                      <TableRow key={o.id} hover>
                        <TableCell>{o.course.code} {o.course.title}</TableCell>
                        <TableCell align="right">{o.course.weeklyHours}</TableCell>
                        <TableCell>
                          {o.lecturers.length === 0 ? <Chip size="small" color="warning" label="No lecturer" /> : o.lecturers.map((l) => (
                            <Typography key={l.staffProfileId} variant="body2">
                              {l.name} · {l.sharePercent}% ({l.hours} h){l.staffProfileId === o.coordinatorId && ' · coordinator'}
                            </Typography>
                          ))}
                        </TableCell>
                        <TableCell>{o.scheduledHours} of {o.course.weeklyHours} h</TableCell>
                        <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                          <Button size="small" onClick={() => setAssigning(o)}>Lecturers</Button>
                          <Button size="small" onClick={() => setPlacing(o)}>Place class</Button>
                          <Button size="small" color="error" onClick={() => withdraw(o)}>Remove</Button>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            )}
          </CardContent>
        </Card>
      )}

      {tab === 'load' && load && (
        <Card>
          <CardContent>
            <Stack direction="row" sx={{ mb: 1, alignItems: 'center' }}>
              <Typography variant="h6" sx={{ flexGrow: 1 }}>Weekly contact hours against the norm</Typography>
              <Button size="small" variant="outlined"
                onClick={() => download(withSemester(`/api/teaching/departments/${departmentId}/load.csv`, semesterId), 'teaching-load.csv')
                  .catch((e) => setError(errorMessage(e, 'Could not export the load.')))}>
                Export CSV
              </Button>
            </Stack>
            <LoadTable lecturers={load.lecturers} />
          </CardContent>
        </Card>
      )}

      {tab === 'timetable' && timetable && (
        <Card>
          <CardContent>
            <Typography variant="h6" sx={{ mb: 1 }}>Weekly timetable</Typography>
            <ClashList clashes={clashes.length > 0 ? clashes : timetable.clashes} />
            {timetable.slots.length === 0 ? (
              <EmptyState bare title="No classes placed yet" description="Use “Place class” on a course to add its lecture, tutorial or practical slots." />
            ) : (
              <SlotTable slots={timetable.slots} onRemove={removeSlot} />
            )}
          </CardContent>
        </Card>
      )}

      {tab === 'catalogue' && departmentId && <CatalogueCard departmentId={departmentId} canEdit />}

      {assigning && load && (
        <AssignDialog
          courses={canOffer}
          offering={assigning === 'new' ? null : assigning}
          lecturers={load.lecturers}
          onClose={() => setAssigning(null)}
          onSave={(v) => saveAssignment(assigning, v)}
        />
      )}
      {placing && <SlotDialog offering={placing} onClose={() => setPlacing(null)} onSave={(v) => placeSlot(placing, v)} />}
    </Box>
  );
}
