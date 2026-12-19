import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper, Stack, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { currentMonth, errorMessage, type AttendanceReport } from './types';

export function AttendanceReportPage() {
  const [month, setMonth] = useState(currentMonth());
  const [report, setReport] = useState<AttendanceReport | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ staffProfileId: '', workDate: '', clockIn: '', clockOut: '', note: '' });

  const load = useCallback(() => {
    httpClient.get<AttendanceReport>('/api/attendance/report', { params: { month } })
      .then((r) => setReport(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the attendance report.')));
  }, [month]);

  useEffect(load, [load]);

  async function save() {
    setError(null);
    try {
      // datetime-local values are interpreted in the browser's time zone.
      await httpClient.post('/api/attendance/records', {
        staffProfileId: Number(form.staffProfileId),
        workDate: form.workDate,
        clockIn: new Date(`${form.workDate}T${form.clockIn}`).toISOString(),
        clockOut: form.clockOut ? new Date(`${form.workDate}T${form.clockOut}`).toISOString() : null,
        note: form.note || null,
      });
      setOpen(false);
      setInfo('Attendance record saved.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the record.'));
    }
  }

  return (
    <Box>
      <PageHeader title="Attendance report" subtitle="Monthly attendance for all staff. Add or correct entries where a clock-in was missed." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}
      <Stack direction="row" spacing={2} alignItems="center" sx={{ mb: 2 }}>
        <TextField size="small" type="month" label="Month" value={month} onChange={(e) => setMonth(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <Button variant="outlined" onClick={() => { setForm({ staffProfileId: '', workDate: '', clockIn: '', clockOut: '', note: '' }); setOpen(true); }}>
          Add / correct a record
        </Button>
      </Stack>
      {report && (
        <>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            Non-academic staff · {report.workingDays} weekdays so far this month (up to yesterday). Public holidays are not excluded.
          </Typography>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell><TableCell align="right">Working days</TableCell><TableCell align="right">Present</TableCell>
                  <TableCell align="right">Late</TableCell><TableCell align="right">On leave</TableCell>
                  <TableCell align="right">Absent</TableCell><TableCell align="right">Hours</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {report.staff.map((s) => (
                  <TableRow key={s.staffProfileId} hover onClick={() => { setForm({ ...form, staffProfileId: String(s.staffProfileId) }); }}>
                    <TableCell>{s.staffName} ({s.staffNumber})</TableCell>
                    <TableCell align="right">{s.workingDays}</TableCell>
                    <TableCell align="right">{s.presentDays}</TableCell>
                    <TableCell align="right">{s.lateDays}</TableCell>
                    <TableCell align="right">{s.leaveDays}</TableCell>
                    <TableCell align="right" sx={s.absentDays > 0 ? { color: 'error.main', fontWeight: 700 } : undefined}>{s.absentDays}</TableCell>
                    <TableCell align="right">{s.hoursWorked}</TableCell>
                  </TableRow>
                ))}
                {report.staff.length === 0 && <TableRow><TableCell colSpan={7}>No non-academic staff found.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        </>
      )}

      <Dialog open={open} onClose={() => setOpen(false)} fullWidth maxWidth="xs">
        <DialogTitle>Add / correct attendance</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <TextField select label="Staff" value={form.staffProfileId} onChange={(e) => setForm({ ...form, staffProfileId: e.target.value })}>
              {report?.staff.map((s) => <MenuItem key={s.staffProfileId} value={String(s.staffProfileId)}>{s.staffName} ({s.staffNumber})</MenuItem>)}
            </TextField>
            <TextField type="date" label="Date" value={form.workDate} onChange={(e) => setForm({ ...form, workDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField type="time" label="Clock in" value={form.clockIn} onChange={(e) => setForm({ ...form, clockIn: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField type="time" label="Clock out (optional)" value={form.clockOut} onChange={(e) => setForm({ ...form, clockOut: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Reason / note" value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setOpen(false)}>Cancel</Button>
          <Button variant="contained" disabled={!form.staffProfileId || !form.workDate || !form.clockIn} onClick={save}>Save</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
