import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Button, Card, CardContent, Chip, MenuItem, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs,
  TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  DAY_LABEL, STATUS_COLOR, STATUS_LABEL, dayLabel, errorMessage, hoursLabel, monthLabel, naira, thisMonth,
  type Claim, type MonthlyTotals, type OvertimeStatus, type Settings,
} from './types';

type TabKey = 'claims' | 'totals' | 'rates';
const STATUSES: OvertimeStatus[] = ['PENDING', 'APPROVED', 'PAID', 'REJECTED', 'WITHDRAWN'];

/** HR and payroll: every overtime claim, the monthly totals by unit, and the rates and cap. */
export function OvertimePage() {
  const [tab, setTab] = useState<TabKey>('claims');
  const [period, setPeriod] = useState(thisMonth());
  const [status, setStatus] = useState<OvertimeStatus | ''>('');
  const [claims, setClaims] = useState<Claim[] | null>(null);
  const [totals, setTotals] = useState<MonthlyTotals | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    if (!/^\d{4}-\d{2}$/.test(period)) return;
    const params: Record<string, string> = { period };
    if (status) params.status = status;
    setClaims(null);
    httpClient.get<Claim[]>('/api/overtime/claims', { params })
      .then((r) => setClaims(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the claims.')));
    httpClient.get<MonthlyTotals>('/api/overtime/totals', { params: { period } })
      .then((r) => setTotals(r.data))
      .catch(() => setTotals(null));
  }, [period, status]);

  useEffect(() => { load(); }, [load]);

  return (
    <Stack spacing={3}>
      <PageHeader title="Overtime" subtitle="Claims by non-academic staff, paid through payroll once their head of unit approves them." mb={0} />
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}

      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)}>
        <Tab value="claims" label="Claims" />
        <Tab value="totals" label="Monthly totals" />
        <Tab value="rates" label="Rates & limit" />
      </Tabs>

      {tab !== 'rates' && (
        <Stack direction="row" spacing={2}>
          <TextField type="month" label="Month worked" value={period} onChange={(e) => setPeriod(e.target.value)}
            slotProps={{ inputLabel: { shrink: true } }} size="small" />
          {tab === 'claims' && (
            <TextField select label="Status" value={status} onChange={(e) => setStatus(e.target.value as OvertimeStatus | '')}
              size="small" sx={{ minWidth: 220 }}>
              <MenuItem value="">All</MenuItem>
              {STATUSES.map((s) => <MenuItem key={s} value={s}>{STATUS_LABEL[s]}</MenuItem>)}
            </TextField>
          )}
        </Stack>
      )}

      {tab === 'claims' && (
        <Card><CardContent>
          {!claims && !error && <LoadingState rows={4} />}
          {claims && claims.length === 0 && <EmptyState title={`No overtime claims for ${monthLabel(period)}.`} bare />}
          {claims && claims.length > 0 && (
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Date</TableCell><TableCell>Hours</TableCell>
                  <TableCell>Day</TableCell><TableCell>Work</TableCell><TableCell>Status</TableCell><TableCell align="right">Amount</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {claims.map((c) => (
                  <TableRow key={c.id}>
                    <TableCell>{c.staffName}<Typography variant="caption" display="block" color="text.secondary">{c.staffNumber}</Typography></TableCell>
                    <TableCell>{c.unitName ?? '—'}</TableCell>
                    <TableCell>{dayLabel(c.workDate)}</TableCell>
                    <TableCell>{hoursLabel(c.hours)}</TableCell>
                    <TableCell>{DAY_LABEL[c.dayType]}</TableCell>
                    <TableCell sx={{ maxWidth: 260 }}>
                      {c.reason}
                      {c.decidedBy && <Typography variant="caption" display="block" color="text.secondary">Decided by {c.decidedBy}{c.decisionComment ? `: ${c.decisionComment}` : ''}</Typography>}
                    </TableCell>
                    <TableCell><Chip size="small" label={STATUS_LABEL[c.status]} color={STATUS_COLOR[c.status]} /></TableCell>
                    <TableCell align="right">
                      {c.paidAmount != null
                        ? <>{naira(c.paidAmount)}<Typography variant="caption" display="block" color="text.secondary">{monthLabel(c.paidPeriod)} payroll</Typography></>
                        : c.estimatedAmount != null ? <Typography variant="body2" color="text.secondary">about {naira(c.estimatedAmount)}</Typography> : '—'}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </CardContent></Card>
      )}

      {tab === 'totals' && (
        <Card><CardContent>
          {!totals && <LoadingState rows={3} />}
          {totals && totals.units.length === 0 && <EmptyState title={`No overtime worked in ${monthLabel(period)}.`} bare />}
          {totals && totals.units.length > 0 && (
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Unit</TableCell><TableCell align="right">Claims</TableCell><TableCell align="right">Waiting</TableCell>
                  <TableCell align="right">Approved</TableCell><TableCell align="right">Paid</TableCell>
                  <TableCell align="right">Paid amount</TableCell><TableCell align="right">Still to pay (about)</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {totals.units.map((u) => (
                  <TableRow key={u.unitId ?? 'none'}>
                    <TableCell>{u.unitName}</TableCell>
                    <TableCell align="right">{u.claims}</TableCell>
                    <TableCell align="right">{hoursLabel(u.pendingHours)}</TableCell>
                    <TableCell align="right">{hoursLabel(u.approvedHours)}</TableCell>
                    <TableCell align="right">{hoursLabel(u.paidHours)}</TableCell>
                    <TableCell align="right">{naira(u.paidAmount)}</TableCell>
                    <TableCell align="right">{naira(u.approvedUnpaidEstimate)}</TableCell>
                  </TableRow>
                ))}
                <TableRow>
                  <TableCell sx={{ fontWeight: 700 }}>All units</TableCell>
                  <TableCell colSpan={4} align="right" sx={{ fontWeight: 700 }}>{hoursLabel(totals.totalHours)} approved or paid</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 700 }}>{naira(totals.totalPaid)}</TableCell>
                  <TableCell />
                </TableRow>
              </TableBody>
            </Table>
          )}
        </CardContent></Card>
      )}

      {tab === 'rates' && <RatesCard />}
    </Stack>
  );
}

function RatesCard() {
  const [settings, setSettings] = useState<Settings | null>(null);
  const [form, setForm] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    httpClient.get<Settings>('/api/overtime/settings')
      .then((r) => {
        setSettings(r.data);
        setForm({
          weekdayMultiplier: String(r.data.weekdayMultiplier), weekendMultiplier: String(r.data.weekendMultiplier),
          holidayMultiplier: String(r.data.holidayMultiplier), monthlyCapHours: String(r.data.monthlyCapHours),
          standardMonthlyHours: String(r.data.standardMonthlyHours),
        });
      })
      .catch((e) => setError(errorMessage(e, 'Could not load the rates.')));
  }, []);

  async function save() {
    setSaving(true);
    setError(null);
    setNotice(null);
    try {
      const body = Object.fromEntries(Object.entries(form).map(([k, v]) => [k, Number(v)]));
      const r = await httpClient.put<Settings>('/api/overtime/settings', body);
      setSettings(r.data);
      setNotice('Rates saved. They apply to claims paid from the next payroll run.');
    } catch (e) {
      setError(errorMessage(e, 'Could not save the rates.'));
    } finally {
      setSaving(false);
    }
  }

  const field = (key: string, label: string, helper: string, step = '0.05') => (
    <TextField type="number" label={label} value={form[key] ?? ''} helperText={helper}
      onChange={(e) => setForm({ ...form, [key]: e.target.value })} slotProps={{ htmlInput: { step, min: 0 } }} />
  );

  return (
    <Card><CardContent>
      <Stack spacing={2} sx={{ maxWidth: 520 }}>
        {error && <Alert severity="error">{error}</Alert>}
        {notice && <Alert severity="success">{notice}</Alert>}
        {!settings && !error && <LoadingState variant="detail" rows={3} />}
        {settings && (
          <>
            <Typography color="text.secondary">
              Overtime pays a multiple of the hourly basic pay: the monthly basic pay payroll works out from the grade and step, divided by the standard monthly hours.
            </Typography>
            {field('weekdayMultiplier', 'Weekday rate (×)', 'e.g. 1.5')}
            {field('weekendMultiplier', 'Weekend rate (×)', 'Saturdays and Sundays, e.g. 2')}
            {field('holidayMultiplier', 'Public holiday rate (×)', 'e.g. 2')}
            {field('monthlyCapHours', 'Monthly limit (hours)', 'Most hours one person may claim for one month', '1')}
            {field('standardMonthlyHours', 'Standard monthly hours', 'Monthly basic ÷ this = hourly basic pay', '1')}
            <Stack direction="row" spacing={2} alignItems="center">
              <Button variant="contained" onClick={save} disabled={saving}>Save rates</Button>
              {settings.updatedBy && <Typography variant="caption" color="text.secondary">Last changed by {settings.updatedBy}</Typography>}
            </Stack>
          </>
        )}
      </Stack>
    </CardContent></Card>
  );
}
