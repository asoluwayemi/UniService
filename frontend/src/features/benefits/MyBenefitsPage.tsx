import { LoadingState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Grid, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead,
  TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { basisLabel, errorMessage, label, money, type MyBenefits } from './types';

export function MyBenefitsPage() {
  const [data, setData] = useState<MyBenefits | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);
  const [form, setForm] = useState({ pfaName: '', rsaPin: '' });

  const load = useCallback(() => {
    httpClient.get<MyBenefits>('/api/benefits/mine').then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your benefits.')));
  }, []);

  useEffect(load, [load]);

  async function savePension() {
    setError(null);
    try {
      await httpClient.put('/api/benefits/mine/pension', form);
      setInfo('Your pension details have been saved.');
      setEditing(false);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not save your pension details.'));
    }
  }

  if (!data) {
    return <Box>{error ? <Alert severity="error">{error}</Alert> : <LoadingState variant="cards" rows={2} />}</Box>;
  }

  const p = data.pension;
  const s = data.settings;

  return (
    <Box>
      <PageHeader title="Pension & benefits" subtitle="Your pension account, contributions to date and the benefit plans you belong to." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Grid container spacing={2} sx={{ mb: 3 }}>
        <Grid size={{ xs: 12, md: 6 }}>
          <Card variant="outlined" sx={{ height: '100%' }}>
            <CardContent>
              <Typography variant="h6" gutterBottom>Contributory pension</Typography>
              {p.exempt ? (
                <Alert severity="info">You are exempt from the contributory pension scheme{p.exemptionReason ? `: ${p.exemptionReason}` : '.'}</Alert>
              ) : editing || !p.hasAccount ? (
                <Stack spacing={2}>
                  {!p.hasAccount && !editing && (
                    <Alert severity="warning">No pension is deducted until your Pension Fund Administrator and RSA PIN are on record.</Alert>
                  )}
                  <TextField label="Pension Fund Administrator (PFA)" value={form.pfaName} onChange={(e) => setForm({ ...form, pfaName: e.target.value })} />
                  <TextField label="RSA PIN" placeholder="PEN100123456789" value={form.rsaPin} onChange={(e) => setForm({ ...form, rsaPin: e.target.value })} />
                  <Stack direction="row" spacing={1}>
                    <Button variant="contained" disabled={!form.pfaName.trim() || !form.rsaPin.trim()} onClick={savePension}>Save</Button>
                    {editing && <Button onClick={() => setEditing(false)}>Cancel</Button>}
                  </Stack>
                </Stack>
              ) : (
                <Box>
                  <Typography>PFA: <strong>{p.pfaName}</strong></Typography>
                  <Typography>RSA PIN: <strong>{p.rsaPin}</strong></Typography>
                  <Button size="small" sx={{ mt: 1 }} onClick={() => { setForm({ pfaName: p.pfaName ?? '', rsaPin: p.rsaPin ?? '' }); setEditing(true); }}>
                    Update details
                  </Button>
                </Box>
              )}
              <Typography variant="body2" color="text.secondary" sx={{ mt: 2 }}>
                Each month you contribute {s.employeeRate}% and the university {s.employerRate}% of your {basisLabel(s.basis)}.
              </Typography>
            </CardContent>
          </Card>
        </Grid>
        <Grid size={{ xs: 12, md: 6 }}>
          <Card variant="outlined" sx={{ height: '100%' }}>
            <CardContent>
              <Typography variant="h6" gutterBottom>Contributions to date</Typography>
              <Typography>Your contributions: <strong>{money(data.pensionEmployeeToDate)}</strong></Typography>
              <Typography>University's contributions: <strong>{money(data.pensionEmployerToDate)}</strong></Typography>
              <Typography sx={{ mt: 1 }}>Total: <strong>{money(data.pensionEmployeeToDate + data.pensionEmployerToDate)}</strong></Typography>
              <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>
                From finalized payslips in this system. Your PFA statement is the official record.
              </Typography>
              {data.gratuity && (
                <Box sx={{ mt: 2 }}>
                  <Typography variant="subtitle2">Gratuity estimate</Typography>
                  <Typography variant="body2">
                    {data.gratuity.completedYears} completed year(s) of service since {data.gratuity.serviceStart}.{' '}
                    {data.gratuity.eligible
                      ? <>Estimated gratuity today: <strong>{money(data.gratuity.amount)}</strong></>
                      : `Gratuity applies after ${data.gratuity.minYears} years of service.`}
                  </Typography>
                </Box>
              )}
            </CardContent>
          </Card>
        </Grid>
      </Grid>

      <Typography variant="h6" gutterBottom>My benefits</Typography>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Plan</TableCell><TableCell>Type</TableCell><TableCell>Provider</TableCell><TableCell>Dependants</TableCell>
              <TableCell>Cover</TableCell><TableCell align="right">You pay / month</TableCell><TableCell align="right">University pays / month</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {data.enrollments.map((e) => (
              <TableRow key={e.id}>
                <TableCell>{e.planName} {e.active ? <Chip size="small" color="success" label="Active" /> : <Chip size="small" label="Ended" />}</TableCell>
                <TableCell>{label(e.benefitType)}</TableCell>
                <TableCell>{e.provider ?? '—'}</TableCell>
                <TableCell>{e.dependants}</TableCell>
                <TableCell>{e.startDate} – {e.endDate ?? 'ongoing'}</TableCell>
                <TableCell align="right">{money(e.employeeMonthlyCost)}</TableCell>
                <TableCell align="right">{money(e.employerMonthlyCost)}</TableCell>
              </TableRow>
            ))}
            {data.enrollments.length === 0 && <TableRow><TableCell colSpan={7}>You are not enrolled in any benefit plans. Ask HR about what is available.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}
