import { useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import MenuBookIcon from '@mui/icons-material/MenuBookOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { ClashList, LoadStatusChip, SemesterSelect, SlotTable, useSemesters } from './TeachingParts';
import { download, errorMessage, withSemester, type MyTeaching } from './types';

/** A lecturer's courses, weekly hours against their norm, and timetable, with an .ics export. */
export function MyTeachingPage() {
  const { semesters, semesterId, setSemesterId, error: semError } = useSemesters();
  const [data, setData] = useState<MyTeaching | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (semesters === null) return;
    setData(null);
    httpClient
      .get<MyTeaching>(withSemester('/api/teaching/mine', semesterId))
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your teaching.')));
  }, [semesters, semesterId]);

  async function exportIcs() {
    try {
      await download(withSemester('/api/teaching/mine/timetable.ics', semesterId), 'my-teaching-timetable.ics');
    } catch (e) {
      setError(errorMessage(e, 'Could not export the timetable.'));
    }
  }

  return (
    <Box>
      <PageHeader
        title="My teaching"
        subtitle="The courses your head of department has given you, your weekly contact hours and your timetable."
        actions={semesters && semesters.length > 0 && <SemesterSelect semesters={semesters} value={semesterId} onChange={setSemesterId} />}
      />
      {(error || semError) && <Alert severity="error" sx={{ mb: 2 }}>{error || semError}</Alert>}
      {data === null && !error && !semError && <LoadingState variant="cards" rows={2} />}
      {data && !data.semester && (
        <EmptyState icon={<MenuBookIcon />} title="No semester is set yet" description="The academic planning office has not set the current semester." />
      )}
      {data && data.semester && (
        <Stack spacing={2}>
          <Card>
            <CardContent>
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={3} sx={{ alignItems: { sm: 'center' } }}>
                <Box>
                  <Typography variant="overline" color="text.secondary">Contact hours per week</Typography>
                  <Typography variant="h4">{data.hours} <Typography component="span" color="text.secondary">of {data.norm}</Typography></Typography>
                </Box>
                <Box sx={{ flexGrow: 1 }}>
                  <Typography variant="body2" color="text.secondary">Norm for {data.rankLabel}{' '}in {data.semester.label}</Typography>
                  <Box sx={{ mt: 0.5 }}><LoadStatusChip status={data.status} /></Box>
                </Box>
              </Stack>
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Typography variant="h6" sx={{ mb: 1 }}>Courses</Typography>
              {data.courses.length === 0 ? (
                <EmptyState bare title="No courses this semester" description="Courses your head of department assigns to you will appear here." />
              ) : (
                <Box sx={{ overflowX: 'auto' }}>
                  <Table size="small">
                    <TableHead>
                      <TableRow>
                        <TableCell>Course</TableCell>
                        <TableCell>Department</TableCell>
                        <TableCell align="right">Your share</TableCell>
                        <TableCell align="right">Hours / week</TableCell>
                        <TableCell>Taught with</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {data.courses.map((c) => (
                        <TableRow key={c.offeringId} hover>
                          <TableCell>
                            {c.code} {c.title}
                            {c.coordinator && <Chip size="small" label="Coordinator" color="primary" variant="outlined" sx={{ ml: 1 }} />}
                          </TableCell>
                          <TableCell>{c.departmentName}</TableCell>
                          <TableCell align="right">{c.sharePercent}%</TableCell>
                          <TableCell align="right">{c.hours}</TableCell>
                          <TableCell>
                            {c.coLecturers.join(', ') || '—'}
                            {!c.coordinator && c.coordinatorName && (
                              <Typography variant="caption" display="block" color="text.secondary">Coordinator: {c.coordinatorName}</Typography>
                            )}
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </Box>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Stack direction="row" sx={{ mb: 1, alignItems: 'center' }}>
                <Typography variant="h6" sx={{ flexGrow: 1 }}>Weekly timetable</Typography>
                <Button size="small" variant="outlined" onClick={exportIcs} disabled={data.timetable.length === 0}>
                  Add to calendar (.ics)
                </Button>
              </Stack>
              <ClashList clashes={data.clashes} />
              {data.timetable.length === 0 ? (
                <EmptyState bare title="No classes placed yet" description="Your head of department places the lecture slots." />
              ) : (
                <SlotTable slots={data.timetable} />
              )}
            </CardContent>
          </Card>
        </Stack>
      )}
    </Box>
  );
}
