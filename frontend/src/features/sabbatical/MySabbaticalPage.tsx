import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, Table,
  TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import SchoolIcon from '@mui/icons-material/SchoolOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { SabbaticalDetailsDialog, StatusChips } from './SabbaticalDetails';
import {
  KIND, PENDING, bondSummary, errorMessage, formatDate, period, title, type Application, type Eligibility,
  type SabbaticalKind,
} from './types';

/** An academic's sabbaticals and study fellowships: eligibility, applying, the bond and progress reports. */
export function MySabbaticalPage() {
  const confirm = useConfirm();
  const [items, setItems] = useState<Application[] | null>(null);
  const [eligibility, setEligibility] = useState<Eligibility | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [applying, setApplying] = useState(false);
  const [viewing, setViewing] = useState<Application | null>(null);
  const [reporting, setReporting] = useState<Application | null>(null);

  const load = useCallback(() => {
    httpClient.get<Application[]>('/api/sabbatical/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your applications.')));
    httpClient.get<Eligibility>('/api/sabbatical/eligibility')
      .then((r) => setEligibility(r.data))
      .catch(() => setEligibility(null));
  }, []);

  useEffect(load, [load]);

  const today = new Date().toISOString().slice(0, 10);
  const canReport = (a: Application) => a.status === 'APPROVED' && a.reportsDue.length > 0 && a.startDate <= today;

  async function withdraw(a: Application) {
    const ok = await confirm({
      title: 'Withdraw this application?',
      message: `Your application for ${title(a)} will be stopped. You can apply again later.`,
      confirmText: 'Withdraw application',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/sabbatical/mine/${a.id}/withdraw`);
      setViewing(null);
      setNotice('Application withdrawn.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the application.'));
    }
  }

  const canApply = eligibility != null && (eligibility.sabbaticalEligible || eligibility.studyEligible);
  const owing = items?.filter((a) => a.bond && !a.bond.served) ?? [];

  return (
    <Box>
      <PageHeader
        title="Sabbatical & study fellowship"
        subtitle="Apply for sabbatical leave or a study fellowship, follow the approvals, and file your progress reports while away"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} disabled={!canApply} onClick={() => setApplying(true)}>
            New application
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {eligibility && <EligibilityCard eligibility={eligibility} />}
      {items?.filter((a) => a.reportOverdue).map((a) => (
        <Alert key={`r${a.id}`} severity="error" sx={{ mb: 2 }}
          action={<Button color="inherit" size="small" onClick={() => setReporting(a)}>File report</Button>}>
          Progress report {a.reportsDue[0].periodNo} for {title(a)} was due by {formatDate(a.reportsDue[0].dueDate)}.
        </Alert>
      ))}
      {items?.filter((a) => a.bond && !a.bond.signed).map((a) => (
        <Alert key={`b${a.id}`} severity="warning" sx={{ mb: 2 }}>
          Sign the bond for your study fellowship and return it to HR: you agree to serve {a.bond!.bondMonths} months after you come back.
        </Alert>
      ))}
      {owing.map((a) => (
        <Alert key={`o${a.id}`} severity="info" sx={{ mb: 2 }}>Return of service for {title(a)}: {bondSummary(a.bond!)}</Alert>
      ))}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState
          icon={<SchoolIcon />}
          title="No applications yet"
          description="Your application goes to your head of department, then your dean, then appointments & promotions."
        />
      )}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Application</TableCell>
                  <TableCell>Type</TableCell>
                  <TableCell>Period</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((a) => (
                  <TableRow key={a.id} hover>
                    <TableCell>{title(a)}</TableCell>
                    <TableCell>{KIND[a.kind]}</TableCell>
                    <TableCell>{period(a)}</TableCell>
                    <TableCell><StatusChips application={a} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(a)}>View</Button>
                      {canReport(a) && <Button size="small" onClick={() => setReporting(a)}>File report</Button>}
                      {PENDING.includes(a.status) && <Button size="small" color="error" onClick={() => withdraw(a)}>Withdraw</Button>}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}

      {applying && eligibility && (
        <ApplyDialog
          eligibility={eligibility}
          onClose={() => setApplying(false)}
          onSent={(a) => {
            setApplying(false);
            setNotice(a.status === 'PENDING_HEAD' ? `Application sent to ${a.headApproverName}.`
              : a.status === 'PENDING_DEAN' ? `Application sent to ${a.deanApproverName}.`
              : 'Application sent to appointments & promotions.');
            load();
          }}
        />
      )}
      {viewing && <SabbaticalDetailsDialog application={viewing} onClose={() => setViewing(null)} />}
      {reporting && (
        <ReportDialog
          application={reporting}
          onClose={() => setReporting(null)}
          onSent={() => {
            setReporting(null);
            setNotice('Progress report filed. Thank you.');
            load();
          }}
        />
      )}
    </Box>
  );
}

function EligibilityCard({ eligibility: e }: { eligibility: Eligibility }) {
  const line = (label: string, ok: boolean, reasons: string[]) => (
    <Box>
      <Typography sx={{ fontWeight: 700 }}>{label}: {ok ? 'you can apply' : 'not yet'}</Typography>
      {reasons.map((r) => <Typography key={r} variant="body2" color="text.secondary">{r}</Typography>)}
    </Box>
  );
  return (
    <Card sx={{ mb: 2 }}>
      <CardContent>
        <Stack direction={{ xs: 'column', md: 'row' }} spacing={3}>
          {line('Sabbatical leave', e.sabbaticalEligible, e.sabbaticalReasons)}
          {line('Study fellowship', e.studyEligible, e.studyReasons)}
        </Stack>
        <Typography variant="body2" color="text.secondary" sx={{ mt: 1.5 }}>
          A sabbatical needs a confirmed appointment and {e.requiredYears} years of service since appointment or your last
          sabbatical{e.serviceCountedFrom ? ` (you have ${e.yearsOfService} years, counted from ${formatDate(e.serviceCountedFrom)})` : ''},
          and lasts up to {e.maxSabbaticalMonths} months. A study fellowship lasts up to {e.maxStudyMonths} months and needs a bond
          to return and serve {e.bondMultiplier} times its length.
        </Typography>
      </CardContent>
    </Card>
  );
}

export function ApplyDialog({ eligibility, onClose, onSent }: { eligibility: Eligibility; onClose: () => void; onSent: (a: Application) => void }) {
  const [kind, setKind] = useState<SabbaticalKind>(eligibility.sabbaticalEligible ? 'SABBATICAL' : 'STUDY_FELLOWSHIP');
  const [hostInstitution, setHostInstitution] = useState('');
  const [country, setCountry] = useState('');
  const [programme, setProgramme] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [workPlan, setWorkPlan] = useState('');
  const [funding, setFunding] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const study = kind === 'STUDY_FELLOWSHIP';
  const datesOk = startDate !== '' && endDate !== '' && endDate >= startDate;
  const canSend = hostInstitution.trim() && country.trim() && workPlan.trim() && funding.trim() && datesOk && (!study || programme.trim());

  async function send() {
    setSaving(true);
    setError(null);
    try {
      const data = {
        kind,
        hostInstitution: hostInstitution.trim(),
        country: country.trim(),
        programme: study ? programme.trim() : null,
        startDate,
        endDate,
        workPlan: workPlan.trim(),
        funding: funding.trim(),
      };
      const form = new FormData();
      form.append('data', new Blob([JSON.stringify(data)], { type: 'application/json' }));
      if (file) form.append('file', file);
      const res = await httpClient.post<Application>('/api/sabbatical/mine', form);
      onSent(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not send the application.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>New application</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select label="Type" value={kind} onChange={(e) => setKind(e.target.value as SabbaticalKind)}>
            <MenuItem value="SABBATICAL" disabled={!eligibility.sabbaticalEligible}>{KIND.SABBATICAL} (up to {eligibility.maxSabbaticalMonths} months)</MenuItem>
            <MenuItem value="STUDY_FELLOWSHIP" disabled={!eligibility.studyEligible}>{KIND.STUDY_FELLOWSHIP} (up to {eligibility.maxStudyMonths} months)</MenuItem>
          </TextField>
          {study && (
            <TextField label="Degree programme" value={programme} onChange={(e) => setProgramme(e.target.value)} required
              helperText="For example: PhD in Physics" slotProps={{ htmlInput: { maxLength: 200 } }} />
          )}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Host institution" value={hostInstitution} onChange={(e) => setHostInstitution(e.target.value)} fullWidth required
              slotProps={{ htmlInput: { maxLength: 200 } }} />
            <TextField label="Country" value={country} onChange={(e) => setCountry(e.target.value)} fullWidth required
              slotProps={{ htmlInput: { maxLength: 100 } }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Start date" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} fullWidth required
              slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="End date" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} fullWidth required
              slotProps={{ inputLabel: { shrink: true } }} error={startDate !== '' && endDate !== '' && !datesOk}
              helperText={startDate !== '' && endDate !== '' && !datesOk ? 'The end date cannot be before the start date' : ' '} />
          </Stack>
          <TextField label={study ? 'Study plan' : 'Work plan'} value={workPlan} onChange={(e) => setWorkPlan(e.target.value)} required
            multiline minRows={4} slotProps={{ htmlInput: { maxLength: 4000 } }} />
          <TextField label="Funding" value={funding} onChange={(e) => setFunding(e.target.value)} required
            helperText="Who pays: for example TETFund, the host, a scholarship or the university" slotProps={{ htmlInput: { maxLength: 500 } }} />
          <Box>
            <Button component="label" variant="outlined" size="small">
              {file ? file.name : 'Attach letter of invitation or admission'}
              <input hidden type="file" aria-label="Supporting document" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </Button>
          </Box>
          {study && (
            <Alert severity="info">
              If approved, you sign a bond to return and serve {eligibility.bondMultiplier} times the length of the fellowship.
            </Alert>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!canSend || saving} onClick={send}>Send application</Button>
      </DialogActions>
    </Dialog>
  );
}

function ReportDialog({ application: a, onClose, onSent }: { application: Application; onClose: () => void; onSent: () => void }) {
  const [summary, setSummary] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [hostReport, setHostReport] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const next = a.reportsDue[0];

  async function send() {
    setSaving(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('summary', summary.trim());
      if (file) form.append('file', file);
      if (hostReport) form.append('hostReport', hostReport);
      await httpClient.post(`/api/sabbatical/mine/${a.id}/reports`, form);
      onSent();
    } catch (e) {
      setError(errorMessage(e, 'Could not file the report.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Progress report {next?.periodNo}: {a.hostInstitution}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {next && <Typography variant="body2" color="text.secondary">Due by {formatDate(next.dueDate)}.</Typography>}
          <TextField label="Summary of progress" value={summary} onChange={(e) => setSummary(e.target.value)} required multiline minRows={4}
            slotProps={{ htmlInput: { maxLength: 4000 } }} />
          <Stack direction="row" spacing={1} sx={{ flexWrap: 'wrap', rowGap: 1 }}>
            <Button component="label" variant="outlined" size="small">
              {file ? file.name : 'Attach your report'}
              <input hidden type="file" aria-label="Report file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </Button>
            <Button component="label" variant="outlined" size="small">
              {hostReport ? hostReport.name : 'Attach host institution report (optional)'}
              <input hidden type="file" aria-label="Host institution report" onChange={(e) => setHostReport(e.target.files?.[0] ?? null)} />
            </Button>
          </Stack>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!summary.trim() || saving} onClick={send}>File report</Button>
      </DialogActions>
    </Dialog>
  );
}
