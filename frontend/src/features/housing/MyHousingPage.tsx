import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper,
  Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import HomeWorkIcon from '@mui/icons-material/HomeWorkOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  APPLICATION_STATUS, CATEGORIES, CATEGORY, MAINTENANCE_STATUS, UNIT_TYPE, UNIT_TYPES, URGENCIES, URGENCY,
  errorMessage, formatDate, formatMoney, formatPeriod, openPhoto,
  type Maintenance, type MaintenanceCategory, type MaintenanceUrgency, type MyHousing, type UnitType,
} from './types';

/** Staff: their housing application and place on the list, the unit they live in, rent and repairs. */
export function MyHousingPage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyHousing | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [applying, setApplying] = useState(false);
  const [reporting, setReporting] = useState(false);

  const load = useCallback(() => {
    httpClient
      .get<MyHousing>('/api/housing/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your housing.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function done(message: string) {
    setApplying(false);
    setReporting(false);
    setError(null);
    setNotice(message);
    load();
  }

  async function withdraw() {
    const ok = await confirm({
      title: 'Leave the waiting list?',
      message: 'You lose your place and the points for time on the list. You can apply again later.',
      confirmText: 'Withdraw application',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post('/api/housing/mine/application/withdraw');
      done('Your application has been withdrawn.');
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the application.'));
    }
  }

  const app = data?.application;
  const waiting = app?.status === 'WAITING';
  const current = data?.current;

  return (
    <Box>
      <PageHeader title="My housing" subtitle="University quarters: your application, your unit, rent and repairs" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {data === null && !error && <LoadingState variant="cards" rows={2} />}

      {data && current && (
        <Card sx={{ mb: 3 }}>
          <CardContent>
            <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={1}>
              <Box>
                <Typography variant="overline" color="text.secondary">Your quarters</Typography>
                <Typography variant="h6" component="h2">{current.address}</Typography>
                <Typography variant="body2" color="text.secondary">
                  {UNIT_TYPE[current.unitType]} · occupied since {formatDate(current.occupiedOn)}
                </Typography>
                <Typography variant="body2" sx={{ mt: 1 }}>
                  Rent: <strong>{formatMoney(current.monthlyRent)}</strong> a month, deducted from your salary
                </Typography>
                {current.inventoryNote && (
                  <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                    Inventory at handover: {current.inventoryNote}
                  </Typography>
                )}
              </Box>
              <Box><Button variant="contained" onClick={() => setReporting(true)}>Report a repair</Button></Box>
            </Stack>
          </CardContent>
        </Card>
      )}

      {data && !current && (
        <Card sx={{ mb: 3 }}>
          <CardContent>
            {waiting && app ? (
              <>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                  <Typography variant="h6" component="h2">
                    {data.standing ? `Number ${data.standing.position} of ${data.waitingCount} on the waiting list` : 'On the waiting list'}
                  </Typography>
                  <Chip size="small" label={APPLICATION_STATUS.WAITING.label} color="info" />
                </Stack>
                <Typography variant="body2" color="text.secondary">
                  Applied {formatDate(app.appliedOn)} · wants {app.preferredType ? UNIT_TYPE[app.preferredType] : 'any type of unit'}
                  {app.preferredEstate ? ` in ${app.preferredEstate}` : ''}
                </Typography>
                {data.standing && (
                  <Typography variant="body2" sx={{ mt: 1 }}>
                    Your points: <strong>{data.standing.points}</strong> ({data.standing.gradePoints} for grade level{' '}
                    {data.standing.gradeLevel ?? '—'}, {data.standing.servicePoints} for {data.standing.yearsOfService} years
                    of service, {data.standing.waitingPoints} for {data.standing.monthsOnList} months on the list)
                  </Typography>
                )}
                <Typography variant="caption" display="block" color="text.secondary" sx={{ mt: 1 }}>{data.pointsRule}</Typography>
                <Button sx={{ mt: 1 }} color="error" onClick={withdraw}>Withdraw application</Button>
              </>
            ) : (
              <>
                <Typography variant="h6" component="h2">You do not live in university quarters</Typography>
                {app && (
                  <Typography variant="body2" color="text.secondary">
                    Your last application ({formatDate(app.appliedOn)}): {APPLICATION_STATUS[app.status].label.toLowerCase()}
                    {app.closedNote ? ` — ${app.closedNote}` : ''}
                  </Typography>
                )}
                <Typography variant="body2" sx={{ mt: 1 }}>
                  Apply to join the waiting list. Units are offered in order of points. {data.pointsRule}
                </Typography>
                <Button sx={{ mt: 1.5 }} variant="contained" onClick={() => setApplying(true)}>Apply for housing</Button>
              </>
            )}
          </CardContent>
        </Card>
      )}

      {data && data.maintenance.length > 0 && <MaintenanceList rows={data.maintenance} />}

      {data && data.rentCharges.length > 0 && (
        <Box sx={{ mb: 3 }}>
          <Typography variant="h6" component="h2" gutterBottom>Rent deducted</Typography>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead><TableRow><TableCell>Month</TableCell><TableCell align="right">Amount</TableCell></TableRow></TableHead>
              <TableBody>
                {data.rentCharges.map((c) => (
                  <TableRow key={c.period}><TableCell>{formatPeriod(c.period)}</TableCell><TableCell align="right">{formatMoney(c.amount)}</TableCell></TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        </Box>
      )}

      {data && data.past.length > 0 && (
        <Box>
          <Typography variant="h6" component="h2" gutterBottom>Previous quarters</Typography>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow><TableCell>Unit</TableCell><TableCell>From</TableCell><TableCell>To</TableCell><TableCell>Damages</TableCell></TableRow>
              </TableHead>
              <TableBody>
                {data.past.map((a) => (
                  <TableRow key={a.id}>
                    <TableCell>{a.address}</TableCell>
                    <TableCell>{formatDate(a.occupiedOn)}</TableCell>
                    <TableCell>{formatDate(a.vacatedOn)}</TableCell>
                    <TableCell>{a.damagesCharge ? formatMoney(a.damagesCharge) : '—'}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        </Box>
      )}

      {data && !current && !app && data.past.length === 0 && (
        <EmptyState bare icon={<HomeWorkIcon />} title="No housing history yet" />
      )}

      {applying && <ApplyDialog onClose={() => setApplying(false)} onDone={() => done('You are now on the housing waiting list.')} />}
      {reporting && <ReportDialog onClose={() => setReporting(false)} onDone={() => done('Your repair request has been sent to the housing officer.')} />}
    </Box>
  );
}

function MaintenanceList({ rows }: { rows: Maintenance[] }) {
  return (
    <Box sx={{ mb: 3 }}>
      <Typography variant="h6" component="h2" gutterBottom>Repairs</Typography>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Reported</TableCell><TableCell>Problem</TableCell><TableCell>Urgency</TableCell><TableCell>Status</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((m) => (
              <TableRow key={m.id}>
                <TableCell>{formatDate(m.reportedAt)}</TableCell>
                <TableCell>
                  {CATEGORY[m.category]}: {m.description}
                  {m.hasPhoto && (
                    <Button size="small" onClick={() => openPhoto(`/api/housing/mine/maintenance/${m.id}/photo`)}>Photo</Button>
                  )}
                  {m.officerNote && <Typography variant="caption" display="block" color="text.secondary">Housing officer: {m.officerNote}</Typography>}
                </TableCell>
                <TableCell><Chip size="small" label={URGENCY[m.urgency].label} color={URGENCY[m.urgency].color} /></TableCell>
                <TableCell>
                  <Chip size="small" label={MAINTENANCE_STATUS[m.status].label} color={MAINTENANCE_STATUS[m.status].color} />
                  {m.status === 'SCHEDULED' && m.scheduledFor && (
                    <Typography variant="caption" display="block">for {formatDate(m.scheduledFor)}</Typography>
                  )}
                  {m.status === 'DONE' && m.completedOn && (
                    <Typography variant="caption" display="block">{formatDate(m.completedOn)}</Typography>
                  )}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}

function ApplyDialog({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const [preferredType, setPreferredType] = useState<UnitType | ''>('');
  const [preferredEstate, setPreferredEstate] = useState('');
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    setSaving(true);
    try {
      await httpClient.post('/api/housing/mine/application', {
        preferredType: preferredType || null,
        preferredEstate: preferredEstate.trim() || null,
        reason: reason.trim() || null,
      });
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the application.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Apply for university housing</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField select label="Preferred type" value={preferredType} onChange={(e) => setPreferredType(e.target.value as UnitType | '')}>
            <MenuItem value="">Any</MenuItem>
            {UNIT_TYPES.map((t) => <MenuItem key={t} value={t}>{UNIT_TYPE[t]}</MenuItem>)}
          </TextField>
          <TextField label="Preferred estate or area" value={preferredEstate} onChange={(e) => setPreferredEstate(e.target.value)}
            helperText="Leave empty for any area" slotProps={{ htmlInput: { maxLength: 100 } }} />
          <TextField label="Anything the housing officer should know" value={reason} multiline minRows={2}
            onChange={(e) => setReason(e.target.value)} slotProps={{ htmlInput: { maxLength: 1000 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={saving}>Join the waiting list</Button>
      </DialogActions>
    </Dialog>
  );
}

function ReportDialog({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const [category, setCategory] = useState<MaintenanceCategory>('PLUMBING');
  const [urgency, setUrgency] = useState<MaintenanceUrgency>('NORMAL');
  const [description, setDescription] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    if (!description.trim()) {
      setError('Describe the problem.');
      return;
    }
    setSaving(true);
    try {
      const form = new FormData();
      form.append('data', new Blob([JSON.stringify({ category, urgency, description: description.trim() })], { type: 'application/json' }));
      if (file) form.append('file', file);
      await httpClient.post('/api/housing/mine/maintenance', form);
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Report a repair</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField select label="Category" value={category} onChange={(e) => setCategory(e.target.value as MaintenanceCategory)}>
            {CATEGORIES.map((c) => <MenuItem key={c} value={c}>{CATEGORY[c]}</MenuItem>)}
          </TextField>
          <TextField select label="Urgency" value={urgency} onChange={(e) => setUrgency(e.target.value as MaintenanceUrgency)}>
            {URGENCIES.map((u) => <MenuItem key={u} value={u}>{URGENCY[u].label}</MenuItem>)}
          </TextField>
          <TextField label="What is wrong?" value={description} multiline minRows={3} required
            onChange={(e) => setDescription(e.target.value)} slotProps={{ htmlInput: { maxLength: 2000 } }} />
          <Button component="label" variant="outlined">
            {file ? `Photo: ${file.name}` : 'Add a photo (optional)'}
            <input hidden type="file" accept="image/*" aria-label="Photo" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          </Button>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={saving}>Send</Button>
      </DialogActions>
    </Dialog>
  );
}
