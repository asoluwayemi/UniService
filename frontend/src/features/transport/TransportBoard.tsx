import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, Chip, Stack, Table, TableBody, TableCell, TableHead, TableRow, Tooltip, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { LoadingState } from '../../components/PageStates';
import { STATUS, errorMessage, formatDate, type Board, type Booking } from './types';

function addDays(iso: string, n: number): string {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

/** Whether a booking covers any part of the given day. */
function onDay(b: Booking, day: string): boolean {
  return b.departAt.slice(0, 10) <= day && b.returnAt > `${day}T00:00`;
}

/** The officer's week at a glance: one row per vehicle, its bookings under each day. */
export function TransportBoard({ onOpen }: { onOpen?: (requestId: number) => void }) {
  const [weekStart, setWeekStart] = useState<string | null>(null);
  const [board, setBoard] = useState<Board | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<Board>('/api/transport/manage/board', { params: weekStart ? { weekStart } : undefined })
      .then((r) => setBoard(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the week board.')));
  }, [weekStart]);
  useEffect(load, [load]);

  if (error) return <Alert severity="error">{error}</Alert>;
  if (!board) return <LoadingState />;
  const days = Array.from({ length: 7 }, (_, i) => addDays(board.weekStart, i));

  return (
    <Box>
      <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 2 }}>
        <Button onClick={() => setWeekStart(addDays(board.weekStart, -7))}>Previous week</Button>
        <Typography component="div" sx={{ flexGrow: 1, textAlign: 'center' }}>
          {formatDate(board.weekStart)} – {formatDate(board.weekEnd)}
          {board.waiting > 0 && <Chip size="small" color="info" sx={{ ml: 1 }} label={`${board.waiting} waiting to be assigned`} />}
        </Typography>
        <Button onClick={() => setWeekStart(addDays(board.weekStart, 7))}>Next week</Button>
      </Stack>
      <Card>
        <Box sx={{ overflowX: 'auto' }}>
          <Table size="small" sx={{ tableLayout: 'fixed', minWidth: 900 }}>
            <TableHead>
              <TableRow>
                <TableCell sx={{ width: 170 }}>Vehicle</TableCell>
                {days.map((d) => (
                  <TableCell key={d}>{new Date(`${d}T00:00:00`).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' })}</TableCell>
                ))}
              </TableRow>
            </TableHead>
            <TableBody>
              {board.rows.map(({ vehicle, bookings }) => (
                <TableRow key={vehicle.id}>
                  <TableCell>
                    <strong>{vehicle.plateNumber}</strong>
                    <Typography variant="caption" display="block" color="text.secondary">{vehicle.seats} seats</Typography>
                  </TableCell>
                  {days.map((d) => (
                    <TableCell key={d} sx={{ verticalAlign: 'top' }}>
                      <Stack spacing={0.5}>
                        {bookings.filter((b) => onDay(b, d)).map((b) => (
                          <Tooltip key={b.requestId} title={`${b.staffName} · ${b.driverName ?? 'no driver'} · ${b.departAt.slice(11, 16)}–${b.returnAt.slice(11, 16)}`}>
                            <Chip
                              size="small" color={STATUS[b.status].color} label={b.destination}
                              onClick={onOpen ? () => onOpen(b.requestId) : undefined}
                            />
                          </Tooltip>
                        ))}
                      </Stack>
                    </TableCell>
                  ))}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      </Card>
    </Box>
  );
}
