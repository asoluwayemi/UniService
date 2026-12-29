import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Paper, Stack, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { currentMonth, errorMessage, formatTime, type AttendanceRecord } from './types';

/** Today as yyyy-MM-dd in the browser's time zone. */
function localDate(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function MyAttendancePage() {
  const [today, setToday] = useState<AttendanceRecord | null>(null);
  const [history, setHistory] = useState<AttendanceRecord[]>([]);
  const [month, setMonth] = useState(currentMonth());
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    httpClient.get<AttendanceRecord>('/api/attendance/today')
      .then((r) => setToday(r.status === 204 ? null : r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load today\'s attendance.')));
    httpClient.get<AttendanceRecord[]>('/api/attendance/mine', { params: { month } })
      .then((r) => setHistory(r.data)).catch(() => {});
  }, [month]);

  useEffect(load, [load]);

  async function act(path: 'clock-in' | 'clock-out') {
    setBusy(true);
    setError(null);
    try {
      await httpClient.post(`/api/attendance/${path}`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not record attendance.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Box>
      <PageHeader title="My attendance" subtitle="Clock in and out, and see your attendance history." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}

      <Card sx={{ mb: 3 }}>
        <CardContent>
          <Typography variant="subtitle2" color="text.secondary">Today</Typography>
          {today ? (
            <Typography sx={{ my: 1 }}>
              {today.workDate !== localDate() && 'Shift started yesterday · '}
              In {formatTime(today.clockIn)}{today.late && <Chip size="small" color="warning" label="Late" sx={{ ml: 1 }} />}
              {' · '}Out {formatTime(today.clockOut)}
            </Typography>
          ) : (
            <Typography sx={{ my: 1 }}>You have not clocked in yet.</Typography>
          )}
          <Stack direction="row" spacing={2}>
            <Button variant="contained" disabled={busy || !!today} onClick={() => act('clock-in')}>Clock in</Button>
            <Button variant="outlined" disabled={busy || !today || !!today.clockOut} onClick={() => act('clock-out')}>Clock out</Button>
          </Stack>
        </CardContent>
      </Card>

      <Stack direction="row" spacing={2} alignItems="center" sx={{ mb: 1 }}>
        <Typography variant="h6">History</Typography>
        <TextField size="small" type="month" value={month} onChange={(e) => setMonth(e.target.value)} />
      </Stack>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead><TableRow><TableCell>Date</TableCell><TableCell>In</TableCell><TableCell>Out</TableCell><TableCell>Notes</TableCell></TableRow></TableHead>
          <TableBody>
            {history.map((r) => (
              <TableRow key={r.id}>
                <TableCell>{r.workDate}</TableCell>
                <TableCell>{formatTime(r.clockIn)}{r.late && <Chip size="small" color="warning" label="Late" sx={{ ml: 1 }} />}</TableCell>
                <TableCell>{formatTime(r.clockOut)}</TableCell>
                <TableCell>{r.manualEntry ? `Entered by HR${r.note ? `: ${r.note}` : ''}` : ''}</TableCell>
              </TableRow>
            ))}
            {history.length === 0 && <TableRow><TableCell colSpan={4}>No records for this month.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}
