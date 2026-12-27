import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, IconButton, MenuItem,
  Stack, Switch, Table, TableBody, TableCell, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import FlightIcon from '@mui/icons-material/FlightTakeoffOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { StatusChip, TravelDetailsDialog } from './TravelDetails';
import {
  COST, PURPOSE, TRANSPORT, errorMessage, formatDate, naira, needsReport, tripDates, type CostCategory, type TransportMode,
  type TravelPurpose, type TravelRequest,
} from './types';

/** A staff member's duty travel: asking to travel, following the approvals and filing the trip report. */
export function MyTravelPage() {
  const confirm = useConfirm();
  const [items, setItems] = useState<TravelRequest[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [viewing, setViewing] = useState<TravelRequest | null>(null);
  const [reporting, setReporting] = useState<TravelRequest | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<TravelRequest[]>('/api/travel/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your travel requests.')));
  }, []);

  useEffect(load, [load]);

  const today = new Date().toISOString().slice(0, 10);
  const canReport = (t: TravelRequest) => needsReport(t) && t.returnDate <= today;

  async function withdraw(t: TravelRequest) {
    const ok = await confirm({
      title: 'Withdraw this request?',
      message: `Your request to travel to ${t.destination} will be stopped. You can send a new one later.`,
      confirmText: 'Withdraw request',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/travel/mine/${t.id}/withdraw`);
      setViewing(null);
      setNotice('Request withdrawn.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  const due = items?.filter(canReport) ?? [];

  return (
    <Box>
      <PageHeader
        title="My travel"
        subtitle="Ask to travel on duty, follow the approvals, and file your trip report within 14 days of coming back"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setCreating(true)}>
            New travel request
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {due.map((t) => (
        <Alert
          key={t.id}
          severity={t.reportOverdue ? 'error' : 'info'}
          sx={{ mb: 2 }}
          action={<Button color="inherit" size="small" onClick={() => setReporting(t)}>File report</Button>}
        >
          Your trip report for {t.destination} is {t.reportOverdue ? 'overdue' : 'due'} by {formatDate(t.reportDueDate)}.
        </Alert>
      ))}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState
          icon={<FlightIcon />}
          title="No travel requests yet"
          description="When you need to travel on duty, send a request here. Your head of unit and then HR/finance will approve it."
        />
      )}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Destination</TableCell>
                  <TableCell>Dates</TableCell>
                  <TableCell>Purpose</TableCell>
                  <TableCell align="right">Asked for</TableCell>
                  <TableCell align="right">Approved</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((t) => (
                  <TableRow key={t.id} hover>
                    <TableCell>{t.destination}</TableCell>
                    <TableCell>{tripDates(t)}</TableCell>
                    <TableCell>{PURPOSE[t.purpose]}</TableCell>
                    <TableCell align="right">{naira(t.estimatedCost)}</TableCell>
                    <TableCell align="right">{naira(t.approvedAmount)}</TableCell>
                    <TableCell><StatusChip travel={t} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(t)}>View</Button>
                      {canReport(t) && <Button size="small" onClick={() => setReporting(t)}>File report</Button>}
                      {(t.status === 'PENDING_HEAD' || t.status === 'PENDING_HR') && (
                        <Button size="small" color="error" onClick={() => withdraw(t)}>Withdraw</Button>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}

      {creating && (
        <NewTravelDialog
          onClose={() => setCreating(false)}
          onSent={(t) => {
            setCreating(false);
            setNotice(
              t.status === 'PENDING_HEAD'
                ? `Request sent to ${t.headApproverName ?? 'your head of unit'}.`
                : 'Request sent to HR/finance (no head of unit is on record for you).',
            );
            load();
          }}
        />
      )}
      {viewing && <TravelDetailsDialog travel={viewing} onClose={() => setViewing(null)} />}
      {reporting && (
        <ReportDialog
          travel={reporting}
          onClose={() => setReporting(null)}
          onSent={() => {
            setReporting(null);
            setNotice('Trip report filed. Thank you.');
            load();
          }}
        />
      )}
    </Box>
  );
}

interface LineDraft {
  category: CostCategory;
  description: string;
  amount: string;
}

const firstLines: LineDraft[] = [
  { category: 'TRANSPORT', description: '', amount: '' },
  { category: 'ACCOMMODATION', description: '', amount: '' },
  { category: 'ALLOWANCE', description: '', amount: '' },
];

export function NewTravelDialog({ onClose, onSent }: { onClose: () => void; onSent: (t: TravelRequest) => void }) {
  const [purpose, setPurpose] = useState<TravelPurpose>('CONFERENCE');
  const [purposeDetails, setPurposeDetails] = useState('');
  const [destination, setDestination] = useState('');
  const [international, setInternational] = useState(false);
  const [departureDate, setDepartureDate] = useState('');
  const [returnDate, setReturnDate] = useState('');
  const [transportMode, setTransportMode] = useState<TransportMode>('ROAD');
  const [fundingSource, setFundingSource] = useState('');
  const [lines, setLines] = useState<LineDraft[]>(firstLines);
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const filled = lines.filter((l) => l.amount.trim() !== '' && Number(l.amount) > 0);
  const total = filled.reduce((sum, l) => sum + Number(l.amount), 0);
  const datesOk = departureDate !== '' && returnDate !== '' && returnDate >= departureDate;
  const canSend = purposeDetails.trim() && destination.trim() && fundingSource.trim() && datesOk && total > 0;

  function setLine(i: number, patch: Partial<LineDraft>) {
    setLines((ls) => ls.map((l, j) => (j === i ? { ...l, ...patch } : l)));
  }

  async function send() {
    setSaving(true);
    setError(null);
    try {
      const data = {
        purpose,
        purposeDetails: purposeDetails.trim(),
        destination: destination.trim(),
        international,
        departureDate,
        returnDate,
        transportMode,
        fundingSource: fundingSource.trim(),
        costLines: filled.map((l) => ({ category: l.category, description: l.description.trim() || null, amount: Number(l.amount) })),
      };
      const form = new FormData();
      form.append('data', new Blob([JSON.stringify(data)], { type: 'application/json' }));
      if (file) form.append('file', file);
      const res = await httpClient.post<TravelRequest>('/api/travel/mine', form);
      onSent(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>New travel request</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField select label="Purpose" value={purpose} onChange={(e) => setPurpose(e.target.value as TravelPurpose)} sx={{ minWidth: 200 }}>
              {(Object.keys(PURPOSE) as TravelPurpose[]).map((p) => <MenuItem key={p} value={p}>{PURPOSE[p]}</MenuItem>)}
            </TextField>
            <TextField
              label="What the trip is for"
              value={purposeDetails}
              onChange={(e) => setPurposeDetails(e.target.value)}
              fullWidth
              required
              slotProps={{ htmlInput: { maxLength: 1000 } }}
            />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
            <TextField label="Destination" value={destination} onChange={(e) => setDestination(e.target.value)} fullWidth required
              slotProps={{ htmlInput: { maxLength: 200 } }} />
            <FormControlLabel
              control={<Switch checked={international} onChange={(e) => setInternational(e.target.checked)} />}
              label="International"
              sx={{ whiteSpace: 'nowrap' }}
            />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Departure date" type="date" value={departureDate} onChange={(e) => setDepartureDate(e.target.value)}
              required fullWidth slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Return date" type="date" value={returnDate} onChange={(e) => setReturnDate(e.target.value)}
              required fullWidth error={departureDate !== '' && returnDate !== '' && !datesOk}
              helperText={departureDate !== '' && returnDate !== '' && !datesOk ? 'Cannot be before the departure date' : ' '}
              slotProps={{ inputLabel: { shrink: true } }} />
            <TextField select label="Transport" value={transportMode} onChange={(e) => setTransportMode(e.target.value as TransportMode)} fullWidth>
              {(Object.keys(TRANSPORT) as TransportMode[]).map((m) => <MenuItem key={m} value={m}>{TRANSPORT[m]}</MenuItem>)}
            </TextField>
          </Stack>
          <TextField label="Funding source" placeholder="e.g. TETFund, departmental budget, sponsor" value={fundingSource}
            onChange={(e) => setFundingSource(e.target.value)} required slotProps={{ htmlInput: { maxLength: 200 } }} />

          <Box>
            <Typography variant="subtitle2" gutterBottom>Estimated cost (₦)</Typography>
            <Stack spacing={1}>
              {lines.map((l, i) => (
                <Stack key={i} direction="row" spacing={1} alignItems="center" useFlexGap sx={{ flexWrap: { xs: 'wrap', sm: 'nowrap' } }}>
                  <TextField select size="small" label="Item" value={l.category} sx={{ minWidth: 200, flex: { xs: '1 1 100%', sm: '0 0 auto' } }}
                    onChange={(e) => setLine(i, { category: e.target.value as CostCategory })}>
                    {(Object.keys(COST) as CostCategory[]).map((c) => <MenuItem key={c} value={c}>{COST[c]}</MenuItem>)}
                  </TextField>
                  <TextField size="small" label="Details" value={l.description} fullWidth sx={{ flex: { xs: '1 1 100%', sm: '1 1 auto' } }}
                    onChange={(e) => setLine(i, { description: e.target.value })} slotProps={{ htmlInput: { maxLength: 200 } }} />
                  <TextField size="small" label={`${COST[l.category]} amount`} type="number" value={l.amount} sx={{ width: { sm: 180 }, flex: { xs: '1 1 0', sm: '0 0 auto' } }}
                    onChange={(e) => setLine(i, { amount: e.target.value })} slotProps={{ htmlInput: { min: 0, step: '0.01' } }} />
                  <Tooltip title="Remove line">
                    <span>
                      <IconButton aria-label="Remove line" disabled={lines.length === 1}
                        onClick={() => setLines((ls) => ls.filter((_, j) => j !== i))}>
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                </Stack>
              ))}
            </Stack>
            <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mt: 1 }}>
              <Button size="small" startIcon={<AddIcon />} disabled={lines.length >= 20}
                onClick={() => setLines((ls) => [...ls, { category: 'OTHER', description: '', amount: '' }])}>
                Add a line
              </Button>
              <Typography variant="subtitle2">Total {naira(total)}</Typography>
            </Stack>
          </Box>

          <Box>
            <Button component="label" variant="outlined" size="small">
              {file ? `Attached: ${file.name}` : 'Attach a supporting document (optional)'}
              <input hidden type="file" aria-label="Supporting document" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </Button>
            <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 0.5 }}>
              For example the invitation letter, conference programme or training offer.
            </Typography>
          </Box>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={send} disabled={saving || !canSend}>Send request</Button>
      </DialogActions>
    </Dialog>
  );
}

function ReportDialog({ travel, onClose, onSent }: { travel: TravelRequest; onClose: () => void; onSent: () => void }) {
  const [summary, setSummary] = useState('');
  const [actualCost, setActualCost] = useState(travel.approvedAmount != null ? String(travel.approvedAmount) : '');
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const canSend = summary.trim() !== '' && actualCost.trim() !== '' && Number(actualCost) >= 0;

  async function send() {
    setSaving(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('summary', summary.trim());
      form.append('actualCost', String(Number(actualCost)));
      if (file) form.append('file', file);
      await httpClient.post(`/api/travel/mine/${travel.id}/report`, form);
      onSent();
    } catch (e) {
      setError(errorMessage(e, 'Could not file the report.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Trip report: {travel.destination}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">
            {tripDates(travel)} · approved {naira(travel.approvedAmount)} · due by {formatDate(travel.reportDueDate)}
          </Typography>
          <TextField label="What happened on the trip" value={summary} onChange={(e) => setSummary(e.target.value)}
            multiline minRows={4} required slotProps={{ htmlInput: { maxLength: 4000 } }} />
          <TextField label="Actual cost (₦)" type="number" value={actualCost} onChange={(e) => setActualCost(e.target.value)}
            required slotProps={{ htmlInput: { min: 0, step: '0.01' } }} />
          <Box>
            <Button component="label" variant="outlined" size="small">
              {file ? `Attached: ${file.name}` : 'Attach a file (optional)'}
              <input hidden type="file" aria-label="Report file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </Button>
          </Box>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={send} disabled={saving || !canSend}>File report</Button>
      </DialogActions>
    </Dialog>
  );
}
