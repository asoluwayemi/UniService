import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  FormGroup, MenuItem, Paper, Stack, Switch, Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs,
  TextField, Typography,
} from '@mui/material';
import GroupsIcon from '@mui/icons-material/GroupsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  CATEGORY_LABEL, downloadRemittanceCsv, duesFor, errorMessage, formatDate, formatMoney, formatPeriod, thisMonth, today,
  type CalcMode, type Remittance, type StaffCategory, type StaffOption, type StaffUnion, type UnionInput, type UnionMembership,
} from './types';

type TabKey = 'members' | 'remittance' | 'unions';

/** HR/payroll desk for union check-off: members, the monthly remittance per union, and the unions with their dues rates. */
export function UnionsPage() {
  const [tab, setTab] = useState<TabKey>('members');
  const [unions, setUnions] = useState<StaffUnion[] | null>(null);
  const [members, setMembers] = useState<UnionMembership[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [enrolling, setEnrolling] = useState(false);
  const [exiting, setExiting] = useState<UnionMembership | null>(null);
  const [editing, setEditing] = useState<StaffUnion | 'new' | null>(null);
  const [rateFor, setRateFor] = useState<StaffUnion | null>(null);
  const [showPast, setShowPast] = useState(false);
  const [filter, setFilter] = useState<number | ''>('');

  const load = useCallback(() => {
    Promise.all([
      httpClient.get<StaffUnion[]>('/api/unions'),
      httpClient.get<UnionMembership[]>('/api/unions/members'),
    ]).then(([u, m]) => {
      setUnions(u.data);
      setMembers(m.data);
    }).catch((e) => setError(errorMessage(e, 'Could not load the union records.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function done(message: string) {
    setEnrolling(false);
    setExiting(null);
    setEditing(null);
    setRateFor(null);
    setError(null);
    setNotice(message);
    load();
  }

  async function removeRate(id: number) {
    try {
      await httpClient.delete(`/api/unions/rates/${id}`);
      done('Rate removed.');
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the rate.'));
    }
  }

  const current = members?.filter((m) => m.current) ?? [];
  const flagged = current.filter((m) => m.manualDeductionWarning);
  const shown = (showPast ? members ?? [] : current).filter((m) => filter === '' || m.unionId === filter);

  return (
    <Box>
      <PageHeader title="Union dues" subtitle="Union membership, dues deducted through payroll (check-off) and monthly remittance" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {unions === null && !error && <LoadingState />}

      {unions && (
        <>
          <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
            <Tab value="members" label={`Members (${current.length})${flagged.length ? ` · ${flagged.length} flagged` : ''}`} />
            <Tab value="remittance" label="Remittance" />
            <Tab value="unions" label={`Unions (${unions.length})`} />
          </Tabs>

          {tab === 'members' && (
            <>
              {flagged.length > 0 && (
                <Alert severity="warning" sx={{ mb: 2 }}>
                  {flagged.length === 1 ? '1 member has' : `${flagged.length} members have`} union dues taken by a hand-entered deduction,
                  so automatic dues are not deducted for them. They are marked below.
                </Alert>
              )}
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }} alignItems={{ sm: 'center' }}>
                <Button variant="contained" onClick={() => setEnrolling(true)}>Add a member</Button>
                <TextField select size="small" label="Union" value={filter} sx={{ minWidth: 160 }}
                  onChange={(e) => setFilter(e.target.value === '' ? '' : Number(e.target.value))}>
                  <MenuItem value="">All unions</MenuItem>
                  {unions.map((u) => <MenuItem key={u.id} value={u.id}>{u.code}</MenuItem>)}
                </TextField>
                <FormControlLabel control={<Switch checked={showPast} onChange={(e) => setShowPast(e.target.checked)} />} label="Show past members" />
              </Stack>
              {shown.length === 0 ? (
                <EmptyState bare icon={<GroupsIcon />} title="No members yet" description="Staff can join from My union, or add them here." />
              ) : (
                <TableContainer component={Paper} variant="outlined">
                  <Table size="small" aria-label="Union members">
                    <TableHead>
                      <TableRow>
                        <TableCell>Staff</TableCell>
                        <TableCell>Union</TableCell>
                        <TableCell>Joined</TableCell>
                        <TableCell>Left</TableCell>
                        <TableCell align="right">Monthly dues</TableCell>
                        <TableCell />
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {shown.map((m) => (
                        <TableRow key={m.id}>
                          <TableCell>
                            {m.staffName}<Typography variant="caption" display="block" color="text.secondary">{m.staffNumber}</Typography>
                            {m.manualDeductionWarning && <Alert severity="warning" sx={{ mt: 0.5, py: 0 }}>{m.manualDeductionWarning}</Alert>}
                          </TableCell>
                          <TableCell>{m.unionCode}</TableCell>
                          <TableCell>{formatDate(m.joinDate)}</TableCell>
                          <TableCell>{m.exitDate ? `${formatDate(m.exitDate)}${m.exitReason ? ` (${m.exitReason})` : ''}` : ''}</TableCell>
                          <TableCell align="right">{m.monthlyDues !== null ? formatMoney(m.monthlyDues) : m.rateDescription}</TableCell>
                          <TableCell align="right">
                            {m.current && <Button size="small" color="error" onClick={() => setExiting(m)}>End membership</Button>}
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TableContainer>
              )}
            </>
          )}

          {tab === 'remittance' && <RemittanceTab unions={unions} onError={setError} />}

          {tab === 'unions' && (
            <>
              <Button variant="contained" sx={{ mb: 2 }} onClick={() => setEditing('new')}>Add a union</Button>
              <Stack spacing={2}>
                {unions.map((u) => (
                  <Paper key={u.id} variant="outlined" sx={{ p: 2 }}>
                    <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={1}>
                      <Box>
                        <Typography variant="h6" component="h2">{u.code} · {u.name}</Typography>
                        <Stack direction="row" spacing={1} sx={{ my: 0.5 }} flexWrap="wrap">
                          {u.categories.map((c) => <Chip key={c} size="small" label={CATEGORY_LABEL[c]} />)}
                          {!u.active && <Chip size="small" color="warning" label="Not taking members" />}
                          <Chip size="small" variant="outlined" label={`${u.members} members`} />
                        </Stack>
                        <Typography variant="body2">Current dues: {u.currentRate ? u.currentRate.description : 'no rate yet'}</Typography>
                        {u.remittanceDetails && <Typography variant="body2" color="text.secondary">Pay to: {u.remittanceDetails}</Typography>}
                      </Box>
                      <Stack direction="row" spacing={1} alignItems="flex-start">
                        <Button size="small" onClick={() => setEditing(u)}>Edit</Button>
                        <Button size="small" variant="outlined" onClick={() => setRateFor(u)}>Change rate</Button>
                      </Stack>
                    </Stack>
                    {u.rates.length > 0 && (
                      <Table size="small" sx={{ mt: 1 }} aria-label={`${u.code} rate history`}>
                        <TableHead>
                          <TableRow>
                            <TableCell>From</TableCell>
                            <TableCell>Rate</TableCell>
                            <TableCell>Note</TableCell>
                            <TableCell />
                          </TableRow>
                        </TableHead>
                        <TableBody>
                          {u.rates.map((r) => (
                            <TableRow key={r.id}>
                              <TableCell>{formatPeriod(r.effectiveFrom)}</TableCell>
                              <TableCell>{r.description}</TableCell>
                              <TableCell>{r.note}</TableCell>
                              <TableCell align="right">
                                {r.removable && <Button size="small" color="error" onClick={() => removeRate(r.id)}>Remove</Button>}
                              </TableCell>
                            </TableRow>
                          ))}
                        </TableBody>
                      </Table>
                    )}
                  </Paper>
                ))}
              </Stack>
            </>
          )}
        </>
      )}

      {enrolling && unions && <EnrolDialog unions={unions} onClose={() => setEnrolling(false)} onDone={done} />}
      {exiting && <ExitDialog membership={exiting} onClose={() => setExiting(null)} onDone={done} />}
      {editing && <UnionDialog union={editing === 'new' ? null : editing} onClose={() => setEditing(null)} onDone={done} />}
      {rateFor && <RateDialog union={rateFor} onClose={() => setRateFor(null)} onDone={done} />}
    </Box>
  );
}

function RemittanceTab({ unions, onError }: { unions: StaffUnion[]; onError: (m: string) => void }) {
  const [period, setPeriod] = useState(thisMonth());
  const [unionId, setUnionId] = useState<number | ''>('');
  const [data, setData] = useState<Remittance | null>(null);

  useEffect(() => {
    if (!/^\d{4}-\d{2}$/.test(period)) return;
    const params: Record<string, string | number> = { period };
    if (unionId !== '') params.unionId = unionId;
    httpClient.get<Remittance>('/api/unions/remittance', { params })
      .then((r) => setData(r.data))
      .catch((e) => onError(errorMessage(e, 'Could not load the remittance.')));
  }, [period, unionId, onError]);

  async function download() {
    try {
      await downloadRemittanceCsv(period, unionId);
    } catch (e) {
      onError(errorMessage(e, 'Could not download the CSV.'));
    }
  }

  return (
    <Box>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }} alignItems={{ sm: 'center' }}>
        <TextField type="month" size="small" label="Month" value={period} onChange={(e) => setPeriod(e.target.value)}
          slotProps={{ inputLabel: { shrink: true } }} />
        <TextField select size="small" label="Union" value={unionId} sx={{ minWidth: 160 }}
          onChange={(e) => setUnionId(e.target.value === '' ? '' : Number(e.target.value))}>
          <MenuItem value="">All unions</MenuItem>
          {unions.map((u) => <MenuItem key={u.id} value={u.id}>{u.code}</MenuItem>)}
        </TextField>
        <Button variant="outlined" onClick={download} disabled={!data || data.unions.length === 0}>Export CSV</Button>
      </Stack>
      {data && data.status === 'DRAFT' && (
        <Alert severity="info" sx={{ mb: 2 }}>Payroll for {formatPeriod(data.period)} is still a draft. These are the dues it would deduct; they are final once the run is finalized.</Alert>
      )}
      {data && data.status === 'NONE' && (
        <Alert severity="info" sx={{ mb: 2 }}>No payroll has been run for {formatPeriod(data.period)} yet.</Alert>
      )}
      {data && data.unions.length === 0 && data.status === 'FINALIZED' && <EmptyState bare title="No dues were deducted this month" />}
      {data && data.unions.map((u) => (
        <Paper key={u.unionId} variant="outlined" sx={{ p: 2, mb: 2 }}>
          <Typography variant="h6" component="h2">{u.code} · {u.name}</Typography>
          {u.remittanceDetails && <Typography variant="body2" color="text.secondary">Pay to: {u.remittanceDetails}</Typography>}
          <Table size="small" aria-label={`${u.code} remittance`} sx={{ mt: 1 }}>
            <TableHead>
              <TableRow>
                <TableCell>Staff number</TableCell>
                <TableCell>Name</TableCell>
                <TableCell>Rate</TableCell>
                <TableCell align="right">Dues</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {u.rows.map((r) => (
                <TableRow key={r.staffNumber}>
                  <TableCell>{r.staffNumber}</TableCell>
                  <TableCell>{r.staffName}</TableCell>
                  <TableCell>{r.rateDescription}</TableCell>
                  <TableCell align="right">{formatMoney(r.amount)}</TableCell>
                </TableRow>
              ))}
              <TableRow>
                <TableCell colSpan={3}><strong>{u.members} members</strong></TableCell>
                <TableCell align="right"><strong>{formatMoney(u.total)}</strong></TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </Paper>
      ))}
      {data && data.unions.length > 1 && (
        <Typography align="right"><strong>All unions: {data.members} members, {formatMoney(data.total)}</strong></Typography>
      )}
    </Box>
  );
}

function EnrolDialog({ unions, onClose, onDone }: { unions: StaffUnion[]; onClose: () => void; onDone: (m: string) => void }) {
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [who, setWho] = useState<StaffOption | null>(null);
  const [unionId, setUnionId] = useState<number | ''>('');
  const [joinDate, setJoinDate] = useState(today());
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<StaffOption[]>('/api/unions/staff').then((r) => setStaff(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load staff.')));
  }, []);

  const open = unions.filter((u) => u.active && (!who?.category || u.categories.includes(who.category)));

  async function submit() {
    try {
      await httpClient.post('/api/unions/members', { staffProfileId: who!.staffProfileId, unionId, joinDate, note: note.trim() || null });
      onDone(`${who!.name} added.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not add the member.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Add a union member</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <Autocomplete options={staff} value={who} onChange={(_, v) => { setWho(v); setUnionId(''); }}
          getOptionLabel={(o) => `${o.name} (${o.staffNumber})`}
          isOptionEqualToValue={(a, b) => a.staffProfileId === b.staffProfileId}
          renderInput={(p) => <TextField {...p} label="Staff member" margin="normal" />} />
        {who?.currentUnion && <Alert severity="info">{who.name} is already a member of {who.currentUnion}. End that membership first.</Alert>}
        <TextField select fullWidth margin="normal" label="Union" value={unionId}
          onChange={(e) => setUnionId(Number(e.target.value))} disabled={!who}
          helperText={who?.category ? `Unions for ${CATEGORY_LABEL[who.category].toLowerCase()} staff` : undefined}>
          {open.map((u) => <MenuItem key={u.id} value={u.id}>{u.code} · {u.name}</MenuItem>)}
        </TextField>
        <TextField type="date" fullWidth margin="normal" label="Join date" value={joinDate} onChange={(e) => setJoinDate(e.target.value)}
          slotProps={{ inputLabel: { shrink: true } }} />
        <TextField fullWidth margin="normal" label="Note (optional)" value={note} onChange={(e) => setNote(e.target.value)}
          slotProps={{ htmlInput: { maxLength: 255 } }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={!who || unionId === '' || !joinDate || !!who.currentUnion}>Add</Button>
      </DialogActions>
    </Dialog>
  );
}

function ExitDialog({ membership, onClose, onDone }: { membership: UnionMembership; onClose: () => void; onDone: (m: string) => void }) {
  const [exitDate, setExitDate] = useState(today());
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    try {
      await httpClient.post(`/api/unions/members/${membership.id}/exit`, { exitDate, reason: reason.trim() || null });
      onDone(`${membership.staffName}'s ${membership.unionCode} membership ends on ${formatDate(exitDate)}.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not end the membership.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>End {membership.staffName}'s {membership.unionCode} membership</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <Typography variant="body2" color="text.secondary">
          Dues are deducted for each month the staff member is a member on its last day.
        </Typography>
        <TextField type="date" fullWidth margin="normal" label="Last day of membership" value={exitDate}
          onChange={(e) => setExitDate(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField fullWidth margin="normal" label="Reason (optional)" value={reason} onChange={(e) => setReason(e.target.value)}
          slotProps={{ htmlInput: { maxLength: 255 } }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" color="error" onClick={submit} disabled={!exitDate}>End membership</Button>
      </DialogActions>
    </Dialog>
  );
}

function UnionDialog({ union, onClose, onDone }: { union: StaffUnion | null; onClose: () => void; onDone: (m: string) => void }) {
  const [form, setForm] = useState<UnionInput>({
    code: union?.code ?? '', name: union?.name ?? '', categories: union?.categories ?? [],
    remittanceDetails: union?.remittanceDetails ?? '', active: union?.active ?? true,
  });
  const [error, setError] = useState<string | null>(null);

  function toggle(c: StaffCategory) {
    setForm((f) => ({ ...f, categories: f.categories.includes(c) ? f.categories.filter((x) => x !== c) : [...f.categories, c] }));
  }

  async function submit() {
    try {
      if (union) await httpClient.put(`/api/unions/${union.id}`, form);
      else await httpClient.post('/api/unions', form);
      onDone(union ? 'Union updated.' : 'Union added. Set its dues rate next.');
    } catch (e) {
      setError(errorMessage(e, 'Could not save the union.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{union ? `Edit ${union.code}` : 'Add a union'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <TextField fullWidth margin="normal" label="Short name (code)" value={form.code}
          onChange={(e) => setForm({ ...form, code: e.target.value })} slotProps={{ htmlInput: { maxLength: 20 } }} />
        <TextField fullWidth margin="normal" label="Full name" value={form.name}
          onChange={(e) => setForm({ ...form, name: e.target.value })} slotProps={{ htmlInput: { maxLength: 150 } }} />
        <Typography variant="subtitle2" sx={{ mt: 1 }}>Staff who may join</Typography>
        <FormGroup row>
          {(Object.keys(CATEGORY_LABEL) as StaffCategory[]).map((c) => (
            <FormControlLabel key={c} label={CATEGORY_LABEL[c]}
              control={<Checkbox checked={form.categories.includes(c)} onChange={() => toggle(c)} />} />
          ))}
        </FormGroup>
        <TextField fullWidth margin="normal" label="Where dues are paid (bank and account)" value={form.remittanceDetails}
          onChange={(e) => setForm({ ...form, remittanceDetails: e.target.value })} slotProps={{ htmlInput: { maxLength: 255 } }} />
        <FormControlLabel control={<Switch checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />}
          label="Taking members and deducting dues" />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={!form.code.trim() || !form.name.trim() || form.categories.length === 0}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}

function RateDialog({ union, onClose, onDone }: { union: StaffUnion; onClose: () => void; onDone: (m: string) => void }) {
  const [calcMode, setCalcMode] = useState<CalcMode>(union.currentRate?.calcMode ?? 'PERCENT_OF_BASIC');
  const [rate, setRate] = useState('');
  const [effectiveFrom, setEffectiveFrom] = useState(thisMonth());
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const value = Number(rate);
  const example = value > 0 ? duesFor(calcMode, value, 250000) : null;

  async function submit() {
    try {
      await httpClient.post(`/api/unions/${union.id}/rates`, { calcMode, rate: value, effectiveFrom, note: note.trim() || null });
      onDone(`${union.code} dues change from ${formatPeriod(effectiveFrom)}.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the rate.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Change {union.code} dues</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <Typography variant="body2" color="text.secondary">
          The new rate applies from the month you choose. Earlier months keep the rate they were paid at.
        </Typography>
        <TextField select fullWidth margin="normal" label="Dues are" value={calcMode} onChange={(e) => setCalcMode(e.target.value as CalcMode)}>
          <MenuItem value="PERCENT_OF_BASIC">A percentage of basic salary</MenuItem>
          <MenuItem value="FIXED">A fixed amount a month</MenuItem>
        </TextField>
        <TextField fullWidth margin="normal" type="number" label={calcMode === 'FIXED' ? 'Amount a month (₦)' : 'Percentage of basic'}
          value={rate} onChange={(e) => setRate(e.target.value)}
          helperText={example !== null && calcMode === 'PERCENT_OF_BASIC' ? `On a ₦250,000 monthly basic: ${formatMoney(example)}` : undefined} />
        <TextField type="month" fullWidth margin="normal" label="From month" value={effectiveFrom}
          onChange={(e) => setEffectiveFrom(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField fullWidth margin="normal" label="Note (optional)" value={note} onChange={(e) => setNote(e.target.value)}
          slotProps={{ htmlInput: { maxLength: 255 } }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={!(value > 0) || !effectiveFrom}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
