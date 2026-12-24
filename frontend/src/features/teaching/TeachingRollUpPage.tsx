import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, MenuItem, Stack, Table, TableBody, TableCell, TableFooter, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import SchoolIcon from '@mui/icons-material/SchoolOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { SemesterSelect, useSemesters } from './TeachingParts';
import { download, errorMessage, withSemester, type DepartmentOption, type RollUp, type Scope } from './types';

/** Department totals for a semester, for a dean's faculties or, for the planning office, the whole university. */
export function RollUpView({ faculties }: { faculties: DepartmentOption[] }) {
  const { semesters, semesterId, setSemesterId, error: semError } = useSemesters();
  const [facultyId, setFacultyId] = useState<number | ''>('');
  const [data, setData] = useState<RollUp | null>(null);
  const [error, setError] = useState<string | null>(null);

  const url = (base: string) => withSemester(facultyId ? `${base}?facultyId=${facultyId}` : base, semesterId);

  useEffect(() => {
    if (!semesterId) return;
    setData(null);
    httpClient
      .get<RollUp>(withSemester(facultyId ? `/api/teaching/rollup?facultyId=${facultyId}` : '/api/teaching/rollup', semesterId))
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the roll-up.')));
  }, [semesterId, facultyId]);

  const sum = (k: 'staff' | 'unavailable' | 'offerings' | 'unassignedOfferings' | 'totalHours' | 'totalNorm' | 'overloaded' | 'underloaded') =>
    Math.round((data?.rows.reduce((s, r) => s + r[k], 0) ?? 0) * 10) / 10;

  return (
    <Card>
      <CardContent>
        <Stack direction={{ xs: 'column', md: 'row' }} spacing={1} sx={{ mb: 2, alignItems: { md: 'center' } }}>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>Teaching load by department</Typography>
          {faculties.length > 1 && (
            <TextField select size="small" label="Faculty" value={facultyId} onChange={(e) => setFacultyId(e.target.value === '' ? '' : Number(e.target.value))} sx={{ minWidth: 200 }}>
              <MenuItem value="">All</MenuItem>
              {faculties.map((f) => <MenuItem key={f.id} value={f.id}>{f.name}</MenuItem>)}
            </TextField>
          )}
          {semesters && semesters.length > 0 && <SemesterSelect semesters={semesters} value={semesterId} onChange={setSemesterId} />}
          <Button size="small" variant="outlined" disabled={!data}
            onClick={() => download(url('/api/teaching/rollup.csv'), 'teaching-load-rollup.csv').catch((e) => setError(errorMessage(e, 'Could not export.')))}>
            Export CSV
          </Button>
        </Stack>
        {(error || semError) && <Alert severity="error" sx={{ mb: 2 }}>{error || semError}</Alert>}
        {semesters && semesters.length === 0 && <Alert severity="info">No semesters are set up yet.</Alert>}
        {semesterId && data === null && !error && <LoadingState rows={4} />}
        {data && data.rows.length === 0 && <EmptyState bare icon={<SchoolIcon />} title="No departments" description="There are no departments to show." />}
        {data && data.rows.length > 0 && (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Faculty</TableCell>
                  <TableCell>Department</TableCell>
                  <TableCell align="right">Academic staff</TableCell>
                  <TableCell align="right">Away</TableCell>
                  <TableCell align="right">Courses</TableCell>
                  <TableCell align="right">No lecturer</TableCell>
                  <TableCell align="right">Hours / norm</TableCell>
                  <TableCell align="right">Overloaded</TableCell>
                  <TableCell align="right">Underloaded</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {data.rows.map((r) => (
                  <TableRow key={r.departmentId} hover>
                    <TableCell>{r.facultyName ?? '—'}</TableCell>
                    <TableCell>{r.departmentName}</TableCell>
                    <TableCell align="right">{r.staff}</TableCell>
                    <TableCell align="right">{r.unavailable}</TableCell>
                    <TableCell align="right">{r.offerings}</TableCell>
                    <TableCell align="right" sx={{ color: r.unassignedOfferings > 0 ? 'warning.main' : undefined }}>{r.unassignedOfferings}</TableCell>
                    <TableCell align="right">{r.totalHours} / {r.totalNorm}</TableCell>
                    <TableCell align="right" sx={{ color: r.overloaded > 0 ? 'error.main' : undefined }}>{r.overloaded}</TableCell>
                    <TableCell align="right" sx={{ color: r.underloaded > 0 ? 'warning.main' : undefined }}>{r.underloaded}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
              <TableFooter>
                <TableRow>
                  <TableCell colSpan={2}>Total</TableCell>
                  <TableCell align="right">{sum('staff')}</TableCell>
                  <TableCell align="right">{sum('unavailable')}</TableCell>
                  <TableCell align="right">{sum('offerings')}</TableCell>
                  <TableCell align="right">{sum('unassignedOfferings')}</TableCell>
                  <TableCell align="right">{sum('totalHours')} / {sum('totalNorm')}</TableCell>
                  <TableCell align="right">{sum('overloaded')}</TableCell>
                  <TableCell align="right">{sum('underloaded')}</TableCell>
                </TableRow>
              </TableFooter>
            </Table>
          </Box>
        )}
      </CardContent>
    </Card>
  );
}

/** A dean's view of teaching load across their faculty. */
export function TeachingRollUpPage() {
  const [scope, setScope] = useState<Scope | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    httpClient.get<Scope>('/api/teaching/scope').then((r) => setScope(r.data)).catch((e) => setError(errorMessage(e, 'Could not load your faculties.')));
  }, []);
  return (
    <Box>
      <PageHeader title="Faculty teaching load" subtitle="Each department’s contact hours against the norm, overloads, underloads and courses still without a lecturer." />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {!scope && !error && <LoadingState />}
      {scope && scope.faculties.length === 0 && !scope.planner && (
        <EmptyState icon={<SchoolIcon />} title="You do not lead a faculty" description="Deans see their faculty’s teaching load here." />
      )}
      {scope && (scope.faculties.length > 0 || scope.planner) && <RollUpView faculties={scope.faculties} />}
    </Box>
  );
}
