import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Paper, Stack, Tab, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { RequestDialog } from './MyWelfarePage';
import {
  WELFARE_STATUS, errorMessage, formatDate, formatMoney, openDocument, today,
  type StaffOption, type WelfareAmount, type WelfareRequest,
} from './types';

type TabKey = 'requests' | 'amounts';
type Action = { kind: 'approve' | 'decline' | 'pay'; request: WelfareRequest };

/** The welfare officer: decide on requests, record payments, raise requests for staff and set the amount per type. */
export function WelfarePage() {
  const [tab, setTab] = useState<TabKey>('requests');
  const [rows, setRows] = useState<WelfareRequest[] | null>(null);
  const [amounts, setAmounts] = useState<WelfareAmount[] | null>(null);
  const [staff, setStaff] = useState<StaffOption[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [action, setAction] = useState<Action | null>(null);
  const [raising, setRaising] = useState(false);

  const load = useCallback(() => {
    Promise.all([
      httpClient.get<WelfareRequest[]>('/api/welfare/requests'),
      httpClient.get<WelfareAmount[]>('/api/welfare/amounts'),
    ]).then(([r, a]) => { setRows(r.data); setAmounts(a.data); })
      .catch((e) => setError(errorMessage(e, 'Could not load welfare requests.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function startRaising() {
    try {
      if (!staff) setStaff((await httpClient.get<StaffOption[]>('/api/welfare/staff')).data);
      setRaising(true);
    } catch (e) {
      setError(errorMessage(e, 'Could not load the staff list.'));
    }
  }

  function done(message: string) {
    setAction(null);
    setRaising(false);
    setError(null);
    setNotice(message);
    load();
  }

  const open = rows?.filter((r) => r.status === 'SUBMITTED' || r.status === 'APPROVED').length ?? 0;

  return (
    <Box>
      <PageHeader title="Staff welfare" subtitle="Welfare payments for bereavement, weddings, childbirth and serious illness"
        actions={<Button variant="contained" onClick={startRaising}>Raise for a staff member</Button>} />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {rows === null && !error && <LoadingState />}

      {rows && amounts && (
        <>
          <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }}>
            <Tab value="requests" label={`Requests (${open} open)`} />
            <Tab value="amounts" label="Amounts per type" />
          </Tabs>

          {tab === 'requests' && rows.length === 0 && <EmptyState bare title="No welfare requests yet" />}
          {tab === 'requests' && rows.length > 0 && (
            <TableContainer component={Paper}>
              <Table size="small" aria-label="Welfare requests">
                <TableHead>
                  <TableRow>
                    <TableCell>Asked</TableCell><TableCell>Staff</TableCell><TableCell>For</TableCell><TableCell>Status</TableCell>
                    <TableCell align="right">Amount</TableCell><TableCell align="right">Actions</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {rows.map((r) => (
                    <TableRow key={r.id}>
                      <TableCell>{formatDate(r.createdAt)}{r.raisedByHr && <Typography variant="caption" display="block">Raised by {r.raisedBy}</Typography>}</TableCell>
                      <TableCell>{r.staffName} ({r.staffNumber})</TableCell>
                      <TableCell>
                        {r.typeLabel}
                        <Typography variant="caption" display="block" color="text.secondary">{r.note}</Typography>
                        {r.hasDocument && <Button size="small" sx={{ p: 0 }} onClick={() => openDocument(`/api/welfare/requests/${r.id}/document`).catch((e) => setError(errorMessage(e, 'Could not open the document.')))}>{r.documentName ?? 'Document'}</Button>}
                      </TableCell>
                      <TableCell>
                        <Chip size="small" label={WELFARE_STATUS[r.status].label} color={WELFARE_STATUS[r.status].color} />
                        {r.decisionNote && <Typography variant="caption" display="block" color="text.secondary">{r.decisionNote}</Typography>}
                        {r.paidOn && <Typography variant="caption" display="block">Paid {formatDate(r.paidOn)} · ref {r.paymentReference}</Typography>}
                      </TableCell>
                      <TableCell align="right">{formatMoney(r.amount ?? r.standardAmount)}</TableCell>
                      <TableCell align="right">
                        <Stack direction="row" spacing={1} justifyContent="flex-end">
                          {r.status === 'SUBMITTED' && (
                            <>
                              <Button size="small" variant="contained" onClick={() => setAction({ kind: 'approve', request: r })}>Approve</Button>
                              <Button size="small" color="error" onClick={() => setAction({ kind: 'decline', request: r })}>Decline</Button>
                            </>
                          )}
                          {r.status === 'APPROVED' && <Button size="small" variant="outlined" onClick={() => setAction({ kind: 'pay', request: r })}>Record payment</Button>}
                        </Stack>
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}

          {tab === 'amounts' && <AmountsForm amounts={amounts} onSaved={(a) => { setAmounts(a); setNotice('Welfare amounts saved.'); }} onError={setError} />}
        </>
      )}

      {action && <ActionDialog action={action} onClose={() => setAction(null)} onDone={done} />}
      {raising && amounts && staff && (
        <RequestDialog amounts={amounts} staff={staff} onClose={() => setRaising(false)}
          onDone={() => done('Request raised. The staff member has been told.')} />
      )}
    </Box>
  );
}

function AmountsForm({ amounts, onSaved, onError }: { amounts: WelfareAmount[]; onSaved: (a: WelfareAmount[]) => void; onError: (m: string) => void }) {
  const [values, setValues] = useState<Record<string, string>>(
    () => Object.fromEntries(amounts.map((a) => [a.type, a.amount === null ? '' : String(a.amount)])),
  );

  async function save() {
    try {
      const body = { amounts: amounts.filter((a) => a.type !== 'OTHER').map((a) => ({ type: a.type, amount: Number(values[a.type] || 0) })) };
      onSaved((await httpClient.put<WelfareAmount[]>('/api/welfare/amounts', body)).data);
    } catch (e) {
      onError(errorMessage(e, 'Could not save the amounts.'));
    }
  }

  return (
    <Paper sx={{ p: 2, maxWidth: 520 }}>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
        The standard payment for each type. Leave a type empty to decide its amount case by case; "Other" is always decided case by case.
      </Typography>
      {amounts.filter((a) => a.type !== 'OTHER').map((a) => (
        <TextField key={a.type} label={a.label} type="number" fullWidth margin="dense" value={values[a.type]}
          onChange={(e) => setValues({ ...values, [a.type]: e.target.value })} slotProps={{ htmlInput: { min: 0, step: '0.01' } }} />
      ))}
      <Button variant="contained" sx={{ mt: 1 }} onClick={save}>Save amounts</Button>
    </Paper>
  );
}

function ActionDialog({ action, onClose, onDone }: { action: Action; onClose: () => void; onDone: (m: string) => void }) {
  const r = action.request;
  const [amount, setAmount] = useState(r.standardAmount === null ? '' : String(r.standardAmount));
  const [note, setNote] = useState('');
  const [paidOn, setPaidOn] = useState(today());
  const [reference, setReference] = useState('');
  const [error, setError] = useState<string | null>(null);
  const differs = action.kind === 'approve' && r.standardAmount !== null && amount !== '' && Number(amount) !== r.standardAmount;

  const valid = action.kind === 'approve' ? Number(amount) > 0 && (!differs || note.trim() !== '')
    : action.kind === 'decline' ? note.trim() !== ''
      : paidOn !== '' && reference.trim() !== '';

  async function submit() {
    try {
      if (action.kind === 'approve') {
        await httpClient.post(`/api/welfare/requests/${r.id}/approve`, { amount: Number(amount), note: note.trim() || null });
        onDone(`Approved. ${r.staffName} has been told.`);
      } else if (action.kind === 'decline') {
        await httpClient.post(`/api/welfare/requests/${r.id}/decline`, { note: note.trim() });
        onDone(`Declined. ${r.staffName} has been told.`);
      } else {
        await httpClient.post(`/api/welfare/requests/${r.id}/paid`, { paidOn, reference: reference.trim() });
        onDone('Payment recorded.');
      }
    } catch (e) {
      setError(errorMessage(e, 'Could not save.'));
    }
  }

  const title = action.kind === 'approve' ? 'Approve welfare request' : action.kind === 'decline' ? 'Decline welfare request' : `Record payment to ${r.staffName}`;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <Typography variant="body2">{r.staffName} · {r.typeLabel}</Typography>
        {action.kind === 'approve' && (
          <TextField label="Amount to pay" type="number" fullWidth margin="normal" value={amount} onChange={(e) => setAmount(e.target.value)}
            helperText={r.standardAmount !== null ? `Standard amount ${formatMoney(r.standardAmount)}` : 'No standard amount for this type'} />
        )}
        {action.kind !== 'pay' && (
          <TextField label={action.kind === 'decline' ? 'Reason (the staff member will see it)' : differs ? 'Why the amount differs' : 'Note (optional)'}
            fullWidth margin="normal" multiline minRows={2} value={note} onChange={(e) => setNote(e.target.value)} slotProps={{ htmlInput: { maxLength: 500 } }} />
        )}
        {action.kind === 'pay' && (
          <>
            <Typography variant="body2" sx={{ mt: 1 }}>Amount: <strong>{formatMoney(r.amount)}</strong></Typography>
            <TextField label="Paid on" type="date" fullWidth margin="normal" value={paidOn} onChange={(e) => setPaidOn(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Payment reference" fullWidth margin="normal" value={reference} onChange={(e) => setReference(e.target.value)} slotProps={{ htmlInput: { maxLength: 100 } }} />
          </>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" color={action.kind === 'decline' ? 'error' : 'primary'} onClick={submit} disabled={!valid}>
          {action.kind === 'approve' ? 'Approve' : action.kind === 'decline' ? 'Decline' : 'Record payment'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
