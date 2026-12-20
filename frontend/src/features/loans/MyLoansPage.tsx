import { EmptyState } from '../../components/PageStates';
import { usePageTitle } from '../../app/BrandingContext';
import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, Grid, MenuItem, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { LoanSummary } from './LoanSummary';
import {
  KIND_LABEL, errorMessage, installmentFor, monthLabel, naira, type LoanKind, type MyLoans,
} from './types';

const KINDS: LoanKind[] = ['SALARY_ADVANCE', 'COOPERATIVE', 'PERSONAL', 'CAR', 'HOUSING'];

/** A staff member's loans and deductions, and a form to ask for a loan or salary advance. */
export function MyLoansPage() {
  usePageTitle('Loans & deductions');
  const [data, setData] = useState<MyLoans | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [applying, setApplying] = useState(false);
  const [form, setForm] = useState({ kind: 'SALARY_ADVANCE' as LoanKind, amount: '', months: '1', purpose: '' });
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const load = useCallback(() => {
    httpClient.get<MyLoans>('/api/loans/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your loans.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  const limits = data?.limits;
  const isAdvance = form.kind === 'SALARY_ADVANCE';
  const maxAmount = limits ? (isAdvance ? limits.maxAdvance : limits.maxLoan) : 0;
  const maxMonths = limits ? (isAdvance ? limits.advanceMaxMonths : limits.loanMaxMonths) : 1;
  const amount = Number(form.amount);
  const months = Number(form.months);
  const installment = installmentFor(amount, months);
  const tooMuch = amount > maxAmount;
  const unaffordable = !!limits && installment > limits.availableMonthly;
  const pending = data?.loans.some((l) => l.status === 'REQUESTED') ?? false;
  const canApply = !!limits && limits.monthlyBasic != null && !pending;
  const valid = amount > 0 && months >= 1 && months <= maxMonths && !tooMuch && !unaffordable && form.purpose.trim() !== '';

  function openForm() {
    setForm({ kind: 'SALARY_ADVANCE', amount: '', months: '1', purpose: '' });
    setFormError(null);
    setApplying(true);
  }

  async function submit() {
    setSaving(true);
    setFormError(null);
    try {
      await httpClient.post('/api/loans/mine', { kind: form.kind, amount, months, purpose: form.purpose.trim() });
      setApplying(false);
      setNotice('Request sent. Finance will review it and you will be notified of the decision.');
      load();
    } catch (e) {
      setFormError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  async function cancel(id: number) {
    try {
      await httpClient.post(`/api/loans/mine/${id}/cancel`);
      setNotice('Request cancelled.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not cancel the request.'));
    }
  }

  return (
    <Stack spacing={3}>
      <Stack direction="row" justifyContent="space-between" alignItems="flex-end" flexWrap="wrap" gap={2}>
        <Box>
          <Typography variant="h4" component="h1">Loans & deductions</Typography>
          <Typography color="text.secondary">Salary advances and loans are repaid from your monthly pay.</Typography>
        </Box>
        <Button variant="contained" onClick={openForm} disabled={!canApply}>Ask for a loan</Button>
      </Stack>

      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      {limits && limits.monthlyBasic == null && (
        <Alert severity="info">Your grade and step have no salary scale yet, so loans cannot be repaid through payroll. Ask HR to complete your pay details.</Alert>
      )}
      {pending && <Alert severity="info">You have a request waiting for a decision. You can ask for another once it is decided or cancelled.</Alert>}

      {limits && limits.monthlyBasic != null && (
        <Grid container spacing={2}>
          <Grid size={{ xs: 12, md: 4 }}>
            <Card variant="outlined"><CardContent>
              <Typography variant="body2" color="text.secondary">You can still commit each month</Typography>
              <Typography variant="h5" sx={{ fontWeight: 800 }}>{naira(limits.availableMonthly)}</Typography>
              <Typography variant="caption" color="text.secondary">
                Up to {naira(limits.maxMonthlyRepayment)} of your {naira(limits.monthlyBasic)} basic pay may go to repayments; {naira(limits.committedMonthly)} already does.
              </Typography>
            </CardContent></Card>
          </Grid>
          <Grid size={{ xs: 12, md: 4 }}>
            <Card variant="outlined"><CardContent>
              <Typography variant="body2" color="text.secondary">Largest salary advance</Typography>
              <Typography variant="h5" sx={{ fontWeight: 800 }}>{naira(limits.maxAdvance)}</Typography>
              <Typography variant="caption" color="text.secondary">Repaid within {limits.advanceMaxMonths} months, no interest.</Typography>
            </CardContent></Card>
          </Grid>
          <Grid size={{ xs: 12, md: 4 }}>
            <Card variant="outlined"><CardContent>
              <Typography variant="body2" color="text.secondary">Largest loan</Typography>
              <Typography variant="h5" sx={{ fontWeight: 800 }}>{naira(limits.maxLoan)}</Typography>
              <Typography variant="caption" color="text.secondary">Repaid within {limits.loanMaxMonths} months. Finance sets any interest.</Typography>
            </CardContent></Card>
          </Grid>
        </Grid>
      )}

      <Card><CardContent>
        <Typography variant="h6" sx={{ fontWeight: 700, mb: 2 }}>Your loans</Typography>
        {!data && !error && <Typography color="text.secondary">Loading…</Typography>}
        {data && data.loans.length === 0 && <EmptyState title="You have no loans." description="Ask for a salary advance or a loan with the button above." bare />}
        <Stack spacing={2}>
          {data?.loans.map((l) => (
            <LoanSummary key={l.id} loan={l} actions={l.status === 'REQUESTED' && <Button size="small" color="error" onClick={() => cancel(l.id)}>Cancel request</Button>} />
          ))}
        </Stack>
      </CardContent></Card>

      {data && data.deductions.length > 0 && (
        <Card><CardContent>
          <Typography variant="h6" sx={{ fontWeight: 700, mb: 1 }}>Other deductions</Typography>
          <Table size="small">
            <TableHead><TableRow><TableCell>For</TableCell><TableCell align="right">Monthly</TableCell><TableCell>From</TableCell><TableCell>Until</TableCell></TableRow></TableHead>
            <TableBody>
              {data.deductions.map((d) => (
                <TableRow key={d.id} sx={{ opacity: d.current ? 1 : 0.6 }}>
                  <TableCell>{d.name}</TableCell>
                  <TableCell align="right">{naira(d.monthlyAmount)}</TableCell>
                  <TableCell>{monthLabel(d.startPeriod)}</TableCell>
                  <TableCell>{d.endPeriod ? monthLabel(d.endPeriod) : 'Continuing'}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </CardContent></Card>
      )}

      <Dialog open={applying} onClose={() => setApplying(false)} fullWidth maxWidth="sm">
        <DialogTitle>Ask for a loan</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {formError && <Alert severity="error">{formError}</Alert>}
            <TextField select label="Kind" value={form.kind} onChange={(e) => {
              const kind = e.target.value as LoanKind;
              setForm({ ...form, kind, months: kind === 'SALARY_ADVANCE' ? String(Math.min(months || 1, limits?.advanceMaxMonths ?? 3)) : form.months });
            }}>
              {KINDS.map((k) => <MenuItem key={k} value={k}>{KIND_LABEL[k]}</MenuItem>)}
            </TextField>
            <Stack direction="row" spacing={2}>
              <TextField
                type="number" label="Amount (₦)" value={form.amount} sx={{ flex: 2 }}
                onChange={(e) => setForm({ ...form, amount: e.target.value })}
                error={tooMuch} helperText={tooMuch ? `At most ${naira(maxAmount)}` : `Up to ${naira(maxAmount)}`}
                slotProps={{ htmlInput: { min: 1, step: '0.01' } }}
              />
              <TextField
                type="number" label="Months to repay" value={form.months} sx={{ flex: 1 }}
                onChange={(e) => setForm({ ...form, months: e.target.value })}
                error={months > maxMonths} helperText={`1 to ${maxMonths}`}
                slotProps={{ htmlInput: { min: 1, max: maxMonths } }}
              />
            </Stack>
            {installment > 0 && (
              <Alert severity={unaffordable ? 'warning' : 'info'}>
                About {naira(installment)} a month{isAdvance ? '' : ' before any interest'}.
                {unaffordable && ` That is more than the ${naira(limits?.availableMonthly ?? 0)} you can still commit. Borrow less or take longer.`}
              </Alert>
            )}
            <TextField label="What is it for?" multiline minRows={2} value={form.purpose} onChange={(e) => setForm({ ...form, purpose: e.target.value })} required />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setApplying(false)}>Cancel</Button>
          <Button variant="contained" onClick={submit} disabled={!valid || saving}>Send request</Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}
