import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Paper,
  Stack, Switch, Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PayslipDetail } from './PayslipDetail';
import { errorMessage, money, type PayComponent, type Payslip, type PayrollRun, type SalaryScale } from './types';

const EMPTY_COMPONENT = { name: '', componentType: 'ALLOWANCE', calcMode: 'PERCENT_OF_BASIC', value: '', active: true };

function currentPeriod(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

export function PayrollPage() {
  const confirm = useConfirm();
  const [tab, setTab] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [scales, setScales] = useState<SalaryScale[]>([]);
  const [components, setComponents] = useState<PayComponent[]>([]);
  const [runs, setRuns] = useState<PayrollRun[]>([]);
  const [slips, setSlips] = useState<{ run: PayrollRun; items: Payslip[] } | null>(null);
  const [viewing, setViewing] = useState<Payslip | null>(null);

  const [scaleForm, setScaleForm] = useState({ gradeLevel: '', gradeStep: '', annualBasic: '' });
  const [componentDialog, setComponentDialog] = useState<{ id: number | null } | null>(null);
  const [componentForm, setComponentForm] = useState(EMPTY_COMPONENT);
  const [period, setPeriod] = useState(currentPeriod());

  const load = useCallback(() => {
    httpClient.get<SalaryScale[]>('/api/payroll/scales').then((r) => setScales(r.data)).catch((e) => setError(errorMessage(e, 'Could not load salary scales.')));
    httpClient.get<PayComponent[]>('/api/payroll/components').then((r) => setComponents(r.data)).catch(() => {});
    httpClient.get<PayrollRun[]>('/api/payroll/runs').then((r) => setRuns(r.data)).catch(() => {});
  }, []);

  useEffect(load, [load]);

  async function run(request: () => Promise<unknown>, success?: string): Promise<boolean> {
    setError(null);
    try {
      await request();
      if (success) setInfo(success);
      load();
      return true;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return false;
    }
  }

  function openComponent(c: PayComponent | null) {
    setComponentForm(c
      ? { name: c.name, componentType: c.componentType, calcMode: c.calcMode, value: String(c.value), active: c.active }
      : EMPTY_COMPONENT);
    setComponentDialog({ id: c?.id ?? null });
  }

  async function saveComponent() {
    if (!componentDialog) return;
    const body = { ...componentForm, value: Number(componentForm.value) };
    const ok = await run(() => componentDialog.id
      ? httpClient.put(`/api/payroll/components/${componentDialog.id}`, body)
      : httpClient.post('/api/payroll/components', body), 'Component saved.');
    if (ok) setComponentDialog(null);
  }

  async function viewRun(r: PayrollRun) {
    try {
      const res = await httpClient.get<Payslip[]>(`/api/payroll/runs/${r.id}/payslips`);
      setSlips({ run: r, items: res.data });
    } catch (e) {
      setError(errorMessage(e, 'Could not load payslips.'));
    }
  }

  return (
    <Box>
      <PageHeader title="Payroll" subtitle="Monthly payroll runs, salary scales, and the allowances and deductions applied to them." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}
      <Tabs value={tab} onChange={(_, v: number) => setTab(v)} sx={{ mb: 2 }}>
        <Tab label="Payroll runs" /><Tab label="Salary scales" /><Tab label="Allowances & deductions" />
      </Tabs>

      {tab === 0 && (
        <Stack spacing={2}>
          <Stack direction="row" spacing={2} alignItems="center">
            <TextField size="small" label="Period (YYYY-MM)" value={period} onChange={(e) => setPeriod(e.target.value)} />
            <Button variant="contained" onClick={() => run(() => httpClient.post('/api/payroll/runs', { period }), `Payroll for ${period} calculated.`)}>
              Generate / recalculate
            </Button>
          </Stack>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Period</TableCell><TableCell>Status</TableCell><TableCell align="right">Staff</TableCell>
                  <TableCell align="right">Skipped</TableCell><TableCell align="right">Gross</TableCell>
                  <TableCell align="right">Deductions</TableCell><TableCell align="right">Net</TableCell><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {runs.map((r) => (
                  <TableRow key={r.id} hover>
                    <TableCell>{r.period}</TableCell>
                    <TableCell><Chip size="small" label={r.status} color={r.status === 'FINALIZED' ? 'success' : 'default'} /></TableCell>
                    <TableCell align="right">{r.staffCount}</TableCell>
                    <TableCell align="right">{r.skippedCount}</TableCell>
                    <TableCell align="right">{money(r.totalGross)}</TableCell>
                    <TableCell align="right">{money(r.totalDeductions)}</TableCell>
                    <TableCell align="right">{money(r.totalNet)}</TableCell>
                    <TableCell align="right">
                      <Button size="small" onClick={() => viewRun(r)}>Payslips</Button>
                      {r.status === 'DRAFT' && (
                        <Button size="small" onClick={async () => {
                          if (await confirm({ title: `Finalize payroll for ${r.period}?`, message: 'Staff will see their payslips, loan repayments are recorded, and the run can no longer be changed.', confirmText: 'Finalize' })) {
                            run(() => httpClient.post(`/api/payroll/runs/${r.id}/finalize`), `Payroll for ${r.period} finalized.`);
                          }
                        }}>Finalize</Button>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
                {runs.length === 0 && <TableRow><TableCell colSpan={8}>No payroll runs yet.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
          {runs.some((r) => r.skippedCount > 0) && (
            <Alert severity="warning">
              Skipped staff have no grade level/step, or no salary scale for their grade. Add the scale and recalculate the draft.
            </Alert>
          )}
          {runs.filter((r) => (r.held?.length ?? 0) > 0).map((r) => (
            <Alert key={`held-${r.id}`} severity="info">
              <strong>Salary held in {r.period} ({r.held!.length}):</strong>
              <Box component="ul" sx={{ m: 0, pl: 2.5 }}>
                {r.held!.map((line) => <li key={line}>{line}</li>)}
              </Box>
            </Alert>
          ))}
        </Stack>
      )}

      {tab === 1 && (
        <Stack spacing={2}>
          <Stack direction="row" spacing={2}>
            <TextField size="small" type="number" label="Grade level" value={scaleForm.gradeLevel} onChange={(e) => setScaleForm({ ...scaleForm, gradeLevel: e.target.value })} />
            <TextField size="small" type="number" label="Step" value={scaleForm.gradeStep} onChange={(e) => setScaleForm({ ...scaleForm, gradeStep: e.target.value })} />
            <TextField size="small" type="number" label="Annual basic" value={scaleForm.annualBasic} onChange={(e) => setScaleForm({ ...scaleForm, annualBasic: e.target.value })} />
            <Button variant="contained" disabled={!scaleForm.gradeLevel || !scaleForm.gradeStep || !scaleForm.annualBasic}
              onClick={async () => {
                const ok = await run(() => httpClient.put('/api/payroll/scales', {
                  gradeLevel: Number(scaleForm.gradeLevel), gradeStep: Number(scaleForm.gradeStep), annualBasic: Number(scaleForm.annualBasic),
                }), 'Salary scale saved.');
                if (ok) setScaleForm({ gradeLevel: '', gradeStep: '', annualBasic: '' });
              }}>Save scale</Button>
          </Stack>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead><TableRow><TableCell>Grade level</TableCell><TableCell>Step</TableCell><TableCell align="right">Annual basic</TableCell><TableCell align="right">Monthly basic</TableCell></TableRow></TableHead>
              <TableBody>
                {scales.map((s) => (
                  <TableRow key={s.id} hover onClick={() => setScaleForm({ gradeLevel: String(s.gradeLevel), gradeStep: String(s.gradeStep), annualBasic: String(s.annualBasic) })}>
                    <TableCell>{s.gradeLevel}</TableCell><TableCell>{s.gradeStep}</TableCell>
                    <TableCell align="right">{money(s.annualBasic)}</TableCell><TableCell align="right">{money(s.annualBasic / 12)}</TableCell>
                  </TableRow>
                ))}
                {scales.length === 0 && <TableRow><TableCell colSpan={4}>No salary scales yet.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        </Stack>
      )}

      {tab === 2 && (
        <Stack spacing={2}>
          <Box><Button variant="contained" onClick={() => openComponent(null)}>New component</Button></Box>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead><TableRow><TableCell>Name</TableCell><TableCell>Type</TableCell><TableCell>Calculation</TableCell><TableCell align="right">Value</TableCell><TableCell>Active</TableCell><TableCell /></TableRow></TableHead>
              <TableBody>
                {components.map((c) => (
                  <TableRow key={c.id}>
                    <TableCell>{c.name}</TableCell>
                    <TableCell>{c.componentType === 'ALLOWANCE' ? 'Allowance' : 'Deduction'}</TableCell>
                    <TableCell>{c.calcMode === 'FIXED' ? 'Fixed monthly amount' : '% of monthly basic'}</TableCell>
                    <TableCell align="right">{c.calcMode === 'FIXED' ? money(c.value) : `${c.value}%`}</TableCell>
                    <TableCell>{c.active ? 'Yes' : 'No'}</TableCell>
                    <TableCell align="right"><Button size="small" onClick={() => openComponent(c)}>Edit</Button></TableCell>
                  </TableRow>
                ))}
                {components.length === 0 && <TableRow><TableCell colSpan={6}>No components yet. Add allowances (housing, transport) and deductions (pension, tax).</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        </Stack>
      )}

      <Dialog open={!!componentDialog} onClose={() => setComponentDialog(null)} fullWidth maxWidth="xs">
        <DialogTitle>{componentDialog?.id ? 'Edit component' : 'New component'}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <TextField label="Name" value={componentForm.name} onChange={(e) => setComponentForm({ ...componentForm, name: e.target.value })} />
            <TextField select label="Type" value={componentForm.componentType} onChange={(e) => setComponentForm({ ...componentForm, componentType: e.target.value })}>
              <MenuItem value="ALLOWANCE">Allowance</MenuItem><MenuItem value="DEDUCTION">Deduction</MenuItem>
            </TextField>
            <TextField select label="Calculation" value={componentForm.calcMode} onChange={(e) => setComponentForm({ ...componentForm, calcMode: e.target.value })}>
              <MenuItem value="PERCENT_OF_BASIC">Percent of monthly basic</MenuItem><MenuItem value="FIXED">Fixed monthly amount</MenuItem>
            </TextField>
            <TextField type="number" label={componentForm.calcMode === 'FIXED' ? 'Amount' : 'Percent'} value={componentForm.value} onChange={(e) => setComponentForm({ ...componentForm, value: e.target.value })} />
            <FormControlLabel control={<Switch checked={componentForm.active} onChange={(e) => setComponentForm({ ...componentForm, active: e.target.checked })} />} label="Active" />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setComponentDialog(null)}>Cancel</Button>
          <Button variant="contained" disabled={!componentForm.name.trim() || componentForm.value === ''} onClick={saveComponent}>Save</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!slips} onClose={() => setSlips(null)} fullWidth maxWidth="md">
        <DialogTitle>Payslips — {slips?.run.period}</DialogTitle>
        <DialogContent>
          <Table size="small">
            <TableHead><TableRow><TableCell>Staff</TableCell><TableCell align="right">Gross</TableCell><TableCell align="right">Deductions</TableCell><TableCell align="right">Net</TableCell><TableCell /></TableRow></TableHead>
            <TableBody>
              {slips?.items.map((s) => (
                <TableRow key={s.id}>
                  <TableCell>{s.staffName} ({s.staffNumber})</TableCell>
                  <TableCell align="right">{money(s.gross)}</TableCell>
                  <TableCell align="right">{money(s.totalDeductions)}</TableCell>
                  <TableCell align="right">{money(s.net)}</TableCell>
                  <TableCell align="right"><Button size="small" onClick={() => setViewing(s)}>View</Button></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </DialogContent>
        <DialogActions><Button onClick={() => setSlips(null)}>Close</Button></DialogActions>
      </Dialog>

      <Dialog open={!!viewing} onClose={() => setViewing(null)} fullWidth maxWidth="xs">
        <DialogTitle>Payslip</DialogTitle>
        <DialogContent>{viewing && <PayslipDetail payslip={viewing} />}</DialogContent>
        <DialogActions><Button onClick={() => setViewing(null)}>Close</Button></DialogActions>
      </Dialog>
    </Box>
  );
}
