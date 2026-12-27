import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, Tab, Table, TableBody,
  TableCell, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import CarIcon from '@mui/icons-material/DirectionsCarOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { DriversPanel, VehiclesPanel } from './FleetPanels';
import { TripLogButtons } from './MyTripsPage';
import { TransportBoard } from './TransportBoard';
import { TransportReports } from './TransportReports';
import { ReasonDialog, StatusChip, TransportDetailsDialog, TripLogDialog, type LogMode } from './TransportShared';
import {
  STATUS, VEHICLE_TYPE, errorMessage, formatDate, tripTimes, type Alert as FleetAlert, type FleetOptions, type Suggestions,
  type TransportRequest, type TransportStatus,
} from './types';

type TabKey = 'requests' | 'board' | 'vehicles' | 'drivers' | 'reports';

/** The transport officer's desk: requests to assign, the week board, the fleet, drivers and reports. */
export function TransportManagePage() {
  const [tab, setTab] = useState<TabKey>('requests');
  const [alerts, setAlerts] = useState<FleetAlert[]>([]);
  const [options, setOptions] = useState<FleetOptions | null>(null);
  const [opening, setOpening] = useState<number | null>(null);

  const loadFleet = useCallback(() => {
    httpClient.get<FleetAlert[]>('/api/transport/manage/alerts').then((r) => setAlerts(r.data)).catch(() => setAlerts([]));
    httpClient.get<FleetOptions>('/api/transport/manage/options').then((r) => setOptions(r.data)).catch(() => setOptions(null));
  }, []);
  useEffect(loadFleet, [loadFleet]);

  return (
    <Box>
      <PageHeader title="Transport" subtitle="Assign vehicles and drivers to approved requests, keep the fleet and its papers up to date, and see how the fleet is used." />
      {alerts.length > 0 && (
        <Alert severity={alerts.some((a) => a.overdue) ? 'error' : 'warning'} sx={{ mb: 2 }}>
          <Typography variant="subtitle2">Fleet reminders</Typography>
          {alerts.map((a) => <div key={a.kind + a.subject + a.message}>{a.subject}: {a.message}</div>)}
        </Alert>
      )}
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab value="requests" label="Requests" />
        <Tab value="board" label="Week board" />
        <Tab value="vehicles" label="Vehicles" />
        <Tab value="drivers" label="Drivers" />
        <Tab value="reports" label="Reports" />
      </Tabs>
      {tab === 'requests' && <RequestsPanel openId={opening} onOpened={() => setOpening(null)} />}
      {tab === 'board' && <TransportBoard onOpen={(id) => { setOpening(id); setTab('requests'); }} />}
      {tab === 'vehicles' && <VehiclesPanel options={options} onChanged={loadFleet} />}
      {tab === 'drivers' && <DriversPanel options={options} onChanged={loadFleet} />}
      {tab === 'reports' && <TransportReports />}
    </Box>
  );
}

function RequestsPanel({ openId, onOpened }: { openId: number | null; onOpened: () => void }) {
  const [status, setStatus] = useState<TransportStatus | ''>('PENDING_OFFICER');
  const [items, setItems] = useState<TransportRequest[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewing, setViewing] = useState<TransportRequest | null>(null);
  const [assigning, setAssigning] = useState<TransportRequest | null>(null);
  const [refusing, setRefusing] = useState<TransportRequest | null>(null);
  const [cancelling, setCancelling] = useState<TransportRequest | null>(null);
  const [logging, setLogging] = useState<{ request: TransportRequest; mode: LogMode } | null>(null);

  const load = useCallback(() => {
    setItems(null);
    httpClient.get<TransportRequest[]>('/api/transport/manage/requests', { params: status ? { status } : undefined })
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load transport requests.')));
  }, [status]);
  useEffect(load, [load]);

  useEffect(() => {
    if (openId == null) return;
    httpClient.get<TransportRequest>(`/api/transport/${openId}`).then((r) => setViewing(r.data)).catch(() => undefined).finally(onOpened);
  }, [openId, onOpened]);

  const done = (message: string) => {
    setAssigning(null);
    setRefusing(null);
    setCancelling(null);
    setLogging(null);
    setViewing(null);
    setNotice(message);
    load();
  };

  return (
    <Box>
      <Stack direction="row" spacing={2} sx={{ mb: 2 }}>
        <TextField select size="small" label="Status" value={status} onChange={(e) => setStatus(e.target.value as TransportStatus | '')} sx={{ minWidth: 240 }}>
          <MenuItem value="">All</MenuItem>
          {(Object.keys(STATUS) as TransportStatus[]).map((s) => <MenuItem key={s} value={s}>{STATUS[s].label}</MenuItem>)}
        </TextField>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && <EmptyState icon={<CarIcon />} title="No requests" description="Requests with this status will appear here." />}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell>
                  <TableCell>From → to</TableCell>
                  <TableCell>Time out and back</TableCell>
                  <TableCell align="right">Passengers</TableCell>
                  <TableCell>Vehicle and driver</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((t) => (
                  <TableRow key={t.id} hover>
                    <TableCell>{t.staffName}{t.unitName ? <Typography variant="caption" display="block" color="text.secondary">{t.unitName}</Typography> : null}</TableCell>
                    <TableCell>{t.pickup} → {t.destination}</TableCell>
                    <TableCell>{tripTimes(t)}</TableCell>
                    <TableCell align="right">{t.passengers}</TableCell>
                    <TableCell>{t.vehiclePlate ? `${t.vehiclePlate} · ${t.driverName}` : '—'}</TableCell>
                    <TableCell><StatusChip request={t} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(t)}>View</Button>
                      {t.status === 'PENDING_OFFICER' && <Button size="small" color="error" onClick={() => setRefusing(t)}>Refuse</Button>}
                      {t.status === 'ASSIGNED' && <Button size="small" color="error" onClick={() => setCancelling(t)}>Cancel</Button>}
                      {(t.status === 'PENDING_OFFICER' || t.status === 'ASSIGNED') && (
                        <Button size="small" variant={t.status === 'PENDING_OFFICER' ? 'contained' : 'text'} onClick={() => setAssigning(t)}>
                          {t.status === 'ASSIGNED' ? 'Reassign' : 'Assign'}
                        </Button>
                      )}
                      {t.status !== 'ASSIGNED' && <TripLogButtons request={t} onLog={(mode) => setLogging({ request: t, mode })} />}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {viewing && (
        <TransportDetailsDialog
          request={viewing} onClose={() => setViewing(null)}
          actions={viewing.status === 'ASSIGNED' ? <Button variant="contained" onClick={() => setLogging({ request: viewing, mode: 'start' })}>Start trip</Button> : undefined}
        />
      )}
      {assigning && <AssignDialog request={assigning} onClose={() => setAssigning(null)} onDone={done} />}
      {refusing && (
        <ReasonDialog
          title={`Refuse ${refusing.staffName}'s request`} label="Reason" confirmText="Refuse request" onClose={() => setRefusing(null)}
          onSubmit={async (reason) => { await httpClient.post(`/api/transport/manage/requests/${refusing.id}/reject`, { reason }); done(`${refusing.staffName} has been told.`); }}
        />
      )}
      {cancelling && (
        <ReasonDialog
          title={`Cancel the trip to ${cancelling.destination}`} label="Reason" confirmText="Cancel trip" onClose={() => setCancelling(null)}
          onSubmit={async (reason) => { await httpClient.post(`/api/transport/manage/requests/${cancelling.id}/cancel`, { reason }); done('Trip cancelled. The requester and driver have been told.'); }}
        />
      )}
      {logging && (
        <TripLogDialog request={logging.request} mode={logging.mode} onClose={() => setLogging(null)} onDone={(_, message) => done(message)} />
      )}
    </Box>
  );
}

/** Pick a vehicle and driver from those free for the whole trip with enough seats; the backend checks again. */
function AssignDialog({ request, onClose, onDone }: { request: TransportRequest; onClose: () => void; onDone: (message: string) => void }) {
  const [suggestions, setSuggestions] = useState<Suggestions | null>(null);
  const [vehicleId, setVehicleId] = useState<number | ''>('');
  const [driverId, setDriverId] = useState<number | ''>('');
  const [comment, setComment] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<Suggestions>(`/api/transport/manage/requests/${request.id}/suggestions`)
      .then((r) => {
        setSuggestions(r.data);
        const keepVehicle = r.data.vehicles.find((v) => v.id === request.vehicleId) ?? r.data.vehicles[0];
        const keepDriver = r.data.drivers.find((d) => d.id === request.driverId) ?? r.data.drivers[0];
        setVehicleId(keepVehicle?.id ?? '');
        setDriverId(keepDriver?.id ?? '');
      })
      .catch((e) => setError(errorMessage(e, 'Could not find available vehicles.')));
  }, [request.id, request.vehicleId, request.driverId]);

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<TransportRequest>(`/api/transport/manage/requests/${request.id}/assign`, { vehicleId, driverId, comment: comment || null });
      onDone(`Booked ${res.data.vehicleLabel} with ${res.data.driverName}. ${res.data.staffName} and the driver have been told.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not assign the trip.'));
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>
        Assign a vehicle and driver
        <Typography variant="body2" color="text.secondary">{request.destination} · {tripTimes(request)} · {request.passengers} passenger{request.passengers === 1 ? '' : 's'}</Typography>
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {!suggestions && !error && <LoadingState rows={2} />}
          {suggestions && suggestions.vehicles.length === 0 && (
            <Alert severity="warning">No vehicle with {request.passengers} or more seats is free for the whole trip.</Alert>
          )}
          {suggestions && suggestions.drivers.length === 0 && <Alert severity="warning">No driver is free for the whole trip.</Alert>}
          {suggestions && (
            <>
              <TextField select label="Vehicle" value={vehicleId} onChange={(e) => setVehicleId(Number(e.target.value))} helperText="Free for the whole trip with enough seats, smallest first">
                {suggestions.vehicles.map((v) => <MenuItem key={v.id} value={v.id}>{v.label} · {VEHICLE_TYPE[v.type]}, {v.seats} seats</MenuItem>)}
              </TextField>
              <TextField select label="Driver" value={driverId} onChange={(e) => setDriverId(Number(e.target.value))}>
                {suggestions.drivers.map((d) => <MenuItem key={d.id} value={d.id}>{d.name} · licence to {formatDate(d.licenceExpiry)}</MenuItem>)}
              </TextField>
              <TextField label="Note for the requester (optional)" value={comment} onChange={(e) => setComment(e.target.value)} />
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || vehicleId === '' || driverId === ''}>Book</Button>
      </DialogActions>
    </Dialog>
  );
}
