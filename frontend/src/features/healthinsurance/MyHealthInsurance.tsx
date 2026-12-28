import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem,
  Stack, TextField, Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { httpClient } from '../../app/httpClient';
import { RELATIONSHIP, errorMessage, formatDate, type Relationship } from '../medical/types';
import {
  PROVIDER_CHANGE_STATUS, coverText, formatMoney, premiumText,
  type EnrolmentView, type MyInsurance, type ProviderChange, type SchemeOption,
} from './types';

/** The schemes a member who is not enrolled can join. */
export function SchemeChooser({ schemes, onEnrol }: { schemes: SchemeOption[]; onEnrol: (s: SchemeOption) => void }) {
  if (schemes.length === 0) {
    return <Typography variant="body2" color="text.secondary">You are not enrolled, and no scheme is open for enrolment just now. Ask HR.</Typography>;
  }
  return (
    <Stack spacing={1.5}>
      <Typography variant="body2" color="text.secondary">
        You are not enrolled on health insurance yet. Choose a scheme to cover yourself and your family.
      </Typography>
      {schemes.map((s) => (
        <Box key={s.id} sx={{ border: 1, borderColor: 'divider', borderRadius: 1, p: 1.5 }}>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
            <Box sx={{ flex: 1 }}>
              <Typography variant="subtitle2">{s.name}{s.hmoName ? ` · ${s.hmoName}` : ''}</Typography>
              <Typography variant="body2" color="text.secondary">
                {premiumText(s.premiumBasis, s.premiumValue)} · you pay {s.employeeSharePercent}% ({formatMoney(s.employeeShare)} a month
                from your salary) · {coverText(s)} · {s.providers.length} accredited {s.providers.length === 1 ? 'provider' : 'providers'}
              </Typography>
              {s.description && <Typography variant="body2">{s.description}</Typography>}
            </Box>
            <Button variant="contained" onClick={() => onEnrol(s)} disabled={s.providers.length === 0}>Enrol</Button>
          </Stack>
        </Box>
      ))}
    </Stack>
  );
}

/** What the member pays, any provider-change requests and when they may change provider. */
export function EnrolmentExtra({ data, onWithdraw }: { data: MyInsurance; onWithdraw: (id: number) => void }) {
  const e = data.enrolment;
  if (!e) return null;
  return (
    <Stack spacing={1.5} sx={{ mt: 2 }}>
      {e.employeeShare !== null && (
        <Typography variant="body2">
          Monthly premium {formatMoney(e.monthlyPremium)}: you pay {formatMoney(e.employeeShare)} through payroll and the
          university pays {formatMoney(e.employerShare)}.
        </Typography>
      )}
      {e.awaitingCards && (
        <Alert severity="info">HR will add the card numbers here once the scheme issues them.</Alert>
      )}
      {data.providerChangeFrom && (
        <Typography variant="body2" color="text.secondary">
          You can ask to change your provider from {formatDate(data.providerChangeFrom)}.
        </Typography>
      )}
      {data.providerRequests.length > 0 && <ProviderRequestList requests={data.providerRequests} onWithdraw={onWithdraw} />}
    </Stack>
  );
}

function ProviderRequestList({ requests, onWithdraw }: { requests: ProviderChange[]; onWithdraw: (id: number) => void }) {
  return (
    <Card variant="outlined">
      <CardContent>
        <Typography variant="subtitle2" component="h3" sx={{ mb: 1 }}>Your provider changes</Typography>
        <Stack spacing={1}>
          {requests.map((r) => (
            <Stack key={r.id} direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
              <Typography variant="body2" sx={{ flex: 1 }}>
                To {r.toProviderName} · asked {formatDate(r.createdAt)}{r.decisionComment && ` · ${r.decisionComment}`}
              </Typography>
              <Chip size="small" color={PROVIDER_CHANGE_STATUS[r.status].color} label={PROVIDER_CHANGE_STATUS[r.status].label} />
              {r.status === 'PENDING' && <Button size="small" onClick={() => onWithdraw(r.id)}>Withdraw</Button>}
            </Stack>
          ))}
        </Stack>
      </CardContent>
    </Card>
  );
}

interface Row { fullName: string; relationship: Relationship; dateOfBirth: string }

/** Enrol on a scheme: choose a primary provider and list the dependants to cover. */
export function EnrolDialog({ scheme, onClose, onDone }: {
  scheme: SchemeOption | null; onClose: () => void; onDone: (e: EnrolmentView) => void;
}) {
  const [providerId, setProviderId] = useState<number | ''>('');
  const [rows, setRows] = useState<Row[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (scheme) {
      setProviderId('');
      setRows([]);
      setError(null);
    }
  }, [scheme]);

  if (!scheme) return null;
  const spouses = rows.filter((r) => r.relationship === 'SPOUSE').length;
  const children = rows.filter((r) => r.relationship === 'CHILD').length;
  const others = rows.length - spouses - children;
  const overLimit = spouses > scheme.maxSpouses || children > scheme.maxChildren || others > scheme.maxOtherDependants;
  const allowed = (Object.keys(RELATIONSHIP) as Relationship[]).filter((r) =>
    r === 'SPOUSE' ? scheme.maxSpouses > 0 : r === 'CHILD' ? scheme.maxChildren > 0 : scheme.maxOtherDependants > 0);

  function update(i: number, patch: Partial<Row>) {
    setRows((rs) => rs.map((r, j) => (j === i ? { ...r, ...patch } : r)));
  }

  async function save() {
    setSaving(true);
    try {
      const res = await httpClient.post<EnrolmentView>('/api/health-insurance/mine/enrol', {
        schemeId: scheme!.id,
        providerId,
        dependants: rows.map((r) => ({ fullName: r.fullName.trim(), relationship: r.relationship, dateOfBirth: r.dateOfBirth || null })),
      });
      onDone(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not enrol you.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Enrol on {scheme.name}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">
            Covers: {coverText(scheme)}. You will pay {formatMoney(scheme.employeeShare)} a month from your salary.
          </Typography>
          <TextField select label="Primary provider" value={providerId} required
            onChange={(e) => setProviderId(Number(e.target.value))}>
            {scheme.providers.map((p) => (
              <MenuItem key={p.id} value={p.id}>{p.name}{p.city ? `, ${p.city}` : ''}</MenuItem>
            ))}
          </TextField>
          <Typography variant="subtitle2">Dependants</Typography>
          {rows.map((r, i) => (
            <Stack key={i} direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
              <TextField label={`Dependant ${i + 1} full name`} value={r.fullName} size="small" sx={{ flex: 2 }}
                onChange={(e) => update(i, { fullName: e.target.value })} />
              <TextField select label="Relationship" value={r.relationship} size="small" sx={{ flex: 1 }}
                onChange={(e) => update(i, { relationship: e.target.value as Relationship })}>
                {allowed.map((k) => <MenuItem key={k} value={k}>{RELATIONSHIP[k]}</MenuItem>)}
              </TextField>
              <TextField label="Date of birth" type="date" value={r.dateOfBirth} size="small" sx={{ flex: 1 }}
                onChange={(e) => update(i, { dateOfBirth: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
              <IconButton aria-label={`Remove dependant ${i + 1}`} onClick={() => setRows((rs) => rs.filter((_, j) => j !== i))}>
                <DeleteIcon />
              </IconButton>
            </Stack>
          ))}
          {overLimit && <Alert severity="warning">This scheme covers {coverText(scheme).toLowerCase()}.</Alert>}
          <Box>
            <Button onClick={() => setRows((rs) => [...rs, { fullName: '', relationship: allowed.includes('CHILD') ? 'CHILD' : allowed[0] ?? 'CHILD', dateOfBirth: '' }])}
              disabled={allowed.length === 0}>
              Add a dependant
            </Button>
          </Box>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save}
          disabled={saving || providerId === '' || overLimit || rows.some((r) => !r.fullName.trim())}>
          Enrol
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/** Ask HR to move to another accredited provider. */
export function ProviderChangeDialog({ open, data, onClose, onDone }: {
  open: boolean; data: MyInsurance; onClose: () => void; onDone: () => void;
}) {
  const [providerId, setProviderId] = useState<number | ''>('');
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const options = data.providers.filter((p) => p.id !== data.enrolment?.providerId);

  useEffect(() => {
    if (!open) return;
    setProviderId('');
    setReason('');
    setError(null);
  }, [open]);

  async function save() {
    setSaving(true);
    try {
      await httpClient.post('/api/health-insurance/mine/provider-changes', { providerId, reason: reason.trim() });
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Change provider</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select label="New provider" value={providerId} required onChange={(e) => setProviderId(Number(e.target.value))}>
            {options.map((p) => <MenuItem key={p.id} value={p.id}>{p.name}</MenuItem>)}
          </TextField>
          <TextField label="Reason" value={reason} onChange={(e) => setReason(e.target.value)} required multiline minRows={2}
            slotProps={{ htmlInput: { maxLength: 500 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || providerId === '' || !reason.trim()}>Send to HR</Button>
      </DialogActions>
    </Dialog>
  );
}
