import { useState } from 'react';
import {
  Alert, Autocomplete, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
  Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  BASIS_LABEL, STATE, TYPE_LABEL, errorMessage, formatDate, naira, type Engagement, type EngagementInput,
  type EngagementType, type Options, type PayBasis,
} from './types';

export function StateChip({ engagement }: { engagement: Pick<Engagement, 'state' | 'letExpire'> }) {
  const s = STATE[engagement.state];
  return (
    <Stack direction="row" spacing={0.5}>
      <Chip size="small" label={s.label} color={s.color} />
      {engagement.letExpire && engagement.state !== 'EXPIRED' && <Chip size="small" variant="outlined" label="Not renewing" />}
    </Stack>
  );
}

export function payText(e: Pick<Engagement, 'rate' | 'payBasis'>): string {
  return `${naira(e.rate)} ${BASIS_LABEL[e.payBasis]}`;
}

function emptyInput(): EngagementInput {
  return {
    staffProfileId: null, type: 'CASUAL', orgUnitId: null, roleTitle: '', startDate: '', endDate: '', payBasis: 'DAILY',
    rate: '', fundingSource: '', costCentre: '', notes: '',
  };
}

function fromEngagement(e: Engagement): EngagementInput {
  return {
    staffProfileId: e.staffProfileId, type: e.type, orgUnitId: e.orgUnitId, roleTitle: e.roleTitle, startDate: e.startDate,
    endDate: e.endDate, payBasis: e.payBasis, rate: String(e.rate), fundingSource: e.fundingSource, costCentre: e.costCentre ?? '',
    notes: e.notes ?? '',
  };
}

const DEFAULT_BASIS: Record<EngagementType, PayBasis> = { CASUAL: 'DAILY', FIXED_TERM: 'MONTHLY', VISITING: 'PER_SESSION', CONSULTANT: 'MONTHLY' };

/** Creates an engagement, or changes one still running. */
export function EngagementFormDialog({
  options, editing, onClose, onSaved,
}: {
  options: Options;
  editing: Engagement | null;
  onClose: () => void;
  onSaved: (e: Engagement) => void;
}) {
  const [form, setForm] = useState<EngagementInput>(editing ? fromEngagement(editing) : emptyInput());
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const set = <K extends keyof EngagementInput>(k: K, v: EngagementInput[K]) => setForm((f) => ({ ...f, [k]: v }));

  const person = options.staff.find((s) => s.id === form.staffProfileId) ?? null;
  const unit = options.units.find((u) => u.id === form.orgUnitId) ?? null;
  const ready = form.staffProfileId != null && form.orgUnitId != null && form.roleTitle.trim() && form.startDate && form.endDate
    && form.rate !== '' && Number(form.rate) >= 0 && form.fundingSource.trim();

  async function save() {
    setSaving(true);
    setError(null);
    const body = { ...form, rate: Number(form.rate), costCentre: form.costCentre || null, notes: form.notes || null };
    try {
      const res = editing
        ? await httpClient.put<Engagement>(`/api/engagements/manage/${editing.id}`, body)
        : await httpClient.post<Engagement>('/api/engagements/manage', body);
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the engagement.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{editing ? `Change ${editing.staffName}'s engagement` : 'New temporary engagement'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {!editing && (
            <Typography variant="body2" color="text.secondary">
              The person must already be on the staff register (add them under Staff first, with employment type contract or adjunct).
            </Typography>
          )}
          <Autocomplete
            options={options.staff}
            value={person}
            disabled={!!editing}
            onChange={(_, v) => set('staffProfileId', v?.id ?? null)}
            getOptionLabel={(s) => `${s.name} (${s.staffNumber})${s.separated ? ', left' : ''}`}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            renderInput={(params) => <TextField {...params} label="Person" required />}
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Type" value={form.type} sx={{ flex: 1 }}
              onChange={(e) => {
                const t = e.target.value as EngagementType;
                setForm((f) => ({ ...f, type: t, payBasis: editing ? f.payBasis : DEFAULT_BASIS[t] }));
              }}>
              {(Object.keys(TYPE_LABEL) as EngagementType[]).map((t) => <MenuItem key={t} value={t}>{TYPE_LABEL[t]}</MenuItem>)}
            </TextField>
            <Autocomplete
              sx={{ flex: 1 }}
              options={options.units}
              value={unit}
              onChange={(_, v) => set('orgUnitId', v?.id ?? null)}
              getOptionLabel={(u) => u.name}
              isOptionEqualToValue={(a, b) => a.id === b.id}
              renderInput={(params) => <TextField {...params} label="Unit" required />}
            />
          </Stack>
          <TextField label="Role" required value={form.roleTitle} onChange={(e) => set('roleTitle', e.target.value)} inputProps={{ maxLength: 150 }} />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField type="date" label="Start date" required value={form.startDate} onChange={(e) => set('startDate', e.target.value)} InputLabelProps={{ shrink: true }} sx={{ flex: 1 }} />
            <TextField type="date" label="End date" required value={form.endDate} onChange={(e) => set('endDate', e.target.value)} InputLabelProps={{ shrink: true }} sx={{ flex: 1 }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Paid" value={form.payBasis} onChange={(e) => set('payBasis', e.target.value as PayBasis)} sx={{ flex: 1 }}>
              <MenuItem value="DAILY">Daily rate (days worked)</MenuItem>
              <MenuItem value="MONTHLY">Monthly amount</MenuItem>
              <MenuItem value="PER_SESSION">Per session</MenuItem>
            </TextField>
            <TextField type="number" label={`Amount (₦ ${BASIS_LABEL[form.payBasis]})`} required value={form.rate}
              onChange={(e) => set('rate', e.target.value)} inputProps={{ min: 0, step: '0.01' }} sx={{ flex: 1 }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Funding source" required value={form.fundingSource} onChange={(e) => set('fundingSource', e.target.value)}
              helperText="e.g. IGR, TETFund project, departmental budget" inputProps={{ maxLength: 200 }} sx={{ flex: 2 }} />
            <TextField label="Cost centre" value={form.costCentre} onChange={(e) => set('costCentre', e.target.value)} inputProps={{ maxLength: 50 }} sx={{ flex: 1 }} />
          </Stack>
          <TextField label="Notes" multiline minRows={2} value={form.notes} onChange={(e) => set('notes', e.target.value)} inputProps={{ maxLength: 1000 }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!ready || saving}>{editing ? 'Save changes' : 'Create engagement'}</Button>
      </DialogActions>
    </Dialog>
  );
}

function nextDay(iso: string): string {
  const d = new Date(`${iso}T00:00:00`);
  d.setDate(d.getDate() + 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** Renews an engagement: a new one for the same person, on the same or new terms. */
export function RenewDialog({ engagement, onClose, onSaved }: { engagement: Engagement; onClose: () => void; onSaved: (e: Engagement) => void }) {
  const [startDate, setStartDate] = useState(nextDay(engagement.endDate));
  const [endDate, setEndDate] = useState('');
  const [rate, setRate] = useState(String(engagement.rate));
  const [fundingSource, setFundingSource] = useState(engagement.fundingSource);
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<Engagement>(`/api/engagements/manage/${engagement.id}/renew`, {
        startDate, endDate, rate: Number(rate), fundingSource, note: note || null,
      });
      onSaved(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not renew the engagement.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Renew {engagement.staffName}'s engagement</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">
            {engagement.roleTitle}, {engagement.orgUnitName}: {formatDate(engagement.startDate)} to {formatDate(engagement.endDate)}, {payText(engagement)}.
            The renewal is a new engagement linked to this one.
          </Typography>
          {engagement.headRecommendation && (
            <Alert severity={engagement.headRecommendation === 'RENEW' ? 'success' : 'warning'}>
              {engagement.headRecommendedBy} advised {engagement.headRecommendation === 'RENEW' ? 'renewing' : 'not renewing'}
              {engagement.headComment ? `: ${engagement.headComment}` : '.'}
            </Alert>
          )}
          <Stack direction="row" spacing={2}>
            <TextField type="date" label="New start date" value={startDate} onChange={(e) => setStartDate(e.target.value)} InputLabelProps={{ shrink: true }} sx={{ flex: 1 }} />
            <TextField type="date" label="New end date" required value={endDate} onChange={(e) => setEndDate(e.target.value)} InputLabelProps={{ shrink: true }} sx={{ flex: 1 }} />
          </Stack>
          <TextField type="number" label={`Amount (₦ ${BASIS_LABEL[engagement.payBasis]})`} value={rate} onChange={(e) => setRate(e.target.value)} inputProps={{ min: 0, step: '0.01' }} />
          <TextField label="Funding source" value={fundingSource} onChange={(e) => setFundingSource(e.target.value)} />
          <TextField label="Note" multiline minRows={2} value={note} onChange={(e) => setNote(e.target.value)} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!endDate || !startDate || rate === '' || saving}>Renew</Button>
      </DialogActions>
    </Dialog>
  );
}

/** A short note dialog: HR letting an engagement expire, or a head advising on one. */
export function NoteDialog({
  title, intro, label, confirm, required, onClose, onConfirm,
}: {
  title: string;
  intro: string;
  label: string;
  confirm: string;
  required?: boolean;
  onClose: () => void;
  onConfirm: (note: string) => Promise<void>;
}) {
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function go() {
    setSaving(true);
    setError(null);
    try {
      await onConfirm(note);
    } catch (e) {
      setError(errorMessage(e, 'That did not work. Please try again.'));
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2">{intro}</Typography>
          <TextField label={label} multiline minRows={2} value={note} onChange={(e) => setNote(e.target.value)} required={required} inputProps={{ maxLength: 1000 }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={go} disabled={saving || (required && !note.trim())}>{confirm}</Button>
      </DialogActions>
    </Dialog>
  );
}
