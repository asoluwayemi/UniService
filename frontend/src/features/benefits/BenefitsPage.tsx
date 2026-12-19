import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Paper,
  Stack, Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  BENEFIT_TYPES, basisLabel, errorMessage, label, money,
  type BenefitEnrollment, type BenefitPlan, type Gratuity, type PensionAccount, type PensionBasis, type PensionSettings, type Remittance,
} from './types';

const EMPTY_PLAN = { name: '', benefitType: 'HEALTH_INSURANCE', provider: '', description: '', employeeMonthlyCost: '0', employerMonthlyCost: '0', active: true };
type PlanForm = typeof EMPTY_PLAN;

function lastMonth(): string {
  const d = new Date();
  d.setDate(1);
  d.setMonth(d.getMonth() - 1);
  return d.toISOString().slice(0, 7);
}

export function BenefitsPage() {
  const [tab, setTab] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [accounts, setAccounts] = useState<PensionAccount[]>([]);
  const [accountFilter, setAccountFilter] = useState<'all' | 'missing'>('all');
  const [account, setAccount] = useState<{ item: PensionAccount; pfaName: string; rsaPin: string; exempt: boolean; exemptionReason: string } | null>(null);

  const [plans, setPlans] = useState<BenefitPlan[]>([]);
  const [plan, setPlan] = useState<{ id: number | null; form: PlanForm } | null>(null);
  const [selectedPlan, setSelectedPlan] = useState<BenefitPlan | null>(null);
  const [members, setMembers] = useState<BenefitEnrollment[]>([]);
  const [enroll, setEnroll] = useState<{ staffProfileId: string; dependants: string; startDate: string } | null>(null);

  const [period, setPeriod] = useState(lastMonth());
  const [remittance, setRemittance] = useState<Remittance | null>(null);

  const [gratuityStaff, setGratuityStaff] = useState('');
  const [gratuityAsOf, setGratuityAsOf] = useState(new Date().toISOString().slice(0, 10));
  const [gratuity, setGratuity] = useState<Gratuity | null>(null);

  const [settings, setSettings] = useState<PensionSettings | null>(null);
  const [settingsForm, setSettingsForm] = useState({ employeeRate: '', employerRate: '', basis: 'BASIC_AND_ALLOWANCES', gratuityMonthsPerYear: '', gratuityMinYears: '' });

  const loadAccounts = useCallback(() => {
    httpClient.get<PensionAccount[]>('/api/benefits/pension/accounts').then((r) => setAccounts(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load pension accounts.')));
  }, []);
  const loadPlans = useCallback(() => {
    httpClient.get<BenefitPlan[]>('/api/benefits/plans').then((r) => setPlans(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load benefit plans.')));
  }, []);
  const loadMembers = useCallback((p: BenefitPlan) => {
    httpClient.get<BenefitEnrollment[]>(`/api/benefits/plans/${p.id}/members`).then((r) => setMembers(r.data)).catch(() => setMembers([]));
  }, []);
  const loadSettings = useCallback(() => {
    httpClient.get<PensionSettings>('/api/benefits/settings').then((r) => {
      setSettings(r.data);
      setSettingsForm({
        employeeRate: String(r.data.employeeRate), employerRate: String(r.data.employerRate), basis: r.data.basis,
        gratuityMonthsPerYear: String(r.data.gratuityMonthsPerYear), gratuityMinYears: String(r.data.gratuityMinYears),
      });
    }).catch((e) => setError(errorMessage(e, 'Could not load settings.')));
  }, []);

  useEffect(() => { loadAccounts(); loadPlans(); loadSettings(); }, [loadAccounts, loadPlans, loadSettings]);

  async function run<T>(request: () => Promise<{ data: T }>, success: string): Promise<T | null> {
    setError(null);
    try {
      const res = await request();
      setInfo(success);
      return res.data;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return null;
    }
  }

  async function saveAccount() {
    if (!account) return;
    const ok = await run(() => httpClient.put(`/api/benefits/pension/accounts/${account.item.staffProfileId}`, {
      pfaName: account.pfaName || null, rsaPin: account.rsaPin || null, exempt: account.exempt,
      exemptionReason: account.exempt ? account.exemptionReason : null,
    }), `Pension details saved for ${account.item.staffName}.`);
    if (ok) { setAccount(null); loadAccounts(); }
  }

  async function savePlan() {
    if (!plan) return;
    const f = plan.form;
    const body = { ...f, provider: f.provider || null, description: f.description || null,
      employeeMonthlyCost: Number(f.employeeMonthlyCost), employerMonthlyCost: Number(f.employerMonthlyCost) };
    const saved = await run<BenefitPlan>(() => plan.id === null ? httpClient.post('/api/benefits/plans', body) : httpClient.put(`/api/benefits/plans/${plan.id}`, body),
      plan.id === null ? 'Plan created.' : 'Plan updated.');
    if (saved) {
      setPlan(null);
      loadPlans();
      if (selectedPlan?.id === saved.id) setSelectedPlan(saved);
    }
  }

  async function saveEnrollment() {
    if (!enroll || !selectedPlan) return;
    const ok = await run(() => httpClient.post(`/api/benefits/plans/${selectedPlan.id}/enroll`, {
      staffProfileId: Number(enroll.staffProfileId), dependants: Number(enroll.dependants || 0), startDate: enroll.startDate,
    }), 'Staff member enrolled.');
    if (ok) { setEnroll(null); loadMembers(selectedPlan); loadPlans(); }
  }

  async function endCover(e: BenefitEnrollment) {
    const endDate = window.prompt(`End ${e.staffName}'s cover on (YYYY-MM-DD):`, new Date().toISOString().slice(0, 10));
    if (!endDate || !selectedPlan) return;
    const ok = await run(() => httpClient.post(`/api/benefits/enrollments/${e.id}/end`, { endDate }), 'Cover ended.');
    if (ok) { loadMembers(selectedPlan); loadPlans(); }
  }

  async function loadRemittance() {
    setRemittance(null);
    const r = await run<Remittance>(() => httpClient.get('/api/benefits/pension/remittance', { params: { period } }), `Remittance for ${period} loaded.`);
    if (r) setRemittance(r);
  }

  async function calculateGratuity() {
    setGratuity(null);
    const g = await run<Gratuity>(() => httpClient.get(`/api/benefits/gratuity/${gratuityStaff}`, { params: { asOf: gratuityAsOf } }), 'Gratuity calculated.');
    if (g) setGratuity(g);
  }

  async function saveSettings() {
    const saved = await run<PensionSettings>(() => httpClient.put('/api/benefits/settings', {
      employeeRate: Number(settingsForm.employeeRate), employerRate: Number(settingsForm.employerRate), basis: settingsForm.basis,
      gratuityMonthsPerYear: Number(settingsForm.gratuityMonthsPerYear), gratuityMinYears: Number(settingsForm.gratuityMinYears),
    }), 'Settings saved. They apply to the next payroll run you generate or recalculate.');
    if (saved) setSettings(saved);
  }

  const shownAccounts = accountFilter === 'missing' ? accounts.filter((a) => !a.hasAccount) : accounts;
  const missing = accounts.filter((a) => !a.hasAccount).length;
  const memberIds = new Set(members.filter((m) => m.active).map((m) => m.staffProfileId));

  return (
    <Box>
      <PageHeader title="Pensions & benefits" subtitle="Pension accounts, benefit plans and who is enrolled in each." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Tabs value={tab} onChange={(_, v: number) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab label={`Pension accounts${missing ? ` (${missing} missing)` : ''}`} />
        <Tab label="Benefit plans" />
        <Tab label="Pension remittance" />
        <Tab label="Gratuity" />
        <Tab label="Settings" />
      </Tabs>

      {tab === 0 && (
        <Box>
          <TextField select size="small" label="Show" value={accountFilter} onChange={(e) => setAccountFilter(e.target.value as 'all' | 'missing')} sx={{ minWidth: 220, mb: 2 }}>
            <MenuItem value="all">All current staff</MenuItem>
            <MenuItem value="missing">No pension details</MenuItem>
          </TextField>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow><TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>PFA</TableCell><TableCell>RSA PIN</TableCell><TableCell>Status</TableCell><TableCell /></TableRow>
              </TableHead>
              <TableBody>
                {shownAccounts.map((a) => (
                  <TableRow key={a.staffProfileId}>
                    <TableCell>{a.staffName} ({a.staffNumber})</TableCell>
                    <TableCell>{a.orgUnitName ?? '—'}</TableCell>
                    <TableCell>{a.pfaName ?? '—'}</TableCell>
                    <TableCell>{a.rsaPin ?? '—'}</TableCell>
                    <TableCell>
                      {!a.hasAccount && <Chip size="small" color="warning" label="Not set up" />}
                      {a.hasAccount && a.exempt && <Chip size="small" label="Exempt" title={a.exemptionReason ?? ''} />}
                      {a.hasAccount && !a.exempt && <Chip size="small" color="success" label="Contributing" />}
                    </TableCell>
                    <TableCell align="right">
                      <Button size="small" onClick={() => setAccount({ item: a, pfaName: a.pfaName ?? '', rsaPin: a.rsaPin ?? '', exempt: a.exempt, exemptionReason: a.exemptionReason ?? '' })}>Edit</Button>
                    </TableCell>
                  </TableRow>
                ))}
                {shownAccounts.length === 0 && <TableRow><TableCell colSpan={6}>Nothing to show.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        </Box>
      )}

      {tab === 1 && (
        <Box>
          <Button variant="contained" sx={{ mb: 2 }} onClick={() => setPlan({ id: null, form: { ...EMPTY_PLAN } })}>New plan</Button>
          <TableContainer component={Paper} sx={{ mb: 3 }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Plan</TableCell><TableCell>Type</TableCell><TableCell>Provider</TableCell>
                  <TableCell align="right">Staff pays / month</TableCell><TableCell align="right">University pays / month</TableCell>
                  <TableCell>Members</TableCell><TableCell /><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {plans.map((p) => (
                  <TableRow key={p.id} hover selected={selectedPlan?.id === p.id}>
                    <TableCell>{p.name} {!p.active && <Chip size="small" label="Withdrawn" />}</TableCell>
                    <TableCell>{label(p.benefitType)}</TableCell>
                    <TableCell>{p.provider ?? '—'}</TableCell>
                    <TableCell align="right">{money(p.employeeMonthlyCost)}</TableCell>
                    <TableCell align="right">{money(p.employerMonthlyCost)}</TableCell>
                    <TableCell>{p.activeMembers}</TableCell>
                    <TableCell><Button size="small" onClick={() => { setSelectedPlan(p); loadMembers(p); }}>Members</Button></TableCell>
                    <TableCell>
                      <Button size="small" onClick={() => setPlan({ id: p.id, form: {
                        name: p.name, benefitType: p.benefitType, provider: p.provider ?? '', description: p.description ?? '',
                        employeeMonthlyCost: String(p.employeeMonthlyCost), employerMonthlyCost: String(p.employerMonthlyCost), active: p.active,
                      } })}>Edit</Button>
                    </TableCell>
                  </TableRow>
                ))}
                {plans.length === 0 && <TableRow><TableCell colSpan={8}>No benefit plans yet.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>

          {selectedPlan && (
            <Box>
              <Stack direction="row" spacing={2} alignItems="center" sx={{ mb: 1 }}>
                <Typography variant="h6">{selectedPlan.name} — members</Typography>
                {selectedPlan.active && (
                  <Button size="small" variant="outlined" onClick={() => setEnroll({ staffProfileId: '', dependants: '0', startDate: new Date().toISOString().slice(0, 10) })}>Enrol staff</Button>
                )}
              </Stack>
              <TableContainer component={Paper}>
                <Table size="small">
                  <TableHead>
                    <TableRow><TableCell>Staff</TableCell><TableCell>Dependants</TableCell><TableCell>From</TableCell><TableCell>To</TableCell><TableCell>Status</TableCell><TableCell /></TableRow>
                  </TableHead>
                  <TableBody>
                    {members.map((m) => (
                      <TableRow key={m.id}>
                        <TableCell>{m.staffName} ({m.staffNumber})</TableCell>
                        <TableCell>{m.dependants}</TableCell>
                        <TableCell>{m.startDate}</TableCell>
                        <TableCell>{m.endDate ?? '—'}</TableCell>
                        <TableCell>{m.active ? <Chip size="small" color="success" label="Active" /> : <Chip size="small" label={m.endDate ? 'Ended' : 'Starts later'} />}</TableCell>
                        <TableCell align="right">{!m.endDate && <Button size="small" color="error" onClick={() => endCover(m)}>End cover</Button>}</TableCell>
                      </TableRow>
                    ))}
                    {members.length === 0 && <TableRow><TableCell colSpan={6}>No members.</TableCell></TableRow>}
                  </TableBody>
                </Table>
              </TableContainer>
            </Box>
          )}
        </Box>
      )}

      {tab === 2 && (
        <Box>
          <Stack direction="row" spacing={2} sx={{ mb: 2 }}>
            <TextField size="small" type="month" label="Payroll month" value={period} onChange={(e) => setPeriod(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <Button variant="contained" disabled={!period} onClick={loadRemittance}>Show remittance</Button>
          </Stack>
          {remittance && (
            <Box>
              {remittance.runStatus === 'DRAFT' && <Alert severity="warning" sx={{ mb: 2 }}>The {remittance.period} payroll is still a draft; these figures can change.</Alert>}
              <Typography variant="subtitle1" gutterBottom>
                Staff {money(remittance.totalEmployee)} + university {money(remittance.totalEmployer)} = <strong>{money(remittance.total)}</strong>
              </Typography>
              <TableContainer component={Paper} sx={{ mb: 2 }}>
                <Table size="small">
                  <TableHead><TableRow><TableCell>PFA</TableCell><TableCell>Staff</TableCell><TableCell align="right">To remit</TableCell></TableRow></TableHead>
                  <TableBody>
                    {remittance.byPfa.map((p) => (
                      <TableRow key={p.pfaName}><TableCell>{p.pfaName}</TableCell><TableCell>{p.staffCount}</TableCell><TableCell align="right">{money(p.total)}</TableCell></TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
              <TableContainer component={Paper}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Staff</TableCell><TableCell>PFA</TableCell><TableCell>RSA PIN</TableCell>
                      <TableCell align="right">Staff</TableCell><TableCell align="right">University</TableCell><TableCell align="right">Total</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {remittance.rows.map((r) => (
                      <TableRow key={r.staffProfileId}>
                        <TableCell>{r.staffName} ({r.staffNumber})</TableCell>
                        <TableCell>{r.pfaName}</TableCell>
                        <TableCell>{r.rsaPin ?? '—'}</TableCell>
                        <TableCell align="right">{money(r.employee)}</TableCell>
                        <TableCell align="right">{money(r.employer)}</TableCell>
                        <TableCell align="right">{money(r.total)}</TableCell>
                      </TableRow>
                    ))}
                    {remittance.rows.length === 0 && <TableRow><TableCell colSpan={6}>No pension contributions in this run.</TableCell></TableRow>}
                  </TableBody>
                </Table>
              </TableContainer>
            </Box>
          )}
        </Box>
      )}

      {tab === 3 && (
        <Box>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }}>
            <TextField select size="small" label="Staff member" value={gratuityStaff} onChange={(e) => setGratuityStaff(e.target.value)} sx={{ minWidth: 280 }}>
              {accounts.map((a) => <MenuItem key={a.staffProfileId} value={String(a.staffProfileId)}>{a.staffName} ({a.staffNumber})</MenuItem>)}
            </TextField>
            <TextField size="small" type="date" label="As of" value={gratuityAsOf} onChange={(e) => setGratuityAsOf(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <Button variant="contained" disabled={!gratuityStaff || !gratuityAsOf} onClick={calculateGratuity}>Calculate</Button>
          </Stack>
          {gratuity && (
            <Paper variant="outlined" sx={{ p: 2, maxWidth: 520 }}>
              <Typography variant="subtitle1" gutterBottom>{gratuity.staffName}</Typography>
              <Typography variant="body2">Service from {gratuity.serviceStart} to {gratuity.asOf}: {gratuity.completedYears} completed year(s)</Typography>
              <Typography variant="body2">Monthly basic: {money(gratuity.monthlyBasic)} × {gratuity.monthsPerYear} month(s) per year × {gratuity.completedYears} year(s)</Typography>
              <Typography variant="h6" sx={{ mt: 1 }}>
                {gratuity.eligible ? money(gratuity.amount) : `Not eligible (needs ${gratuity.minYears} years)`}
              </Typography>
              <Typography variant="caption" color="text.secondary">Enter this as the final settlement when completing the staff member's exit if it applies.</Typography>
            </Paper>
          )}
        </Box>
      )}

      {tab === 4 && settings && (
        <Paper variant="outlined" sx={{ p: 2, maxWidth: 560 }}>
          <Stack spacing={2}>
            <Typography variant="subtitle1">Contributory pension</Typography>
            <Stack direction="row" spacing={2}>
              <TextField fullWidth type="number" label="Staff contribution (%)" value={settingsForm.employeeRate} onChange={(e) => setSettingsForm({ ...settingsForm, employeeRate: e.target.value })} />
              <TextField fullWidth type="number" label="University contribution (%)" value={settingsForm.employerRate} onChange={(e) => setSettingsForm({ ...settingsForm, employerRate: e.target.value })} />
            </Stack>
            <TextField select label="Applied to" value={settingsForm.basis} onChange={(e) => setSettingsForm({ ...settingsForm, basis: e.target.value })}>
              {(['BASIC_AND_ALLOWANCES', 'BASIC'] as PensionBasis[]).map((b) => <MenuItem key={b} value={b}>{basisLabel(b)}</MenuItem>)}
            </TextField>
            <Typography variant="subtitle1">Gratuity</Typography>
            <Stack direction="row" spacing={2}>
              <TextField fullWidth type="number" label="Months of basic per year of service" value={settingsForm.gratuityMonthsPerYear} onChange={(e) => setSettingsForm({ ...settingsForm, gratuityMonthsPerYear: e.target.value })} />
              <TextField fullWidth type="number" label="Minimum years of service" value={settingsForm.gratuityMinYears} onChange={(e) => setSettingsForm({ ...settingsForm, gratuityMinYears: e.target.value })} />
            </Stack>
            <Alert severity="info">
              The Pension Reform Act 2014 sets at least 8% from staff and 10% from the employer. Changes apply to the next payroll run you
              generate or recalculate. If payroll also has a manual "Pension" deduction, deactivate it so pension is not taken twice.
            </Alert>
            <Box><Button variant="contained" onClick={saveSettings}>Save settings</Button></Box>
            {settings.updatedBy && <Typography variant="caption" color="text.secondary">Last changed by {settings.updatedBy}</Typography>}
          </Stack>
        </Paper>
      )}

      <Dialog open={!!account} onClose={() => setAccount(null)} fullWidth maxWidth="xs">
        <DialogTitle>Pension — {account?.item.staffName}</DialogTitle>
        <DialogContent>
          {account && (
            <Stack spacing={2} sx={{ mt: 1 }}>
              <FormControlLabel control={<Checkbox checked={account.exempt} onChange={(e) => setAccount({ ...account, exempt: e.target.checked })} />} label="Exempt from the contributory scheme" />
              {account.exempt ? (
                <TextField label="Reason for exemption" value={account.exemptionReason} onChange={(e) => setAccount({ ...account, exemptionReason: e.target.value })} />
              ) : (
                <>
                  <TextField label="Pension Fund Administrator" value={account.pfaName} onChange={(e) => setAccount({ ...account, pfaName: e.target.value })} />
                  <TextField label="RSA PIN" placeholder="PEN100123456789" value={account.rsaPin} onChange={(e) => setAccount({ ...account, rsaPin: e.target.value })} />
                </>
              )}
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setAccount(null)}>Cancel</Button>
          <Button variant="contained" onClick={saveAccount}
            disabled={!account || (account.exempt ? !account.exemptionReason.trim() : !account.pfaName.trim() || !account.rsaPin.trim())}>Save</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!plan} onClose={() => setPlan(null)} fullWidth maxWidth="sm">
        <DialogTitle>{plan?.id === null ? 'New benefit plan' : 'Edit benefit plan'}</DialogTitle>
        <DialogContent>
          {plan && (
            <Stack spacing={2} sx={{ mt: 1 }}>
              <TextField label="Name" value={plan.form.name} onChange={(e) => setPlan({ ...plan, form: { ...plan.form, name: e.target.value } })} />
              <Stack direction="row" spacing={2}>
                <TextField select fullWidth label="Type" value={plan.form.benefitType} onChange={(e) => setPlan({ ...plan, form: { ...plan.form, benefitType: e.target.value } })}>
                  {BENEFIT_TYPES.map((t) => <MenuItem key={t} value={t}>{label(t)}</MenuItem>)}
                </TextField>
                <TextField fullWidth label="Provider (e.g. HMO, insurer)" value={plan.form.provider} onChange={(e) => setPlan({ ...plan, form: { ...plan.form, provider: e.target.value } })} />
              </Stack>
              <Stack direction="row" spacing={2}>
                <TextField fullWidth type="number" label="Staff pays per month" value={plan.form.employeeMonthlyCost} onChange={(e) => setPlan({ ...plan, form: { ...plan.form, employeeMonthlyCost: e.target.value } })} />
                <TextField fullWidth type="number" label="University pays per month" value={plan.form.employerMonthlyCost} onChange={(e) => setPlan({ ...plan, form: { ...plan.form, employerMonthlyCost: e.target.value } })} />
              </Stack>
              <TextField label="Description" multiline minRows={2} value={plan.form.description} onChange={(e) => setPlan({ ...plan, form: { ...plan.form, description: e.target.value } })} />
              <FormControlLabel control={<Checkbox checked={plan.form.active} onChange={(e) => setPlan({ ...plan, form: { ...plan.form, active: e.target.checked } })} />}
                label="Offered (untick to stop new enrolments; existing cover continues)" />
              <Alert severity="info">The staff share is deducted on payslips for every month a member is covered.</Alert>
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setPlan(null)}>Cancel</Button>
          <Button variant="contained" disabled={!plan?.form.name.trim()} onClick={savePlan}>Save</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!enroll} onClose={() => setEnroll(null)} fullWidth maxWidth="xs">
        <DialogTitle>Enrol in {selectedPlan?.name}</DialogTitle>
        <DialogContent>
          {enroll && (
            <Stack spacing={2} sx={{ mt: 1 }}>
              <TextField select label="Staff member" value={enroll.staffProfileId} onChange={(e) => setEnroll({ ...enroll, staffProfileId: e.target.value })}>
                {accounts.filter((a) => !memberIds.has(a.staffProfileId)).map((a) => (
                  <MenuItem key={a.staffProfileId} value={String(a.staffProfileId)}>{a.staffName} ({a.staffNumber})</MenuItem>
                ))}
              </TextField>
              <TextField type="number" label="Dependants covered" value={enroll.dependants} onChange={(e) => setEnroll({ ...enroll, dependants: e.target.value })} />
              <TextField type="date" label="Cover starts" value={enroll.startDate} onChange={(e) => setEnroll({ ...enroll, startDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setEnroll(null)}>Cancel</Button>
          <Button variant="contained" disabled={!enroll?.staffProfileId || !enroll?.startDate} onClick={saveEnrollment}>Enrol</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
