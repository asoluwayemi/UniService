import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Card, CardContent, Chip, MenuItem, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs,
  TextField, Tooltip, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  ATTENDANCE_COLOR, ATTENDANCE_LABEL, dayLabel, datesBetween, errorMessage, minutesLabel, shiftTimes, time,
  type AssignResult, type RosterDetail, type RosterSummary, type Shift, type ShiftAttendance, type StaffOption,
} from './types';

/** Finds serving staff from other units by name or staff number, to borrow onto the roster. */
function BorrowStaff({ rosterId, onPick }: { rosterId: number; onPick: (p: StaffOption) => void }) {
  const [input, setInput] = useState('');
  const [options, setOptions] = useState<StaffOption[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    const term = input.trim();
    if (term.length < 2) {
      setOptions([]);
      return;
    }
    let live = true;
    setLoading(true);
    const timer = setTimeout(() => {
      httpClient.get<StaffOption[]>(`/api/rosters/manage/rosters/${rosterId}/staff-search`, { params: { q: term } })
        .then((r) => { if (live) setOptions(r.data); })
        .catch(() => { if (live) setOptions([]); })
        .finally(() => { if (live) setLoading(false); });
    }, 300);
    return () => { live = false; clearTimeout(timer); };
  }, [input, rosterId]);

  return (
    <Autocomplete
      size="small" sx={{ minWidth: 320 }} options={options} loading={loading} value={null} inputValue={input}
      filterOptions={(x) => x} getOptionLabel={(o) => o.name} isOptionEqualToValue={(a, b) => a.id === b.id}
      noOptionsText={input.trim().length < 2 ? 'Type at least two letters' : 'No serving staff found'}
      onInputChange={(_, v, reason) => { if (reason !== 'reset') setInput(v); }}
      onChange={(_, v) => { if (v) { onPick(v); setInput(''); setOptions([]); } }}
      renderOption={(props, o) => (
        <li {...props} key={o.id}>
          <span>{o.name} <Typography component="span" variant="caption" color="text.secondary">{o.staffNumber}{o.unitName ? ` · ${o.unitName}` : ''}</Typography></span>
        </li>
      )}
      renderInput={(params) => <TextField {...params} label="Borrow staff from another unit" placeholder="Name or staff number" />}
    />
  );
}

/** One roster as a grid: a row per staff member, a column per day, the shifts in the cells with their clashes. */
export function RosterEditor({ rosterId, others, onBack }: { rosterId: number; others: RosterSummary[]; onBack: () => void }) {
  const confirm = useConfirm();
  const [detail, setDetail] = useState<RosterDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [skipped, setSkipped] = useState<string[]>([]);
  const [tab, setTab] = useState(0);
  const [attendance, setAttendance] = useState<ShiftAttendance[] | null>(null);
  const [copySource, setCopySource] = useState('');
  // Staff borrowed from other units: shown as rows until they have a shift, after which the roster lists them itself.
  const [borrowed, setBorrowed] = useState<StaffOption[]>([]);

  const load = useCallback(() => {
    httpClient.get<RosterDetail>(`/api/rosters/manage/rosters/${rosterId}`).then((r) => setDetail(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the roster.')));
  }, [rosterId]);
  useEffect(() => { load(); }, [load]);

  useEffect(() => {
    if (tab !== 1) return;
    httpClient.get<ShiftAttendance[]>(`/api/rosters/manage/rosters/${rosterId}/attendance`).then((r) => setAttendance(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load attendance.')));
  }, [tab, rosterId]);

  if (!detail) return error ? <Alert severity="error">{error}</Alert> : <LoadingState rows={6} />;

  const { roster, shiftTypes, shifts } = detail;
  const staff = [...detail.staff, ...borrowed.filter((b) => !detail.staff.some((p) => p.id === b.id))];
  const days = datesBetween(roster.periodStart, roster.periodEnd);
  const active = shiftTypes.filter((t) => t.active);
  const cell = (staffId: number, day: string) => shifts.filter((s) => s.staffProfileId === staffId && s.shiftDate === day);
  const clashes = shifts.filter((s) => s.warnings.length > 0).length;
  const copyable = others.filter((r) => r.id !== roster.id && r.shifts > 0);

  function report(r: AssignResult, what: string) {
    setSkipped(r.skipped);
    const warned = r.added.filter((s) => s.warnings.length > 0).length;
    setNotice(`${what}: ${r.added.length} shift${r.added.length === 1 ? '' : 's'} added${warned ? `, ${warned} with clashes` : ''}.`);
    load();
  }

  async function add(staffId: number, day: string, typeId: number) {
    try {
      const r = await httpClient.post<AssignResult>(`/api/rosters/manage/rosters/${roster.id}/shifts`, { entries: [{ staffProfileId: staffId, shiftTypeId: typeId, date: day }] });
      if (r.data.skipped.length) setSkipped(r.data.skipped);
      else setSkipped([]);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not add the shift.'));
    }
  }

  /** Puts the shift type on every day of the roster for one person (skipping days they already work it). */
  async function fillRow(staffId: number, typeId: number) {
    try {
      const r = await httpClient.post<AssignResult>(`/api/rosters/manage/rosters/${roster.id}/shifts`, {
        entries: days.map((d) => ({ staffProfileId: staffId, shiftTypeId: typeId, date: d })),
      });
      report(r.data, 'Filled the row');
    } catch (e) {
      setError(errorMessage(e, 'Could not fill the row.'));
    }
  }

  async function remove(s: Shift) {
    if (roster.status === 'PUBLISHED') {
      const ok = await confirm({ title: 'Remove this shift?', message: `${s.staffName} will be told they are off the ${s.shiftName} shift on ${dayLabel(s.shiftDate)}.`, confirmText: 'Remove', tone: 'danger' });
      if (!ok) return;
    }
    try {
      await httpClient.delete(`/api/rosters/manage/rosters/${roster.id}/shifts/${s.id}`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the shift.'));
    }
  }

  async function copy() {
    try {
      const r = await httpClient.post<AssignResult>(`/api/rosters/manage/rosters/${roster.id}/copy-from/${copySource}`);
      setCopySource('');
      report(r.data, 'Copied');
    } catch (e) {
      setError(errorMessage(e, 'Could not copy the roster.'));
    }
  }

  async function publish() {
    const ok = await confirm({
      title: 'Publish this roster?',
      message: `Everyone on it will be told their shifts.${clashes ? ` ${clashes} shift${clashes === 1 ? ' has' : 's have'} clashes.` : ''}`,
      confirmText: 'Publish',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/rosters/manage/rosters/${roster.id}/publish`);
      setNotice('Roster published. Staff have been told their shifts.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not publish the roster.'));
    }
  }

  async function deleteRoster() {
    const ok = await confirm({ title: 'Delete this draft roster?', message: 'Its shifts will be deleted too.', confirmText: 'Delete', tone: 'danger' });
    if (!ok) return;
    try {
      await httpClient.delete(`/api/rosters/manage/rosters/${roster.id}`);
      onBack();
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the roster.'));
    }
  }

  return (
    <Stack spacing={2}>
      <PageHeader
        title={roster.title}
        subtitle={`${roster.unitName} · ${dayLabel(roster.periodStart)} – ${dayLabel(roster.periodEnd)} · at least ${detail.minRestHours}h rest between shifts`}
        actions={
          <Stack direction="row" spacing={1}>
            <Button onClick={onBack}>Back</Button>
            {roster.status === 'DRAFT' && <Button color="error" onClick={deleteRoster}>Delete</Button>}
            {roster.status === 'DRAFT' && <Button variant="contained" onClick={publish} disabled={shifts.length === 0}>Publish</Button>}
          </Stack>
        }
        mb={0}
      />
      <Stack direction="row" spacing={1} alignItems="center">
        <Chip label={roster.status === 'PUBLISHED' ? 'Published' : 'Draft'} color={roster.status === 'PUBLISHED' ? 'success' : 'default'} />
        <Typography variant="body2">{shifts.length} shifts</Typography>
        {clashes > 0 && <Chip size="small" color="warning" label={`${clashes} with clashes`} />}
      </Stack>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      {skipped.length > 0 && (
        <Alert severity="info" onClose={() => setSkipped([])}>
          Not added: {skipped.slice(0, 5).join('; ')}{skipped.length > 5 ? ` and ${skipped.length - 5} more` : ''}
        </Alert>
      )}

      <Tabs value={tab} onChange={(_, v) => setTab(v)}>
        <Tab label="Roster" />
        <Tab label="Rostered vs clocked" />
      </Tabs>

      {tab === 0 && (
        <Card><CardContent>
          {copyable.length > 0 && (
            <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 2 }}>
              <TextField select size="small" label="Copy shifts from" value={copySource} onChange={(e) => setCopySource(e.target.value)} sx={{ minWidth: 260 }}>
                {copyable.map((r) => <MenuItem key={r.id} value={String(r.id)}>{r.title}</MenuItem>)}
              </TextField>
              <Button onClick={copy} disabled={!copySource}>Copy</Button>
              <Typography variant="caption" color="text.secondary">Moved by the gap between start dates, so weekdays stay the same.</Typography>
            </Stack>
          )}
          <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 2 }}>
            <BorrowStaff rosterId={roster.id} onPick={(p) => {
              if (!staff.some((s) => s.id === p.id)) setBorrowed((list) => [...list, p]);
            }} />
            <Typography variant="caption" color="text.secondary">They stay on the roster once they have a shift on it.</Typography>
          </Stack>
          {staff.length === 0 && <EmptyState title="No staff in this unit." description="Borrow staff from another unit to start." bare />}
          {staff.length > 0 && (
            <Box sx={{ overflowX: 'auto' }}>
              <Table size="small" sx={{ '& td, & th': { px: 0.75, whiteSpace: 'nowrap' } }}>
                <TableHead>
                  <TableRow>
                    <TableCell>Staff</TableCell>
                    {days.map((d) => <TableCell key={d} align="center">{dayLabel(d)}</TableCell>)}
                  </TableRow>
                </TableHead>
                <TableBody>
                  {staff.map((p) => (
                    <TableRow key={p.id}>
                      <TableCell>
                        <Typography variant="body2">{p.name}</Typography>
                        {p.unitName && p.unitName !== roster.unitName && (
                          <Typography variant="caption" color="text.secondary" display="block">From {p.unitName}</Typography>
                        )}
                        <TextField select size="small" variant="standard" value="" label="Every day" sx={{ minWidth: 90 }}
                          onChange={(e) => fillRow(p.id, Number(e.target.value))} slotProps={{ htmlInput: { 'aria-label': `Fill ${p.name}'s row` } }}>
                          {active.map((t) => <MenuItem key={t.id} value={t.id}>{t.code} · {t.name}</MenuItem>)}
                        </TextField>
                      </TableCell>
                      {days.map((d) => (
                        <TableCell key={d} align="center">
                          <Stack spacing={0.5} alignItems="center">
                            {cell(p.id, d).map((s) => (
                              <Tooltip key={s.id} title={[`${s.shiftName} ${shiftTimes(s)}`, ...s.warnings].join(' · ')}>
                                <Chip size="small" label={s.shiftCode} color={s.warnings.length ? 'warning' : 'primary'} variant={s.warnings.length ? 'filled' : 'outlined'}
                                  onDelete={() => remove(s)} aria-label={`${p.name} ${s.shiftName} ${d}${s.warnings.length ? ' (clash)' : ''}`} />
                              </Tooltip>
                            ))}
                            <TextField select size="small" variant="standard" value="" sx={{ minWidth: 40 }}
                              onChange={(e) => add(p.id, d, Number(e.target.value))} slotProps={{ htmlInput: { 'aria-label': `Add shift for ${p.name} on ${d}` } }}>
                              {active.map((t) => <MenuItem key={t.id} value={t.id}>{t.code} · {t.name}</MenuItem>)}
                            </TextField>
                          </Stack>
                        </TableCell>
                      ))}
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Box>
          )}
        </CardContent></Card>
      )}

      {tab === 1 && (
        <Card><CardContent>
          {!attendance && <LoadingState rows={4} />}
          {attendance && attendance.length === 0 && <EmptyState title="No shifts on this roster yet." bare />}
          {attendance && attendance.length > 0 && (
            <Table size="small">
              <TableHead><TableRow><TableCell>Day</TableCell><TableCell>Staff</TableCell><TableCell>Rostered</TableCell><TableCell>Clocked</TableCell><TableCell>Status</TableCell><TableCell>After shift</TableCell></TableRow></TableHead>
              <TableBody>
                {attendance.map((a) => (
                  <TableRow key={a.shiftId}>
                    <TableCell>{dayLabel(a.shiftDate)}</TableCell>
                    <TableCell>{a.staffName}</TableCell>
                    <TableCell>{a.shiftName} {shiftTimes(a)}</TableCell>
                    <TableCell>{a.clockIn ? `${time(a.clockIn)}–${time(a.clockOut) || '?'}` : '—'}</TableCell>
                    <TableCell>
                      <Chip size="small" label={ATTENDANCE_LABEL[a.status]} color={ATTENDANCE_COLOR[a.status]} />
                      {a.status === 'LATE' && <Typography variant="caption" sx={{ ml: 1 }}>{minutesLabel(a.lateMinutes)}</Typography>}
                      {a.earlyLeaveMinutes > 0 && <Typography variant="caption" sx={{ ml: 1 }}>left {minutesLabel(a.earlyLeaveMinutes)} early</Typography>}
                    </TableCell>
                    <TableCell>{a.extraMinutes > 0 ? minutesLabel(a.extraMinutes) : '—'}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </CardContent></Card>
      )}
    </Stack>
  );
}
