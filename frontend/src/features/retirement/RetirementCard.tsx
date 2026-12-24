import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Button, Card, CardContent, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, Stack,
  TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { useConfirm } from '../../components/ConfirmDialog';
import { PensionPositionCard, RetirementDateCard } from './MyRetirementPage';
import { errorMessage, type RetirementSummary } from './types';

/** On a staff record, for HR with RETIREMENT_MANAGE: retirement date and countdown, pension position and the RSA. */
export function RetirementCard({ staffProfileId }: { staffProfileId: number }) {
  const confirm = useConfirm();
  const [summary, setSummary] = useState<RetirementSummary | null>(null);
  const [failed, setFailed] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);
  const [pfaName, setPfaName] = useState('');
  const [rsaPin, setRsaPin] = useState('');
  const [exempt, setExempt] = useState(false);
  const [exemptionReason, setExemptionReason] = useState('');

  const load = useCallback(() => {
    httpClient.get<RetirementSummary>(`/api/retirement/staff/${staffProfileId}`)
      .then((r) => {
        if (!r.data?.retirement) { setFailed(true); return; }
        setSummary(r.data);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  }, [staffProfileId]);

  useEffect(() => { load(); }, [load]);

  if (failed || !summary) return null;

  function openEdit() {
    if (!summary) return;
    setPfaName(summary.pension.pfaName ?? '');
    setRsaPin(summary.pension.rsaPin ?? '');
    setExempt(summary.pension.exempt);
    setExemptionReason(summary.pension.exemptionReason ?? '');
    setError(null);
    setEditing(true);
  }

  function savePension() {
    httpClient.put(`/api/retirement/staff/${staffProfileId}/pension`, { pfaName, rsaPin, exempt, exemptionReason })
      .then(() => { setEditing(false); setNotice('PFA and RSA PIN saved.'); load(); })
      .catch((e) => setError(errorMessage(e, 'Could not save the pension details.')));
  }

  async function startCase() {
    if (!summary) return;
    const ok = await confirm({
      title: 'Start the retirement case?',
      message: 'This opens an approved retirement exit in Offboarding, starts exit clearance and tells the staff member.',
      confirmText: 'Start retirement case',
    });
    if (!ok) return;
    httpClient.post(`/api/retirement/staff/${staffProfileId}/start-case`, {})
      .then(() => { setNotice('Retirement case started. Clearance is under Offboarding.'); load(); })
      .catch((e) => {
        setNotice(null);
        setError(errorMessage(e, 'Could not start the retirement case.'));
      });
  }

  const r = summary.retirement;
  const openExit = summary.exitStatus === 'SUBMITTED' || summary.exitStatus === 'APPROVED';
  const canStart = !!r.retirementDate && !openExit && (r.pastDue || r.totalMonthsLeft < 12);

  return (
    <Stack spacing={2}>
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      {error && !editing && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      <RetirementDateCard summary={summary} mine={false} />
      <PensionPositionCard summary={summary} mine={false} />
      <Card>
        <CardContent>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} justifyContent="space-between" alignItems={{ sm: 'center' }}>
            <Typography variant="body2" color="text.secondary">
              Pre-retirement checklist: {summary.checklistDone} of {summary.checklist.length} gathered.
            </Typography>
            <Stack direction="row" spacing={1}>
              <Button size="small" variant="outlined" onClick={openEdit}>Edit PFA / RSA PIN</Button>
              {canStart && <Button size="small" variant="contained" onClick={startCase}>Start retirement case</Button>}
            </Stack>
          </Stack>
        </CardContent>
      </Card>

      <Dialog open={editing} onClose={() => setEditing(false)} fullWidth maxWidth="sm">
        <DialogTitle>Pension Fund Administrator and RSA PIN</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {error && <Alert severity="error">{error}</Alert>}
            <FormControlLabel control={<Checkbox checked={exempt} onChange={(e) => setExempt(e.target.checked)} />}
                              label="Exempt from the Contributory Pension Scheme" />
            {exempt
              ? <TextField label="Reason for exemption" value={exemptionReason} onChange={(e) => setExemptionReason(e.target.value)} multiline minRows={2} />
              : (
                <>
                  <TextField label="Pension Fund Administrator" value={pfaName} onChange={(e) => setPfaName(e.target.value)} />
                  <TextField label="RSA PIN" value={rsaPin} onChange={(e) => setRsaPin(e.target.value)} helperText="PEN followed by 12 digits" />
                </>
              )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setEditing(false)}>Cancel</Button>
          <Button variant="contained" onClick={savePension}>Save</Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}
