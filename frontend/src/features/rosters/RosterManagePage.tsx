import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  MenuItem, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { RosterEditor } from './RosterEditor';
import { dayLabel, errorMessage, isoDate, type RosterSummary, type ShiftType, type UnitOption } from './types';

/** Roster managers: shift types per unit, and the unit's weekly or monthly rosters. */
export function RosterManagePage() {
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [unitId, setUnitId] = useState<number | ''>('');
  const [tab, setTab] = useState(0);
  const [rosters, setRosters] = useState<RosterSummary[] | null>(null);
  const [types, setTypes] = useState<ShiftType[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [openRoster, setOpenRoster] = useState<number | null>(null);
  const [newRoster, setNewRoster] = useState(false);
  const [editType, setEditType] = useState<ShiftType | 'new' | null>(null);

  useEffect(() => {
    httpClient.get<UnitOption[]>('/api/rosters/manage/units').then((r) => setUnits(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the units.')));
  }, []);

  const load = useCallback(() => {
    if (unitId === '') return;
    httpClient.get<RosterSummary[]>('/api/rosters/manage/rosters', { params: { unitId } }).then((r) => setRosters(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the rosters.')));
    httpClient.get<ShiftType[]>('/api/rosters/manage/shift-types', { params: { unitId } }).then((r) => setTypes(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the shift types.')));
  }, [unitId]);
  useEffect(() => { load(); }, [load]);

  if (openRoster !== null) {
    return <RosterEditor rosterId={openRoster} others={rosters ?? []} onBack={() => { setOpenRoster(null); load(); }} />;
  }

  return (
    <Stack spacing={3}>
      <PageHeader title="Duty rosters" subtitle="Shift types and rosters for units that work in shifts (security, clinic, works, hostels)." mb={0} />
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      <TextField select label="Unit" value={unitId} onChange={(e) => { setUnitId(Number(e.target.value)); setRosters(null); setTypes(null); }} sx={{ maxWidth: 420 }}>
        {units.map((u) => <MenuItem key={u.id} value={u.id}>{u.name}</MenuItem>)}
      </TextField>

      {unitId !== '' && (
        <>
          <Tabs value={tab} onChange={(_, v) => setTab(v)}>
            <Tab label="Rosters" />
            <Tab label="Shift types" />
          </Tabs>

          {tab === 0 && (
            <Card><CardContent>
              <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
                <Typography variant="h6">Rosters</Typography>
                <Button variant="contained" onClick={() => setNewRoster(true)} disabled={!types || types.filter((t) => t.active).length === 0}>New roster</Button>
              </Stack>
              {types && types.filter((t) => t.active).length === 0 && <Alert severity="info" sx={{ mb: 2 }}>Add the unit's shift types first.</Alert>}
              {!rosters && <LoadingState rows={3} />}
              {rosters && rosters.length === 0 && <EmptyState title="No rosters for this unit yet." bare />}
              {rosters && rosters.length > 0 && (
                <Table size="small">
                  <TableHead><TableRow><TableCell>Roster</TableCell><TableCell>Dates</TableCell><TableCell>Shifts</TableCell><TableCell>Status</TableCell><TableCell /></TableRow></TableHead>
                  <TableBody>
                    {rosters.map((r) => (
                      <TableRow key={r.id} hover>
                        <TableCell>{r.title}</TableCell>
                        <TableCell>{dayLabel(r.periodStart)} – {dayLabel(r.periodEnd)}</TableCell>
                        <TableCell>{r.shifts}</TableCell>
                        <TableCell><Chip size="small" label={r.status === 'PUBLISHED' ? 'Published' : 'Draft'} color={r.status === 'PUBLISHED' ? 'success' : 'default'} /></TableCell>
                        <TableCell align="right"><Button size="small" onClick={() => setOpenRoster(r.id)}>Open</Button></TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              )}
            </CardContent></Card>
          )}

          {tab === 1 && (
            <Card><CardContent>
              <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
                <Typography variant="h6">Shift types</Typography>
                <Button variant="contained" onClick={() => setEditType('new')}>New shift type</Button>
              </Stack>
              {!types && <LoadingState rows={3} />}
              {types && types.length === 0 && <EmptyState title="No shift types yet." description="For example Morning 06:00–14:00, Night 22:00–06:00." bare />}
              {types && types.length > 0 && (
                <Table size="small">
                  <TableHead><TableRow><TableCell>Code</TableCell><TableCell>Name</TableCell><TableCell>Time</TableCell><TableCell>Hours</TableCell><TableCell /></TableRow></TableHead>
                  <TableBody>
                    {types.map((t) => (
                      <TableRow key={t.id}>
                        <TableCell>{t.code}</TableCell>
                        <TableCell>{t.name}{!t.active && <Chip size="small" label="Not offered" sx={{ ml: 1 }} />}</TableCell>
                        <TableCell>{t.startTime.slice(0, 5)}–{t.endTime.slice(0, 5)}{t.crossesMidnight ? ' (next day)' : ''}</TableCell>
                        <TableCell>{t.hours}</TableCell>
                        <TableCell align="right"><Button size="small" onClick={() => setEditType(t)}>Edit</Button></TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              )}
            </CardContent></Card>
          )}
        </>
      )}

      {newRoster && unitId !== '' && (
        <NewRosterDialog unitId={unitId} onClose={() => setNewRoster(false)}
          onDone={(r) => { setNewRoster(false); setOpenRoster(r.id); }} />
      )}
      {editType && unitId !== '' && (
        <ShiftTypeDialog unitId={unitId} type={editType === 'new' ? null : editType} onClose={() => setEditType(null)}
          onDone={() => { setEditType(null); load(); }} />
      )}
    </Stack>
  );
}

function mondayOf(d: Date): Date {
  const m = new Date(d);
  m.setDate(d.getDate() - ((d.getDay() + 6) % 7));
  return m;
}

function NewRosterDialog({ unitId, onClose, onDone }: { unitId: number; onClose: () => void; onDone: (r: RosterSummary) => void }) {
  const nextMonday = mondayOf(new Date());
  nextMonday.setDate(nextMonday.getDate() + 7);
  const sunday = new Date(nextMonday);
  sunday.setDate(sunday.getDate() + 6);
  const [form, setForm] = useState({ title: `Week of ${dayLabel(isoDate(nextMonday))}`, periodStart: isoDate(nextMonday), periodEnd: isoDate(sunday), notes: '' });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  function month() {
    const now = new Date();
    const first = new Date(now.getFullYear(), now.getMonth() + 1, 1);
    const last = new Date(now.getFullYear(), now.getMonth() + 2, 0);
    setForm({ ...form, title: first.toLocaleDateString('en-GB', { month: 'long', year: 'numeric' }), periodStart: isoDate(first), periodEnd: isoDate(last) });
  }

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const r = await httpClient.post<RosterSummary>('/api/rosters/manage/rosters', { unitId, ...form, title: form.title.trim(), notes: form.notes.trim() || null });
      onDone(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not create the roster.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>New roster</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Button size="small" onClick={month} sx={{ alignSelf: 'flex-start' }}>Use next month instead</Button>
          <TextField label="Title" required value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />
          <Stack direction="row" spacing={2}>
            <TextField label="First day" type="date" required value={form.periodStart} onChange={(e) => setForm({ ...form, periodStart: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} fullWidth />
            <TextField label="Last day" type="date" required value={form.periodEnd} onChange={(e) => setForm({ ...form, periodEnd: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} fullWidth />
          </Stack>
          <TextField label="Notes (optional)" multiline minRows={2} value={form.notes} onChange={(e) => setForm({ ...form, notes: e.target.value })} helperText="A roster covers at most 31 days." />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.title.trim() || !form.periodStart || !form.periodEnd}>Create</Button>
      </DialogActions>
    </Dialog>
  );
}

function ShiftTypeDialog({ unitId, type, onClose, onDone }: { unitId: number; type: ShiftType | null; onClose: () => void; onDone: () => void }) {
  const [form, setForm] = useState({
    name: type?.name ?? '', code: type?.code ?? '', startTime: type?.startTime.slice(0, 5) ?? '08:00', endTime: type?.endTime.slice(0, 5) ?? '16:00',
    active: type?.active ?? true,
  });
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const crosses = form.endTime !== '' && form.endTime <= form.startTime;

  async function save() {
    setSaving(true);
    setError(null);
    const body = { unitId, name: form.name.trim(), code: form.code.trim(), startTime: form.startTime, endTime: form.endTime, crossesMidnight: crosses, active: form.active };
    try {
      if (type) await httpClient.put(`/api/rosters/manage/shift-types/${type.id}`, body);
      else await httpClient.post('/api/rosters/manage/shift-types', body);
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the shift type.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{type ? 'Edit shift type' : 'New shift type'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Name" required value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="Night" />
          <TextField label="Code" required value={form.code} onChange={(e) => setForm({ ...form, code: e.target.value })} placeholder="N" slotProps={{ htmlInput: { maxLength: 10 } }} />
          <Stack direction="row" spacing={2}>
            <TextField label="Starts" type="time" value={form.startTime} onChange={(e) => setForm({ ...form, startTime: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} fullWidth />
            <TextField label="Ends" type="time" value={form.endTime} onChange={(e) => setForm({ ...form, endTime: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} fullWidth />
          </Stack>
          {crosses && <Typography variant="body2" color="text.secondary">Crosses midnight: ends the next day.</Typography>}
          {type && <FormControlLabel control={<Checkbox checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />} label="Offered on new rosters" />}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.name.trim() || !form.code.trim() || !form.startTime || !form.endTime}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
