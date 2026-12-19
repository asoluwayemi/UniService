import { usePageTitle } from '../../app/BrandingContext';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow,
  TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';

interface AuditEvent { id: number; occurredAt: string; actor: string; method: string; path: string; status: number; ip: string | null }
interface AuditPage { events: AuditEvent[]; page: number; totalPages: number; totalElements: number }

export function AuditLogPage() {
  usePageTitle('Audit log');
  const [actor, setActor] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<AuditPage | null>(null);
  const [error, setError] = useState(false);

  const load = useCallback(() => {
    const params: Record<string, string | number> = { page, size: 50 };
    if (actor.trim()) params.actor = actor.trim();
    if (from) params.from = from;
    if (to) params.to = to;
    httpClient.get<AuditPage>('/api/audit/events', { params }).then((r) => { setData(r.data); setError(false); }).catch(() => setError(true));
  }, [actor, from, to, page]);

  useEffect(load, [load]);

  return (
    <Box>
      <Typography variant="h4" component="h1">Audit log</Typography>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
        Every state-changing request (create, update, delete, approve) with who made it and whether it succeeded. Defaults to the last 7 days.
      </Typography>
      {error && <Alert severity="error" sx={{ mb: 2 }}>Could not load the audit log.</Alert>}
      <Stack direction="row" spacing={2} sx={{ mb: 2 }}>
        <TextField size="small" label="Actor" value={actor} onChange={(e) => { setPage(0); setActor(e.target.value); }} />
        <TextField size="small" type="date" label="From" value={from} onChange={(e) => { setPage(0); setFrom(e.target.value); }} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField size="small" type="date" label="To" value={to} onChange={(e) => { setPage(0); setTo(e.target.value); }} slotProps={{ inputLabel: { shrink: true } }} />
      </Stack>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead><TableRow><TableCell>Time</TableCell><TableCell>Actor</TableCell><TableCell>Action</TableCell><TableCell>Result</TableCell><TableCell>IP</TableCell></TableRow></TableHead>
          <TableBody>
            {data?.events.map((e) => (
              <TableRow key={e.id}>
                <TableCell>{new Date(e.occurredAt).toLocaleString()}</TableCell>
                <TableCell>{e.actor}</TableCell>
                <TableCell><code>{e.method} {e.path}</code></TableCell>
                <TableCell><Chip size="small" label={e.status} color={e.status < 400 ? 'success' : 'error'} /></TableCell>
                <TableCell>{e.ip ?? '—'}</TableCell>
              </TableRow>
            ))}
            {data && data.events.length === 0 && <TableRow><TableCell colSpan={5}>No events match.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
      {data && (
        <Stack direction="row" spacing={2} alignItems="center" sx={{ mt: 2 }}>
          <Button disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
          <Typography variant="body2">Page {data.page + 1} of {Math.max(1, data.totalPages)} · {data.totalElements} events</Typography>
          <Button disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
        </Stack>
      )}
    </Box>
  );
}
