import { useCallback, useEffect, useState, type ChangeEvent, type ReactNode } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem, Paper, Stack,
  Switch, Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import SavingsIcon from '@mui/icons-material/SavingsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { LoanCard, RequestsTable, StatementTable } from './CooperativeParts';
import {
  MEMBERSHIP_STATUS, downloadContributionsCsv, errorMessage, formatDate, formatMoney, formatPeriod, thisMonth, today,
  type Contributions, type CoopLoan, type MemberRequest, type Membership, type MembershipDetail, type Society, type SocietyInput,
} from './types';

type TabKey = 'members' | 'requests' | 'loans' | 'contributions' | 'societies';
type Decision = { title: string; path: string; required: boolean; confirmText: string; success: string };

/** The cooperative officer's desk: members and applications, member requests, loans, monthly contributions and societies. */
export function CooperativePage() {
  const [tab, setTab] = useState<TabKey>('members');
  const [societies, setSocieties] = useState<Society[] | null>(null);
  const [members, setMembers] = useState<Membership[] | null>(null);
  const [requests, setRequests] = useState<MemberRequest[] | null>(null);
  const [loans, setLoans] = useState<CoopLoan[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [decision, setDecision] = useState<Decision | null>(null);
  const [paying, setPaying] = useState<MemberRequest | null>(null);
  const [editing, setEditing] = useState<Society | 'new' | null>(null);
  const [viewing, setViewing] = useState<MembershipDetail | null>(null);

  const load = useCallback(() => {
    Promise.all([
      httpClient.get<Society[]>('/api/cooperative/societies'),
      httpClient.get<Membership[]>('/api/cooperative/members'),
      httpClient.get<MemberRequest[]>('/api/cooperative/requests'),
      httpClient.get<CoopLoan[]>('/api/cooperative/loans'),
    ]).then(([s, m, r, l]) => {
      setSocieties(s.data);
      setMembers(m.data);
      setRequests(r.data);
      setLoans(l.data);
    }).catch((e) => setError(errorMessage(e, 'Could not load the cooperative records.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function done(message: string) {
    setDecision(null);
    setPaying(null);
    setEditing(null);
    setError(null);
    setNotice(message);
    load();
  }

  async function openMember(id: number) {
    try {
      setViewing((await httpClient.get<MembershipDetail>(`/api/cooperative/members/${id}`)).data);
    } catch (e) {
      setError(errorMessage(e, 'Could not load the member.'));
    }
  }

  const applications = members?.filter((m) => m.status === 'APPLIED') ?? [];
  const active = members?.filter((m) => m.status === 'ACTIVE') ?? [];
  const pendingRequests = requests?.filter((r) => r.status === 'PENDING' || (r.kind === 'WITHDRAWAL' && r.status === 'APPROVED')).length ?? 0;
  const loansToDecide = loans?.filter((l) => l.status === 'PENDING_APPROVAL').length ?? 0;

  const decide = (title: string, path: string, required: boolean, confirmText: string, success: string) =>
    setDecision({ title, path, required, confirmText, success });

  return (
    <Box>
      <PageHeader title="Cooperative" subtitle="Staff cooperative societies: members, savings through payroll, loans and requests" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {societies === null && !error && <LoadingState />}

      {societies && (
        <>
          <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
            <Tab value="members" label={`Members (${active.length})${applications.length ? ` · ${applications.length} to approve` : ''}`} />
            <Tab value="requests" label={`Requests (${pendingRequests})`} />
            <Tab value="loans" label={`Loans (${loansToDecide})`} />
            <Tab value="contributions" label="Contributions" />
            <Tab value="societies" label="Societies" />
          </Tabs>

          {tab === 'members' && (
            <>
              {societies.length === 0 && (
                <EmptyState icon={<SavingsIcon />} title="No society yet" description="Add a cooperative society so staff can join."
                  action={<Button variant="contained" onClick={() => { setTab('societies'); setEditing('new'); }}>Add a society</Button>} />
              )}
              {applications.length > 0 && (
                <Box sx={{ mb: 3 }}>
                  <Typography variant="h6" component="h2" gutterBottom>Applications to join</Typography>
                  <MembersTable rows={applications} onOpen={openMember} actions={(m) => (
                    <Stack direction="row" spacing={1} justifyContent="flex-end">
                      <Button size="small" variant="contained" onClick={() => decide(`Approve ${m.staffName}`, `/api/cooperative/members/${m.id}/approve`, false, 'Approve', `${m.staffName} is now a member.`)}>Approve</Button>
                      <Button size="small" color="error" onClick={() => decide(`Decline ${m.staffName}`, `/api/cooperative/members/${m.id}/decline`, true, 'Decline', 'Application declined.')}>Decline</Button>
                    </Stack>
                  )} />
                </Box>
              )}
              {active.length > 0 && (
                <>
                  <Typography variant="h6" component="h2" gutterBottom>Members</Typography>
                  <MembersTable rows={active} onOpen={openMember} />
                </>
              )}
            </>
          )}

          {tab === 'requests' && (
            requests && requests.length > 0 ? (
              <RequestsTable rows={requests} showStaff actions={(r) => (
                <Stack direction="row" spacing={1} justifyContent="flex-end">
                  {r.status === 'PENDING' && (
                    <>
                      <Button size="small" variant="contained" onClick={() => decide('Approve request', `/api/cooperative/requests/${r.id}/approve`, false, 'Approve', 'Request approved.')}>Approve</Button>
                      <Button size="small" color="error" onClick={() => decide('Decline request', `/api/cooperative/requests/${r.id}/decline`, true, 'Decline', 'Request declined.')}>Decline</Button>
                    </>
                  )}
                  {r.kind === 'WITHDRAWAL' && r.status === 'APPROVED' && (
                    <Button size="small" variant="outlined" onClick={() => setPaying(r)}>Record payment</Button>
                  )}
                </Stack>
              )} />
            ) : <EmptyState bare title="No requests yet" />
          )}

          {tab === 'loans' && (
            loans && loans.length > 0 ? loans.map((l) => (
              <LoanCard key={l.id} loan={l} actions={l.status === 'PENDING_APPROVAL' ? (
                <Stack direction="row" spacing={1}>
                  <Button size="small" variant="contained" onClick={() => decide(`Approve loan #${l.id}`, `/api/cooperative/loans/${l.id}/approve`, false, 'Approve', 'Loan approved. Repayments start with the next payroll.')}>Approve</Button>
                  <Button size="small" color="error" onClick={() => decide(`Decline loan #${l.id}`, `/api/cooperative/loans/${l.id}/decline`, true, 'Decline', 'Loan declined.')}>Decline</Button>
                </Stack>
              ) : l.status === 'AWAITING_GUARANTORS' ? (
                <Button size="small" color="error" onClick={() => decide(`Decline loan #${l.id}`, `/api/cooperative/loans/${l.id}/decline`, true, 'Decline', 'Loan declined.')}>Decline</Button>
              ) : undefined} />
            )) : <EmptyState bare title="No cooperative loans yet" />
          )}

          {tab === 'contributions' && <ContributionsTab societies={societies} onError={setError} />}

          {tab === 'societies' && (
            <>
              <Stack direction="row" justifyContent="flex-end" sx={{ mb: 1 }}>
                <Button variant="contained" onClick={() => setEditing('new')}>Add a society</Button>
              </Stack>
              <TableContainer component={Paper}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Society</TableCell><TableCell align="right">Minimum a month</TableCell><TableCell align="right">Entrance fee</TableCell>
                      <TableCell>Loans</TableCell><TableCell align="right">Members</TableCell><TableCell />
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {societies.map((s) => (
                      <TableRow key={s.id}>
                        <TableCell>{s.name}{s.registrationNumber ? ` (${s.registrationNumber})` : ''}{!s.active && <Chip size="small" label="Closed to new members" sx={{ ml: 1 }} />}</TableCell>
                        <TableCell align="right">{formatMoney(s.monthlyMinimum)}</TableCell>
                        <TableCell align="right">{formatMoney(s.entranceFee)}</TableCell>
                        <TableCell>Up to {s.loanMultiple}× savings, {s.maxLoanMonths} months, {s.loanInterestRate}% interest, {s.guarantorsRequired} guarantor(s)</TableCell>
                        <TableCell align="right">{s.members}</TableCell>
                        <TableCell align="right"><Button size="small" onClick={() => setEditing(s)}>Edit</Button></TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            </>
          )}
        </>
      )}

      {decision && <DecisionDialog decision={decision} onClose={() => setDecision(null)} onDone={done} />}
      {paying && <PaymentDialog request={paying} onClose={() => setPaying(null)} onDone={done} />}
      {editing && <SocietyDialog society={editing === 'new' ? null : editing} onClose={() => setEditing(null)} onDone={done} />}
      {viewing && (
        <Dialog open onClose={() => setViewing(null)} fullWidth maxWidth="md">
          <DialogTitle>{viewing.membership.staffName} · {viewing.membership.societyName}</DialogTitle>
          <DialogContent>
            <Typography variant="body2" sx={{ mb: 2 }}>
              Balance <strong>{formatMoney(viewing.membership.balance)}</strong> · {formatMoney(viewing.membership.currentMonthlyAmount)} a month
              {viewing.membership.startPeriod ? ` since ${formatPeriod(viewing.membership.startPeriod)}` : ''}
            </Typography>
            <StatementTable lines={viewing.statement} />
            {viewing.loans.length > 0 && <Box sx={{ mt: 2 }}>{viewing.loans.map((l) => <LoanCard key={l.id} loan={l} />)}</Box>}
          </DialogContent>
          <DialogActions><Button onClick={() => setViewing(null)}>Close</Button></DialogActions>
        </Dialog>
      )}
    </Box>
  );
}

function MembersTable({ rows, onOpen, actions }: { rows: Membership[]; onOpen: (id: number) => void; actions?: (m: Membership) => ReactNode }) {
  return (
    <TableContainer component={Paper} sx={{ mb: 2 }}>
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Member</TableCell><TableCell>Society</TableCell><TableCell align="right">Monthly</TableCell>
            <TableCell align="right">Balance</TableCell><TableCell align="right">Loans owed</TableCell><TableCell>Status</TableCell>
            <TableCell align="right">{actions ? 'Decision' : ''}</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((m) => (
            <TableRow key={m.id}>
              <TableCell>
                <Button size="small" onClick={() => onOpen(m.id)} sx={{ p: 0, textTransform: 'none' }}>{m.staffName}</Button> ({m.staffNumber})
                {m.standingDeductionWarning && <Alert severity="warning" sx={{ mt: 0.5, py: 0 }}>{m.standingDeductionWarning}</Alert>}
              </TableCell>
              <TableCell>{m.societyName}</TableCell>
              <TableCell align="right">{formatMoney(m.currentMonthlyAmount)}</TableCell>
              <TableCell align="right">{formatMoney(m.balance)}</TableCell>
              <TableCell align="right">{m.loanOutstanding > 0 ? formatMoney(m.loanOutstanding) : '—'}</TableCell>
              <TableCell>
                <Chip size="small" label={MEMBERSHIP_STATUS[m.status].label} color={MEMBERSHIP_STATUS[m.status].color} />
                <Typography variant="caption" display="block">Applied {formatDate(m.appliedOn)}</Typography>
              </TableCell>
              <TableCell align="right">{actions?.(m)}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

function ContributionsTab({ societies, onError }: { societies: Society[]; onError: (m: string) => void }) {
  const [period, setPeriod] = useState(thisMonth());
  const [societyId, setSocietyId] = useState<number | ''>('');
  const [data, setData] = useState<Contributions | null>(null);

  useEffect(() => {
    if (!/^\d{4}-\d{2}$/.test(period)) return;
    const params: Record<string, string | number> = { period };
    if (societyId !== '') params.societyId = societyId;
    httpClient.get<Contributions>('/api/cooperative/contributions', { params })
      .then((r) => setData(r.data))
      .catch((e) => onError(errorMessage(e, 'Could not load the contributions.')));
  }, [period, societyId, onError]);

  return (
    <Box>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }} alignItems={{ sm: 'center' }}>
        <TextField label="Month" type="month" size="small" value={period} onChange={(e) => setPeriod(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField select label="Society" size="small" sx={{ minWidth: 220 }} value={societyId} onChange={(e) => setSocietyId(e.target.value === '' ? '' : Number(e.target.value))}>
          <MenuItem value="">All societies</MenuItem>
          {societies.map((s) => <MenuItem key={s.id} value={s.id}>{s.name}</MenuItem>)}
        </TextField>
        <Button variant="outlined" onClick={() => downloadContributionsCsv(period, societyId).catch((e) => onError(errorMessage(e, 'Could not download the CSV.')))}>Export CSV</Button>
      </Stack>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>What finalized payroll deducted for {formatPeriod(period)}. A month shows here once its payroll run is finalized.</Typography>
      {data && data.rows.length === 0 && <EmptyState bare title="Nothing deducted for this month" />}
      {data && data.rows.length > 0 && (
        <TableContainer component={Paper}>
          <Table size="small" aria-label="Contributions">
            <TableHead>
              <TableRow>
                <TableCell>Member</TableCell><TableCell>Society</TableCell><TableCell align="right">Savings</TableCell>
                <TableCell align="right">Entrance fee</TableCell><TableCell align="right">Loan repayment</TableCell><TableCell align="right">Total</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {data.rows.map((r) => (
                <TableRow key={r.membershipId}>
                  <TableCell>{r.staffName} ({r.staffNumber})</TableCell><TableCell>{r.societyName}</TableCell>
                  <TableCell align="right">{formatMoney(r.savings)}</TableCell><TableCell align="right">{formatMoney(r.entranceFee)}</TableCell>
                  <TableCell align="right">{formatMoney(r.loanRepayment)}</TableCell><TableCell align="right">{formatMoney(r.total)}</TableCell>
                </TableRow>
              ))}
              <TableRow>
                <TableCell colSpan={2}><strong>Total</strong></TableCell>
                <TableCell align="right"><strong>{formatMoney(data.totalSavings)}</strong></TableCell>
                <TableCell align="right"><strong>{formatMoney(data.totalEntranceFees)}</strong></TableCell>
                <TableCell align="right"><strong>{formatMoney(data.totalLoanRepayments)}</strong></TableCell>
                <TableCell align="right"><strong>{formatMoney(data.total)}</strong></TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </TableContainer>
      )}
    </Box>
  );
}

function DecisionDialog({ decision, onClose, onDone }: { decision: Decision; onClose: () => void; onDone: (m: string) => void }) {
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  async function submit() {
    setSaving(true);
    try {
      await httpClient.post(decision.path, { note: note.trim() || null });
      onDone(decision.success);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the decision.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{decision.title}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <TextField label={decision.required ? 'Reason (the member will see it)' : 'Note (optional)'} fullWidth multiline minRows={2}
          margin="normal" value={note} onChange={(e) => setNote(e.target.value)} slotProps={{ htmlInput: { maxLength: 500 } }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" color={decision.required ? 'error' : 'primary'} onClick={submit}
          disabled={saving || (decision.required && note.trim() === '')}>{decision.confirmText}</Button>
      </DialogActions>
    </Dialog>
  );
}

function PaymentDialog({ request, onClose, onDone }: { request: MemberRequest; onClose: () => void; onDone: (m: string) => void }) {
  const [paidOn, setPaidOn] = useState(today());
  const [reference, setReference] = useState('');
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    try {
      await httpClient.post(`/api/cooperative/requests/${request.id}/paid`, { paidOn, reference: reference.trim() });
      onDone('Payment recorded. It now shows on the member\'s statement.');
    } catch (e) {
      setError(errorMessage(e, 'Could not record the payment.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Record payment of {formatMoney(request.amount)} to {request.staffName}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <TextField label="Paid on" type="date" fullWidth margin="normal" value={paidOn} onChange={(e) => setPaidOn(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField label="Payment reference" fullWidth margin="normal" value={reference} onChange={(e) => setReference(e.target.value)} slotProps={{ htmlInput: { maxLength: 100 } }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={!paidOn || reference.trim() === ''}>Record payment</Button>
      </DialogActions>
    </Dialog>
  );
}

const EMPTY_SOCIETY: SocietyInput = {
  name: '', registrationNumber: '', monthlyMinimum: 5000, entranceFee: 0, loanMultiple: 2, maxLoanMonths: 24,
  loanInterestRate: 0, guarantorsRequired: 2, active: true,
};

function SocietyDialog({ society, onClose, onDone }: { society: Society | null; onClose: () => void; onDone: (m: string) => void }) {
  const [form, setForm] = useState<SocietyInput>(society ? { ...society, registrationNumber: society.registrationNumber ?? '' } : EMPTY_SOCIETY);
  const [error, setError] = useState<string | null>(null);
  const num = (k: keyof SocietyInput) => (e: ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: Number(e.target.value) });

  async function submit() {
    try {
      const body = { ...form, name: form.name.trim(), registrationNumber: form.registrationNumber.trim() || null };
      if (society) await httpClient.put(`/api/cooperative/societies/${society.id}`, body);
      else await httpClient.post('/api/cooperative/societies', body);
      onDone(society ? 'Society updated.' : 'Society added. Staff can now apply to join.');
    } catch (e) {
      setError(errorMessage(e, 'Could not save the society.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{society ? `Edit ${society.name}` : 'Add a cooperative society'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        <TextField label="Name" fullWidth margin="dense" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} />
        <TextField label="Registration number" fullWidth margin="dense" value={form.registrationNumber} onChange={(e) => setForm({ ...form, registrationNumber: e.target.value })} />
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
          <TextField label="Minimum monthly savings" type="number" fullWidth margin="dense" value={form.monthlyMinimum} onChange={num('monthlyMinimum')} />
          <TextField label="Entrance fee" type="number" fullWidth margin="dense" value={form.entranceFee} onChange={num('entranceFee')} />
        </Stack>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
          <TextField label="Loan limit (× savings)" type="number" fullWidth margin="dense" value={form.loanMultiple} onChange={num('loanMultiple')} />
          <TextField label="Longest loan (months)" type="number" fullWidth margin="dense" value={form.maxLoanMonths} onChange={num('maxLoanMonths')} />
        </Stack>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
          <TextField label="Loan interest (% flat)" type="number" fullWidth margin="dense" value={form.loanInterestRate} onChange={num('loanInterestRate')} />
          <TextField label="Guarantors needed" type="number" fullWidth margin="dense" value={form.guarantorsRequired} onChange={num('guarantorsRequired')} />
        </Stack>
        <FormControlLabel control={<Switch checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />} label="Open to new members" />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={form.name.trim() === '' || !(form.monthlyMinimum > 0)}>Save</Button>
      </DialogActions>
    </Dialog>
  );
}
