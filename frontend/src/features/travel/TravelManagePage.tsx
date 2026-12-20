import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, MenuItem, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs,
  TextField, Typography,
} from '@mui/material';
import FlightIcon from '@mui/icons-material/FlightTakeoffOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { DecisionDialog, StatusChip, TravelDetailsDialog } from './TravelDetails';
import {
  STATUS, errorMessage, formatDate, naira, tripDates, type ManageList, type TravelRequest, type TravelStatus,
  type UnitOption,
} from './types';

type TabKey = 'decide' | 'all' | 'overdue';

/** HR and finance: final decisions on travel, every request with filters and totals, and overdue trip reports. */
export function TravelManagePage() {
  const [tab, setTab] = useState<TabKey>('decide');
  const [awaiting, setAwaiting] = useState<TravelRequest[] | null>(null);
  const [list, setList] = useState<ManageList | null>(null);
  const [overdue, setOverdue] = useState<TravelRequest[] | null>(null);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [status, setStatus] = useState<TravelStatus | ''>('');
  const [unitId, setUnitId] = useState<number | ''>('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewing, setViewing] = useState<TravelRequest | null>(null);
  const [deciding, setDeciding] = useState<TravelRequest | null>(null);

  const fail = (e: unknown) => setError(errorMessage(e, 'Could not load travel requests.'));

  const loadQueues = useCallback(() => {
    httpClient.get<ManageList>('/api/travel/manage', { params: { status: 'PENDING_HR' } })
      .then((r) => setAwaiting(r.data.requests)).catch(fail);
    httpClient.get<TravelRequest[]>('/api/travel/manage/overdue-reports').then((r) => setOverdue(r.data)).catch(fail);
  }, []);

  const loadList = useCallback(() => {
    const params: Record<string, string | number> = {};
    if (status) params.status = status;
    if (unitId !== '') params.unitId = unitId;
    if (from) params.from = from;
    if (to) params.to = to;
    httpClient.get<ManageList>('/api/travel/manage', { params }).then((r) => setList(r.data)).catch(fail);
  }, [status, unitId, from, to]);

  useEffect(loadQueues, [loadQueues]);
  useEffect(loadList, [loadList]);
  useEffect(() => {
    httpClient.get<UnitOption[]>('/api/travel/manage/units').then((r) => setUnits(r.data)).catch(() => setUnits([]));
  }, []);

  function table(items: TravelRequest[], action: 'decide' | 'view', empty: string) {
    if (items.length === 0) return <EmptyState bare icon={<FlightIcon />} title={empty} />;
    return (
      <Box sx={{ overflowX: 'auto' }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Staff</TableCell>
              <TableCell>Unit</TableCell>
              <TableCell>Destination</TableCell>
              <TableCell>Dates</TableCell>
              <TableCell align="right">Asked for</TableCell>
              <TableCell align="right">Approved</TableCell>
              <TableCell>Status</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {items.map((t) => (
              <TableRow key={t.id} hover>
                <TableCell>{t.staffName}<Typography variant="caption" display="block" color="text.secondary">{t.staffNumber}</Typography></TableCell>
                <TableCell>{t.unitName}</TableCell>
                <TableCell>{t.destination}{t.international ? ' (intl.)' : ''}</TableCell>
                <TableCell>
                  {tripDates(t)}
                  {t.reportOverdue && (
                    <Typography variant="caption" display="block" color="error">Report was due {formatDate(t.reportDueDate)}</Typography>
                  )}
                </TableCell>
                <TableCell align="right">{naira(t.estimatedCost)}</TableCell>
                <TableCell align="right">{naira(t.approvedAmount ?? t.headAmount)}</TableCell>
                <TableCell><StatusChip travel={t} /></TableCell>
                <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                  <Button size="small" onClick={() => setViewing(t)}>View</Button>
                  {action === 'decide' && <Button size="small" variant="contained" onClick={() => setDeciding(t)}>Decide</Button>}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Box>
    );
  }

  return (
    <Box>
      <PageHeader title="Travel" subtitle="Final decisions on duty travel, approved costs and trip reports" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="decide" label={`To decide${awaiting ? ` (${awaiting.length})` : ''}`} />
        <Tab value="all" label="All requests" />
        <Tab value="overdue" label={`Overdue reports${overdue ? ` (${overdue.length})` : ''}`} />
      </Tabs>

      {tab === 'decide' && (awaiting === null ? <LoadingState /> : (
        <Card>{table(awaiting, 'decide', 'No travel requests are waiting for a final decision')}</Card>
      ))}

      {tab === 'all' && (
        <Stack spacing={2}>
          <Stack direction={{ xs: 'column', md: 'row' }} spacing={2}>
            <TextField select label="Status" value={status} onChange={(e) => setStatus(e.target.value as TravelStatus | '')} sx={{ minWidth: 180 }}>
              <MenuItem value="">All</MenuItem>
              {(Object.keys(STATUS) as TravelStatus[]).map((s) => <MenuItem key={s} value={s}>{STATUS[s].label}</MenuItem>)}
            </TextField>
            <TextField select label="Unit" value={unitId} onChange={(e) => setUnitId(e.target.value === '' ? '' : Number(e.target.value))} sx={{ minWidth: 220 }}>
              <MenuItem value="">All units</MenuItem>
              {units.map((u) => <MenuItem key={u.id} value={u.id}>{u.name}</MenuItem>)}
            </TextField>
            <TextField label="Travelling from" type="date" value={from} onChange={(e) => setFrom(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Travelling to" type="date" value={to} onChange={(e) => setTo(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          {list === null ? <LoadingState /> : (
            <>
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
                <Total label="Requests" value={String(list.totals.count)} />
                <Total label="Asked for" value={naira(list.totals.estimated)} />
                <Total label="Approved cost" value={naira(list.totals.approved)} />
                <Total label="Actual cost reported" value={naira(list.totals.actual)} />
              </Stack>
              <Card>{table(list.requests, 'view', 'No travel requests match these filters')}</Card>
            </>
          )}
        </Stack>
      )}

      {tab === 'overdue' && (overdue === null ? <LoadingState /> : (
        <Card>{table(overdue, 'view', 'No trip reports are overdue')}</Card>
      ))}

      {viewing && (
        <TravelDetailsDialog
          travel={viewing}
          onClose={() => setViewing(null)}
          actions={viewing.status === 'PENDING_HR' && (
            <Button variant="contained" onClick={() => { setDeciding(viewing); setViewing(null); }}>Decide</Button>
          )}
        />
      )}
      {deciding && (
        <DecisionDialog
          travel={deciding}
          step="final"
          url={`/api/travel/manage/${deciding.id}/decide`}
          onClose={() => setDeciding(null)}
          onDone={(t, approved) => {
            setDeciding(null);
            setNotice(approved ? `Approved ${t.staffName}'s trip for ${naira(t.approvedAmount)}.` : `${t.staffName}'s trip was not approved.`);
            loadQueues();
            loadList();
          }}
        />
      )}
    </Box>
  );
}

function Total({ label, value }: { label: string; value: string }) {
  return (
    <Card sx={{ flex: 1 }}>
      <CardContent>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
        <Typography variant="h6">{value}</Typography>
      </CardContent>
    </Card>
  );
}
