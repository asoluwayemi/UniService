import { useEffect, useState } from 'react';
import {
  Alert, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, FormGroup, MenuItem,
  Stack, Switch, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { RELATIONSHIP, SCHEME, errorMessage, type Scheme } from '../medical/types';
import {
  PROVIDER_TYPE, type EnrolmentView, type HealthProvider, type HealthScheme, type NotEnrolled, type PremiumBasis,
  type ProviderInput, type ProviderType, type SchemeInput,
} from './types';

function useSave(onDone: () => void) {
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  async function run(action: () => Promise<unknown>, fallback: string) {
    setSaving(true);
    try {
      await action();
      onDone();
    } catch (e) {
      setError(errorMessage(e, fallback));
    } finally {
      setSaving(false);
    }
  }
  return { error, setError, saving, run };
}

/** Record the principal's and each dependant's card number. */
export function CardsDialog({ enrolment, onClose, onDone }: { enrolment: EnrolmentView | null; onClose: () => void; onDone: () => void }) {
  const [main, setMain] = useState('');
  const [deps, setDeps] = useState<Record<number, string>>({});
  const { error, setError, saving, run } = useSave(onDone);

  useEffect(() => {
    if (!enrolment) return;
    setMain(enrolment.membershipNumber ?? '');
    setDeps(Object.fromEntries(enrolment.dependants.map((d) => [d.id, d.cardNumber ?? ''])));
    setError(null);
  }, [enrolment, setError]);

  if (!enrolment) return null;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Card numbers for {enrolment.staffName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label={`${enrolment.staffName} (member)`} value={main} onChange={(e) => setMain(e.target.value)}
            slotProps={{ htmlInput: { maxLength: 100 } }} />
          {enrolment.dependants.map((d) => (
            <TextField key={d.id} label={`${d.fullName} (${RELATIONSHIP[d.relationship]})`} value={deps[d.id] ?? ''}
              onChange={(e) => setDeps((m) => ({ ...m, [d.id]: e.target.value }))} slotProps={{ htmlInput: { maxLength: 100 } }} />
          ))}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={saving} onClick={() => run(() => httpClient.put(`/api/health-insurance/enrolments/${enrolment.id}/cards`, {
          membershipNumber: main.trim(),
          dependants: enrolment.dependants.map((d) => ({ id: d.id, cardNumber: (deps[d.id] ?? '').trim() })),
        }), 'Could not save the card numbers.')}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

export function EndDialog({ enrolment, onClose, onDone }: { enrolment: EnrolmentView | null; onClose: () => void; onDone: () => void }) {
  const [endDate, setEndDate] = useState('');
  const { error, setError, saving, run } = useSave(onDone);
  useEffect(() => {
    setEndDate('');
    setError(null);
  }, [enrolment, setError]);
  if (!enrolment) return null;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>End {enrolment.staffName}&apos;s cover</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2">Payroll stops deducting after the month the cover ends.</Typography>
          <TextField label="Last day of cover" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }} required />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" color="error" disabled={saving || !endDate}
          onClick={() => run(() => httpClient.post(`/api/health-insurance/enrolments/${enrolment.id}/end`, { endDate }), 'Could not end the cover.')}>
          End cover
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/** HR enrolling a member of staff; dependants can be added afterwards from their file or by the member. */
export function AdminEnrolDialog({ target, notEnrolled, schemes, providers, onClose, onDone }: {
  target: NotEnrolled | null | 'pick'; notEnrolled: NotEnrolled[]; schemes: HealthScheme[]; providers: HealthProvider[];
  onClose: () => void; onDone: () => void;
}) {
  const [staffId, setStaffId] = useState<number | ''>('');
  const [schemeId, setSchemeId] = useState<number | ''>('');
  const [providerId, setProviderId] = useState<number | ''>('');
  const [startDate, setStartDate] = useState('');
  const { error, setError, saving, run } = useSave(onDone);

  useEffect(() => {
    if (target === null) return;
    setStaffId(target === 'pick' ? '' : target.staffProfileId);
    setSchemeId('');
    setProviderId('');
    setStartDate('');
    setError(null);
  }, [target, setError]);

  if (target === null) return null;
  const scheme = schemes.find((s) => s.id === schemeId);
  const accredited = providers.filter((p) => p.active && scheme?.providerIds.includes(p.id));
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Enrol a member of staff</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select label="Member of staff" value={staffId} required onChange={(e) => setStaffId(Number(e.target.value))}>
            {notEnrolled.map((n) => <MenuItem key={n.staffProfileId} value={n.staffProfileId}>{n.staffName} ({n.staffNumber})</MenuItem>)}
          </TextField>
          <TextField select label="Scheme" value={schemeId} required onChange={(e) => { setSchemeId(Number(e.target.value)); setProviderId(''); }}>
            {schemes.map((s) => <MenuItem key={s.id} value={s.id}>{s.name}</MenuItem>)}
          </TextField>
          <TextField select label="Primary provider" value={providerId} required disabled={!scheme}
            onChange={(e) => setProviderId(Number(e.target.value))}>
            {accredited.map((p) => <MenuItem key={p.id} value={p.id}>{p.name}</MenuItem>)}
          </TextField>
          <TextField label="Cover starts" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }} helperText="Leave empty for today" />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={saving || staffId === '' || schemeId === '' || providerId === ''}
          onClick={() => run(() => httpClient.post('/api/health-insurance/enrolments', {
            staffProfileId: staffId, schemeId, providerId, startDate: startDate || null, dependants: null,
          }), 'Could not enrol the member.')}>
          Enrol
        </Button>
      </DialogActions>
    </Dialog>
  );
}

export type Decision = { id: number; approve: boolean; name: string };

export function DecisionDialog({ decision, onClose, onDone }: { decision: Decision | null; onClose: () => void; onDone: (approved: boolean) => void }) {
  const [comment, setComment] = useState('');
  const { error, setError, saving, run } = useSave(() => onDone(decision?.approve ?? false));
  useEffect(() => {
    setComment('');
    setError(null);
  }, [decision, setError]);
  if (!decision) return null;
  const path = `/api/health-insurance/provider-changes/${decision.id}/${decision.approve ? 'approve' : 'decline'}`;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{decision.approve ? 'Approve' : 'Decline'} {decision.name}&apos;s provider change</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label={decision.approve ? 'Comment (optional)' : 'Reason'} value={comment} required={!decision.approve}
            onChange={(e) => setComment(e.target.value)} multiline minRows={2} slotProps={{ htmlInput: { maxLength: 500 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" color={decision.approve ? 'primary' : 'error'} disabled={saving || (!decision.approve && !comment.trim())}
          onClick={() => run(() => httpClient.post(path, { comment: comment.trim() || null }), 'Could not save the decision.')}>
          {decision.approve ? 'Approve' : 'Decline'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

const EMPTY_SCHEME: SchemeInput = {
  name: '', schemeType: 'NHIS', hmoName: null, plan: null, description: null, premiumBasis: 'PERCENT_OF_BASIC',
  premiumValue: 5, employeeSharePercent: 35, maxSpouses: 1, maxChildren: 4, maxChildAge: 18, maxOtherDependants: 0,
  providerChangeMonths: 12, effectiveFrom: '', effectiveTo: null, active: true, providerIds: [],
};

export function SchemeDialog({ scheme, providers, onClose, onDone }: {
  scheme: HealthScheme | 'new' | null; providers: HealthProvider[]; onClose: () => void; onDone: () => void;
}) {
  const [form, setForm] = useState<SchemeInput>(EMPTY_SCHEME);
  const { error, setError, saving, run } = useSave(onDone);

  useEffect(() => {
    if (scheme === null) return;
    if (scheme === 'new') setForm(EMPTY_SCHEME);
    else {
      const { id: _id, openForEnrolment: _open, members: _members, ...rest } = scheme;
      setForm(rest);
    }
    setError(null);
  }, [scheme, setError]);

  if (scheme === null) return null;
  const set = <K extends keyof SchemeInput>(k: K, v: SchemeInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const num = (v: string) => (v === '' ? 0 : Number(v));
  const save = () => run(() => (scheme === 'new'
    ? httpClient.post('/api/health-insurance/schemes', form)
    : httpClient.put(`/api/health-insurance/schemes/${scheme.id}`, form)), 'Could not save the scheme.');

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{scheme === 'new' ? 'Add a scheme' : `Edit ${scheme.name}`}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Name" value={form.name} onChange={(e) => set('name', e.target.value)} required />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Type" value={form.schemeType} onChange={(e) => set('schemeType', e.target.value as Scheme)} sx={{ flex: 1 }}>
              {Object.entries(SCHEME).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
            </TextField>
            <TextField label="HMO" value={form.hmoName ?? ''} onChange={(e) => set('hmoName', e.target.value || null)} sx={{ flex: 1 }}
              required={form.schemeType === 'HMO'} />
            <TextField label="Plan" value={form.plan ?? ''} onChange={(e) => set('plan', e.target.value || null)} sx={{ flex: 1 }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Premium" value={form.premiumBasis} onChange={(e) => set('premiumBasis', e.target.value as PremiumBasis)} sx={{ flex: 1 }}>
              <MenuItem value="PERCENT_OF_BASIC">% of basic pay</MenuItem>
              <MenuItem value="FIXED">Fixed amount a month</MenuItem>
            </TextField>
            <TextField label={form.premiumBasis === 'FIXED' ? 'Amount (₦)' : 'Percent of basic'} type="number" value={form.premiumValue}
              onChange={(e) => set('premiumValue', num(e.target.value))} sx={{ flex: 1 }} />
            <TextField label="Staff pay (% of premium)" type="number" value={form.employeeSharePercent}
              onChange={(e) => set('employeeSharePercent', num(e.target.value))} sx={{ flex: 1 }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Spouses" type="number" value={form.maxSpouses} onChange={(e) => set('maxSpouses', num(e.target.value))} />
            <TextField label="Children" type="number" value={form.maxChildren} onChange={(e) => set('maxChildren', num(e.target.value))} />
            <TextField label="Child age limit" type="number" value={form.maxChildAge ?? ''}
              onChange={(e) => set('maxChildAge', e.target.value === '' ? null : Number(e.target.value))} />
            <TextField label="Other dependants" type="number" value={form.maxOtherDependants}
              onChange={(e) => set('maxOtherDependants', num(e.target.value))} />
          </Stack>
          <TextField label="Months before a change of provider (0 = any time)" type="number" value={form.providerChangeMonths}
            onChange={(e) => set('providerChangeMonths', num(e.target.value))} />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Effective from" type="date" value={form.effectiveFrom} required sx={{ flex: 1 }}
              onChange={(e) => set('effectiveFrom', e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Effective to" type="date" value={form.effectiveTo ?? ''} sx={{ flex: 1 }}
              onChange={(e) => set('effectiveTo', e.target.value || null)} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <TextField label="Description" value={form.description ?? ''} onChange={(e) => set('description', e.target.value || null)} multiline minRows={2} />
          <Typography variant="subtitle2">Accredited providers</Typography>
          {providers.length === 0 ? <Typography variant="body2" color="text.secondary">Add providers first.</Typography> : (
            <FormGroup>
              {providers.map((p) => (
                <FormControlLabel key={p.id} label={p.name} control={
                  <Checkbox checked={form.providerIds.includes(p.id)} onChange={(e) => set('providerIds',
                    e.target.checked ? [...form.providerIds, p.id] : form.providerIds.filter((id) => id !== p.id))} />
                } />
              ))}
            </FormGroup>
          )}
          <FormControlLabel control={<Switch checked={form.active} onChange={(e) => set('active', e.target.checked)} />} label="Open for enrolment" />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.name.trim() || !form.effectiveFrom}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

const EMPTY_PROVIDER: ProviderInput = { name: '', providerType: 'HOSPITAL', address: null, city: null, phone: null, accreditationCode: null, active: true };

export function ProviderDialog({ provider, onClose, onDone }: { provider: HealthProvider | 'new' | null; onClose: () => void; onDone: () => void }) {
  const [form, setForm] = useState<ProviderInput>(EMPTY_PROVIDER);
  const { error, setError, saving, run } = useSave(onDone);

  useEffect(() => {
    if (provider === null) return;
    if (provider === 'new') setForm(EMPTY_PROVIDER);
    else {
      const { id: _id, schemeIds: _s, members: _m, ...rest } = provider;
      setForm(rest);
    }
    setError(null);
  }, [provider, setError]);

  if (provider === null) return null;
  const set = <K extends keyof ProviderInput>(k: K, v: ProviderInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const save = () => run(() => (provider === 'new'
    ? httpClient.post('/api/health-insurance/providers', form)
    : httpClient.put(`/api/health-insurance/providers/${provider.id}`, form)), 'Could not save the provider.');

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{provider === 'new' ? 'Add a provider' : `Edit ${provider.name}`}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Name" value={form.name} onChange={(e) => set('name', e.target.value)} required />
          <TextField select label="Type" value={form.providerType} onChange={(e) => set('providerType', e.target.value as ProviderType)}>
            {Object.entries(PROVIDER_TYPE).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
          </TextField>
          <TextField label="Address" value={form.address ?? ''} onChange={(e) => set('address', e.target.value || null)} />
          <TextField label="City" value={form.city ?? ''} onChange={(e) => set('city', e.target.value || null)} />
          <TextField label="Phone" value={form.phone ?? ''} onChange={(e) => set('phone', e.target.value || null)} />
          <TextField label="Accreditation code" value={form.accreditationCode ?? ''} onChange={(e) => set('accreditationCode', e.target.value || null)} />
          <FormControlLabel control={<Switch checked={form.active} onChange={(e) => set('active', e.target.checked)} />} label="Active" />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.name.trim()}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
