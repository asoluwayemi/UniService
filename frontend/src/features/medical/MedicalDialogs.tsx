import { useEffect, useState } from 'react';
import {
  Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton, MenuItem,
  Stack, TextField, Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { httpClient } from '../../app/httpClient';
import {
  CHECK_TYPE, OUTCOME, RELATIONSHIP, SCHEME, errorMessage,
  type CheckType, type Enrolment, type Outcome, type Relationship, type Scheme,
} from './types';

const dateSlot = { inputLabel: { shrink: true } } as const;
const today = () => new Date().toISOString().slice(0, 10);

interface DialogProps {
  open: boolean;
  staffProfileId: number;
  onClose: () => void;
  onSaved: (message: string) => void;
}

/** Medical staff record a fitness-for-duty check. */
export function FitnessCheckDialog({ open, staffProfileId, onClose, onSaved }: DialogProps) {
  const [checkType, setCheckType] = useState<CheckType>('PERIODIC');
  const [checkDate, setCheckDate] = useState(today());
  const [examiner, setExaminer] = useState('');
  const [outcome, setOutcome] = useState<Outcome>('FIT');
  const [restrictions, setRestrictions] = useState('');
  const [reviewDate, setReviewDate] = useState('');
  const [nextDueDate, setNextDueDate] = useState('');
  const [clinicalNotes, setClinicalNotes] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (open) {
      setCheckType('PERIODIC');
      setCheckDate(today());
      setExaminer('');
      setOutcome('FIT');
      setRestrictions('');
      setReviewDate('');
      setNextDueDate('');
      setClinicalNotes('');
      setError(null);
    }
  }, [open]);

  const missing = !examiner.trim() || !checkDate
    || (outcome === 'FIT_WITH_RESTRICTIONS' && !restrictions.trim())
    || (outcome === 'REVIEW' && !reviewDate);

  async function save() {
    setSaving(true);
    try {
      await httpClient.post('/api/medical/fitness', {
        staffProfileId, checkType, checkDate, examiner: examiner.trim(), outcome,
        restrictions: outcome === 'FIT_WITH_RESTRICTIONS' ? restrictions.trim() : null,
        reviewDate: outcome === 'REVIEW' ? reviewDate : null,
        nextDueDate: nextDueDate || null,
        clinicalNotes: clinicalNotes.trim() || null,
      });
      onSaved('Fitness check recorded.');
    } catch (e) {
      setError(errorMessage(e, 'Could not record the check.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Record a fitness-for-duty check</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select label="Kind of check" value={checkType} onChange={(e) => setCheckType(e.target.value as CheckType)}>
            {Object.entries(CHECK_TYPE).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
          </TextField>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Date of check" type="date" value={checkDate} onChange={(e) => setCheckDate(e.target.value)} slotProps={dateSlot} fullWidth />
            <TextField label="Examiner" value={examiner} onChange={(e) => setExaminer(e.target.value)} required fullWidth />
          </Stack>
          <TextField select label="Outcome" value={outcome} onChange={(e) => setOutcome(e.target.value as Outcome)}>
            {Object.entries(OUTCOME).map(([k, v]) => <MenuItem key={k} value={k}>{v.label}</MenuItem>)}
          </TextField>
          {outcome === 'FIT_WITH_RESTRICTIONS' && (
            <TextField label="Restrictions" value={restrictions} onChange={(e) => setRestrictions(e.target.value)} required multiline minRows={2}
              helperText="HR sees this, so describe what the person cannot do, not why." />
          )}
          {outcome === 'REVIEW' && (
            <TextField label="Review on" type="date" value={reviewDate} onChange={(e) => setReviewDate(e.target.value)} slotProps={dateSlot} required />
          )}
          <TextField label="Next check due" type="date" value={nextDueDate} onChange={(e) => setNextDueDate(e.target.value)} slotProps={dateSlot}
            helperText={outcome === 'REVIEW' ? 'Leave empty to use the review date.' : 'Leave empty if no further check is needed.'} />
          <TextField label="Clinical notes" value={clinicalNotes} onChange={(e) => setClinicalNotes(e.target.value)} multiline minRows={3}
            helperText="Seen only by medical staff and the person themselves." />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || missing}>Save check</Button>
      </DialogActions>
    </Dialog>
  );
}

/** Medical staff record a sick note, and optionally the sick leave that goes with it. */
export function SickNoteDialog({ open, staffProfileId, onClose, onSaved }: DialogProps) {
  const [startDate, setStartDate] = useState(today());
  const [endDate, setEndDate] = useState(today());
  const [issuingDoctor, setIssuingDoctor] = useState('');
  const [reason, setReason] = useState('');
  const [recordAsLeave, setRecordAsLeave] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (open) {
      setStartDate(today());
      setEndDate(today());
      setIssuingDoctor('');
      setReason('');
      setRecordAsLeave(true);
      setError(null);
    }
  }, [open]);

  async function save() {
    setSaving(true);
    try {
      await httpClient.post('/api/medical/sick-notes', {
        staffProfileId, startDate, endDate, issuingDoctor: issuingDoctor.trim(), reason: reason.trim(), recordAsLeave,
      });
      onSaved(recordAsLeave ? 'Sick note recorded and added to leave as sick leave.' : 'Sick note recorded.');
    } catch (e) {
      setError(errorMessage(e, 'Could not record the sick note.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Record a sick note</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="First day off" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} slotProps={dateSlot} fullWidth />
            <TextField label="Last day off" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} slotProps={dateSlot} fullWidth />
          </Stack>
          <TextField label="Issuing doctor" value={issuingDoctor} onChange={(e) => setIssuingDoctor(e.target.value)} required />
          <TextField label="Reason" value={reason} onChange={(e) => setReason(e.target.value)} required multiline minRows={2}
            helperText="Confidential: HR only sees the dates and “Sick leave”." />
          <FormControlLabel
            control={<Checkbox checked={recordAsLeave} onChange={(e) => setRecordAsLeave(e.target.checked)} />}
            label="Also record these days as approved sick leave"
          />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !issuingDoctor.trim() || !reason.trim() || !startDate || !endDate}>
          Save sick note
        </Button>
      </DialogActions>
    </Dialog>
  );
}

interface DependantRow { fullName: string; relationship: Relationship; dateOfBirth: string }

/** HR or medical staff set up or change someone's health-insurance enrolment. */
export function InsuranceDialog({ open, staffProfileId, current, onClose, onSaved }: DialogProps & { current: Enrolment | null }) {
  const [scheme, setScheme] = useState<Scheme>('NHIS');
  const [hmoName, setHmoName] = useState('');
  const [membershipNumber, setMembershipNumber] = useState('');
  const [plan, setPlan] = useState('');
  const [startDate, setStartDate] = useState(today());
  const [endDate, setEndDate] = useState('');
  const [dependants, setDependants] = useState<DependantRow[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (!open) return;
    setScheme(current?.scheme ?? 'NHIS');
    setHmoName(current?.hmoName ?? '');
    setMembershipNumber(current?.membershipNumber ?? '');
    setPlan(current?.plan ?? '');
    setStartDate(current?.startDate ?? today());
    setEndDate(current?.endDate ?? '');
    setDependants((current?.dependants ?? []).map((d) => ({
      fullName: d.fullName, relationship: d.relationship, dateOfBirth: d.dateOfBirth ?? '',
    })));
    setError(null);
  }, [open, current]);

  function change(i: number, patch: Partial<DependantRow>) {
    setDependants((rows) => rows.map((r, j) => (j === i ? { ...r, ...patch } : r)));
  }

  async function save() {
    setSaving(true);
    try {
      await httpClient.put(`/api/medical/staff/${staffProfileId}/insurance`, {
        scheme, hmoName: hmoName.trim() || null, membershipNumber: membershipNumber.trim(), plan: plan.trim() || null,
        startDate, endDate: endDate || null,
        dependants: dependants.filter((d) => d.fullName.trim()).map((d) => ({
          fullName: d.fullName.trim(), relationship: d.relationship, dateOfBirth: d.dateOfBirth || null,
        })),
      });
      onSaved('Health insurance saved.');
    } catch (e) {
      setError(errorMessage(e, 'Could not save the enrolment.'));
    } finally {
      setSaving(false);
    }
  }

  const missing = !membershipNumber.trim() || !startDate || (scheme === 'HMO' && !hmoName.trim());

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{current ? 'Change health insurance' : 'Enrol on health insurance'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Scheme" value={scheme} onChange={(e) => setScheme(e.target.value as Scheme)} fullWidth>
              {Object.entries(SCHEME).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
            <TextField label="HMO name" value={hmoName} onChange={(e) => setHmoName(e.target.value)} required={scheme === 'HMO'} fullWidth />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Membership number" value={membershipNumber} onChange={(e) => setMembershipNumber(e.target.value)} required fullWidth />
            <TextField label="Plan" value={plan} onChange={(e) => setPlan(e.target.value)} fullWidth />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Start date" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} slotProps={dateSlot} fullWidth />
            <TextField label="End date" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} slotProps={dateSlot} fullWidth />
          </Stack>
          <Typography variant="subtitle2" component="h3">Dependants covered</Typography>
          {dependants.map((d, i) => (
            <Stack key={i} direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
              <TextField size="small" label={`Dependant ${i + 1} name`} value={d.fullName} onChange={(e) => change(i, { fullName: e.target.value })} fullWidth />
              <TextField size="small" select label="Relationship" value={d.relationship} onChange={(e) => change(i, { relationship: e.target.value as Relationship })} sx={{ minWidth: 130 }}>
                {Object.entries(RELATIONSHIP).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
              </TextField>
              <TextField size="small" label="Date of birth" type="date" value={d.dateOfBirth} onChange={(e) => change(i, { dateOfBirth: e.target.value })} slotProps={dateSlot} />
              <IconButton aria-label={`Remove dependant ${i + 1}`} onClick={() => setDependants((rows) => rows.filter((_, j) => j !== i))}>
                <DeleteIcon fontSize="small" />
              </IconButton>
            </Stack>
          ))}
          <Button sx={{ alignSelf: 'flex-start' }} onClick={() => setDependants((rows) => [...rows, { fullName: '', relationship: 'CHILD', dateOfBirth: '' }])}>
            Add a dependant
          </Button>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || missing}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
