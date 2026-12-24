import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, Table,
  TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import SchoolIcon from '@mui/icons-material/SchoolOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { DecisionDialog, SabbaticalDetailsDialog, StatusChips } from './SabbaticalDetails';
import {
  KIND, STATUS, errorMessage, period, title, type Application, type ManageList, type SabbaticalKind, type SabbaticalStatus,
} from './types';

/** Appointments & promotions / HR: final decisions, bonds, returns and overdue progress reports. */
export function SabbaticalManagePage() {
  const [data, setData] = useState<ManageList | null>(null);
  const [status, setStatus] = useState<SabbaticalStatus | ''>('');
  const [kind, setKind] = useState<SabbaticalKind | ''>('');
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewing, setViewing] = useState<Application | null>(null);
  const [deciding, setDeciding] = useState<Application | null>(null);
  const [bondFor, setBondFor] = useState<Application | null>(null);
  const [resumptionFor, setResumptionFor] = useState<Application | null>(null);

  const load = useCallback(() => {
    httpClient.get<ManageList>('/api/sabbatical/manage', { params: { status: status || undefined, kind: kind || undefined } })
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the applications.')));
  }, [status, kind]);

  useEffect(load, [load]);

  function done(message: string) {
    setNotice(message);
    setViewing(null);
    load();
  }

  const c = data?.counts;
  const stat = (label: string, value: number | undefined) => (
    <Card sx={{ flex: 1, minWidth: 150 }}>
      <CardContent>
        <Typography variant="caption" color="text.secondary">{label}</Typography>
        <Typography variant="h5" sx={{ fontWeight: 800 }}>{value ?? '—'}</Typography>
      </CardContent>
    </Card>
  );

  return (
    <Box>
      <PageHeader title="Sabbaticals & study fellowships" subtitle="Final decisions, bonds, returns and progress reports" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      <Stack direction="row" spacing={2} sx={{ mb: 2, flexWrap: 'wrap', rowGap: 2 }}>
        {stat('To decide', c?.pendingHr)}
        {stat('Bonds to record', c?.awaitingBond)}
        {stat('Overdue reports', c?.overdueReports)}
        {stat('Returns to record', c?.awaitingResumption)}
        {stat('Owing return of service', c?.owingService)}
      </Stack>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }}>
        <TextField select size="small" label="Status" value={status} onChange={(e) => setStatus(e.target.value as SabbaticalStatus | '')} sx={{ minWidth: 220 }}>
          <MenuItem value="">All</MenuItem>
          {(Object.keys(STATUS) as SabbaticalStatus[]).map((s) => <MenuItem key={s} value={s}>{STATUS[s].label}</MenuItem>)}
        </TextField>
        <TextField select size="small" label="Type" value={kind} onChange={(e) => setKind(e.target.value as SabbaticalKind | '')} sx={{ minWidth: 200 }}>
          <MenuItem value="">All</MenuItem>
          {(Object.keys(KIND) as SabbaticalKind[]).map((k) => <MenuItem key={k} value={k}>{KIND[k]}</MenuItem>)}
        </TextField>
      </Stack>
      {data === null && !error && <LoadingState />}
      {data && data.applications.length === 0 && (
        <EmptyState icon={<SchoolIcon />} title="No applications" description="Nothing matches these filters." />
      )}
      {data && data.applications.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff member</TableCell>
                  <TableCell>Application</TableCell>
                  <TableCell>Period</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {data.applications.map((a) => (
                  <TableRow key={a.id} hover>
                    <TableCell>{a.staffName}<Typography variant="caption" display="block" color="text.secondary">{a.staffNumber}</Typography></TableCell>
                    <TableCell>{title(a)}<Typography variant="caption" display="block" color="text.secondary">{KIND[a.kind]}</Typography></TableCell>
                    <TableCell>{period(a)}</TableCell>
                    <TableCell><StatusChips application={a} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(a)}>View</Button>
                      {a.status === 'PENDING_HR' && <Button size="small" variant="outlined" onClick={() => setDeciding(a)}>Decide</Button>}
                      {a.bond && !a.bond.signed && <Button size="small" onClick={() => setBondFor(a)}>Record bond</Button>}
                      {a.status === 'APPROVED' && !a.resumptionDate && <Button size="small" onClick={() => setResumptionFor(a)}>Record return</Button>}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {viewing && <SabbaticalDetailsDialog application={viewing} onClose={() => setViewing(null)} />}
      {deciding && (
        <DecisionDialog
          application={deciding}
          url={`/api/sabbatical/manage/${deciding.id}/decide`}
          approveLabel="Approve"
          onClose={() => setDeciding(null)}
          onDone={(a) => {
            setDeciding(null);
            done(a.status === 'APPROVED' ? 'Approved and recorded as study leave.' : 'Application declined.');
          }}
        />
      )}
      {bondFor && (
        <BondDialog application={bondFor} onClose={() => setBondFor(null)} onDone={() => { setBondFor(null); done('Bond recorded.'); }} />
      )}
      {resumptionFor && (
        <ResumptionDialog application={resumptionFor} onClose={() => setResumptionFor(null)}
          onDone={() => { setResumptionFor(null); done('Return recorded.'); }} />
      )}
    </Box>
  );
}

function BondDialog({ application: a, onClose, onDone }: { application: Application; onClose: () => void; onDone: () => void }) {
  const [signedOn, setSignedOn] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('signedOn', signedOn);
      if (file) form.append('file', file);
      await httpClient.post(`/api/sabbatical/manage/${a.id}/bond`, form);
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not record the bond.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Record signed bond: {a.staffName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2">
            {title(a)}: {a.staffName} agrees to return and serve {a.bond?.bondMonths} months.
          </Typography>
          <TextField label="Date signed" type="date" value={signedOn} onChange={(e) => setSignedOn(e.target.value)} required
            slotProps={{ inputLabel: { shrink: true } }} />
          <Box>
            <Button component="label" variant="outlined" size="small">
              {file ? file.name : 'Upload the signed bond'}
              <input hidden type="file" aria-label="Signed bond" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </Button>
          </Box>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!signedOn || !file || saving} onClick={save}>Record bond</Button>
      </DialogActions>
    </Dialog>
  );
}

function ResumptionDialog({ application: a, onClose, onDone }: { application: Application; onClose: () => void; onDone: () => void }) {
  const [date, setDate] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function save() {
    setSaving(true);
    setError(null);
    try {
      await httpClient.post(`/api/sabbatical/manage/${a.id}/resumption`, { resumptionDate: date });
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not record the return.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Record return: {a.staffName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2">{title(a)} · {period(a)}</Typography>
          {a.bond && <Alert severity="info">The {a.bond.bondMonths} months of return of service are counted from this date.</Alert>}
          <TextField label="Resumption date" type="date" value={date} onChange={(e) => setDate(e.target.value)} required
            slotProps={{ inputLabel: { shrink: true } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!date || saving} onClick={save}>Record return</Button>
      </DialogActions>
    </Dialog>
  );
}
