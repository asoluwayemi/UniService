import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, MenuItem, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs,
  TextField, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DownloadIcon from '@mui/icons-material/Download';
import WorkHistoryIcon from '@mui/icons-material/WorkHistoryOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { EngagementFormDialog, NoteDialog, RenewDialog, StateChip, payText } from './EngagementDialogs';
import {
  SOURCE_LABEL, TYPE_LABEL, daysLeftText, downloadScheduleCsv, errorMessage, formatDate, monthOf, naira,
  type CostRow, type Engagement, type EngagementState, type Options, type Report, type Schedule, type ScheduleRow,
} from './types';

type TabKey = 'engagements' | 'schedule' | 'reports';

/** HR's desk for casual, fixed-term, visiting and consultant staff: engagements, the monthly pay schedule and reports. */
export function EngagementsManagePage() {
  const [tab, setTab] = useState<TabKey>('engagements');
  return (
    <Box>
      <PageHeader title="Casual & contract staff"
        subtitle="Temporary engagements, renewals, days worked and the monthly pay schedule." />
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab value="engagements" label="Engagements" />
        <Tab value="schedule" label="Days worked & pay" />
        <Tab value="reports" label="Reports" />
      </Tabs>
      {tab === 'engagements' && <EngagementsPanel />}
      {tab === 'schedule' && <SchedulePanel />}
      {tab === 'reports' && <ReportsPanel />}
    </Box>
  );
}

// ---- engagements ----

function EngagementsPanel() {
  const [state, setState] = useState<EngagementState | ''>('ACTIVE');
  const [items, setItems] = useState<Engagement[] | null>(null);
  const [options, setOptions] = useState<Options | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<Engagement | 'new' | null>(null);
  const [renewing, setRenewing] = useState<Engagement | null>(null);
  const [ending, setEnding] = useState<Engagement | null>(null);

  const load = useCallback(() => {
    setItems(null);
    httpClient.get<Engagement[]>('/api/engagements/manage', { params: state ? { state } : undefined })
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load engagements.')));
  }, [state]);
  useEffect(load, [load]);
  useEffect(() => {
    httpClient.get<Options>('/api/engagements/manage/options').then((r) => setOptions(r.data)).catch(() => setOptions(null));
  }, []);

  async function reopen(e: Engagement) {
    try {
      await httpClient.post(`/api/engagements/manage/${e.id}/reopen`);
      setNotice(`${e.staffName}'s engagement is open for a decision again.`);
      load();
    } catch (err) {
      setError(errorMessage(err, 'Could not undo the decision.'));
    }
  }

  const done = (message: string) => {
    setEditing(null);
    setRenewing(null);
    setEnding(null);
    setNotice(message);
    load();
  };

  return (
    <Stack spacing={2}>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      <Stack direction="row" spacing={2} alignItems="center">
        <TextField select size="small" label="Show" value={state} onChange={(e) => setState(e.target.value as EngagementState | '')} sx={{ minWidth: 180 }}>
          <MenuItem value="ACTIVE">Running</MenuItem>
          <MenuItem value="UPCOMING">Not started</MenuItem>
          <MenuItem value="EXPIRED">Ended</MenuItem>
          <MenuItem value="RENEWED">Renewed</MenuItem>
          <MenuItem value="">All</MenuItem>
        </TextField>
        <Box sx={{ flexGrow: 1 }} />
        <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing('new')} disabled={!options}>New engagement</Button>
      </Stack>
      <Card variant="outlined">
        {items == null ? <LoadingState /> : items.length === 0 ? (
          <EmptyState icon={<WorkHistoryIcon />} title="No engagements here"
            description="Record casual, fixed-term, visiting and consultant engagements for people on the staff register." />
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Person</TableCell>
                  <TableCell>Type and role</TableCell>
                  <TableCell>Dates</TableCell>
                  <TableCell>Pay and funding</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell align="right">Actions</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((e) => (
                  <TableRow key={e.id}>
                    <TableCell>
                      <Typography variant="body2">{e.staffName}</Typography>
                      <Typography variant="caption" color="text.secondary">{e.staffNumber}</Typography>
                    </TableCell>
                    <TableCell>
                      <Typography variant="body2">{TYPE_LABEL[e.type]}</Typography>
                      <Typography variant="caption" color="text.secondary">{e.roleTitle}, {e.orgUnitName}</Typography>
                    </TableCell>
                    <TableCell>
                      <Typography variant="body2">{formatDate(e.startDate)} to {formatDate(e.endDate)}</Typography>
                      <Typography variant="caption" color={e.daysLeft <= 30 && e.state === 'ACTIVE' ? 'warning.main' : 'text.secondary'}>{daysLeftText(e)}</Typography>
                    </TableCell>
                    <TableCell>
                      <Typography variant="body2">{payText(e)}</Typography>
                      <Typography variant="caption" color="text.secondary">{e.fundingSource}{e.costCentre ? ` (${e.costCentre})` : ''}</Typography>
                    </TableCell>
                    <TableCell>
                      <StateChip engagement={e} />
                      {e.headRecommendation && e.state === 'ACTIVE' && (
                        <Typography variant="caption" display="block" color="text.secondary">
                          Head advises {e.headRecommendation === 'RENEW' ? 'renewing' : 'not renewing'}{e.headComment ? `: ${e.headComment}` : ''}
                        </Typography>
                      )}
                      {e.accessDeactivated && <Typography variant="caption" display="block" color="text.secondary">Access disabled</Typography>}
                    </TableCell>
                    <TableCell align="right">
                      <Stack direction="row" spacing={1} justifyContent="flex-end">
                        {e.status === 'ACTIVE' && <Button size="small" onClick={() => setEditing(e)} disabled={!options}>Change</Button>}
                        {e.status !== 'RENEWED' && e.renewedById == null && (
                          <Button size="small" onClick={() => setRenewing(e)}>Renew</Button>
                        )}
                        {e.status === 'ACTIVE' && !e.letExpire && <Button size="small" color="warning" onClick={() => setEnding(e)}>Let expire</Button>}
                        {e.status === 'ACTIVE' && e.letExpire && <Button size="small" onClick={() => reopen(e)}>Undo let expire</Button>}
                      </Stack>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </Card>
      {editing && options && (
        <EngagementFormDialog options={options} editing={editing === 'new' ? null : editing} onClose={() => setEditing(null)}
          onSaved={(e) => done(editing === 'new' ? `Engagement for ${e.staffName} created.` : `${e.staffName}'s engagement updated.`)} />
      )}
      {renewing && (
        <RenewDialog engagement={renewing} onClose={() => setRenewing(null)}
          onSaved={(e) => done(`${e.staffName}'s engagement renewed to ${formatDate(e.endDate)}.`)} />
      )}
      {ending && (
        <NoteDialog title={`Let ${ending.staffName}'s engagement expire`}
          intro={`It will end on ${formatDate(ending.endDate)} with no more reminders. When it ends, ${ending.staffName}'s access to UniService is disabled unless another engagement follows.`}
          label="Note (optional)" confirm="Let it expire" onClose={() => setEnding(null)}
          onConfirm={async (note) => {
            await httpClient.post(`/api/engagements/manage/${ending.id}/let-expire`, { note: note || null });
            done(`${ending.staffName}'s engagement will end on ${formatDate(ending.endDate)}.`);
          }} />
      )}
    </Stack>
  );
}

// ---- days worked and pay schedule ----

function SchedulePanel() {
  const [period, setPeriod] = useState(monthOf(-1));
  const [schedule, setSchedule] = useState<Schedule | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    setSchedule(null);
    setError(null);
    httpClient.get<Schedule>('/api/engagements/manage/schedule', { params: { period } })
      .then((r) => setSchedule(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the pay schedule.')));
  }, [period]);
  useEffect(load, [load]);

  async function csv() {
    try {
      await downloadScheduleCsv(period);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the schedule.'));
    }
  }

  return (
    <Stack spacing={2}>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      <Stack direction="row" spacing={2} alignItems="center">
        <TextField type="month" size="small" label="Month" value={period} onChange={(e) => e.target.value && setPeriod(e.target.value)}
          InputLabelProps={{ shrink: true }} inputProps={{ max: monthOf(0) }} />
        <Box sx={{ flexGrow: 1 }} />
        <Button startIcon={<DownloadIcon />} onClick={csv}>Export CSV</Button>
      </Stack>
      {schedule && <Alert severity="info">{schedule.payrollNote}</Alert>}
      {schedule && schedule.missingEntries > 0 && (
        <Alert severity="warning">{schedule.missingEntries} engagement{schedule.missingEntries === 1 ? ' has' : 's have'} no days or sessions for {schedule.period} yet.</Alert>
      )}
      <Card variant="outlined">
        {schedule == null ? <LoadingState /> : schedule.rows.length === 0 ? (
          <EmptyState icon={<WorkHistoryIcon />} title={`No engagements ran in ${schedule.period}`} />
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Person</TableCell>
                  <TableCell>Unit</TableCell>
                  <TableCell>Rate</TableCell>
                  <TableCell>Days / sessions</TableCell>
                  <TableCell align="right">Amount</TableCell>
                  <TableCell>Funding</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {schedule.rows.map((r) => (
                  <ScheduleLine key={r.engagementId} row={r} period={schedule.period} onChanged={load} onError={setError} />
                ))}
                <TableRow>
                  <TableCell colSpan={4}><strong>Total</strong></TableCell>
                  <TableCell align="right"><strong>{naira(schedule.total)}</strong></TableCell>
                  <TableCell />
                </TableRow>
              </TableBody>
            </Table>
          </Box>
        )}
      </Card>
    </Stack>
  );
}

function ScheduleLine({ row, period, onChanged, onError }: { row: ScheduleRow; period: string; onChanged: () => void; onError: (m: string) => void }) {
  const counts = row.payBasis !== 'MONTHLY';
  const [units, setUnits] = useState(row.unitsSource === 'MISSING' ? '' : String(row.units));
  const [saving, setSaving] = useState(false);
  const changed = counts && units !== '' && Number(units) !== Number(row.units);

  async function save() {
    setSaving(true);
    try {
      await httpClient.put('/api/engagements/manage/work', { engagementId: row.engagementId, period, units: Number(units) });
      onChanged();
    } catch (e) {
      onError(errorMessage(e, 'Could not save the days worked.'));
    } finally {
      setSaving(false);
    }
  }

  async function clear() {
    try {
      await httpClient.delete(`/api/engagements/manage/work/${row.engagementId}/${period}`);
      onChanged();
    } catch (e) {
      onError(errorMessage(e, 'Could not clear the entry.'));
    }
  }

  return (
    <TableRow>
      <TableCell>
        <Typography variant="body2">{row.staffName}</Typography>
        <Typography variant="caption" color="text.secondary">{row.staffNumber} · {row.roleTitle}</Typography>
        {row.note && <Typography variant="caption" display="block" color="warning.main">{row.note}</Typography>}
      </TableCell>
      <TableCell>{row.orgUnitName}</TableCell>
      <TableCell>{payText(row)}</TableCell>
      <TableCell>
        {counts ? (
          <Stack direction="row" spacing={1} alignItems="center">
            <TextField size="small" type="number" value={units} onChange={(e) => setUnits(e.target.value)} sx={{ width: 90 }}
              inputProps={{ min: 0, step: '0.5', 'aria-label': `Days or sessions for ${row.staffName}` }} />
            {changed && <Button size="small" onClick={save} disabled={saving}>Save</Button>}
            {row.unitsSource === 'ENTERED' && row.payBasis === 'DAILY' && !changed && <Button size="small" onClick={clear}>Use attendance</Button>}
          </Stack>
        ) : <Typography variant="body2">{row.units} days</Typography>}
        <Typography variant="caption" color={row.unitsSource === 'MISSING' ? 'warning.main' : 'text.secondary'}>{SOURCE_LABEL[row.unitsSource]}</Typography>
      </TableCell>
      <TableCell align="right">{naira(row.amount)}</TableCell>
      <TableCell>
        <Typography variant="body2">{row.fundingSource}</Typography>
        {row.costCentre && <Typography variant="caption" color="text.secondary">{row.costCentre}</Typography>}
      </TableCell>
    </TableRow>
  );
}

// ---- reports ----

function ReportsPanel() {
  const [period, setPeriod] = useState(monthOf(0));
  const [report, setReport] = useState<Report | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setReport(null);
    httpClient.get<Report>('/api/engagements/manage/reports', { params: { period } })
      .then((r) => setReport(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the reports.')));
  }, [period]);

  if (error) return <Alert severity="error">{error}</Alert>;
  if (!report) return <LoadingState variant="cards" />;
  return (
    <Stack spacing={2}>
      <Card variant="outlined">
        <CardContent>
          <Typography variant="h6">Running engagements by unit and type</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>{report.activeTotal} running on {formatDate(report.asOf)}</Typography>
          {report.activeByUnitAndType.length === 0 ? <Typography variant="body2">None.</Typography> : (
            <Table size="small">
              <TableHead><TableRow><TableCell>Unit</TableCell><TableCell>Type</TableCell><TableCell align="right">Engagements</TableCell></TableRow></TableHead>
              <TableBody>
                {report.activeByUnitAndType.map((c) => (
                  <TableRow key={c.unitName + c.type}><TableCell>{c.unitName}</TableCell><TableCell>{TYPE_LABEL[c.type]}</TableCell><TableCell align="right">{c.count}</TableCell></TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </CardContent>
      </Card>
      <Card variant="outlined">
        <CardContent>
          <Typography variant="h6">Ending in the next {report.expiringWindowDays} days</Typography>
          {report.expiring.length === 0 ? <Typography variant="body2">None.</Typography> : (
            <Table size="small">
              <TableHead><TableRow><TableCell>Person</TableCell><TableCell>Unit</TableCell><TableCell>Type</TableCell><TableCell>Ends</TableCell><TableCell>Decision</TableCell></TableRow></TableHead>
              <TableBody>
                {report.expiring.map((e) => (
                  <TableRow key={e.id}>
                    <TableCell>{e.staffName}</TableCell>
                    <TableCell>{e.orgUnitName}</TableCell>
                    <TableCell>{TYPE_LABEL[e.type]}</TableCell>
                    <TableCell>{formatDate(e.endDate)} ({daysLeftText(e)})</TableCell>
                    <TableCell>{e.letExpire ? 'Not renewing' : e.headRecommendation ? `Head advises ${e.headRecommendation === 'RENEW' ? 'renewing' : 'not renewing'}` : 'Not decided'}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </CardContent>
      </Card>
      <Card variant="outlined">
        <CardContent>
          <Stack direction="row" spacing={2} alignItems="center" sx={{ mb: 1 }}>
            <Typography variant="h6" sx={{ flexGrow: 1 }}>Cost for the month</Typography>
            <TextField type="month" size="small" label="Month" value={period} onChange={(e) => e.target.value && setPeriod(e.target.value)} InputLabelProps={{ shrink: true }} />
          </Stack>
          <Typography variant="body2" sx={{ mb: 1 }}>Total for {report.costPeriod}: <strong>{naira(report.costTotal)}</strong></Typography>
          <Stack direction={{ xs: 'column', md: 'row' }} spacing={2}>
            <CostTable title="By unit" rows={report.costByUnit} />
            <CostTable title="By funding source" rows={report.costByFunding} />
          </Stack>
        </CardContent>
      </Card>
    </Stack>
  );
}

function CostTable({ title, rows }: { title: string; rows: CostRow[] }) {
  return (
    <Box sx={{ flex: 1 }}>
      <Typography variant="subtitle2">{title}</Typography>
      <Table size="small">
        <TableBody>
          {rows.length === 0 && <TableRow><TableCell>None.</TableCell></TableRow>}
          {rows.map((r) => (
            <TableRow key={r.label}><TableCell>{r.label}</TableCell><TableCell align="right">{r.engagements}</TableCell><TableCell align="right">{naira(r.amount)}</TableCell></TableRow>
          ))}
        </TableBody>
      </Table>
    </Box>
  );
}
