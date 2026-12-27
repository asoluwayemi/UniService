import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  MenuItem, Stack, Switch, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import { httpClient } from '../../app/httpClient';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  VEHICLE_STATUS, VEHICLE_TYPE, errorMessage, formatDate, naira, type Alert as FleetAlert, type Driver, type FleetOptions,
  type Maintenance, type Vehicle, type VehicleStatus, type VehicleType,
} from './types';

function AlertChips({ alerts }: { alerts: FleetAlert[] }) {
  if (alerts.length === 0) return null;
  return (
    <Stack direction="row" spacing={0.5} sx={{ flexWrap: 'wrap', rowGap: 0.5, mt: 0.5 }}>
      {alerts.map((a) => (
        <Chip key={a.kind + a.message} size="small" color={a.overdue ? 'error' : 'warning'} variant="outlined" label={a.message} />
      ))}
    </Stack>
  );
}

// ---- vehicles ----

export function VehiclesPanel({ options, onChanged }: { options: FleetOptions | null; onChanged: () => void }) {
  const [items, setItems] = useState<Vehicle[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<Vehicle | 'new' | null>(null);
  const [logFor, setLogFor] = useState<Vehicle | null>(null);

  const load = useCallback(() => {
    httpClient.get<Vehicle[]>('/api/transport/manage/vehicles')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the vehicles.')));
  }, []);
  useEffect(load, [load]);

  const saved = (message: string) => { setEditing(null); setNotice(message); load(); onChanged(); };

  return (
    <Box>
      <Stack direction="row" justifyContent="flex-end" sx={{ mb: 2 }}>
        <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing('new')}>Add vehicle</Button>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && <EmptyState title="No vehicles yet" description="Add the university's vehicles to start booking them." />}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Vehicle</TableCell>
                  <TableCell>Type</TableCell>
                  <TableCell align="right">Seats</TableCell>
                  <TableCell align="right">Odometer</TableCell>
                  <TableCell>Insurance / road-worthiness</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((v) => (
                  <TableRow key={v.id} hover>
                    <TableCell>
                      <strong>{v.plateNumber}</strong> · {v.make} {v.model}
                      {v.propertyTagNumber && <Typography variant="caption" color="text.secondary" display="block">Property {v.propertyTagNumber}</Typography>}
                      <AlertChips alerts={v.alerts} />
                    </TableCell>
                    <TableCell>{VEHICLE_TYPE[v.type]}</TableCell>
                    <TableCell align="right">{v.seats}</TableCell>
                    <TableCell align="right">{v.odometerKm.toLocaleString()} km</TableCell>
                    <TableCell>{formatDate(v.insuranceExpiry) || '—'} / {formatDate(v.roadworthinessExpiry) || '—'}</TableCell>
                    <TableCell><Chip size="small" label={VEHICLE_STATUS[v.status].label} color={VEHICLE_STATUS[v.status].color} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setLogFor(v)}>Maintenance</Button>
                      <Button size="small" onClick={() => setEditing(v)}>Edit</Button>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {editing && (
        <VehicleDialog vehicle={editing === 'new' ? null : editing} options={options} onClose={() => setEditing(null)} onSaved={saved} />
      )}
      {logFor && <MaintenanceDialog vehicle={logFor} onClose={() => { setLogFor(null); load(); onChanged(); }} />}
    </Box>
  );
}

function VehicleDialog({
  vehicle, options, onClose, onSaved,
}: {
  vehicle: Vehicle | null;
  options: FleetOptions | null;
  onClose: () => void;
  onSaved: (message: string) => void;
}) {
  const [f, setF] = useState(() => ({
    plateNumber: vehicle?.plateNumber ?? '',
    make: vehicle?.make ?? '',
    model: vehicle?.model ?? '',
    type: (vehicle?.type ?? 'CAR') as VehicleType,
    seats: String(vehicle?.seats ?? 4),
    status: (vehicle?.status ?? 'AVAILABLE') as VehicleStatus,
    propertyItemId: vehicle?.propertyItemId ?? null as number | null,
    insuranceExpiry: vehicle?.insuranceExpiry ?? '',
    roadworthinessExpiry: vehicle?.roadworthinessExpiry ?? '',
    odometerKm: String(vehicle?.odometerKm ?? 0),
    serviceIntervalKm: vehicle?.serviceIntervalKm != null ? String(vehicle.serviceIntervalKm) : '',
    serviceIntervalMonths: vehicle?.serviceIntervalMonths != null ? String(vehicle.serviceIntervalMonths) : '',
    lastServiceDate: vehicle?.lastServiceDate ?? '',
    lastServiceOdometerKm: vehicle?.lastServiceOdometerKm != null ? String(vehicle.lastServiceOdometerKm) : '',
    notes: vehicle?.notes ?? '',
  }));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value });
  const num = (s: string) => (s === '' ? null : Number(s));
  const property = options?.property.find((p) => p.id === f.propertyItemId) ?? null;

  async function save() {
    setSaving(true);
    setError(null);
    const body = {
      ...f, seats: Number(f.seats), odometerKm: Number(f.odometerKm), serviceIntervalKm: num(f.serviceIntervalKm),
      serviceIntervalMonths: num(f.serviceIntervalMonths), lastServiceOdometerKm: num(f.lastServiceOdometerKm),
      insuranceExpiry: f.insuranceExpiry || null, roadworthinessExpiry: f.roadworthinessExpiry || null,
      lastServiceDate: f.lastServiceDate || null, notes: f.notes || null,
    };
    try {
      const res = vehicle
        ? await httpClient.put<Vehicle>(`/api/transport/manage/vehicles/${vehicle.id}`, body)
        : await httpClient.post<Vehicle>('/api/transport/manage/vehicles', body);
      onSaved(`${res.data.plateNumber} saved.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the vehicle.'));
      setSaving(false);
    }
  }

  const date = { slotProps: { inputLabel: { shrink: true } }, type: 'date', fullWidth: true } as const;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{vehicle ? `Edit ${vehicle.plateNumber}` : 'Add vehicle'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Plate number" value={f.plateNumber} onChange={set('plateNumber')} required fullWidth />
            <TextField label="Make" value={f.make} onChange={set('make')} required fullWidth />
            <TextField label="Model" value={f.model} onChange={set('model')} required fullWidth />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Type" value={f.type} onChange={set('type')} fullWidth>
              {(Object.keys(VEHICLE_TYPE) as VehicleType[]).map((t) => <MenuItem key={t} value={t}>{VEHICLE_TYPE[t]}</MenuItem>)}
            </TextField>
            <TextField label="Passenger seats" type="number" value={f.seats} onChange={set('seats')} required fullWidth helperText="Not counting the driver" />
            <TextField select label="Status" value={f.status} onChange={set('status')} fullWidth>
              {(Object.keys(VEHICLE_STATUS) as VehicleStatus[]).map((s) => <MenuItem key={s} value={s}>{VEHICLE_STATUS[s].label}</MenuItem>)}
            </TextField>
          </Stack>
          <Autocomplete
            options={options?.property ?? []}
            value={property}
            getOptionLabel={(p) => `${p.tagNumber} · ${p.name}`}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            onChange={(_, v) => setF({ ...f, propertyItemId: v?.id ?? null })}
            renderInput={(params) => <TextField {...params} label="Entry on the property register (optional)" helperText="Link the vehicle to its item on the property register instead of recording it twice." />}
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Insurance expires" value={f.insuranceExpiry} onChange={set('insuranceExpiry')} {...date} />
            <TextField label="Road-worthiness expires" value={f.roadworthinessExpiry} onChange={set('roadworthinessExpiry')} {...date} />
            <TextField label="Odometer (km)" type="number" value={f.odometerKm} onChange={set('odometerKm')} fullWidth />
          </Stack>
          <Typography variant="subtitle2">Service reminder</Typography>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Every (km)" type="number" value={f.serviceIntervalKm} onChange={set('serviceIntervalKm')} fullWidth />
            <TextField label="Every (months)" type="number" value={f.serviceIntervalMonths} onChange={set('serviceIntervalMonths')} fullWidth />
            <TextField label="Last service" value={f.lastServiceDate} onChange={set('lastServiceDate')} {...date} />
            <TextField label="Last service at (km)" type="number" value={f.lastServiceOdometerKm} onChange={set('lastServiceOdometerKm')} fullWidth />
          </Stack>
          <TextField label="Notes" value={f.notes} onChange={set('notes')} multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !f.plateNumber.trim() || !f.make.trim() || !f.model.trim() || Number(f.seats) < 1}>Save vehicle</Button>
      </DialogActions>
    </Dialog>
  );
}

function MaintenanceDialog({ vehicle, onClose }: { vehicle: Vehicle; onClose: () => void }) {
  const [rows, setRows] = useState<Maintenance[] | null>(null);
  const [doneOn, setDoneOn] = useState(new Date().toISOString().slice(0, 10));
  const [workDone, setWorkDone] = useState('');
  const [cost, setCost] = useState('');
  const [odometer, setOdometer] = useState('');
  const [service, setService] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<Maintenance[]>(`/api/transport/manage/vehicles/${vehicle.id}/maintenance`)
      .then((r) => setRows(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the maintenance log.')));
  }, [vehicle.id]);
  useEffect(load, [load]);

  async function add() {
    setError(null);
    try {
      await httpClient.post(`/api/transport/manage/vehicles/${vehicle.id}/maintenance`, {
        doneOn, workDone, cost: Number(cost), odometerKm: odometer === '' ? null : Number(odometer), service,
      });
      setWorkDone('');
      setCost('');
      setOdometer('');
      setService(false);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not record the work.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>
        Maintenance: {vehicle.plateNumber}
        <Typography variant="body2" color="text.secondary">
          {vehicle.nextServiceKm != null || vehicle.nextServiceDate
            ? `Next service ${[vehicle.nextServiceKm != null ? `at ${vehicle.nextServiceKm.toLocaleString()} km` : null, vehicle.nextServiceDate ? `by ${formatDate(vehicle.nextServiceDate)}` : null].filter(Boolean).join(' or ')}`
            : 'No service reminder set'}
        </Typography>
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems="center">
            <TextField label="Date" type="date" value={doneOn} onChange={(e) => setDoneOn(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Work done" value={workDone} onChange={(e) => setWorkDone(e.target.value)} fullWidth />
            <TextField label="Cost (₦)" type="number" value={cost} onChange={(e) => setCost(e.target.value)} />
            <TextField label="Odometer (km)" type="number" value={odometer} onChange={(e) => setOdometer(e.target.value)} />
          </Stack>
          <Stack direction="row" justifyContent="space-between">
            <FormControlLabel control={<Switch checked={service} onChange={(e) => setService(e.target.checked)} />} label="Routine service (restarts the reminder)" />
            <Button variant="contained" onClick={add} disabled={!workDone.trim() || cost === '' || !doneOn}>Record work</Button>
          </Stack>
          {rows === null && !error && <LoadingState rows={3} />}
          {rows && rows.length === 0 && <Typography color="text.secondary">No work recorded yet.</Typography>}
          {rows && rows.length > 0 && (
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Date</TableCell>
                  <TableCell>Work done</TableCell>
                  <TableCell align="right">Odometer</TableCell>
                  <TableCell align="right">Cost</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {rows.map((m) => (
                  <TableRow key={m.id}>
                    <TableCell>{formatDate(m.doneOn)}</TableCell>
                    <TableCell>{m.workDone}{m.service && <Chip size="small" label="Service" sx={{ ml: 1 }} />}</TableCell>
                    <TableCell align="right">{m.odometerKm != null ? `${m.odometerKm.toLocaleString()} km` : '—'}</TableCell>
                    <TableCell align="right">{naira(m.cost)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </Stack>
      </DialogContent>
      <DialogActions><Button onClick={onClose}>Close</Button></DialogActions>
    </Dialog>
  );
}

// ---- drivers ----

export function DriversPanel({ options, onChanged }: { options: FleetOptions | null; onChanged: () => void }) {
  const [items, setItems] = useState<Driver[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editing, setEditing] = useState<Driver | 'new' | null>(null);

  const load = useCallback(() => {
    httpClient.get<Driver[]>('/api/transport/manage/drivers')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the drivers.')));
  }, []);
  useEffect(load, [load]);

  return (
    <Box>
      <Stack direction="row" justifyContent="flex-end" sx={{ mb: 2 }}>
        <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing('new')}>Add driver</Button>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && <EmptyState title="No drivers yet" description="Add the staff members who drive university vehicles." />}
      {items && items.length > 0 && (
        <Card>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Driver</TableCell>
                <TableCell>Licence</TableCell>
                <TableCell>Expires</TableCell>
                <TableCell>Status</TableCell>
                <TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {items.map((d) => (
                <TableRow key={d.id} hover>
                  <TableCell>{d.staffName} ({d.staffNumber}){d.unitName ? ` · ${d.unitName}` : ''}<AlertChips alerts={d.alerts} /></TableCell>
                  <TableCell>{d.licenceNumber}</TableCell>
                  <TableCell>{formatDate(d.licenceExpiry)}</TableCell>
                  <TableCell>{d.active ? 'Active' : 'Inactive'}</TableCell>
                  <TableCell align="right"><Button size="small" onClick={() => setEditing(d)}>Edit</Button></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      {editing && (
        <DriverDialog
          driver={editing === 'new' ? null : editing} options={options} onClose={() => setEditing(null)}
          onSaved={() => { setEditing(null); load(); onChanged(); }}
        />
      )}
    </Box>
  );
}

function DriverDialog({
  driver, options, onClose, onSaved,
}: {
  driver: Driver | null;
  options: FleetOptions | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [staffId, setStaffId] = useState<number | null>(driver?.staffProfileId ?? null);
  const [licenceNumber, setLicenceNumber] = useState(driver?.licenceNumber ?? '');
  const [licenceExpiry, setLicenceExpiry] = useState(driver?.licenceExpiry ?? '');
  const [active, setActive] = useState(driver?.active ?? true);
  const [error, setError] = useState<string | null>(null);
  const staff = options?.staff.find((s) => s.id === staffId) ?? null;

  async function save() {
    setError(null);
    const body = { staffProfileId: staffId, licenceNumber, licenceExpiry, active };
    try {
      if (driver) await httpClient.put(`/api/transport/manage/drivers/${driver.id}`, body);
      else await httpClient.post('/api/transport/manage/drivers', body);
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the driver.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{driver ? `Edit ${driver.staffName}` : 'Add driver'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Autocomplete
            options={options?.staff ?? []}
            value={staff}
            disabled={!!driver}
            getOptionLabel={(s) => `${s.staffName} (${s.staffNumber})${s.unitName ? ` · ${s.unitName}` : ''}`}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            onChange={(_, v) => setStaffId(v?.id ?? null)}
            renderInput={(params) => <TextField {...params} label="Staff member" required />}
          />
          <TextField label="Licence number" value={licenceNumber} onChange={(e) => setLicenceNumber(e.target.value)} required />
          <TextField label="Licence expires" type="date" value={licenceExpiry} onChange={(e) => setLicenceExpiry(e.target.value)} required slotProps={{ inputLabel: { shrink: true } }} />
          <FormControlLabel control={<Switch checked={active} onChange={(e) => setActive(e.target.checked)} />} label="Active driver" />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={staffId === null || !licenceNumber.trim() || !licenceExpiry}>Save driver</Button>
      </DialogActions>
    </Dialog>
  );
}
