import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Paper, Stack, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import VolunteerActivismIcon from '@mui/icons-material/VolunteerActivismOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  WELFARE_STATUS, WELFARE_TYPES, WELFARE_TYPE, errorMessage, formatDate, formatMoney, openDocument, welfareForm,
  type MyWelfare, type WelfareAmount, type WelfareType,
} from './types';

/** Staff: ask for welfare support for a life event and follow the request to payment. */
export function MyWelfarePage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyWelfare | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [asking, setAsking] = useState(false);

  const load = useCallback(() => {
    httpClient.get<MyWelfare>('/api/welfare/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your welfare requests.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function cancel(id: number) {
    const ok = await confirm({ title: 'Cancel this request?', message: 'You can send a new one later.', confirmText: 'Cancel request', tone: 'danger' });
    if (!ok) return;
    try {
      await httpClient.post(`/api/welfare/mine/${id}/cancel`);
      setNotice('Your request was cancelled.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not cancel the request.'));
    }
  }

  return (
    <Box>
      <PageHeader title="Welfare" subtitle="Support from the university for bereavement, weddings, childbirth and serious illness"
        actions={<Button variant="contained" onClick={() => setAsking(true)}>Ask for welfare support</Button>} />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {data === null && !error && <LoadingState />}

      {data && data.requests.length === 0 && (
        <EmptyState icon={<VolunteerActivismIcon />} title="No welfare requests"
          description="When something happens in your life that the welfare scheme covers, ask here and HR will review it." />
      )}

      {data && data.requests.length > 0 && (
        <TableContainer component={Paper}>
          <Table size="small" aria-label="My welfare requests">
            <TableHead>
              <TableRow><TableCell>Asked</TableCell><TableCell>For</TableCell><TableCell>Status</TableCell><TableCell align="right">Amount</TableCell><TableCell /></TableRow>
            </TableHead>
            <TableBody>
              {data.requests.map((r) => (
                <TableRow key={r.id}>
                  <TableCell>{formatDate(r.createdAt)}{r.raisedByHr && <Typography variant="caption" display="block">Raised by HR</Typography>}</TableCell>
                  <TableCell>
                    {r.typeLabel}
                    <Typography variant="caption" display="block" color="text.secondary">{r.note}</Typography>
                    {r.hasDocument && <Button size="small" sx={{ p: 0 }} onClick={() => openDocument(`/api/welfare/mine/${r.id}/document`)}>{r.documentName ?? 'Document'}</Button>}
                  </TableCell>
                  <TableCell>
                    <Chip size="small" label={WELFARE_STATUS[r.status].label} color={WELFARE_STATUS[r.status].color} />
                    {r.decisionNote && <Typography variant="caption" display="block" color="text.secondary">{r.decisionNote}</Typography>}
                    {r.paidOn && <Typography variant="caption" display="block">Paid {formatDate(r.paidOn)} · ref {r.paymentReference}</Typography>}
                  </TableCell>
                  <TableCell align="right">{formatMoney(r.amount ?? r.standardAmount)}</TableCell>
                  <TableCell align="right">{r.status === 'SUBMITTED' && <Button size="small" color="error" onClick={() => cancel(r.id)}>Cancel</Button>}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}

      {asking && data && (
        <RequestDialog amounts={data.amounts} onClose={() => setAsking(false)}
          onDone={() => { setAsking(false); setNotice('Request sent. HR will review it and tell you the decision.'); load(); }} />
      )}
    </Box>
  );
}

export function RequestDialog({ amounts, staff, onClose, onDone }: {
  amounts: WelfareAmount[];
  /** When HR raises the request: whom it is for, chosen in the dialog. */
  staff?: { id: number; staffName: string; staffNumber: string }[];
  onClose: () => void;
  onDone: () => void;
}) {
  const [type, setType] = useState<WelfareType>('BEREAVEMENT');
  const [note, setNote] = useState('');
  const [staffProfileId, setStaffProfileId] = useState<number | ''>('');
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const standard = amounts.find((a) => a.type === type)?.amount ?? null;
  const valid = note.trim() !== '' && (!staff || staffProfileId !== '');

  async function submit() {
    setSaving(true);
    try {
      const body = { type, note: note.trim(), ...(staff ? { staffProfileId: Number(staffProfileId) } : {}) };
      await httpClient.post(staff ? '/api/welfare/requests' : '/api/welfare/mine', welfareForm(body, file));
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{staff ? 'Raise a welfare request for a staff member' : 'Ask for welfare support'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        {staff && (
          <TextField select label="Staff member" fullWidth margin="normal" value={staffProfileId}
            onChange={(e) => setStaffProfileId(e.target.value === '' ? '' : Number(e.target.value))}>
            {staff.map((s) => <MenuItem key={s.id} value={s.id}>{s.staffName} ({s.staffNumber})</MenuItem>)}
          </TextField>
        )}
        <TextField select label="What happened" fullWidth margin="normal" value={type} onChange={(e) => setType(e.target.value as WelfareType)}
          helperText={standard !== null ? `The standard welfare payment is ${formatMoney(standard)}.` : 'The amount is decided case by case.'}>
          {WELFARE_TYPES.map((t) => <MenuItem key={t} value={t}>{WELFARE_TYPE[t]}</MenuItem>)}
        </TextField>
        <TextField label="A short note" fullWidth margin="normal" multiline minRows={3} value={note} onChange={(e) => setNote(e.target.value)}
          slotProps={{ htmlInput: { maxLength: 1000 } }} helperText="For example who passed away, or the date of the wedding." />
        <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 1 }}>
          <Button component="label" variant="outlined" size="small">
            Attach a document
            <input hidden type="file" aria-label="Supporting document" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          </Button>
          <Typography variant="body2" color="text.secondary">{file ? file.name : 'Optional, e.g. a certificate or hospital letter'}</Typography>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={!valid || saving}>Send</Button>
      </DialogActions>
    </Dialog>
  );
}
