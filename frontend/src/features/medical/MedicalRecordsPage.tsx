import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import {
  Alert, Autocomplete, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { useAuth } from '../../app/AuthContext';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { LoadingState } from '../../components/PageStates';
import { MedicalFileView } from './MedicalFileView';
import { FitnessCheckDialog, InsuranceDialog, SickNoteDialog } from './MedicalDialogs';
import {
  CHECK_TYPE, OUTCOME, RELATIONSHIP, errorMessage, formatDate,
  type DependantChange, type DueCheck, type MedicalFile, type StaffOption,
} from './types';

/** Medical staff (MEDICAL_MANAGE) or HR (HR_ADMIN); anyone else goes back to the dashboard. */
export function RequireMedicalAccess({ children }: { children: ReactNode }) {
  const { hasPermission, hasRole } = useAuth();
  if (!hasPermission('MEDICAL_MANAGE') && !hasRole('HR_ADMIN')) return <Navigate to="/dashboard" replace />;
  return <>{children}</>;
}

type Dialogs = 'check' | 'sick' | 'insurance' | null;

/**
 * Staff medical records for the clinic and HR. The server decides what each sees: HR gets outcomes, dates and insurance
 * but never clinical notes or sick-note reasons. Opening someone's file is written to the audit log.
 */
export function MedicalRecordsPage() {
  const { hasPermission } = useAuth();
  const clinical = hasPermission('MEDICAL_MANAGE');
  const [staff, setStaff] = useState<StaffOption[] | null>(null);
  const [due, setDue] = useState<DueCheck[]>([]);
  const [requests, setRequests] = useState<DependantChange[]>([]);
  const [selected, setSelected] = useState<StaffOption | null>(null);
  const [file, setFile] = useState<MedicalFile | null>(null);
  const [loadingFile, setLoadingFile] = useState(false);
  const [dialog, setDialog] = useState<Dialogs>(null);
  const [declining, setDeclining] = useState<DependantChange | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const loadQueues = useCallback(() => {
    httpClient.get<DueCheck[]>('/api/medical/fitness/due').then((r) => setDue(r.data)).catch(() => setDue([]));
    httpClient.get<DependantChange[]>('/api/medical/dependant-requests').then((r) => setRequests(r.data)).catch(() => setRequests([]));
  }, []);

  useEffect(() => {
    httpClient
      .get<StaffOption[]>('/api/medical/staff')
      .then((r) => setStaff(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load staff.')));
    loadQueues();
  }, [loadQueues]);

  const openFile = useCallback((staffProfileId: number) => {
    setLoadingFile(true);
    httpClient
      .get<MedicalFile>(`/api/medical/staff/${staffProfileId}`)
      .then((r) => setFile(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the medical record.')))
      .finally(() => setLoadingFile(false));
  }, []);

  function choose(option: StaffOption | null) {
    setSelected(option);
    setFile(null);
    if (option) openFile(option.id);
  }

  function chooseById(id: number) {
    choose(staff?.find((s) => s.id === id) ?? { id, staffName: '', staffNumber: '', unitName: null });
  }

  function saved(message: string) {
    setDialog(null);
    setNotice(message);
    if (selected) openFile(selected.id);
    loadQueues();
  }

  async function recordAsLeave(id: number) {
    try {
      await httpClient.post(`/api/medical/sick-notes/${id}/leave`);
      saved('Recorded as approved sick leave.');
    } catch (e) {
      setError(errorMessage(e, 'Could not record the leave.'));
    }
  }

  async function approve(r: DependantChange) {
    try {
      await httpClient.post(`/api/medical/dependant-requests/${r.id}/approve`, {});
      saved(`${r.changeType === 'ADD' ? 'Added' : 'Removed'} ${r.fullName}.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not approve the request.'));
    }
  }

  return (
    <Box>
      <PageHeader
        title="Medical records"
        subtitle={clinical
          ? 'Fitness for duty, sick notes and health insurance. Every file you open is recorded in the audit log.'
          : 'Fitness outcomes, sick-leave dates and health insurance. Clinical notes and reasons stay with the staff clinic. Every file you open is recorded in the audit log.'}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}

      <Stack spacing={3}>
        <Box sx={{ display: 'grid', gap: 3, gridTemplateColumns: { xs: '1fr', md: '1fr 1fr' } }}>
          <Card>
            <CardContent>
              <Typography variant="h6" component="h2" sx={{ mb: 1.5 }}>Fitness checks due</Typography>
              {due.length === 0 ? (
                <Typography variant="body2" color="text.secondary">Nobody is due a check in the next 30 days.</Typography>
              ) : (
                <Table size="small" aria-label="Fitness checks due">
                  <TableHead>
                    <TableRow>
                      <TableCell>Staff</TableCell>
                      <TableCell>Last check</TableCell>
                      <TableCell>Due</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {due.map((d) => (
                      <TableRow key={d.fitnessCheckId} hover sx={{ cursor: 'pointer' }} onClick={() => chooseById(d.staffProfileId)}>
                        <TableCell>{d.staffName}<Typography variant="caption" display="block" color="text.secondary">{d.staffNumber}</Typography></TableCell>
                        <TableCell>{CHECK_TYPE[d.lastCheckType]} · {OUTCOME[d.lastOutcome].label}</TableCell>
                        <TableCell>
                          {formatDate(d.nextDueDate)}{' '}
                          {d.overdue && <Chip size="small" color="error" label="Overdue" />}
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              )}
            </CardContent>
          </Card>
          <Card>
            <CardContent>
              <Typography variant="h6" component="h2" sx={{ mb: 1.5 }}>Dependant changes to approve</Typography>
              {requests.length === 0 ? (
                <Typography variant="body2" color="text.secondary">No requests waiting.</Typography>
              ) : (
                <Stack spacing={1.5}>
                  {requests.map((r) => (
                    <Stack key={r.id} direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
                      <Typography variant="body2" sx={{ flex: 1 }}>
                        <strong>{r.staffName}</strong> asks to {r.changeType === 'ADD' ? 'add' : 'remove'} {r.fullName} (
                        {RELATIONSHIP[r.relationship]}{r.dateOfBirth ? `, born ${formatDate(r.dateOfBirth)}` : ''})
                      </Typography>
                      <Button size="small" variant="contained" onClick={() => approve(r)}>Approve</Button>
                      <Button size="small" color="error" onClick={() => setDeclining(r)}>Decline</Button>
                    </Stack>
                  ))}
                </Stack>
              )}
            </CardContent>
          </Card>
        </Box>

        <Autocomplete
          options={staff ?? []}
          loading={staff === null}
          value={selected}
          onChange={(_, v) => choose(v)}
          isOptionEqualToValue={(a, b) => a.id === b.id}
          getOptionLabel={(o) => (o.staffName ? `${o.staffName} (${o.staffNumber})` : `Staff #${o.id}`)}
          renderInput={(params) => <TextField {...params} label="Open a member of staff's medical record" />}
        />

        {loadingFile && <LoadingState variant="detail" />}
        {file && !loadingFile && (
          <Box>
            <Typography variant="h5" component="h2" sx={{ mb: 2 }}>
              {file.staffName} <Typography component="span" color="text.secondary">· {file.staffNumber}{file.unitName ? ` · ${file.unitName}` : ''}</Typography>
            </Typography>
            <MedicalFileView
              file={file}
              fitnessActions={clinical && <Button variant="outlined" onClick={() => setDialog('check')}>Record a check</Button>}
              sickNoteActions={clinical && <Button variant="outlined" onClick={() => setDialog('sick')}>Record a sick note</Button>}
              insuranceActions={
                <Button variant="outlined" onClick={() => setDialog('insurance')}>{file.insurance ? 'Change' : 'Enrol'}</Button>
              }
              sickNoteRowAction={(id, recorded) =>
                recorded ? 'Recorded as sick leave' : clinical ? (
                  <Button size="small" onClick={() => recordAsLeave(id)}>Record as leave</Button>
                ) : 'Not recorded'
              }
            />
          </Box>
        )}
      </Stack>

      {file && (
        <>
          <FitnessCheckDialog open={dialog === 'check'} staffProfileId={file.staffProfileId} onClose={() => setDialog(null)} onSaved={saved} />
          <SickNoteDialog open={dialog === 'sick'} staffProfileId={file.staffProfileId} onClose={() => setDialog(null)} onSaved={saved} />
          <InsuranceDialog open={dialog === 'insurance'} staffProfileId={file.staffProfileId} current={file.insurance}
            onClose={() => setDialog(null)} onSaved={saved} />
        </>
      )}
      <DeclineDialog
        request={declining}
        onClose={() => setDeclining(null)}
        onDone={(message) => {
          setDeclining(null);
          saved(message);
        }}
      />
    </Box>
  );
}

function DeclineDialog({ request, onClose, onDone }: {
  request: DependantChange | null; onClose: () => void; onDone: (message: string) => void;
}) {
  const [comment, setComment] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setComment('');
    setError(null);
  }, [request]);

  async function decline() {
    if (!request) return;
    try {
      await httpClient.post(`/api/medical/dependant-requests/${request.id}/decline`, { comment: comment.trim() });
      onDone('Request declined.');
    } catch (e) {
      setError(errorMessage(e, 'Could not decline the request.'));
    }
  }

  return (
    <Dialog open={request !== null} onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Decline this request?</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <TextField label="Reason (sent to the member of staff)" value={comment} onChange={(e) => setComment(e.target.value)}
          multiline minRows={2} fullWidth sx={{ mt: 1 }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button color="error" variant="contained" onClick={decline} disabled={!comment.trim()}>Decline</Button>
      </DialogActions>
    </Dialog>
  );
}
