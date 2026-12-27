import { useState, type ReactNode } from 'react';
import {
  Alert, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Stack, Table, TableBody, TableCell, TableHead,
  TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  STATUS, downloadReceipt, errorMessage, formatDate, formatDateTime, naira, nowLocal, tripTimes, type TransportRequest,
} from './types';

export function StatusChip({ request }: { request: Pick<TransportRequest, 'status'> }) {
  const s = STATUS[request.status];
  return <Chip size="small" label={s.label} color={s.color} />;
}

/** Everything about one request: the trip, both decisions, the vehicle and driver, and the trip log. */
export function TransportDetailsDialog({
  request, onClose, actions,
}: {
  request: TransportRequest;
  onClose: () => void;
  actions?: ReactNode;
}) {
  const [error, setError] = useState<string | null>(null);
  const r = request;
  const row = (label: string, value: ReactNode) => (
    <TableRow>
      <TableCell component="th" sx={{ width: 180, color: 'text.secondary', border: 0, py: 0.5, pl: 0 }}>{label}</TableCell>
      <TableCell sx={{ border: 0, py: 0.5 }}>{value}</TableCell>
    </TableRow>
  );

  async function receipt(f: TransportRequest['fuel'][number]) {
    try {
      await downloadReceipt(r, f);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the receipt.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>
        {r.pickup} → {r.destination}
        <Typography variant="body2" color="text.secondary">
          {r.staffName} · {r.staffNumber}{r.unitName ? ` · ${r.unitName}` : ''}
        </Typography>
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          {error && <Alert severity="error">{error}</Alert>}
          <StatusChip request={r} />
          <Table size="small">
            <TableBody>
              {row('Purpose', r.purpose)}
              {row('Time out and back', tripTimes(r))}
              {row('Passengers', r.passengers)}
              {r.travelRequestId && row('Travel request', `#${r.travelRequestId}${r.travelDestination ? ` (${r.travelDestination})` : ''}, already approved`)}
              {r.headApproverName && row('Head of unit', r.headDecidedBy
                ? `${r.headDecidedBy}, ${formatDate(r.headDecidedAt)}${r.headComment ? `: ${r.headComment}` : ''}`
                : `Waiting for ${r.headApproverName}`)}
              {r.officerDecidedBy && row('Transport officer', `${r.officerDecidedBy}, ${formatDate(r.officerDecidedAt)}${r.officerComment ? `: ${r.officerComment}` : ''}`)}
              {r.vehicleLabel && row('Vehicle', r.vehicleLabel)}
              {r.driverName && row('Driver', r.driverName)}
              {r.odometerOut != null && row('Odometer', `${r.odometerOut.toLocaleString()} km out${r.odometerIn != null ? `, ${r.odometerIn.toLocaleString()} km in` : ''}`)}
              {r.distanceKm != null && row('Distance', `${r.distanceKm.toLocaleString()} km`)}
              {r.actualDepartAt && row('Actual times', `${formatDateTime(r.actualDepartAt)}${r.actualReturnAt ? ` – ${formatDateTime(r.actualReturnAt)}` : ''}`)}
              {r.tripNotes && row('Driver notes', r.tripNotes)}
            </TableBody>
          </Table>
          {r.fuel.length > 0 && (
            <>
              <Typography variant="subtitle2">Fuel bought: {r.fuelLitres} litres, {naira(r.fuelAmount)}</Typography>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Date</TableCell>
                    <TableCell align="right">Litres</TableCell>
                    <TableCell align="right">Amount</TableCell>
                    <TableCell>Receipt</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {r.fuel.map((f) => (
                    <TableRow key={f.id}>
                      <TableCell>{formatDate(f.boughtOn)}</TableCell>
                      <TableCell align="right">{f.litres}</TableCell>
                      <TableCell align="right">{naira(f.amount)}</TableCell>
                      <TableCell>
                        {f.receipt ? <Button size="small" onClick={() => receipt(f)}>{f.receipt.fileName}</Button> : '—'}
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        {actions}
      </DialogActions>
    </Dialog>
  );
}

export type LogMode = 'start' | 'finish' | 'fuel';

/** The trip log: odometer and time out, odometer and time back, or fuel bought with its receipt. */
export function TripLogDialog({
  request, mode, onClose, onDone,
}: {
  request: TransportRequest;
  mode: LogMode;
  onClose: () => void;
  onDone: (r: TransportRequest, message: string) => void;
}) {
  const [odometer, setOdometer] = useState('');
  const [time, setTime] = useState(nowLocal());
  const [notes, setNotes] = useState('');
  const [litres, setLitres] = useState('');
  const [amount, setAmount] = useState('');
  const [boughtOn, setBoughtOn] = useState(new Date().toISOString().slice(0, 10));
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const distance = mode === 'finish' && odometer && request.odometerOut != null ? Number(odometer) - request.odometerOut : null;
  const ready = mode === 'fuel' ? Number(litres) > 0 && Number(amount) > 0 && !!boughtOn : odometer !== '' && !!time;

  async function save() {
    setSaving(true);
    setError(null);
    try {
      let res;
      if (mode === 'start') {
        res = await httpClient.post<TransportRequest>(`/api/transport/trips/${request.id}/start`, { odometerOut: Number(odometer), actualDepartAt: time });
      } else if (mode === 'finish') {
        res = await httpClient.post<TransportRequest>(`/api/transport/trips/${request.id}/finish`, { odometerIn: Number(odometer), actualReturnAt: time, notes: notes || null });
      } else {
        const form = new FormData();
        form.append('boughtOn', boughtOn);
        form.append('litres', litres);
        form.append('amount', amount);
        if (file) form.append('file', file);
        res = await httpClient.post<TransportRequest>(`/api/transport/trips/${request.id}/fuel`, form);
      }
      onDone(res.data, mode === 'start' ? 'Trip started.' : mode === 'finish' ? `Trip completed: ${res.data.distanceKm} km.` : 'Fuel recorded.');
    } catch (e) {
      setError(errorMessage(e, 'Could not save the trip log.'));
    } finally {
      setSaving(false);
    }
  }

  const title = mode === 'start' ? 'Start the trip' : mode === 'finish' ? 'Finish the trip' : 'Record fuel bought';
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>
        {title}
        <Typography variant="body2" color="text.secondary">{request.vehicleLabel} · {request.destination}</Typography>
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {mode !== 'fuel' && (
            <>
              <TextField
                label={mode === 'start' ? 'Odometer out (km)' : 'Odometer in (km)'}
                type="number" value={odometer} onChange={(e) => setOdometer(e.target.value)} required
                helperText={mode === 'finish' && request.odometerOut != null
                  ? `Out at ${request.odometerOut.toLocaleString()} km${distance != null && distance >= 0 ? ` · ${distance.toLocaleString()} km driven` : ''}`
                  : undefined}
              />
              <TextField
                label={mode === 'start' ? 'Actual time out' : 'Actual time back'} type="datetime-local" value={time}
                onChange={(e) => setTime(e.target.value)} required slotProps={{ inputLabel: { shrink: true } }}
              />
              {mode === 'finish' && (
                <TextField label="Notes (optional)" value={notes} onChange={(e) => setNotes(e.target.value)} multiline minRows={2} />
              )}
            </>
          )}
          {mode === 'fuel' && (
            <>
              <TextField label="Date bought" type="date" value={boughtOn} onChange={(e) => setBoughtOn(e.target.value)} required slotProps={{ inputLabel: { shrink: true } }} />
              <TextField label="Litres" type="number" value={litres} onChange={(e) => setLitres(e.target.value)} required />
              <TextField label="Amount (₦)" type="number" value={amount} onChange={(e) => setAmount(e.target.value)} required />
              <Button variant="outlined" component="label">
                {file ? file.name : 'Attach receipt'}
                <input hidden type="file" aria-label="Receipt" accept="image/*,application/pdf" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
              </Button>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!ready || saving}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

/** Asks for a comment (required when refusing) and posts it. */
export function ReasonDialog({
  title, label, confirmText, required = true, onClose, onSubmit,
}: {
  title: string;
  label: string;
  confirmText: string;
  required?: boolean;
  onClose: () => void;
  onSubmit: (text: string) => Promise<void>;
}) {
  const [text, setText] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    setSaving(true);
    setError(null);
    try {
      await onSubmit(text.trim());
    } catch (e) {
      setError(errorMessage(e, 'Could not save.'));
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label={label} value={text} onChange={(e) => setText(e.target.value)} multiline minRows={3} required={required} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Back</Button>
        <Button variant="contained" onClick={submit} disabled={saving || (required && !text.trim())}>{confirmText}</Button>
      </DialogActions>
    </Dialog>
  );
}
