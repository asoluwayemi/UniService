import { useEffect, useMemo, useState } from 'react';
import {
  Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Stack, TextField,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { AWARD_TYPE, errorMessage, type Award, type AwardType, type RecordAwardBody, type StaffOption } from './types';

export interface RecordAwardPreset {
  staffProfileId: number;
  milestoneYears: number;
}

interface Props {
  open: boolean;
  staff: StaffOption[];
  milestones: number[];
  preset: RecordAwardPreset | null;
  /** The last award recorded, to suggest the same signatory and ceremony. */
  previous: Award | null;
  onClose: () => void;
  onSaved: (award: Award) => void;
}

function today() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** HR records the award presented to one member of staff for one service milestone. */
export function RecordAwardDialog({ open, staff, milestones, preset, previous, onClose, onSaved }: Props) {
  const [staffId, setStaffId] = useState<number | ''>('');
  const [years, setYears] = useState<number | ''>('');
  const [datePresented, setDatePresented] = useState(today());
  const [awardType, setAwardType] = useState<AwardType>('CERTIFICATE');
  const [description, setDescription] = useState('');
  const [cashAmount, setCashAmount] = useState('');
  const [ceremonyName, setCeremonyName] = useState('');
  const [notes, setNotes] = useState('');
  const [signatoryName, setSignatoryName] = useState('');
  const [signatoryTitle, setSignatoryTitle] = useState('');
  const [notify, setNotify] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    setStaffId(preset?.staffProfileId ?? '');
    setYears(preset?.milestoneYears ?? '');
    setDatePresented(today());
    setAwardType('CERTIFICATE');
    setDescription('');
    setCashAmount('');
    setCeremonyName(previous?.ceremonyName ?? '');
    setNotes('');
    setSignatoryName(previous?.signatoryName ?? '');
    setSignatoryTitle(previous?.signatoryTitle ?? '');
    setNotify(true);
    setError(null);
  }, [open, preset, previous]);

  const person = useMemo(() => staff.find((s) => s.id === staffId) ?? null, [staff, staffId]);
  const open_ = person ? milestones.filter((m) => !person.awardedMilestones.includes(m)) : milestones;
  const cash = awardType === 'CASH_GIFT';
  const ready =
    staffId !== '' && years !== '' && datePresented && signatoryName.trim() && signatoryTitle.trim() &&
    (!cash || Number(cashAmount) > 0);

  async function save() {
    if (!ready) return;
    setSaving(true);
    setError(null);
    const body: RecordAwardBody = {
      staffProfileId: Number(staffId),
      milestoneYears: Number(years),
      datePresented,
      awardType,
      description: description.trim() || null,
      cashAmount: cash ? Number(cashAmount) : null,
      ceremonyName: ceremonyName.trim() || null,
      notes: notes.trim() || null,
      signatoryName: signatoryName.trim(),
      signatoryTitle: signatoryTitle.trim(),
      notifyStaff: notify,
    };
    try {
      const res = await httpClient.post<Award>('/api/long-service/awards', body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not record the award.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Record a long-service award</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField
            select
            label="Staff member"
            value={staffId}
            onChange={(e) => { setStaffId(Number(e.target.value)); setYears(''); }}
            disabled={!!preset}
            helperText={person ? `${person.yearsOfService} years of service since ${person.serviceStartDate}` : ' '}
          >
            {staff.map((s) => (
              <MenuItem key={s.id} value={s.id}>
                {s.staffName} ({s.staffNumber})
              </MenuItem>
            ))}
          </TextField>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              select
              fullWidth
              label="Milestone"
              value={years}
              onChange={(e) => setYears(Number(e.target.value))}
              disabled={!!preset}
            >
              {(preset ? [preset.milestoneYears] : open_).map((m) => (
                <MenuItem key={m} value={m}>
                  {m} years
                </MenuItem>
              ))}
            </TextField>
            <TextField
              fullWidth
              type="date"
              label="Date presented"
              value={datePresented}
              onChange={(e) => setDatePresented(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }}
            />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select fullWidth label="Award" value={awardType} onChange={(e) => setAwardType(e.target.value as AwardType)}>
              {(Object.keys(AWARD_TYPE) as AwardType[]).map((t) => (
                <MenuItem key={t} value={t}>
                  {AWARD_TYPE[t]}
                </MenuItem>
              ))}
            </TextField>
            {cash && (
              <TextField
                fullWidth
                type="number"
                label="Amount (₦)"
                value={cashAmount}
                onChange={(e) => setCashAmount(e.target.value)}
                slotProps={{ htmlInput: { min: 0, step: '0.01' } }}
              />
            )}
          </Stack>
          <TextField label="Description" value={description} onChange={(e) => setDescription(e.target.value)}
            slotProps={{ htmlInput: { maxLength: 300 } }} placeholder="e.g. Engraved wall plaque" />
          <TextField label="Ceremony" value={ceremonyName} onChange={(e) => setCeremonyName(e.target.value)}
            slotProps={{ htmlInput: { maxLength: 200 } }} placeholder="e.g. 2026 Long Service Awards Ceremony" />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField fullWidth label="Signed by" value={signatoryName} onChange={(e) => setSignatoryName(e.target.value)}
              slotProps={{ htmlInput: { maxLength: 150 } }} />
            <TextField fullWidth label="Signatory's title" value={signatoryTitle} onChange={(e) => setSignatoryTitle(e.target.value)}
              slotProps={{ htmlInput: { maxLength: 150 } }} placeholder="e.g. Vice-Chancellor" />
          </Stack>
          <TextField label="Notes" multiline minRows={2} value={notes} onChange={(e) => setNotes(e.target.value)}
            slotProps={{ htmlInput: { maxLength: 1000 } }} />
          <FormControlLabel
            control={<Checkbox checked={notify} onChange={(e) => setNotify(e.target.checked)} />}
            label="Let the staff member know"
          />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!ready || saving}>
          Record award
        </Button>
      </DialogActions>
    </Dialog>
  );
}
