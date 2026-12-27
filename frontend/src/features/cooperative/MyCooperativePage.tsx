import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle,
  FormControlLabel, FormGroup, Grid, Stack, TextField, Typography,
} from '@mui/material';
import SavingsIcon from '@mui/icons-material/SavingsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { LoanCard, RequestsTable, StatementTable } from './CooperativeParts';
import {
  MEMBERSHIP_STATUS, errorMessage, formatMoney, formatPeriod, installmentFor, totalRepayable,
  type MembershipDetail, type MyCooperative, type Society,
} from './types';

type Dialogs =
  | { kind: 'join'; society: Society }
  | { kind: 'change'; detail: MembershipDetail }
  | { kind: 'withdraw'; detail: MembershipDetail }
  | { kind: 'loan'; detail: MembershipDetail };

/** A member's cooperative savings: balance and statement, loans and their schedules, requests, and guarantees asked of them. */
export function MyCooperativePage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyCooperative | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [dialog, setDialog] = useState<Dialogs | null>(null);

  const load = useCallback(() => {
    httpClient.get<MyCooperative>('/api/cooperative/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your cooperative records.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function done(message: string) {
    setDialog(null);
    setError(null);
    setNotice(message);
    load();
  }

  async function post(path: string, body: unknown, message: string, fallback: string) {
    try {
      await httpClient.post(path, body);
      done(message);
    } catch (e) {
      setError(errorMessage(e, fallback));
    }
  }

  async function answer(guarantorId: number, accept: boolean) {
    if (!accept) {
      const ok = await confirm({ title: 'Decline to guarantee?', message: 'The loan application will close and the member will be told.', confirmText: 'Decline', tone: 'danger' });
      if (!ok) return;
    }
    await post(`/api/cooperative/mine/guarantees/${guarantorId}`, { accept },
      accept ? 'Thank you. You are now a guarantor for this loan.' : 'You declined to guarantee the loan.', 'Could not record your answer.');
  }

  const joinedIds = new Set(data?.memberships.filter((m) => m.membership.status === 'APPLIED' || m.membership.status === 'ACTIVE')
    .map((m) => m.membership.societyId) ?? []);
  const toJoin = data?.societies.filter((s) => !joinedIds.has(s.id)) ?? [];
  const shown = data?.memberships.filter((m) => m.membership.status === 'APPLIED' || m.membership.status === 'ACTIVE') ?? [];

  return (
    <Box>
      <PageHeader title="My cooperative" subtitle="Savings deducted from your salary, cooperative loans and your requests" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {data === null && !error && <LoadingState variant="cards" rows={2} />}

      {data && data.guaranteeAsks.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <CardContent>
            <Typography variant="h6" component="h2" gutterBottom>Guarantees asked of you</Typography>
            {data.guaranteeAsks.map((g) => (
              <Stack key={g.guarantorId} direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={1} sx={{ py: 1 }}>
                <Typography variant="body2">
                  <strong>{g.borrowerName}</strong> asks you to guarantee a {formatMoney(g.principal)} loan from {g.societyName} over {g.months} months ({g.purpose}).
                  If they do not repay, the society may look to you.
                </Typography>
                <Stack direction="row" spacing={1}>
                  <Button variant="contained" size="small" onClick={() => answer(g.guarantorId, true)}>Confirm</Button>
                  <Button color="error" size="small" onClick={() => answer(g.guarantorId, false)}>Decline</Button>
                </Stack>
              </Stack>
            ))}
          </CardContent>
        </Card>
      )}

      {shown.map((d) => <MembershipSection key={d.membership.id} detail={d} onOpen={setDialog} onPost={post} confirm={confirm} />)}

      {data && toJoin.length > 0 && (
        <Box sx={{ mb: 3 }}>
          <Typography variant="h6" component="h2" gutterBottom>{shown.length > 0 ? 'Other societies' : 'Join a cooperative society'}</Typography>
          <Grid container spacing={2}>
            {toJoin.map((s) => (
              <Grid key={s.id} size={{ xs: 12, md: 6 }}>
                <Card variant="outlined">
                  <CardContent>
                    <Typography variant="subtitle1" component="h3">{s.name}</Typography>
                    {s.registrationNumber && <Typography variant="caption" color="text.secondary">Reg. no. {s.registrationNumber}</Typography>}
                    <Typography variant="body2" sx={{ mt: 1 }}>
                      Save at least {formatMoney(s.monthlyMinimum)} a month{s.entranceFee > 0 ? `; entrance fee ${formatMoney(s.entranceFee)} once` : ''}.
                      Borrow up to {s.loanMultiple}× your savings over up to {s.maxLoanMonths} months
                      {s.guarantorsRequired > 0 ? ` with ${s.guarantorsRequired} member guarantor${s.guarantorsRequired === 1 ? '' : 's'}` : ''}.
                    </Typography>
                    <Button sx={{ mt: 1.5 }} variant="contained" onClick={() => setDialog({ kind: 'join', society: s })}>Apply to join</Button>
                  </CardContent>
                </Card>
              </Grid>
            ))}
          </Grid>
        </Box>
      )}

      {data && shown.length === 0 && toJoin.length === 0 && (
        <EmptyState bare icon={<SavingsIcon />} title="No cooperative society is open yet" description="The cooperative officer has not set one up." />
      )}

      {dialog?.kind === 'join' && (
        <AmountDialog title={`Join ${dialog.society.name}`} label="Monthly savings" min={dialog.society.monthlyMinimum}
          help={`At least ${formatMoney(dialog.society.monthlyMinimum)}. Deducted from your salary every month once the officer approves.`}
          submitText="Apply" onClose={() => setDialog(null)}
          onSubmit={(amount) => post('/api/cooperative/mine/join', { societyId: dialog.society.id, monthlyAmount: amount },
            'Application sent. The cooperative officer will review it.', 'Could not send the application.')} />
      )}
      {dialog?.kind === 'change' && (
        <AmountDialog title="Change monthly savings" label="New monthly amount" min={0.01} withReason
          help="Takes effect from the next payroll month after the officer approves it."
          submitText="Send request" onClose={() => setDialog(null)}
          onSubmit={(amount, reason) => post(`/api/cooperative/mine/memberships/${dialog.detail.membership.id}/change-amount`,
            { monthlyAmount: amount, reason }, 'Request sent to the cooperative officer.', 'Could not send the request.')} />
      )}
      {dialog?.kind === 'withdraw' && (
        <AmountDialog title="Withdraw savings" label="Amount" min={0.01} max={dialog.detail.withdrawable} withReason reasonRequired
          help={`You can withdraw up to ${formatMoney(dialog.detail.withdrawable)}. It is paid to you outside payroll once approved.`}
          submitText="Send request" onClose={() => setDialog(null)}
          onSubmit={(amount, reason) => post(`/api/cooperative/mine/memberships/${dialog.detail.membership.id}/withdraw`,
            { amount, reason }, 'Withdrawal request sent to the cooperative officer.', 'Could not send the request.')} />
      )}
      {dialog?.kind === 'loan' && (
        <LoanDialog detail={dialog.detail} onClose={() => setDialog(null)}
          onSubmit={(body) => post(`/api/cooperative/mine/memberships/${dialog.detail.membership.id}/loans`, body,
            dialog.detail.loanLimit?.guarantorsRequired ? 'Application sent. Your guarantors have been asked to confirm.' : 'Application sent to the cooperative officer.',
            'Could not send the application.')} />
      )}
    </Box>
  );
}

function MembershipSection({ detail, onOpen, onPost, confirm }: {
  detail: MembershipDetail;
  onOpen: (d: Dialogs) => void;
  onPost: (path: string, body: unknown, message: string, fallback: string) => Promise<void>;
  confirm: ReturnType<typeof useConfirm>;
}) {
  const m = detail.membership;
  const active = m.status === 'ACTIVE';
  const openLoan = detail.loans.some((l) => l.status === 'AWAITING_GUARANTORS' || l.status === 'PENDING_APPROVAL');

  async function cancel(path: string, what: string) {
    const ok = await confirm({ title: `Cancel this ${what}?`, message: 'You can send a new one later.', confirmText: 'Cancel it', tone: 'danger' });
    if (ok) await onPost(path, undefined, `Your ${what} was cancelled.`, `Could not cancel the ${what}.`);
  }

  return (
    <Card sx={{ mb: 3 }}>
      <CardContent>
        <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={1} sx={{ mb: 2 }}>
          <Box>
            <Stack direction="row" spacing={1} alignItems="center">
              <Typography variant="h6" component="h2">{m.societyName}</Typography>
              <Chip size="small" label={MEMBERSHIP_STATUS[m.status].label} color={MEMBERSHIP_STATUS[m.status].color} />
            </Stack>
            {active ? (
              <>
                <Typography variant="h4" component="p" sx={{ mt: 1 }}>{formatMoney(m.balance)}</Typography>
                <Typography variant="body2" color="text.secondary">
                  Savings balance · {formatMoney(m.currentMonthlyAmount)} a month from your salary since {formatPeriod(m.startPeriod)}
                  {m.entranceFee > 0 ? (m.entranceFeePaid ? ' · entrance fee paid' : ` · entrance fee of ${formatMoney(m.entranceFee)} due with the next payroll`) : ''}
                </Typography>
                {m.loanOutstanding > 0 && <Typography variant="body2">Owed on cooperative loans: {formatMoney(m.loanOutstanding)}</Typography>}
              </>
            ) : (
              <Typography variant="body2" color="text.secondary">
                You asked to save {formatMoney(m.monthlyAmount)} a month. The cooperative officer will review your application.
              </Typography>
            )}
          </Box>
          <Stack direction={{ xs: 'row', sm: 'column' }} spacing={1} alignItems="flex-end">
            {active && <Button variant="contained" size="small" onClick={() => onOpen({ kind: 'loan', detail })} disabled={openLoan || !detail.loanLimit || detail.loanLimit.available <= 0}>Apply for a loan</Button>}
            {active && <Button size="small" onClick={() => onOpen({ kind: 'change', detail })}>Change monthly amount</Button>}
            {active && <Button size="small" onClick={() => onOpen({ kind: 'withdraw', detail })} disabled={detail.withdrawable <= 0}>Withdraw savings</Button>}
            {!active && <Button size="small" color="error" onClick={() => cancel(`/api/cooperative/mine/memberships/${m.id}/cancel`, 'application')}>Cancel application</Button>}
          </Stack>
        </Stack>

        {active && (
          <>
            <Typography variant="subtitle1" component="h3" gutterBottom>Statement</Typography>
            <StatementTable lines={detail.statement} />
          </>
        )}

        {detail.loans.length > 0 && (
          <Box sx={{ mt: 3 }}>
            <Typography variant="subtitle1" component="h3" gutterBottom>Loans</Typography>
            {detail.loans.map((l) => (
              <LoanCard key={l.id} loan={l} actions={(l.status === 'AWAITING_GUARANTORS' || l.status === 'PENDING_APPROVAL') && (
                <Button size="small" color="error" onClick={() => cancel(`/api/cooperative/mine/loans/${l.id}/cancel`, 'loan application')}>Cancel</Button>
              )} />
            ))}
          </Box>
        )}

        {detail.requests.length > 0 && (
          <Box sx={{ mt: 3 }}>
            <Typography variant="subtitle1" component="h3" gutterBottom>Requests</Typography>
            <RequestsTable rows={detail.requests} actions={(r) => r.status === 'PENDING' && (
              <Button size="small" color="error" onClick={() => cancel(`/api/cooperative/mine/requests/${r.id}/cancel`, 'request')}>Cancel</Button>
            )} />
          </Box>
        )}
      </CardContent>
    </Card>
  );
}

function AmountDialog({ title, label, help, min, max, withReason = false, reasonRequired = false, submitText, onClose, onSubmit }: {
  title: string; label: string; help: string; min: number; max?: number; withReason?: boolean; reasonRequired?: boolean;
  submitText: string; onClose: () => void; onSubmit: (amount: number, reason: string) => Promise<void>;
}) {
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  const [saving, setSaving] = useState(false);
  const value = Number(amount);
  const tooLow = amount !== '' && value < min;
  const tooHigh = max !== undefined && value > max;
  const valid = amount !== '' && value > 0 && !tooLow && !tooHigh && (!reasonRequired || reason.trim() !== '');

  async function submit() {
    setSaving(true);
    try { await onSubmit(value, reason.trim()); } finally { setSaving(false); }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        <TextField label={label} type="number" fullWidth margin="normal" value={amount} onChange={(e) => setAmount(e.target.value)}
          error={tooLow || tooHigh} helperText={tooLow ? `At least ${formatMoney(min)}` : tooHigh ? `At most ${formatMoney(max)}` : help}
          slotProps={{ htmlInput: { min, step: '0.01' } }} />
        {withReason && (
          <TextField label={reasonRequired ? 'Reason' : 'Reason (optional)'} fullWidth margin="normal" multiline minRows={2}
            value={reason} onChange={(e) => setReason(e.target.value)} slotProps={{ htmlInput: { maxLength: 500 } }} />
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={!valid || saving}>{submitText}</Button>
      </DialogActions>
    </Dialog>
  );
}

function LoanDialog({ detail, onClose, onSubmit }: {
  detail: MembershipDetail; onClose: () => void;
  onSubmit: (body: { amount: number; months: number; purpose: string; guarantorMembershipIds: number[] }) => Promise<void>;
}) {
  const limit = detail.loanLimit!;
  const [amount, setAmount] = useState('');
  const [months, setMonths] = useState('6');
  const [purpose, setPurpose] = useState('');
  const [chosen, setChosen] = useState<number[]>([]);
  const [saving, setSaving] = useState(false);
  const value = Number(amount);
  const n = Number(months);
  const total = totalRepayable(value, limit.interestRate);
  const installment = installmentFor(total, n);
  const tooMuch = value > limit.available;
  const badMonths = !(n >= 1 && n <= limit.maxMonths);
  const valid = value > 0 && !tooMuch && !badMonths && purpose.trim() !== '' && chosen.length === limit.guarantorsRequired;

  function toggle(id: number) {
    setChosen((c) => (c.includes(id) ? c.filter((x) => x !== id) : [...c, id]));
  }

  async function submit() {
    setSaving(true);
    try { await onSubmit({ amount: value, months: n, purpose: purpose.trim(), guarantorMembershipIds: chosen }); } finally { setSaving(false); }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Apply for a loan from {detail.membership.societyName}</DialogTitle>
      <DialogContent>
        <Typography variant="body2" sx={{ mb: 1 }}>
          You can borrow up to <strong>{formatMoney(limit.available)}</strong>: {limit.multiple}× your savings of {formatMoney(limit.balance)}
          {limit.outstanding > 0 ? `, less ${formatMoney(limit.outstanding)} you still owe` : ''}.
        </Typography>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
          <TextField label="Amount" type="number" fullWidth margin="normal" value={amount} onChange={(e) => setAmount(e.target.value)}
            error={tooMuch} helperText={tooMuch ? `At most ${formatMoney(limit.available)}` : ' '} />
          <TextField label="Months to repay" type="number" fullWidth margin="normal" value={months} onChange={(e) => setMonths(e.target.value)}
            error={badMonths} helperText={`1 to ${limit.maxMonths}`} />
        </Stack>
        <TextField label="Purpose" fullWidth margin="normal" value={purpose} onChange={(e) => setPurpose(e.target.value)}
          slotProps={{ htmlInput: { maxLength: 500 } }} />
        {value > 0 && !badMonths && (
          <Alert severity="info" sx={{ my: 1 }}>
            {limit.interestRate > 0 ? `With ${limit.interestRate}% interest you repay ${formatMoney(total)}: ` : ''}
            about {formatMoney(installment)} a month deducted from your salary.
          </Alert>
        )}
        {limit.guarantorsRequired > 0 && (
          <>
            <Typography variant="subtitle2" sx={{ mt: 1 }}>
              Choose {limit.guarantorsRequired} guarantor{limit.guarantorsRequired === 1 ? '' : 's'} ({chosen.length} chosen). They will be asked to confirm.
            </Typography>
            {detail.possibleGuarantors.length < limit.guarantorsRequired && (
              <Alert severity="warning" sx={{ my: 1 }}>There are not enough other members to guarantee a loan yet.</Alert>
            )}
            <FormGroup sx={{ maxHeight: 220, overflowY: 'auto' }}>
              {detail.possibleGuarantors.map((g) => (
                <FormControlLabel key={g.membershipId} label={`${g.staffName} (${g.staffNumber})`}
                  control={<Checkbox checked={chosen.includes(g.membershipId)} onChange={() => toggle(g.membershipId)}
                    disabled={!chosen.includes(g.membershipId) && chosen.length >= limit.guarantorsRequired} />} />
              ))}
            </FormGroup>
          </>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button variant="contained" onClick={submit} disabled={!valid || saving}>Apply</Button>
      </DialogActions>
    </Dialog>
  );
}
