import { useState } from 'react';
import {
  Box, Button, Chip, Collapse, LinearProgress, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography,
} from '@mui/material';
import { STATUS_COLOR, STATUS_LABEL, monthLabel, naira, type Loan } from './types';

/** One loan: amounts, progress and repayment history. Used on both the staff and the finance pages. */
export function LoanSummary({ loan, showStaff = false, actions }: { loan: Loan; showStaff?: boolean; actions?: React.ReactNode }) {
  const [open, setOpen] = useState(false);
  const started = loan.status === 'ACTIVE' || loan.status === 'COMPLETED';
  const progress = started && loan.totalRepayable > 0 ? Math.min(100, (loan.repaid / loan.totalRepayable) * 100) : 0;

  return (
    <Box sx={{ p: 2, border: 1, borderColor: 'divider', borderRadius: 2 }}>
      <Stack direction="row" justifyContent="space-between" alignItems="flex-start" flexWrap="wrap" gap={1}>
        <Box>
          <Stack direction="row" spacing={1} alignItems="center">
            <Typography sx={{ fontWeight: 700 }}>{loan.kindLabel} #{loan.id}</Typography>
            <Chip size="small" color={STATUS_COLOR[loan.status]} label={STATUS_LABEL[loan.status]} />
          </Stack>
          {showStaff && <Typography variant="body2">{loan.staffName} ({loan.staffNumber})</Typography>}
          <Typography variant="body2" color="text.secondary">
            {naira(loan.principal)} over {loan.months} {loan.months === 1 ? 'month' : 'months'}
            {loan.interestRate > 0 && ` at ${loan.interestRate}% (${naira(loan.totalRepayable)} in all)`}
            {' · '}{naira(loan.installment)} a month
          </Typography>
          {loan.purpose && <Typography variant="body2" color="text.secondary">Purpose: {loan.purpose}</Typography>}
          {loan.decisionComment && (
            <Typography variant="body2" color={loan.status === 'REJECTED' ? 'error' : 'text.secondary'}>
              {loan.status === 'REJECTED' ? 'Reason: ' : 'Note: '}{loan.decisionComment}
            </Typography>
          )}
        </Box>
        {actions && <Stack direction="row" spacing={1}>{actions}</Stack>}
      </Stack>

      {started && (
        <Box sx={{ mt: 1.5 }}>
          <LinearProgress variant="determinate" value={progress} sx={{ height: 8, borderRadius: 4 }} aria-label="Repaid so far" />
          <Stack direction="row" justifyContent="space-between" flexWrap="wrap" sx={{ mt: 0.5 }}>
            <Typography variant="caption">Repaid {naira(loan.repaid)}</Typography>
            <Typography variant="caption">
              {loan.status === 'ACTIVE'
                ? `${naira(loan.outstanding)} left · deductions ${monthLabel(loan.startPeriod)} to ${monthLabel(loan.endPeriod)}`
                : 'Fully repaid'}
            </Typography>
          </Stack>
          {loan.repayments.length > 0 && (
            <>
              <Button size="small" onClick={() => setOpen(!open)} sx={{ mt: 0.5 }}>
                {open ? 'Hide repayments' : `Show repayments (${loan.repayments.length})`}
              </Button>
              <Collapse in={open}>
                <Table size="small">
                  <TableHead>
                    <TableRow><TableCell>Date</TableCell><TableCell>How</TableCell><TableCell align="right">Amount</TableCell></TableRow>
                  </TableHead>
                  <TableBody>
                    {loan.repayments.map((r) => (
                      <TableRow key={r.id}>
                        <TableCell>{r.paidOn}</TableCell>
                        <TableCell>{r.source === 'PAYROLL' ? `Payroll, ${monthLabel(r.period)}` : r.note ?? 'Paid directly'}</TableCell>
                        <TableCell align="right">{naira(r.amount)}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Collapse>
            </>
          )}
        </Box>
      )}
    </Box>
  );
}
