import { useEffect, useState, type ReactNode } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, CircularProgress, Grid, Paper, Stack, Table, TableBody, TableCell,
  TableContainer, TableHead, TableRow, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { ENROLLMENT_COLOR, type Enrollment } from '../training/types';
import { CASE_COLOR, type DisciplinaryCase } from '../discipline/types';
import { money, type MyBenefits } from '../benefits/types';
import { downloadDocument, expiryChip, type StaffDocument } from '../documents/types';

/** Turns ENUM_VALUES into "Enum values". */
function label(value: string): string {
  const words = value.toLowerCase().split('_').join(' ');
  return words.charAt(0).toUpperCase() + words.slice(1);
}

function messageOf(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

/** Loads one endpoint for a tab and renders loading and error states. */
function useStaffData<T>(url: string): { data: T | null; error: string | null } {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    let cancelled = false;
    setData(null);
    setError(null);
    httpClient.get<T>(url)
      .then((r) => { if (!cancelled) setData(r.data); })
      .catch((e) => { if (!cancelled) setError(messageOf(e, 'Could not load this section.')); });
    return () => { cancelled = true; };
  }, [url]);
  return { data, error };
}

function Loading({ error, loaded, children }: { error: string | null; loaded: boolean; children: ReactNode }) {
  if (error) return <Alert severity="error">{error}</Alert>;
  if (!loaded) return <Box sx={{ p: 3, display: 'flex', justifyContent: 'center' }}><CircularProgress size={28} /></Box>;
  return <>{children}</>;
}

function Stat({ title, value, caption }: { title: string; value: ReactNode; caption?: string }) {
  return (
    <Card variant="outlined" sx={{ height: '100%' }}>
      <CardContent>
        <Typography variant="body2" color="text.secondary">{title}</Typography>
        <Typography variant="h5" sx={{ fontWeight: 700 }}>{value}</Typography>
        {caption && <Typography variant="caption" color="text.secondary">{caption}</Typography>}
      </CardContent>
    </Card>
  );
}

// ---- training ----

interface TrainingHistory { programsAttended: number; totalHours: number; enrollments: Enrollment[] }

export function TrainingTab({ staffProfileId }: { staffProfileId: number }) {
  const { data, error } = useStaffData<TrainingHistory>(`/api/training/staff/${staffProfileId}/history`);
  return (
    <Loading error={error} loaded={!!data}>
      {data && (
        <Stack spacing={2}>
          <Grid container spacing={2}>
            <Grid size={{ xs: 6, md: 3 }}><Stat title="Programmes attended" value={data.programsAttended} /></Grid>
            <Grid size={{ xs: 6, md: 3 }}><Stat title="Training hours" value={data.totalHours} /></Grid>
          </Grid>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow><TableCell>Programme</TableCell><TableCell>Type</TableCell><TableCell>Dates</TableCell><TableCell>Hours</TableCell><TableCell>Certificate</TableCell><TableCell>Rating</TableCell></TableRow>
              </TableHead>
              <TableBody>
                {data.enrollments.map((e) => (
                  <TableRow key={e.id}>
                    <TableCell>{e.programTitle}{e.provider && <Typography variant="caption" display="block">{e.provider}</Typography>}</TableCell>
                    <TableCell>{label(e.trainingType)}</TableCell>
                    <TableCell>{e.startDate === e.endDate ? e.startDate : `${e.startDate} to ${e.endDate}`}</TableCell>
                    <TableCell>{e.durationHours}</TableCell>
                    <TableCell>{e.certificateNumber ?? '—'}</TableCell>
                    <TableCell>{e.rating !== null ? `${e.rating}/5` : <Chip size="small" label={label(e.status)} color={ENROLLMENT_COLOR[e.status]} />}</TableCell>
                  </TableRow>
                ))}
                {data.enrollments.length === 0 && <TableRow><TableCell colSpan={6}>No training attended yet.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        </Stack>
      )}
    </Loading>
  );
}

// ---- conduct ----

export function ConductTab({ staffProfileId }: { staffProfileId: number }) {
  const { data, error } = useStaffData<DisciplinaryCase[]>(`/api/discipline/cases/staff/${staffProfileId}`);
  const standing = data?.filter((c) => c.outcome && c.outcome !== 'NO_CASE' && c.appealOutcome !== 'OVERTURNED' && c.status !== 'WITHDRAWN') ?? [];
  const open = data?.filter((c) => !['CLOSED', 'WITHDRAWN'].includes(c.status)) ?? [];
  return (
    <Loading error={error} loaded={!!data}>
      {data && (
        <Stack spacing={2}>
          <Grid container spacing={2}>
            <Grid size={{ xs: 6, md: 3 }}><Stat title="Open cases" value={open.length} /></Grid>
            <Grid size={{ xs: 6, md: 3 }}><Stat title="Sanctions on record" value={standing.length} caption="Excludes no case, withdrawn and overturned" /></Grid>
          </Grid>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow><TableCell>#</TableCell><TableCell>Category</TableCell><TableCell>Incident</TableCell><TableCell>Status</TableCell><TableCell>Outcome</TableCell><TableCell>Appeal</TableCell></TableRow>
              </TableHead>
              <TableBody>
                {data.map((c) => (
                  <TableRow key={c.id}>
                    <TableCell>{c.id}</TableCell>
                    <TableCell>{label(c.category)}</TableCell>
                    <TableCell>{c.incidentDate}</TableCell>
                    <TableCell><Chip size="small" label={label(c.status)} color={CASE_COLOR[c.status]} /></TableCell>
                    <TableCell>
                      {c.outcome ? label(c.outcome) : '—'}
                      {c.outcome === 'SUSPENSION' && <Typography variant="caption" display="block">{c.suspensionStart} to {c.suspensionEnd}</Typography>}
                    </TableCell>
                    <TableCell>{c.appealOutcome ? label(c.appealOutcome) : c.appealedAt ? 'Pending' : '—'}</TableCell>
                  </TableRow>
                ))}
                {data.length === 0 && <TableRow><TableCell colSpan={6}>No disciplinary cases.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
          <Box><Button component={RouterLink} to="/discipline" size="small">Open Discipline & Grievances</Button></Box>
        </Stack>
      )}
    </Loading>
  );
}

// ---- pension and benefits ----

export function BenefitsTab({ staffProfileId }: { staffProfileId: number }) {
  const { data, error } = useStaffData<MyBenefits>(`/api/benefits/staff/${staffProfileId}`);
  const p = data?.pension;
  return (
    <Loading error={error} loaded={!!data}>
      {data && p && (
        <Stack spacing={2}>
          <Grid container spacing={2}>
            <Grid size={{ xs: 12, md: 4 }}>
              <Stat title="Pension" value={!p.hasAccount ? 'Not set up' : p.exempt ? 'Exempt' : p.pfaName}
                caption={p.exempt ? p.exemptionReason ?? undefined : p.rsaPin ?? 'No RSA PIN on record'} />
            </Grid>
            <Grid size={{ xs: 12, md: 4 }}>
              <Stat title="Contributions to date" value={money(data.pensionEmployeeToDate + data.pensionEmployerToDate)}
                caption={`Staff ${money(data.pensionEmployeeToDate)} · university ${money(data.pensionEmployerToDate)}`} />
            </Grid>
            <Grid size={{ xs: 12, md: 4 }}>
              <Stat title="Gratuity estimate (today)"
                value={!data.gratuity ? '—' : data.gratuity.eligible ? money(data.gratuity.amount) : 'Not yet eligible'}
                caption={data.gratuity ? `${data.gratuity.completedYears} completed year(s) since ${data.gratuity.serviceStart}` : 'Needs an appointment date and a graded salary scale'} />
            </Grid>
          </Grid>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow><TableCell>Plan</TableCell><TableCell>Type</TableCell><TableCell>Dependants</TableCell><TableCell>Cover</TableCell><TableCell align="right">Staff / month</TableCell><TableCell align="right">University / month</TableCell></TableRow>
              </TableHead>
              <TableBody>
                {data.enrollments.map((e) => (
                  <TableRow key={e.id}>
                    <TableCell>{e.planName} {e.active ? <Chip size="small" color="success" label="Active" /> : <Chip size="small" label="Ended" />}</TableCell>
                    <TableCell>{label(e.benefitType)}</TableCell>
                    <TableCell>{e.dependants}</TableCell>
                    <TableCell>{e.startDate} – {e.endDate ?? 'ongoing'}</TableCell>
                    <TableCell align="right">{money(e.employeeMonthlyCost)}</TableCell>
                    <TableCell align="right">{money(e.employerMonthlyCost)}</TableCell>
                  </TableRow>
                ))}
                {data.enrollments.length === 0 && <TableRow><TableCell colSpan={6}>Not enrolled in any benefit plans.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
          <Box><Button component={RouterLink} to="/benefits" size="small">Open Pensions & Benefits</Button></Box>
        </Stack>
      )}
    </Loading>
  );
}

// ---- documents ----

export function DocumentsTab({ staffProfileId }: { staffProfileId: number }) {
  const { data, error } = useStaffData<StaffDocument[]>(`/api/staff-documents/staff/${staffProfileId}`);
  const [downloadError, setDownloadError] = useState<string | null>(null);
  return (
    <Loading error={error} loaded={!!data}>
      {data && (
        <Stack spacing={2}>
          {downloadError && <Alert severity="error" onClose={() => setDownloadError(null)}>{downloadError}</Alert>}
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow><TableCell>Title</TableCell><TableCell>Type</TableCell><TableCell>Uploaded</TableCell><TableCell>Expiry</TableCell><TableCell /></TableRow>
              </TableHead>
              <TableBody>
                {data.map((d) => {
                  const chip = expiryChip(d.daysToExpiry);
                  return (
                    <TableRow key={d.id}>
                      <TableCell>{d.title}</TableCell>
                      <TableCell>{label(d.docType)}</TableCell>
                      <TableCell>{d.uploadedAt.slice(0, 10)}</TableCell>
                      <TableCell><Chip size="small" label={chip.label} color={chip.color} /></TableCell>
                      <TableCell align="right">
                        <Button size="small" onClick={() => downloadDocument(d).catch((e) => setDownloadError(messageOf(e, 'Download failed.')))}>Download</Button>
                      </TableCell>
                    </TableRow>
                  );
                })}
                {data.length === 0 && <TableRow><TableCell colSpan={5}>No documents on file.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
          <Box><Button component={RouterLink} to="/staff-documents" size="small">Upload or manage documents</Button></Box>
        </Stack>
      )}
    </Loading>
  );
}
