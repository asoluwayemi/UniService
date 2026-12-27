import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow,
  Typography,
} from '@mui/material';
import GroupsIcon from '@mui/icons-material/GroupsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { CATEGORY_LABEL, errorMessage, formatDate, formatMoney, formatPeriod, type MyUnion } from './types';

/** A staff member's union: current membership, dues deducted from salary, and past memberships. */
export function MyUnionPage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyUnion | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<MyUnion>('/api/unions/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your union membership.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function post(path: string, body: unknown, message: string, fallback: string) {
    try {
      await httpClient.post(path, body);
      setError(null);
      setNotice(message);
      load();
    } catch (e) {
      setError(errorMessage(e, fallback));
    }
  }

  async function join(id: number, code: string) {
    const ok = await confirm({ title: `Join ${code}?`, message: `${code} dues will be deducted from your salary every month from this month.`, confirmText: 'Join' });
    if (ok) await post('/api/unions/mine/join', { unionId: id }, `You are now a member of ${code}.`, 'Could not join the union.');
  }

  async function leave(code: string) {
    const ok = await confirm({ title: `Leave ${code}?`, message: 'Your membership ends today and dues stop from this month.', confirmText: 'Leave', tone: 'danger' });
    if (ok) await post('/api/unions/mine/leave', {}, `You have left ${code}.`, 'Could not end your membership.');
  }

  const past = data?.history.filter((m) => !m.current) ?? [];

  return (
    <Box>
      <PageHeader title="My union" subtitle="Your union membership and the dues deducted from your salary" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {data === null && !error && <LoadingState variant="cards" rows={1} />}

      {data && data.current && (
        <Card sx={{ mb: 3 }}>
          <CardContent>
            <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={2}>
              <Box>
                <Typography variant="h6" component="h2">{data.current.unionCode} · {data.current.unionName}</Typography>
                <Typography color="text.secondary">Member since {formatDate(data.current.joinDate)}</Typography>
                {data.current.rateDescription && (
                  <Typography sx={{ mt: 1 }}>
                    Dues: {data.current.rateDescription}
                    {data.current.monthlyDues !== null && <> — about <strong>{formatMoney(data.current.monthlyDues)}</strong> a month</>}
                  </Typography>
                )}
                <Typography sx={{ mt: 1 }}>Paid so far: <strong>{formatMoney(data.totalPaid)}</strong></Typography>
              </Box>
              <Box>
                <Button color="error" variant="outlined" onClick={() => leave(data.current!.unionCode)}>Leave union</Button>
              </Box>
            </Stack>
            {data.current.manualDeductionWarning && (
              <Alert severity="info" sx={{ mt: 2 }}>Your dues are currently taken by a separate deduction set up by payroll.</Alert>
            )}
          </CardContent>
        </Card>
      )}

      {data && !data.current && (
        <Card sx={{ mb: 3 }}>
          <CardContent>
            <Typography variant="h6" component="h2" gutterBottom>You are not a member of a union</Typography>
            {data.canJoin.length === 0 ? (
              <Typography color="text.secondary">
                No union is open to {data.category ? CATEGORY_LABEL[data.category].toLowerCase() : ''} staff at the moment.
              </Typography>
            ) : (
              <Stack spacing={1.5}>
                {data.canJoin.map((u) => (
                  <Stack key={u.id} direction={{ xs: 'column', sm: 'row' }} spacing={1} justifyContent="space-between" alignItems={{ sm: 'center' }}>
                    <Box>
                      <Typography fontWeight={600}>{u.code} · {u.name}</Typography>
                      {u.rateDescription && <Typography variant="body2" color="text.secondary">Dues: {u.rateDescription}</Typography>}
                    </Box>
                    <Button variant="contained" onClick={() => join(u.id, u.code)}>Join {u.code}</Button>
                  </Stack>
                ))}
              </Stack>
            )}
          </CardContent>
        </Card>
      )}

      {data && (
        <>
          <Typography variant="h6" component="h2" gutterBottom>Dues history</Typography>
          {data.deductions.length === 0 ? (
            <EmptyState bare icon={<GroupsIcon />} title="No dues deducted yet" description="Dues show here once a payroll month is finalized." />
          ) : (
            <TableContainer sx={{ mb: 3 }}>
              <Table size="small" aria-label="Dues history">
                <TableHead>
                  <TableRow>
                    <TableCell>Month</TableCell>
                    <TableCell>Union</TableCell>
                    <TableCell>Rate</TableCell>
                    <TableCell align="right">Dues</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {data.deductions.map((d) => (
                    <TableRow key={d.id}>
                      <TableCell>{formatPeriod(d.period)}</TableCell>
                      <TableCell>{d.unionCode}</TableCell>
                      <TableCell>{d.rateDescription}</TableCell>
                      <TableCell align="right">{formatMoney(d.amount)}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}

          {past.length > 0 && (
            <>
              <Typography variant="h6" component="h2" gutterBottom>Past memberships</Typography>
              <Stack spacing={1}>
                {past.map((m) => (
                  <Stack key={m.id} direction="row" spacing={1} alignItems="center">
                    <Chip size="small" label={m.unionCode} />
                    <Typography variant="body2">
                      {formatDate(m.joinDate)} – {formatDate(m.exitDate)}{m.exitReason ? ` (${m.exitReason})` : ''}
                    </Typography>
                  </Stack>
                ))}
              </Stack>
            </>
          )}
        </>
      )}
    </Box>
  );
}
