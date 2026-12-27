import type { ReactNode } from 'react';
import {
  Box, Chip, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography,
} from '@mui/material';
import {
  LOAN_STATUS, REQUEST_KIND, REQUEST_STATUS, formatDate, formatMoney, formatPeriod,
  type CoopLoan, type MemberRequest, type StatementLine,
} from './types';

/** The savings statement: one line per payroll month, the entrance fee and withdrawals, with the running balance. */
export function StatementTable({ lines }: { lines: StatementLine[] }) {
  if (lines.length === 0) {
    return <Typography variant="body2" color="text.secondary">Nothing on the statement yet. Lines appear once payroll for a month is finalized.</Typography>;
  }
  return (
    <TableContainer component={Paper} variant="outlined">
      <Table size="small" aria-label="Savings statement">
        <TableHead>
          <TableRow>
            <TableCell>Date</TableCell><TableCell>Description</TableCell>
            <TableCell align="right">In</TableCell><TableCell align="right">Out</TableCell><TableCell align="right">Balance</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {lines.map((l) => (
            <TableRow key={l.id}>
              <TableCell>{formatDate(l.date)}</TableCell>
              <TableCell>{l.description}</TableCell>
              <TableCell align="right">{l.type === 'SAVINGS' ? formatMoney(l.amount) : l.type === 'ENTRANCE_FEE' ? `(${formatMoney(l.amount)})` : ''}</TableCell>
              <TableCell align="right">{l.type === 'WITHDRAWAL' ? formatMoney(l.amount) : ''}</TableCell>
              <TableCell align="right">{formatMoney(l.balance)}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

/** A cooperative loan, its guarantors and repayment schedule. */
export function LoanCard({ loan, actions }: { loan: CoopLoan; actions?: ReactNode }) {
  const status = LOAN_STATUS[loan.status];
  return (
    <Paper variant="outlined" sx={{ p: 2, mb: 2 }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={1} sx={{ mb: 1 }}>
        <Box>
          <Stack direction="row" spacing={1} alignItems="center">
            <Typography variant="subtitle1" component="h4">Loan #{loan.id}: {formatMoney(loan.principal)}</Typography>
            <Chip size="small" label={status.label} color={status.color} />
          </Stack>
          <Typography variant="body2" color="text.secondary">
            {loan.staffName} · {loan.purpose} · {loan.months} months · {formatMoney(loan.installment)} a month
            {loan.interestRate > 0 ? ` · ${loan.interestRate}% interest, ${formatMoney(loan.totalRepayable)} to repay` : ''}
          </Typography>
          {(loan.status === 'ACTIVE' || loan.status === 'COMPLETED') && (
            <Typography variant="body2">Repaid {formatMoney(loan.repaid)} · outstanding <strong>{formatMoney(loan.outstanding)}</strong></Typography>
          )}
          {loan.decisionNote && <Typography variant="body2" color="text.secondary">Note: {loan.decisionNote}</Typography>}
        </Box>
        {actions && <Box>{actions}</Box>}
      </Stack>
      {loan.guarantors.length > 0 && (
        <Typography variant="body2" sx={{ mb: 1 }}>
          Guarantors:{' '}
          {loan.guarantors.map((g, i) => (
            <span key={g.id}>{i > 0 ? ', ' : ''}{g.staffName} ({g.status === 'PENDING' ? 'not answered' : g.status.toLowerCase()})</span>
          ))}
        </Typography>
      )}
      {loan.schedule.length > 0 && (
        <TableContainer>
          <Table size="small" aria-label={`Repayment schedule for loan ${loan.id}`}>
            <TableHead><TableRow><TableCell>Month</TableCell><TableCell align="right">Amount</TableCell><TableCell>Status</TableCell></TableRow></TableHead>
            <TableBody>
              {loan.schedule.map((s) => (
                <TableRow key={s.period}>
                  <TableCell>{formatPeriod(s.period)}</TableCell>
                  <TableCell align="right">{formatMoney(s.amount)}</TableCell>
                  <TableCell>{s.settled ? 'Deducted' : loan.status === 'ACTIVE' ? 'Due' : 'Planned'}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      )}
    </Paper>
  );
}

export function RequestsTable({ rows, showStaff = false, actions }: {
  rows: MemberRequest[]; showStaff?: boolean; actions?: (r: MemberRequest) => ReactNode;
}) {
  return (
    <TableContainer component={Paper} variant="outlined">
      <Table size="small" aria-label="Member requests">
        <TableHead>
          <TableRow>
            <TableCell>Asked</TableCell>
            {showStaff && <TableCell>Member</TableCell>}
            <TableCell>Request</TableCell><TableCell align="right">Amount</TableCell><TableCell>Status</TableCell>
            {actions && <TableCell align="right">Actions</TableCell>}
          </TableRow>
        </TableHead>
        <TableBody>
          {rows.map((r) => (
            <TableRow key={r.id}>
              <TableCell>{formatDate(r.createdAt)}</TableCell>
              {showStaff && <TableCell>{r.staffName} ({r.staffNumber})<br /><Typography variant="caption">{r.societyName}</Typography></TableCell>}
              <TableCell>
                {REQUEST_KIND[r.kind]}
                {r.reason && <Typography variant="caption" display="block" color="text.secondary">{r.reason}</Typography>}
              </TableCell>
              <TableCell align="right">{formatMoney(r.amount)}{r.kind === 'CHANGE_AMOUNT' ? ' a month' : ''}</TableCell>
              <TableCell>
                <Chip size="small" label={REQUEST_STATUS[r.status].label} color={REQUEST_STATUS[r.status].color} />
                {r.effectivePeriod && r.status === 'APPROVED' && (
                  <Typography variant="caption" display="block">From {formatPeriod(r.effectivePeriod)}</Typography>
                )}
                {r.paidOn && <Typography variant="caption" display="block">Paid {formatDate(r.paidOn)} · {r.paymentReference}</Typography>}
                {r.decisionNote && <Typography variant="caption" display="block" color="text.secondary">{r.decisionNote}</Typography>}
              </TableCell>
              {actions && <TableCell align="right">{actions(r)}</TableCell>}
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </TableContainer>
  );
}
