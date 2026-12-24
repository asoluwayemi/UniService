import { useEffect, useState } from 'react';
import {
  Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, InputAdornment, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  EDITABLE_STATUSES, MAINTENANCE_STATUS, UNIT_STATUS, UNIT_TYPE, UNIT_TYPES, eligible, errorMessage, formatMoney, gradeRange,
  today, type Allocation, type Maintenance, type MaintenanceStatus, type Unit, type UnitStatus, type UnitType, type WaitingEntry,
} from './types';

function useSave(onSaved: (message: string) => void) {
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  async function run(action: () => Promise<unknown>, message: string, fallback: string) {
    setSaving(true);
    setError(null);
    try {
      await action();
      onSaved(message);
    } catch (e) {
      setError(errorMessage(e, fallback));
    } finally {
      setSaving(false);
    }
  }
  return { saving, error, setError, run };
}

const numberOrNull = (v: string) => (v.trim() === '' ? null : Number(v));

export function UnitDialog({ open, unit, onClose, onSaved }: {
  open: boolean; unit: Unit | null; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [estate, setEstate] = useState('');
  const [block, setBlock] = useState('');
  const [unitNumber, setUnitNumber] = useState('');
  const [unitType, setUnitType] = useState<UnitType>('TWO_BEDROOM_FLAT');
  const [minGrade, setMinGrade] = useState('');
  const [maxGrade, setMaxGrade] = useState('');
  const [rent, setRent] = useState('');
  const [status, setStatus] = useState<UnitStatus>('VACANT');
  const [notes, setNotes] = useState('');
  const { saving, error, setError, run } = useSave(onSaved);

  useEffect(() => {
    if (!open) return;
    setEstate(unit?.estate ?? '');
    setBlock(unit?.block ?? '');
    setUnitNumber(unit?.unitNumber ?? '');
    setUnitType(unit?.unitType ?? 'TWO_BEDROOM_FLAT');
    setMinGrade(unit?.minGrade?.toString() ?? '');
    setMaxGrade(unit?.maxGrade?.toString() ?? '');
    setRent(unit ? String(unit.monthlyRent) : '');
    setStatus(unit?.status ?? 'VACANT');
    setNotes(unit?.notes ?? '');
    setError(null);
  }, [open, unit, setError]);

  function submit() {
    if (!estate.trim() || !unitNumber.trim() || rent.trim() === '') {
      setError('Enter the estate, unit number and monthly rent.');
      return;
    }
    const body = {
      estate: estate.trim(), block: block.trim() || null, unitNumber: unitNumber.trim(), unitType,
      minGrade: numberOrNull(minGrade), maxGrade: numberOrNull(maxGrade), monthlyRent: Number(rent), status,
      notes: notes.trim() || null,
    };
    run(
      () => (unit ? httpClient.put(`/api/housing/units/${unit.id}`, body) : httpClient.post('/api/housing/units', body)),
      unit ? 'Unit updated.' : 'Unit added to the register.',
      'Could not save the unit.',
    );
  }

  const allocated = unit?.status === 'ALLOCATED';
  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{unit ? `Edit ${unit.address}` : 'Add a unit'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField label="Estate / area" value={estate} required onChange={(e) => setEstate(e.target.value)} />
          <Stack direction="row" spacing={2}>
            <TextField label="Block" value={block} onChange={(e) => setBlock(e.target.value)} sx={{ flex: 1 }} />
            <TextField label="Unit number" value={unitNumber} required onChange={(e) => setUnitNumber(e.target.value)} sx={{ flex: 1 }} />
          </Stack>
          <TextField select label="Type" value={unitType} onChange={(e) => setUnitType(e.target.value as UnitType)}>
            {UNIT_TYPES.map((t) => <MenuItem key={t} value={t}>{UNIT_TYPE[t]}</MenuItem>)}
          </TextField>
          <Stack direction="row" spacing={2}>
            <TextField label="Lowest eligible grade" type="number" value={minGrade} onChange={(e) => setMinGrade(e.target.value)}
              sx={{ flex: 1 }} helperText="Empty for no limit" />
            <TextField label="Highest eligible grade" type="number" value={maxGrade} onChange={(e) => setMaxGrade(e.target.value)}
              sx={{ flex: 1 }} helperText="Empty for no limit" />
          </Stack>
          <TextField label="Monthly rent" type="number" value={rent} required onChange={(e) => setRent(e.target.value)}
            slotProps={{ input: { startAdornment: <InputAdornment position="start">₦</InputAdornment> } }} />
          <TextField select label="Status" value={status} disabled={allocated} onChange={(e) => setStatus(e.target.value as UnitStatus)}
            helperText={allocated ? 'Occupied: record vacating to change the status' : 'Allocate a vacant unit from the register'}>
            {(allocated ? ['ALLOCATED' as UnitStatus] : EDITABLE_STATUSES).map((s) => <MenuItem key={s} value={s}>{UNIT_STATUS[s].label}</MenuItem>)}
          </TextField>
          <TextField label="Notes" value={notes} multiline minRows={2} onChange={(e) => setNotes(e.target.value)} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={saving}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

/** Allocates a vacant unit; offers only applicants whose grade fits, in waiting-list order. Mount with key={unit.id}. */
export function AllocateDialog({ unit, waiting, onClose, onSaved }: {
  unit: Unit | null; waiting: WaitingEntry[]; onClose: () => void; onSaved: (message: string) => void;
}) {
  const candidates = unit ? waiting.filter((w) => eligible(unit, w.gradeLevel)) : [];
  const [applicationId, setApplicationId] = useState<number | ''>(candidates[0]?.applicationId ?? '');
  const [occupiedOn, setOccupiedOn] = useState(today());
  const [inventory, setInventory] = useState('');
  const { saving, error, setError, run } = useSave(onSaved);

  if (!unit) return null;

  function submit() {
    if (!unit || applicationId === '') {
      setError('Choose an applicant.');
      return;
    }
    const who = candidates.find((c) => c.applicationId === applicationId);
    run(
      () => httpClient.post('/api/housing/allocations', { unitId: unit.id, applicationId, occupiedOn, inventoryNote: inventory.trim() || null }),
      `${unit.address} allocated to ${who?.staffName ?? 'the applicant'}.`,
      'Could not allocate the unit.',
    );
  }

  const chosen = candidates.find((c) => c.applicationId === applicationId);
  const skipped = chosen ? candidates.filter((c) => c.position < chosen.position).length : 0;

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Allocate {unit.address}</DialogTitle>
      <DialogContent>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          {UNIT_TYPE[unit.unitType]} · {gradeRange(unit.minGrade, unit.maxGrade)} · {formatMoney(unit.monthlyRent)} a month
        </Typography>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {candidates.length === 0 ? (
          <Alert severity="info">No one on the waiting list is on a grade eligible for this unit.</Alert>
        ) : (
          <Stack spacing={2}>
            <TextField select label="Applicant" value={applicationId} onChange={(e) => setApplicationId(Number(e.target.value))}>
              {candidates.map((c) => (
                <MenuItem key={c.applicationId} value={c.applicationId}>
                  #{c.position} {c.staffName} ({c.staffNumber}) · GL {c.gradeLevel ?? '—'} · {c.points} pts
                  {c.preferredType ? ` · wants ${UNIT_TYPE[c.preferredType]}` : ''}
                </MenuItem>
              ))}
            </TextField>
            {skipped > 0 && (
              <Alert severity="warning">
                {skipped} eligible applicant{skipped === 1 ? ' is' : 's are'} higher on the list. Record why in the inventory note if you skip them.
              </Alert>
            )}
            <TextField label="Date of occupation" type="date" value={occupiedOn} onChange={(e) => setOccupiedOn(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Inventory and condition at handover" value={inventory} multiline minRows={3}
              onChange={(e) => setInventory(e.target.value)} slotProps={{ htmlInput: { maxLength: 2000 } }} />
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={saving || candidates.length === 0}>Allocate</Button>
      </DialogActions>
    </Dialog>
  );
}

export function VacateDialog({ allocation, onClose, onSaved }: {
  allocation: Allocation | null; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [vacatedOn, setVacatedOn] = useState(today());
  const [condition, setCondition] = useState('');
  const [damages, setDamages] = useState('');
  const [unitStatus, setUnitStatus] = useState<UnitStatus>('VACANT');
  const { saving, error, setError, run } = useSave(onSaved);

  useEffect(() => {
    if (!allocation) return;
    setVacatedOn(today());
    setCondition('');
    setDamages('');
    setUnitStatus('VACANT');
    setError(null);
  }, [allocation, setError]);

  if (!allocation) return null;

  function submit() {
    if (!allocation) return;
    if (!condition.trim()) {
      setError('Describe the condition of the unit.');
      return;
    }
    run(
      () => httpClient.post(`/api/housing/allocations/${allocation.id}/vacate`, {
        vacatedOn, condition: condition.trim(), damagesCharge: numberOrNull(damages), unitStatus,
      }),
      `${allocation.staffName} has vacated ${allocation.address}.`,
      'Could not record the vacating.',
    );
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Record vacating</DialogTitle>
      <DialogContent>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          {allocation.staffName} ({allocation.staffNumber}) · {allocation.address}
        </Typography>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2}>
          <TextField label="Date vacated" type="date" value={vacatedOn} onChange={(e) => setVacatedOn(e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }}
            helperText="Rent stops from the month the unit is vacated before its last day" />
          <TextField label="Condition on exit" value={condition} required multiline minRows={2} onChange={(e) => setCondition(e.target.value)} />
          <TextField label="Damages charge" type="number" value={damages} onChange={(e) => setDamages(e.target.value)}
            slotProps={{ input: { startAdornment: <InputAdornment position="start">₦</InputAdornment> } }} />
          <TextField select label="The unit is now" value={unitStatus} onChange={(e) => setUnitStatus(e.target.value as UnitStatus)}>
            <MenuItem value="VACANT">{UNIT_STATUS.VACANT.label}</MenuItem>
            <MenuItem value="UNDER_REPAIR">{UNIT_STATUS.UNDER_REPAIR.label}</MenuItem>
          </TextField>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={saving}>Record vacating</Button>
      </DialogActions>
    </Dialog>
  );
}

export function MaintenanceDialog({ request, onClose, onSaved }: {
  request: Maintenance | null; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [status, setStatus] = useState<MaintenanceStatus>('SCHEDULED');
  const [scheduledFor, setScheduledFor] = useState('');
  const [note, setNote] = useState('');
  const { saving, error, setError, run } = useSave(onSaved);

  useEffect(() => {
    if (!request) return;
    setStatus(request.status === 'REPORTED' ? 'SCHEDULED' : request.status === 'SCHEDULED' ? 'DONE' : 'DONE');
    setScheduledFor(request.scheduledFor ?? '');
    setNote(request.officerNote ?? '');
    setError(null);
  }, [request, setError]);

  if (!request) return null;

  function submit() {
    if (!request) return;
    if (status === 'SCHEDULED' && !scheduledFor) {
      setError('Enter the date the repair is scheduled for.');
      return;
    }
    run(
      () => httpClient.put(`/api/housing/maintenance/${request.id}`, { status, scheduledFor: scheduledFor || null, note: note.trim() }),
      `Repair at ${request.address} marked ${MAINTENANCE_STATUS[status].label.toLowerCase()}. The occupant has been notified.`,
      'Could not update the request.',
    );
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Update repair</DialogTitle>
      <DialogContent>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>{request.address} · {request.description}</Typography>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2}>
          <TextField select label="Status" value={status} onChange={(e) => setStatus(e.target.value as MaintenanceStatus)}>
            {(['REPORTED', 'SCHEDULED', 'DONE'] as MaintenanceStatus[]).map((s) => (
              <MenuItem key={s} value={s}>{MAINTENANCE_STATUS[s].label}</MenuItem>
            ))}
          </TextField>
          {status !== 'REPORTED' && (
            <TextField label="Scheduled for" type="date" value={scheduledFor} onChange={(e) => setScheduledFor(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }} />
          )}
          <TextField label="Note to the occupant" value={note} multiline minRows={2} onChange={(e) => setNote(e.target.value)}
            slotProps={{ htmlInput: { maxLength: 1000 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={saving}>Save and notify</Button>
      </DialogActions>
    </Dialog>
  );
}

export function RemoveDialog({ entry, onClose, onSaved }: {
  entry: WaitingEntry | null; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [note, setNote] = useState('');
  const { saving, error, setError, run } = useSave(onSaved);

  useEffect(() => { setNote(''); setError(null); }, [entry, setError]);

  if (!entry) return null;

  function submit() {
    if (!entry) return;
    if (!note.trim()) {
      setError('Give the reason; the applicant will see it.');
      return;
    }
    run(
      () => httpClient.post(`/api/housing/applications/${entry.applicationId}/remove`, { note: note.trim() }),
      `${entry.staffName} removed from the waiting list.`,
      'Could not remove the application.',
    );
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Remove {entry.staffName} from the waiting list</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <TextField sx={{ mt: 1 }} fullWidth label="Reason" value={note} required multiline minRows={2}
          onChange={(e) => setNote(e.target.value)} slotProps={{ htmlInput: { maxLength: 500 } }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" color="error" onClick={submit} disabled={saving}>Remove</Button>
      </DialogActions>
    </Dialog>
  );
}
