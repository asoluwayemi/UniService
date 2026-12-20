import { usePageTitle } from '../../app/BrandingContext';
import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Button, Card, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, Tab, Table, TableBody,
  TableCell, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { LoanSummary } from './LoanSummary';
import {
  errorMessage, installmentFor, monthLabel, naira, nextMonth, thisMonth, type Deduction, type Limits, type Loan, type StaffOption,
} from './types';

type TabKey = 'requests' | 'active' | 'closed' | 'deductions';
type Action =
  | { kind: 'approve'; loan: Loan; limits: Limits | null }
  | { kind: 'reject'; loan: Loan }
  | { kind: 'payment'; loan: Loan };

const today = () => new Date().toISOString().slice(0, 10);

/** Finance: decide loan requests, follow repayments, record direct payments and manage standing deductions. */
export function LoansPage() {
  usePageTitle('Staff loans');
  const [tab, setTab] = useState<TabKey>('requests');
  const [loans, setLoans] = useState<Loan[] | null>(null);
  const [deductions, setDeductions] = useState<Deduction[]>([]);
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [action, setAction] = useState<Action | null>(null);
  const [form, setForm] = useState({ startPeriod: nextMonth(), interestRate: '0', months: '', comment: '', amount: '', paidOn: today(), note: '' });
  const [actionError, setActionError] = useState<string | null>(null);
  const [deductionForm, setDeductionForm] = useState<{ staffProfileId: string; name: string; monthlyAmount: string; startPeriod: string; endPeriod: string; note: string } | null>(null);
  const [stopping, setStopping] = useState<{ deduction: Deduction; lastPeriod: string } | null>(null);

  const load = useCallback(() => {
    httpClient.get<Loan[]>('/api/loans').then((r) => setLoans(r.data)).catch((e) => setError(errorMessage(e, 'Could not load loans.')));
    httpClient.get<Deduction[]>('/api/loans/deductions').then((r) => setDeductions(r.data)).catch(() => {});
  }, []);

  useEffect(() => {
    load();
    httpClient.get<StaffOption[]>('/api/loans/staff').then((r) => setStaff(Array.isArray(r.data) ? r.data : [])).catch(() => {});
  }, [load]);

  const groups = useMemo(() => ({
    requests: (loans ?? []).filter((l) => l.status === 'REQUESTED'),
    active: (loans ?? []).filter((l) => l.status === 'ACTIVE'),
    closed: (loans ?? []).filter((l) => l.status !== 'REQUESTED' && l.status !== 'ACTIVE'),
  }), [loans]);
  const outstanding = groups.active.reduce((sum, l) => sum + l.outstanding, 0);
  const monthly = groups.active.reduce((sum, l) => sum + Math.min(l.installment, l.outstanding), 0);

  function open(next: Action) {
    setActionError(null);
    setForm({ startPeriod: nextMonth(), interestRate: '0', months: String(next.loan.months), comment: '', amount: String(next.loan.outstanding || ''), paidOn: today(), note: '' });
    setAction(next);
    if (next.kind === 'approve') {
      httpClient.get<Limits>(`/api/loans/${next.loan.id}/limits`)
        .then((r) => setAction((a) => (a && a.kind === 'approve' && a.loan.id === next.loan.id ? { ...a, limits: r.data } : a)))
        .catch(() => {});
    }
  }

  async function submitAction() {
    if (!action) return;
    setActionError(null);
    const base = `/api/loans/${action.loan.id}`;
    try {
      if (action.kind === 'approve') {
        await httpClient.post(`${base}/approve`, {
          startPeriod: form.startPeriod, interestRate: Number(form.interestRate || 0), months: Number(form.months), comment: form.comment.trim() || null,
        });
        setNotice(`Approved ${action.loan.kindLabel.toLowerCase()} #${action.loan.id} for ${action.loan.staffName}.`);
      } else if (action.kind === 'reject') {
        await httpClient.post(`${base}/reject`, { comment: form.comment.trim() });
        setNotice(`Declined ${action.loan.kindLabel.toLowerCase()} #${action.loan.id}.`);
      } else {
        await httpClient.post(`${base}/payments`, { amount: Number(form.amount), paidOn: form.paidOn, note: form.note.trim() || null });
        setNotice(`Recorded ${naira(Number(form.amount))} against loan #${action.loan.id}.`);
      }
      setAction(null);
      load();
    } catch (e) {
      setActionError(errorMessage(e, 'Could not save.'));
    }
  }

  async function saveDeduction() {
    if (!deductionForm) return;
    setActionError(null);
    try {
      await httpClient.post('/api/loans/deductions', {
        staffProfileId: Number(deductionForm.staffProfileId), name: deductionForm.name.trim(), monthlyAmount: Number(deductionForm.monthlyAmount),
        startPeriod: deductionForm.startPeriod, endPeriod: deductionForm.endPeriod || null, note: deductionForm.note.trim() || null,
      });
      setDeductionForm(null);
      setNotice('Deduction added.');
      load();
    } catch (e) {
      setActionError(errorMessage(e, 'Could not add the deduction.'));
    }
  }

  async function stopDeduction() {
    if (!stopping) return;
    setActionError(null);
    try {
      await httpClient.post(`/api/loans/deductions/${stopping.deduction.id}/stop`, { lastPeriod: stopping.lastPeriod });
      setNotice(`${stopping.deduction.name} for ${stopping.deduction.staffName} ends after ${monthLabel(stopping.lastPeriod)}.`);
      setStopping(null);
      load();
    } catch (e) {
      setActionError(errorMessage(e, 'Could not stop the deduction.'));
    }
  }

  const approving = action?.kind === 'approve' ? action : null;
  const total = approving ? approving.loan.principal * (1 + Number(form.interestRate || 0) / 100) : 0;
  const approveInstallment = approving ? installmentFor(Math.round(total * 100) / 100, Number(form.months)) : 0;
  const overLimit = !!approving?.limits && approveInstallment > approving.limits.availableMonthly;
  const actionValid = action?.kind === 'approve' ? !!form.startPeriod && Number(form.months) >= 1 && !overLimit
    : action?.kind === 'reject' ? form.comment.trim() !== ''
      : Number(form.amount) > 0 && !!form.paidOn;

  const list = tab === 'requests' ? groups.requests : tab === 'active' ? groups.active : groups.closed;

  return (
    <Stack spacing={3}>
      <Box>
        <Typography variant="h4" component="h1">Staff loans</Typography>
        <Typography color="text.secondary">
          Repayments are deducted on each payslip and recorded when the payroll run is finalized.
          {groups.active.length > 0 && ` ${groups.active.length} ${groups.active.length === 1 ? 'loan' : 'loans'} being repaid: ${naira(outstanding)} outstanding, about ${naira(monthly)} a month.`}
        </Typography>
      </Box>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}

      <Card>
        <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ px: 2, borderBottom: 1, borderColor: 'divider' }}>
          <Tab value="requests" label={`Requests (${groups.requests.length})`} />
          <Tab value="active" label={`Being repaid (${groups.active.length})`} />
          <Tab value="closed" label="Closed" />
          <Tab value="deductions" label={`Other deductions (${deductions.filter((d) => d.current).length})`} />
        </Tabs>
        <Box sx={{ p: 2 }}>
          {!loans && !error && <Typography color="text.secondary">Loading…</Typography>}
          {loans && tab !== 'deductions' && (
            <Stack spacing={2}>
              {list.length === 0 && <Typography color="text.secondary">{tab === 'requests' ? 'No requests waiting.' : 'Nothing here.'}</Typography>}
              {list.map((l) => (
                <LoanSummary
                  key={l.id}
                  loan={l}
                  showStaff
                  actions={
                    l.status === 'REQUESTED' ? (
                      <>
                        <Button size="small" variant="contained" onClick={() => open({ kind: 'approve', loan: l, limits: null })}>Approve</Button>
                        <Button size="small" color="error" onClick={() => open({ kind: 'reject', loan: l })}>Decline</Button>
                      </>
                    ) : l.status === 'ACTIVE' ? (
                      <Button size="small" onClick={() => open({ kind: 'payment', loan: l })}>Record payment</Button>
                    ) : null
                  }
                />
              ))}
            </Stack>
          )}
          {tab === 'deductions' && (
            <>
              <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
                <Typography variant="body2" color="text.secondary">Fixed monthly deductions with no balance, such as cooperative savings or union dues.</Typography>
                <Button variant="contained" size="small" onClick={() => { setActionError(null); setDeductionForm({ staffProfileId: '', name: '', monthlyAmount: '', startPeriod: nextMonth(), endPeriod: '', note: '' }); }}>
                  Add deduction
                </Button>
              </Stack>
              <Table size="small">
                <TableHead>
                  <TableRow><TableCell>Staff</TableCell><TableCell>For</TableCell><TableCell align="right">Monthly</TableCell><TableCell>From</TableCell><TableCell>Until</TableCell><TableCell /></TableRow>
                </TableHead>
                <TableBody>
                  {deductions.map((d) => (
                    <TableRow key={d.id} sx={{ opacity: d.current ? 1 : 0.6 }}>
                      <TableCell>{d.staffName} ({d.staffNumber})</TableCell>
                      <TableCell>{d.name}</TableCell>
                      <TableCell align="right">{naira(d.monthlyAmount)}</TableCell>
                      <TableCell>{monthLabel(d.startPeriod)}</TableCell>
                      <TableCell>{d.endPeriod ? monthLabel(d.endPeriod) : 'Continuing'}</TableCell>
                      <TableCell align="right">
                        {d.current && <Button size="small" onClick={() => { setActionError(null); setStopping({ deduction: d, lastPeriod: thisMonth() }); }}>Stop</Button>}
                      </TableCell>
                    </TableRow>
                  ))}
                  {deductions.length === 0 && <TableRow><TableCell colSpan={6}>No deductions.</TableCell></TableRow>}
                </TableBody>
              </Table>
            </>
          )}
        </Box>
      </Card>

      <Dialog open={!!action} onClose={() => setAction(null)} fullWidth maxWidth="sm">
        <DialogTitle>
          {action?.kind === 'approve' && `Approve ${action.loan.kindLabel.toLowerCase()} for ${action.loan.staffName}`}
          {action?.kind === 'reject' && `Decline ${action.loan.kindLabel.toLowerCase()} for ${action.loan.staffName}`}
          {action?.kind === 'payment' && `Record a payment on loan #${action.loan.id}`}
        </DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {actionError && <Alert severity="error">{actionError}</Alert>}
            {approving && (
              <>
                <Typography variant="body2">
                  {naira(approving.loan.principal)} asked for over {approving.loan.months} months. {approving.loan.purpose && `Purpose: ${approving.loan.purpose}`}
                </Typography>
                {approving.limits && (
                  <Typography variant="body2" color="text.secondary">
                    Basic pay {naira(approving.limits.monthlyBasic ?? 0)} a month; {naira(approving.limits.committedMonthly)} already committed;
                    {' '}{naira(approving.limits.availableMonthly)} more can be deducted.
                  </Typography>
                )}
                <Stack direction="row" spacing={2}>
                  <TextField type="month" label="First deduction" value={form.startPeriod} onChange={(e) => setForm({ ...form, startPeriod: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} sx={{ flex: 1 }} />
                  <TextField type="number" label="Months" value={form.months} onChange={(e) => setForm({ ...form, months: e.target.value })} slotProps={{ htmlInput: { min: 1 } }} sx={{ flex: 1 }} />
                  <TextField type="number" label="Interest (%)" value={form.interestRate} onChange={(e) => setForm({ ...form, interestRate: e.target.value })} slotProps={{ htmlInput: { min: 0, step: '0.5' } }} sx={{ flex: 1 }} />
                </Stack>
                <Alert severity={overLimit ? 'warning' : 'info'}>
                  {naira(Math.round(total * 100) / 100)} to repay: {naira(approveInstallment)} a month from {monthLabel(form.startPeriod)}.
                  {overLimit && ' That is more than can be deducted. Spread it over more months or decline.'}
                </Alert>
                <TextField label="Note to the staff member (optional)" multiline minRows={2} value={form.comment} onChange={(e) => setForm({ ...form, comment: e.target.value })} />
              </>
            )}
            {action?.kind === 'reject' && (
              <TextField label="Reason (sent to the staff member)" multiline minRows={3} value={form.comment} onChange={(e) => setForm({ ...form, comment: e.target.value })} required />
            )}
            {action?.kind === 'payment' && (
              <>
                <Typography variant="body2">{naira(action.loan.outstanding)} is outstanding. Use this for money paid directly, such as paying off early.</Typography>
                <Stack direction="row" spacing={2}>
                  <TextField type="number" label="Amount (₦)" value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} slotProps={{ htmlInput: { min: 0.01, step: '0.01' } }} sx={{ flex: 1 }} />
                  <TextField type="date" label="Paid on" value={form.paidOn} onChange={(e) => setForm({ ...form, paidOn: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} sx={{ flex: 1 }} />
                </Stack>
                <TextField label="Note, e.g. receipt number" value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} />
              </>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setAction(null)}>Cancel</Button>
          <Button variant="contained" color={action?.kind === 'reject' ? 'error' : 'primary'} onClick={submitAction} disabled={!actionValid}>
            {action?.kind === 'approve' ? 'Approve' : action?.kind === 'reject' ? 'Decline' : 'Record payment'}
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!deductionForm} onClose={() => setDeductionForm(null)} fullWidth maxWidth="sm">
        <DialogTitle>Add a monthly deduction</DialogTitle>
        <DialogContent>
          {deductionForm && (
            <Stack spacing={2} sx={{ mt: 1 }}>
              {actionError && <Alert severity="error">{actionError}</Alert>}
              <TextField select label="Staff member" value={deductionForm.staffProfileId} onChange={(e) => setDeductionForm({ ...deductionForm, staffProfileId: e.target.value })} required>
                {staff.map((s) => <MenuItem key={s.staffProfileId} value={String(s.staffProfileId)}>{s.staffName} ({s.staffNumber})</MenuItem>)}
              </TextField>
              <Stack direction="row" spacing={2}>
                <TextField label="For" placeholder="Cooperative savings" value={deductionForm.name} onChange={(e) => setDeductionForm({ ...deductionForm, name: e.target.value })} sx={{ flex: 2 }} required />
                <TextField type="number" label="Monthly (₦)" value={deductionForm.monthlyAmount} onChange={(e) => setDeductionForm({ ...deductionForm, monthlyAmount: e.target.value })} sx={{ flex: 1 }} required />
              </Stack>
              <Stack direction="row" spacing={2}>
                <TextField type="month" label="From" value={deductionForm.startPeriod} onChange={(e) => setDeductionForm({ ...deductionForm, startPeriod: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} sx={{ flex: 1 }} />
                <TextField type="month" label="Until (optional)" value={deductionForm.endPeriod} onChange={(e) => setDeductionForm({ ...deductionForm, endPeriod: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} sx={{ flex: 1 }} />
              </Stack>
              <TextField label="Note" value={deductionForm.note} onChange={(e) => setDeductionForm({ ...deductionForm, note: e.target.value })} />
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDeductionForm(null)}>Cancel</Button>
          <Button variant="contained" onClick={saveDeduction}
            disabled={!deductionForm || !deductionForm.staffProfileId || !deductionForm.name.trim() || !(Number(deductionForm.monthlyAmount) > 0) || !deductionForm.startPeriod}>
            Add
          </Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!stopping} onClose={() => setStopping(null)} fullWidth maxWidth="xs">
        <DialogTitle>Stop {stopping?.deduction.name}</DialogTitle>
        <DialogContent>
          {stopping && (
            <Stack spacing={2} sx={{ mt: 1 }}>
              {actionError && <Alert severity="error">{actionError}</Alert>}
              <Typography variant="body2">For {stopping.deduction.staffName}. Choose the last month it is deducted.</Typography>
              <TextField type="month" label="Last month" value={stopping.lastPeriod} onChange={(e) => setStopping({ ...stopping, lastPeriod: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setStopping(null)}>Cancel</Button>
          <Button variant="contained" onClick={stopDeduction} disabled={!stopping?.lastPeriod}>Stop</Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}
