import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, Table, TableBody,
  TableCell, TableHead, TableRow, TextField,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import CarIcon from '@mui/icons-material/DirectionsCarOutlined';
import { Link as RouterLink } from 'react-router-dom';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { StatusChip, TransportDetailsDialog } from './TransportShared';
import { errorMessage, formatDate, tripTimes, type Me, type TransportRequest } from './types';

const CAN_WITHDRAW = ['PENDING_HEAD', 'PENDING_OFFICER', 'ASSIGNED'];

/** A staff member's transport requests: asking for a vehicle and following it through to the booking. */
export function MyTransportPage() {
  const confirm = useConfirm();
  const [items, setItems] = useState<TransportRequest[] | null>(null);
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [viewing, setViewing] = useState<TransportRequest | null>(null);

  const load = useCallback(() => {
    httpClient.get<TransportRequest[]>('/api/transport/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your transport requests.')));
    httpClient.get<Me>('/api/transport/me').then((r) => setMe(r.data)).catch(() => setMe(null));
  }, []);

  useEffect(load, [load]);

  async function withdraw(t: TransportRequest) {
    const ok = await confirm({
      title: 'Withdraw this request?',
      message: `Your transport to ${t.destination} will be stopped${t.status === 'ASSIGNED' ? ' and the driver told' : ''}.`,
      confirmText: 'Withdraw request',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/transport/mine/${t.id}/withdraw`);
      setViewing(null);
      setNotice('Request withdrawn.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  return (
    <Box>
      <PageHeader
        title="Transport"
        subtitle="Ask for a university vehicle. Your head of unit approves it, then the transport officer books a vehicle and driver."
        actions={
          <Stack direction="row" spacing={1}>
            {me?.driver && <Button component={RouterLink} to="/my-trips">My trips</Button>}
            {!!me?.toReview && <Button component={RouterLink} to="/transport/approvals">To approve ({me.toReview})</Button>}
            <Button variant="contained" startIcon={<AddIcon />} onClick={() => setCreating(true)}>New transport request</Button>
          </Stack>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState icon={<CarIcon />} title="No transport requests yet" description="Requests you send will appear here." />
      )}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Destination</TableCell>
                  <TableCell>Time out and back</TableCell>
                  <TableCell>Vehicle and driver</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((t) => (
                  <TableRow key={t.id} hover>
                    <TableCell>{t.destination}</TableCell>
                    <TableCell>{tripTimes(t)}</TableCell>
                    <TableCell>{t.vehicleLabel ? `${t.vehicleLabel} · ${t.driverName}` : '—'}</TableCell>
                    <TableCell><StatusChip request={t} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(t)}>View</Button>
                      {CAN_WITHDRAW.includes(t.status) && <Button size="small" color="error" onClick={() => withdraw(t)}>Withdraw</Button>}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {viewing && <TransportDetailsDialog request={viewing} onClose={() => setViewing(null)} />}
      {creating && (
        <NewRequestDialog
          travel={me?.travel ?? []}
          onClose={() => setCreating(false)}
          onSaved={(t) => {
            setCreating(false);
            setNotice(t.status === 'PENDING_HEAD' ? `Request sent to ${t.headApproverName}.` : 'Request sent to the transport officer.');
            load();
          }}
        />
      )}
    </Box>
  );
}

function NewRequestDialog({
  travel, onClose, onSaved,
}: {
  travel: Me['travel'];
  onClose: () => void;
  onSaved: (t: TransportRequest) => void;
}) {
  const [travelId, setTravelId] = useState<number | ''>('');
  const [purpose, setPurpose] = useState('');
  const [pickup, setPickup] = useState('');
  const [destination, setDestination] = useState('');
  const [departAt, setDepartAt] = useState('');
  const [returnAt, setReturnAt] = useState('');
  const [passengers, setPassengers] = useState('1');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function pickTravel(id: number | '') {
    setTravelId(id);
    const t = travel.find((x) => x.id === id);
    if (!t) return;
    if (!destination) setDestination(t.destination);
    if (!purpose) setPurpose(`Duty travel to ${t.destination}`);
    if (!departAt) setDepartAt(`${t.departureDate}T08:00`);
    if (!returnAt) setReturnAt(`${t.returnDate}T17:00`);
  }

  const ready = purpose.trim() && pickup.trim() && destination.trim() && departAt && returnAt && Number(passengers) >= 1;

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<TransportRequest>('/api/transport/mine', {
        purpose, pickup, destination, departAt, returnAt, passengers: Number(passengers), travelRequestId: travelId === '' ? null : travelId,
      });
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>New transport request</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {travel.length > 0 && (
            <TextField
              select label="For an approved travel request (optional)" value={travelId}
              onChange={(e) => pickTravel(e.target.value === '' ? '' : Number(e.target.value))}
              helperText={travelId !== '' ? 'Your head of unit approved this trip already, so the request goes straight to the transport officer.' : undefined}
            >
              <MenuItem value="">None</MenuItem>
              {travel.map((t) => (
                <MenuItem key={t.id} value={t.id}>{t.destination}, {formatDate(t.departureDate)} – {formatDate(t.returnDate)}</MenuItem>
              ))}
            </TextField>
          )}
          <TextField label="Purpose" value={purpose} onChange={(e) => setPurpose(e.target.value)} required />
          <TextField label="Pick-up point" value={pickup} onChange={(e) => setPickup(e.target.value)} required />
          <TextField label="Destination" value={destination} onChange={(e) => setDestination(e.target.value)} required />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Time out" type="datetime-local" value={departAt} onChange={(e) => setDepartAt(e.target.value)} required fullWidth slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Time back" type="datetime-local" value={returnAt} onChange={(e) => setReturnAt(e.target.value)} required fullWidth slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <TextField label="Number of passengers" type="number" value={passengers} onChange={(e) => setPassengers(e.target.value)} required slotProps={{ htmlInput: { min: 1, max: 100 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!ready || saving}>Send request</Button>
      </DialogActions>
    </Dialog>
  );
}
