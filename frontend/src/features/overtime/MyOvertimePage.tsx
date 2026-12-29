import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink, useSearchParams } from 'react-router-dom';
import {
  Alert, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  Grid, Link, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  DAY_LABEL, STATUS_COLOR, STATUS_LABEL, dayLabel, errorMessage, hoursBetween, hoursLabel, isWeekend, isoDate, monthLabel,
  naira, timeRange, type Claim, type MyOvertime,
} from './types';
import { fetchHolidays, type HolidayItem } from '../holidays/types';

type Mode = 'times' | 'hours';
const emptyForm = () => ({ workDate: isoDate(), startTime: '', endTime: '', hours: '', publicHoliday: false, reason: '' });

/** A non-academic staff member's overtime claims, what they were paid and a form to claim more. */
export function MyOvertimePage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyOvertime | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [mode, setMode] = useState<Mode>('times');
  const [form, setForm] = useState(emptyForm());
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const load = useCallback(() => {
    httpClient.get<MyOvertime>('/api/overtime/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your overtime.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  // Arriving from "Claim overtime" on a rostered shift (My shifts): open the form filled with the time after the shift.
  const [params, setParams] = useSearchParams();
  useEffect(() => {
    const date = params.get('date');
    if (!date) return;
    const hoursParam = params.get('hours');
    setForm({ ...emptyForm(), workDate: date, startTime: params.get('start') ?? '', endTime: params.get('end') ?? '',
      hours: hoursParam ?? '', reason: params.get('reason') ?? '' });
    setMode(hoursParam ? 'hours' : 'times');
    setFormError(null);
    setOpen(true);
    setParams({}, { replace: true });
  }, [params, setParams]);

  // Public holidays on the work calendar get the holiday rate automatically; the tick is only for unlisted ones.
  const [holidays, setHolidays] = useState<HolidayItem[]>([]);
  useEffect(() => {
    const today = new Date();
    const from = new Date(today.getFullYear(), today.getMonth(), today.getDate() - 100);
    fetchHolidays(isoDate(from), isoDate(today)).then(setHolidays).catch(() => setHolidays([]));
  }, []);
  const listedHoliday = holidays.find((h) => h.date === form.workDate && h.type === 'PUBLIC_HOLIDAY');

  const settings = data?.settings;
  const hours = mode === 'times' ? hoursBetween(form.startTime, form.endTime) : Number(form.hours) || 0;
  const left = settings && data ? Math.max(0, settings.monthlyCapHours - data.hoursThisMonth) : 0;
  const weekend = isWeekend(form.workDate);
  const multiplier = !settings ? 0 : form.publicHoliday || listedHoliday ? settings.holidayMultiplier : weekend ? settings.weekendMultiplier : settings.weekdayMultiplier;
  const estimate = data?.hourlyBasic != null && hours > 0 ? Math.round(data.hourlyBasic * multiplier * hours * 100) / 100 : null;
  const valid = !!form.workDate && hours >= 0.25 && hours <= 24 && form.reason.trim() !== '' && form.workDate <= isoDate();

  function openForm() {
    setForm(emptyForm());
    setMode('times');
    setFormError(null);
    setOpen(true);
  }

  async function submit() {
    setSaving(true);
    setFormError(null);
    try {
      await httpClient.post('/api/overtime/mine', {
        workDate: form.workDate,
        startTime: mode === 'times' ? form.startTime : null,
        endTime: mode === 'times' ? form.endTime : null,
        hours: mode === 'hours' ? Number(form.hours) : null,
        publicHoliday: form.publicHoliday,
        reason: form.reason.trim(),
      });
      setOpen(false);
      setNotice('Claim sent. The head of your unit will review it.');
      load();
    } catch (e) {
      setFormError(errorMessage(e, 'Could not send the claim.'));
    } finally {
      setSaving(false);
    }
  }

  async function withdraw(c: Claim) {
    const ok = await confirm({
      title: 'Withdraw this claim?', message: `Your claim for ${dayLabel(c.workDate)} will not be decided or paid.`,
      confirmText: 'Withdraw', tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/overtime/mine/${c.id}/withdraw`);
      setNotice('Claim withdrawn.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the claim.'));
    }
  }

  return (
    <Stack spacing={3}>
      <PageHeader
        title="My overtime"
        subtitle="Claim extra hours you worked. Approved claims are paid with the next payroll."
        actions={<Button variant="contained" onClick={openForm} disabled={!data?.eligible}>Claim overtime</Button>}
        mb={0}
      />

      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      {data && !data.eligible && <Alert severity="info">Overtime can be claimed by serving non-academic staff only.</Alert>}

      {data && settings && data.eligible && (
        <Grid container spacing={2}>
          <Grid size={{ xs: 12, md: 4 }}>
            <Card variant="outlined"><CardContent>
              <Typography variant="body2" color="text.secondary">Claimed this month</Typography>
              <Typography variant="h5" sx={{ fontWeight: 800 }}>{hoursLabel(data.hoursThisMonth)} of {hoursLabel(settings.monthlyCapHours)}</Typography>
              <Typography variant="caption" color="text.secondary">{hoursLabel(left)} left under the monthly limit.</Typography>
            </CardContent></Card>
          </Grid>
          <Grid size={{ xs: 12, md: 8 }}>
            <Card variant="outlined"><CardContent>
              <Typography variant="body2" color="text.secondary">Overtime rates</Typography>
              <Typography sx={{ fontWeight: 700 }}>
                Weekdays {settings.weekdayMultiplier}× · Weekends {settings.weekendMultiplier}× · Public holidays {settings.holidayMultiplier}×
              </Typography>
              <Typography variant="caption" color="text.secondary">
                {data.hourlyBasic != null
                  ? `Multiples of your hourly basic pay of ${naira(data.hourlyBasic)} (monthly basic ÷ ${settings.standardMonthlyHours} hours).`
                  : 'Your grade and step have no salary scale yet, so amounts cannot be worked out. Ask HR to complete your pay details.'}
              </Typography>
            </CardContent></Card>
          </Grid>
        </Grid>
      )}

      <Card><CardContent>
        <Typography variant="h6" sx={{ fontWeight: 700, mb: 2 }}>Your claims</Typography>
        {!data && !error && <LoadingState rows={3} />}
        {data && data.claims.length === 0 && <EmptyState title="You have no overtime claims." description="Claim extra hours with the button above." bare />}
        {data && data.claims.length > 0 && <ClaimsTable claims={data.claims} onWithdraw={withdraw} />}
      </CardContent></Card>

      <Dialog open={open} onClose={() => setOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>Claim overtime</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {formError && <Alert severity="error">{formError}</Alert>}
            <TextField
              type="date" label="Date worked" value={form.workDate} required
              onChange={(e) => setForm({ ...form, workDate: e.target.value })}
              slotProps={{ inputLabel: { shrink: true }, htmlInput: { max: isoDate() } }}
              helperText={weekend ? 'A weekend day' : ' '}
            />
            <Tabs value={mode} onChange={(_, v: Mode) => setMode(v)}>
              <Tab value="times" label="Start and end time" />
              <Tab value="hours" label="Number of hours" />
            </Tabs>
            {mode === 'times' ? (
              <Stack direction="row" spacing={2}>
                <TextField type="time" label="Start" value={form.startTime} sx={{ flex: 1 }}
                  onChange={(e) => setForm({ ...form, startTime: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                <TextField type="time" label="End" value={form.endTime} sx={{ flex: 1 }}
                  onChange={(e) => setForm({ ...form, endTime: e.target.value })} slotProps={{ inputLabel: { shrink: true } }}
                  helperText={hours > 0 ? hoursLabel(hours) : ' '} />
              </Stack>
            ) : (
              <TextField type="number" label="Hours" value={form.hours}
                onChange={(e) => setForm({ ...form, hours: e.target.value })}
                slotProps={{ htmlInput: { min: 0.25, max: 24, step: 0.25 } }} />
            )}
            {listedHoliday ? (
              <Alert severity="info">{listedHoliday.name} is a public holiday, so the holiday rate applies.</Alert>
            ) : (
              <FormControlLabel
                control={<Checkbox checked={form.publicHoliday} onChange={(e) => setForm({ ...form, publicHoliday: e.target.checked })} />}
                label="It was a public holiday (not yet on the holiday list)"
              />
            )}
            <TextField label="What did you work on?" multiline minRows={2} required value={form.reason}
              onChange={(e) => setForm({ ...form, reason: e.target.value })} />
            {hours > left && settings && (
              <Alert severity="warning">That is more than the {hoursLabel(left)} left under this month's limit of {hoursLabel(settings.monthlyCapHours)}.</Alert>
            )}
            {estimate != null && <Alert severity="info">About {naira(estimate)} at {multiplier}× your hourly basic pay, if approved.</Alert>}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setOpen(false)}>Cancel</Button>
          <Button variant="contained" onClick={submit} disabled={!valid || saving}>Send claim</Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}

function ClaimsTable({ claims, onWithdraw }: { claims: Claim[]; onWithdraw: (c: Claim) => void }) {
  return (
    <Table size="small">
      <TableHead>
        <TableRow>
          <TableCell>Date</TableCell><TableCell>Hours</TableCell><TableCell>Day</TableCell><TableCell>Work</TableCell>
          <TableCell>Status</TableCell><TableCell align="right">Amount</TableCell><TableCell />
        </TableRow>
      </TableHead>
      <TableBody>
        {claims.map((c) => (
          <TableRow key={c.id}>
            <TableCell>{dayLabel(c.workDate)}</TableCell>
            <TableCell>{hoursLabel(c.hours)}{timeRange(c) && <Typography variant="caption" display="block" color="text.secondary">{timeRange(c)}</Typography>}</TableCell>
            <TableCell>{DAY_LABEL[c.dayType]}</TableCell>
            <TableCell sx={{ maxWidth: 280 }}>
              {c.reason}
              {c.decisionComment && <Typography variant="caption" display="block" color="text.secondary">{c.decidedBy}: {c.decisionComment}</Typography>}
            </TableCell>
            <TableCell><Chip size="small" label={STATUS_LABEL[c.status]} color={STATUS_COLOR[c.status]} /></TableCell>
            <TableCell align="right">
              {c.status === 'PAID' && c.paidAmount != null ? (
                <>
                  {naira(c.paidAmount)}
                  <Typography variant="caption" display="block" color="text.secondary">
                    <Link component={RouterLink} to="/my-payslips">{monthLabel(c.paidPeriod)} payslip</Link>
                  </Typography>
                </>
              ) : c.estimatedAmount != null ? <Typography variant="body2" color="text.secondary">about {naira(c.estimatedAmount)}</Typography> : '—'}
            </TableCell>
            <TableCell align="right">
              {c.status === 'PENDING' && <Button size="small" color="error" onClick={() => onWithdraw(c)}>Withdraw</Button>}
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
