import { useCallback, useEffect, useRef, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, Grid, InputAdornment, LinearProgress, Link, List, ListItem,
  ListItemIcon, ListItemText, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import UploadFileIcon from '@mui/icons-material/UploadFileOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { LoadingState } from '../../components/PageStates';
import {
  EXIT_STATUS, countdown, downloadChecklistDocument, errorMessage, money, type ChecklistEntry, type RetirementSummary,
} from './types';

function Fact({ label, value, note }: { label: string; value: string | null; note?: string | null }) {
  return (
    <Box>
      <Typography variant="caption" color="text.secondary">{label}</Typography>
      <Typography sx={{ fontWeight: 700 }}>{value ?? '—'}</Typography>
      {note && <Typography variant="caption" color="text.secondary">{note}</Typography>}
    </Box>
  );
}

/** The retirement date and rule, with the countdown. Shared by My retirement and the staff record. */
export function RetirementDateCard({ summary, mine }: { summary: RetirementSummary; mine: boolean }) {
  const r = summary.retirement;
  return (
    <Card>
      <CardContent>
        <Typography variant="h6" sx={{ fontWeight: 800, mb: 2 }}>Retirement date</Typography>
        {r.pastDue && (
          <Alert severity="error" sx={{ mb: 2 }}>
            {mine ? 'Your' : 'This staff member\'s'} statutory retirement date has passed but {mine ? 'you are' : 'they are'} still
            recorded as serving. {mine ? 'Please contact HR.' : 'Open the retirement case or correct the dates.'}
          </Alert>
        )}
        {r.missing && <Alert severity={r.retirementDate ? 'info' : 'warning'} sx={{ mb: 2 }}>{r.missing}</Alert>}
        <Grid container spacing={2}>
          <Grid size={{ xs: 12, sm: 4 }}>
            <Fact label="Retires on" value={r.retirementDate} note={r.basisLabel} />
          </Grid>
          <Grid size={{ xs: 12, sm: 4 }}>
            <Fact label={r.pastDue ? 'Overdue' : 'Time left'} value={countdown(r)} />
          </Grid>
          <Grid size={{ xs: 12, sm: 4 }}>
            <Fact label="Rule that applies" value={r.rule} note={r.professorial ? 'Academic staff on the professorial cadre' : null} />
          </Grid>
          <Grid size={{ xs: 12, sm: 4 }}><Fact label="Date of birth" value={r.dateOfBirth} note={r.byAge ? `Reaches the age on ${r.byAge}` : null} /></Grid>
          <Grid size={{ xs: 12, sm: 4 }}>
            <Fact label="Pensionable service from" value={r.serviceStart} note={r.byService ? `Service limit reached on ${r.byService}` : null} />
          </Grid>
          <Grid size={{ xs: 12, sm: 4 }}>
            <Fact label="Exit case" value={summary.exitStatus ? EXIT_STATUS[summary.exitStatus] ?? summary.exitStatus : 'Not started'} />
          </Grid>
        </Grid>
      </CardContent>
    </Card>
  );
}

/** The Contributory Pension Scheme position from payroll, and the RSA. */
export function PensionPositionCard({ summary, mine }: { summary: RetirementSummary; mine: boolean }) {
  const c = summary.contributions;
  const p = summary.pension;
  return (
    <Card>
      <CardContent>
        <Typography variant="h6" sx={{ fontWeight: 800 }}>Contributory pension</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          Employee {Number(c.employeeRate)}% and employer {Number(c.employerRate)}% of {c.basis.toLowerCase()}, as deducted
          through payroll. Totals come from finalised payslips only.
        </Typography>
        <Grid container spacing={2} sx={{ mb: 2 }}>
          <Grid size={{ xs: 12, sm: 4 }}>
            <Fact label="Pension Fund Administrator" value={p.exempt ? 'Exempt' : p.pfaName}
                  note={p.exempt ? p.exemptionReason : !p.hasAccount ? 'Not recorded yet' : null} />
          </Grid>
          <Grid size={{ xs: 12, sm: 4 }}><Fact label="RSA PIN" value={p.exempt ? null : p.rsaPin} /></Grid>
          <Grid size={{ xs: 12, sm: 4 }}>
            {mine && !p.exempt && (
              <Button component={RouterLink} to="/my-benefits" size="small" variant="outlined" sx={{ mt: 1 }}>
                {p.hasAccount ? 'Update PFA or RSA PIN' : 'Add your PFA and RSA PIN'}
              </Button>
            )}
          </Grid>
          <Grid size={{ xs: 12, sm: 4 }}><Fact label="Your contributions to date" value={money(c.employeeToDate)} /></Grid>
          <Grid size={{ xs: 12, sm: 4 }}><Fact label="Employer contributions to date" value={money(c.employerToDate)} /></Grid>
          <Grid size={{ xs: 12, sm: 4 }}>
            <Fact label="Total contributed" value={money(c.totalToDate)}
                  note={c.monthsContributed > 0 ? `${c.monthsContributed} month${c.monthsContributed === 1 ? '' : 's'}, ${c.firstPeriod} to ${c.lastPeriod}` : 'No pension deductions through payroll yet'} />
          </Grid>
        </Grid>
        {c.byYear.length > 0 && (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small" aria-label="Contributions by year">
              <TableHead>
                <TableRow>
                  <TableCell>Year</TableCell>
                  <TableCell align="right">Employee</TableCell>
                  <TableCell align="right">Employer</TableCell>
                  <TableCell align="right">Total</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {c.byYear.map((y) => (
                  <TableRow key={y.year}>
                    <TableCell>{y.year}</TableCell>
                    <TableCell align="right">{money(y.employee)}</TableCell>
                    <TableCell align="right">{money(y.employer)}</TableCell>
                    <TableCell align="right">{money(y.total)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </CardContent>
    </Card>
  );
}

/** Staff self service: retirement date, pension position and projection, and the pre-retirement checklist. */
export function MyRetirementPage() {
  const [summary, setSummary] = useState<RetirementSummary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [annualReturn, setAnnualReturn] = useState('');
  const [balance, setBalance] = useState('');
  const [busy, setBusy] = useState<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const uploadFor = useRef<ChecklistEntry | null>(null);

  const load = useCallback((ret?: string, bal?: string) => {
    const params: Record<string, string> = {};
    if (ret) params.annualReturn = ret;
    if (bal) params.balance = bal;
    httpClient.get<RetirementSummary>('/api/retirement/mine', { params })
      .then((r) => {
        setSummary(r.data);
        setError(null);
        if (!ret && r.data.projection) setAnnualReturn(String(Number(r.data.projection.annualReturnPercent)));
      })
      .catch((e) => setError(errorMessage(e, 'Could not load your retirement details.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function tick(entry: ChecklistEntry, done: boolean) {
    setBusy(entry.item);
    httpClient.put<RetirementSummary>(`/api/retirement/mine/checklist/${entry.item}`, { done })
      .then((r) => setSummary((s) => (s ? { ...r.data, projection: s.projection, contributions: s.contributions } : r.data)))
      .catch((e) => setError(errorMessage(e, 'Could not update the checklist.')))
      .finally(() => setBusy(null));
  }

  function chooseFile(entry: ChecklistEntry) {
    uploadFor.current = entry;
    fileInput.current?.click();
  }

  function upload(file: File | undefined) {
    const entry = uploadFor.current;
    if (!file || !entry) return;
    const form = new FormData();
    form.append('file', file);
    setBusy(entry.item);
    httpClient.post<RetirementSummary>(`/api/retirement/mine/checklist/${entry.item}/document`, form)
      .then((r) => setSummary((s) => (s ? { ...r.data, projection: s.projection, contributions: s.contributions } : r.data)))
      .catch((e) => setError(errorMessage(e, 'Could not upload the document.')))
      .finally(() => {
        setBusy(null);
        if (fileInput.current) fileInput.current.value = '';
      });
  }

  const proj = summary?.projection ?? null;
  const total = summary?.checklist.length ?? 0;

  return (
    <Box>
      <PageHeader title="My retirement" subtitle="Your retirement date, pension estimate and the documents to get ready" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {summary === null && !error && <LoadingState variant="detail" />}
      {summary && (
        <Stack spacing={2}>
          <RetirementDateCard summary={summary} mine />
          <PensionPositionCard summary={summary} mine />

          {proj && (
            <Card>
              <CardContent>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                  <Typography variant="h6" sx={{ fontWeight: 800 }}>Projection to retirement</Typography>
                  <Chip size="small" color="warning" label="Estimate" />
                </Stack>
                <Alert severity="info" sx={{ mb: 2 }}>{proj.note}</Alert>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }} alignItems={{ sm: 'center' }}>
                  <TextField size="small" label="Assumed return a year" value={annualReturn} type="number"
                             onChange={(e) => setAnnualReturn(e.target.value)}
                             slotProps={{ input: { endAdornment: <InputAdornment position="end">%</InputAdornment> }, htmlInput: { min: 0, max: 30, step: 0.5 } }} />
                  <TextField size="small" label="Balance on your latest RSA statement (optional)" value={balance} type="number"
                             onChange={(e) => setBalance(e.target.value)} sx={{ minWidth: { sm: 300 } }}
                             slotProps={{ input: { startAdornment: <InputAdornment position="start">₦</InputAdornment> }, htmlInput: { min: 0 } }} />
                  <Button variant="outlined" onClick={() => load(annualReturn, balance)}>Update estimate</Button>
                </Stack>
                <Grid container spacing={2}>
                  <Grid size={{ xs: 12, sm: 3 }}>
                    <Fact label="Starting from" value={money(proj.startingBalance)}
                          note={proj.balanceFromStatement ? 'Your RSA statement balance' : 'Contributions to date'} />
                  </Grid>
                  <Grid size={{ xs: 12, sm: 3 }}>
                    <Fact label="Monthly contribution" value={money(proj.monthlyContribution)} note="Employee and employer, latest payslip" />
                  </Grid>
                  <Grid size={{ xs: 12, sm: 3 }}>
                    <Fact label="Still to contribute" value={money(proj.futureContributions)} note={`${proj.monthsToRetirement} months`} />
                  </Grid>
                  <Grid size={{ xs: 12, sm: 3 }}>
                    <Fact label="Estimated RSA balance at retirement" value={money(proj.projectedBalance)}
                          note={`At ${Number(proj.annualReturnPercent)}% a year`} />
                  </Grid>
                </Grid>
              </CardContent>
            </Card>
          )}

          <Card>
            <CardContent>
              <Typography variant="h6" sx={{ fontWeight: 800 }}>Pre-retirement checklist</Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
                Gather these before you retire. Tick each one off, or upload a copy: uploads are kept with your documents,
                where HR can see them.
              </Typography>
              <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                <LinearProgress variant="determinate" value={total ? (summary.checklistDone / total) * 100 : 0} sx={{ flex: 1, height: 8, borderRadius: 4 }} />
                <Typography variant="body2" sx={{ fontWeight: 700 }}>{summary.checklistDone} of {total}</Typography>
              </Stack>
              <input ref={fileInput} type="file" hidden data-testid="checklist-file" onChange={(e) => upload(e.target.files?.[0])} />
              <List dense>
                {summary.checklist.map((entry) => (
                  <ListItem key={entry.item} divider
                            secondaryAction={
                              <Button size="small" startIcon={<UploadFileIcon />} disabled={busy === entry.item}
                                      onClick={() => chooseFile(entry)} aria-label={`Upload ${entry.label}`}>
                                {entry.documentId ? 'Replace' : 'Upload'}
                              </Button>
                            }>
                    <ListItemIcon>
                      <Checkbox edge="start" checked={entry.done} disabled={busy === entry.item}
                                onChange={(e) => tick(entry, e.target.checked)} slotProps={{ input: { 'aria-label': entry.label } }} />
                    </ListItemIcon>
                    <ListItemText
                      primary={entry.label}
                      secondary={
                        <>
                          {entry.hint}
                          {entry.documentId && (
                            <>
                              {' '}
                              <Link component="button" type="button" onClick={() => downloadChecklistDocument(entry)}>
                                {entry.documentName ?? 'View upload'}
                              </Link>
                            </>
                          )}
                        </>
                      }
                    />
                  </ListItem>
                ))}
              </List>
            </CardContent>
          </Card>
        </Stack>
      )}
    </Box>
  );
}
