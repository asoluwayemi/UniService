import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack,
  TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { MedicalFileView } from './MedicalFileView';
import { EnrolDialog, EnrolmentExtra, ProviderChangeDialog, SchemeChooser } from '../healthinsurance/MyHealthInsurance';
import type { MyInsurance, SchemeOption } from '../healthinsurance/types';
import {
  CHANGE_STATUS, RELATIONSHIP, errorMessage, formatDate, type MedicalFile, type Relationship,
} from './types';

/** A member of staff's own fitness results, sick notes and health insurance, and asking for dependant changes. */
export function MyHealthPage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MedicalFile | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const [insurance, setInsurance] = useState<MyInsurance | null>(null);
  const [enrolling, setEnrolling] = useState<SchemeOption | null>(null);
  const [changingProvider, setChangingProvider] = useState(false);

  const load = useCallback(() => {
    httpClient
      .get<MedicalFile>('/api/medical/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your health record.')));
    // Schemes and providers come from the health-insurance service; the page still works if it cannot be reached.
    httpClient
      .get<MyInsurance>('/api/health-insurance/mine')
      .then((r) => setInsurance(r.data))
      .catch(() => setInsurance(null));
  }, []);

  useEffect(load, [load]);

  const pendingRemovals = new Set(
    (data?.dependantRequests ?? []).filter((r) => r.status === 'PENDING' && r.dependantId).map((r) => r.dependantId),
  );

  async function askToRemove(id: number, name: string) {
    const ok = await confirm({
      title: `Remove ${name}?`,
      message: 'HR or the staff clinic will check the request before they come off your health insurance.',
      confirmText: 'Ask to remove',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/medical/mine/dependants/${id}/remove`);
      setNotice('Request sent for approval.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    }
  }

  async function withdrawProviderChange(id: number) {
    try {
      await httpClient.post(`/api/health-insurance/mine/provider-changes/${id}/cancel`);
      setNotice('Request withdrawn.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  async function withdraw(id: number) {
    try {
      await httpClient.post(`/api/medical/mine/dependant-requests/${id}/cancel`);
      setNotice('Request withdrawn.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  return (
    <Box>
      <PageHeader
        title="My health"
        subtitle="Your fitness-for-duty results, sick notes and health insurance. Only you and the staff clinic see clinical details."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {data === null && !error && <LoadingState variant="detail" />}
      {data && (
        <Stack spacing={3}>
          <MedicalFileView
            file={data}
            insuranceActions={
              data.insurance && (
                <Stack direction="row" spacing={1}>
                  {insurance?.canRequestProviderChange && (
                    <Button variant="outlined" onClick={() => setChangingProvider(true)}>Change provider</Button>
                  )}
                  <Button variant="outlined" onClick={() => setAdding(true)}>Add a dependant</Button>
                </Stack>
              )
            }
            notEnrolledContent={insurance && <SchemeChooser schemes={insurance.schemes} onEnrol={setEnrolling} />}
            insuranceExtra={insurance && <EnrolmentExtra data={insurance} onWithdraw={withdrawProviderChange} />}
            dependantAction={(id, name) =>
              pendingRemovals.has(id) ? (
                <Chip size="small" label="Removal requested" />
              ) : (
                <Button size="small" color="error" onClick={() => askToRemove(id, name)}>Ask to remove</Button>
              )
            }
          />
          {data.dependantRequests.length > 0 && (
            <Card>
              <CardContent>
                <Typography variant="h6" component="h2" sx={{ mb: 1.5 }}>Your dependant requests</Typography>
                <Stack spacing={1.5}>
                  {data.dependantRequests.map((r) => (
                    <Stack key={r.id} direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
                      <Typography variant="body2" sx={{ flex: 1 }}>
                        {r.changeType === 'ADD' ? 'Add' : 'Remove'} {r.fullName} ({RELATIONSHIP[r.relationship]}) · asked{' '}
                        {formatDate(r.createdAt)}
                        {r.decisionComment && ` · ${r.decisionComment}`}
                      </Typography>
                      <Chip size="small" color={CHANGE_STATUS[r.status].color} label={CHANGE_STATUS[r.status].label} />
                      {r.status === 'PENDING' && (
                        <Button size="small" onClick={() => withdraw(r.id)}>Withdraw</Button>
                      )}
                    </Stack>
                  ))}
                </Stack>
              </CardContent>
            </Card>
          )}
        </Stack>
      )}
      <EnrolDialog
        scheme={enrolling}
        onClose={() => setEnrolling(null)}
        onDone={() => {
          setEnrolling(null);
          setNotice('You are enrolled. HR will add the card numbers once the scheme issues them.');
          load();
        }}
      />
      {insurance && (
        <ProviderChangeDialog
          open={changingProvider}
          data={insurance}
          onClose={() => setChangingProvider(false)}
          onDone={() => {
            setChangingProvider(false);
            setNotice('Request sent. HR will approve the change of provider.');
            load();
          }}
        />
      )}
      <AddDependantDialog
        open={adding}
        onClose={() => setAdding(false)}
        onSent={() => {
          setAdding(false);
          setNotice('Request sent. HR or the staff clinic will approve it before the dependant is covered.');
          load();
        }}
      />
    </Box>
  );
}

function AddDependantDialog({ open, onClose, onSent }: { open: boolean; onClose: () => void; onSent: () => void }) {
  const [fullName, setFullName] = useState('');
  const [relationship, setRelationship] = useState<Relationship>('CHILD');
  const [dateOfBirth, setDateOfBirth] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (open) {
      setFullName('');
      setRelationship('CHILD');
      setDateOfBirth('');
      setError(null);
    }
  }, [open]);

  async function send() {
    setSaving(true);
    try {
      await httpClient.post('/api/medical/mine/dependants', {
        fullName: fullName.trim(),
        relationship,
        dateOfBirth: dateOfBirth || null,
      });
      onSent();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Add a dependant</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Full name" value={fullName} onChange={(e) => setFullName(e.target.value)} required />
          <TextField select label="Relationship" value={relationship} onChange={(e) => setRelationship(e.target.value as Relationship)}>
            {Object.entries(RELATIONSHIP).map(([k, v]) => <MenuItem key={k} value={k}>{v}</MenuItem>)}
          </TextField>
          <TextField
            label="Date of birth"
            type="date"
            value={dateOfBirth}
            onChange={(e) => setDateOfBirth(e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }}
          />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={send} disabled={saving || !fullName.trim()}>Send for approval</Button>
      </DialogActions>
    </Dialog>
  );
}
