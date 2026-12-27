import { useState } from 'react';
import {
  Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, Stack, Switch, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { errorMessage, localIsoDate, type Visit } from './types';

interface Props {
  open: boolean;
  onClose: () => void;
  onSaved: (visit: Visit) => void;
}

/** A staff member registering a visitor they expect; they are the host. */
export function RegisterVisitorDialog({ open, onClose, onSaved }: Props) {
  const today = localIsoDate();
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [organisation, setOrganisation] = useState('');
  const [purpose, setPurpose] = useState('');
  const [building, setBuilding] = useState('');
  const [office, setOffice] = useState('');
  const [visitDate, setVisitDate] = useState(today);
  const [repeat, setRepeat] = useState(false);
  const [endDate, setEndDate] = useState(today);
  const [expectedTime, setExpectedTime] = useState('');
  const [plate, setPlate] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const ready = name.trim() && purpose.trim() && building.trim() && visitDate && (!repeat || endDate);

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<Visit>('/api/visitors/mine', {
        visitorName: name.trim(),
        visitorPhone: phone.trim() || null,
        organisation: organisation.trim() || null,
        purpose: purpose.trim(),
        building: building.trim(),
        office: office.trim() || null,
        visitDate,
        endDate: repeat ? endDate : null,
        expectedTime: expectedTime || null,
        vehiclePlate: plate.trim() || null,
      });
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not register the visitor.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Register a visitor</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Visitor's full name" value={name} onChange={(e) => setName(e.target.value)} required autoFocus />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Phone number" value={phone} onChange={(e) => setPhone(e.target.value)} fullWidth />
            <TextField label="Organisation" value={organisation} onChange={(e) => setOrganisation(e.target.value)} fullWidth />
          </Stack>
          <TextField label="Purpose of visit" value={purpose} onChange={(e) => setPurpose(e.target.value)} required />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Building" value={building} onChange={(e) => setBuilding(e.target.value)} required fullWidth />
            <TextField label="Office or room" value={office} onChange={(e) => setOffice(e.target.value)} fullWidth />
          </Stack>
          <FormControlLabel
            control={<Switch checked={repeat} onChange={(e) => setRepeat(e.target.checked)} />}
            label="Repeat visits over several days"
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              label={repeat ? 'First day' : 'Date'}
              type="date"
              value={visitDate}
              onChange={(e) => setVisitDate(e.target.value)}
              slotProps={{ inputLabel: { shrink: true }, htmlInput: { min: today } }}
              fullWidth
            />
            {repeat && (
              <TextField
                label="Last day"
                type="date"
                value={endDate}
                onChange={(e) => setEndDate(e.target.value)}
                slotProps={{ inputLabel: { shrink: true }, htmlInput: { min: visitDate } }}
                fullWidth
              />
            )}
            <TextField
              label="Expected time"
              type="time"
              value={expectedTime}
              onChange={(e) => setExpectedTime(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }}
              fullWidth
            />
          </Stack>
          <TextField label="Vehicle plate (optional)" value={plate} onChange={(e) => setPlate(e.target.value)} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!ready || saving}>
          Register visitor
        </Button>
      </DialogActions>
    </Dialog>
  );
}
