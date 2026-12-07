import { Divider, Stack, Typography } from '@mui/material';
import { money, type Payslip } from './types';

export function PayslipDetail({ payslip }: { payslip: Payslip }) {
  const allowances = payslip.lines.filter((l) => l.componentType === 'ALLOWANCE');
  const deductions = payslip.lines.filter((l) => l.componentType === 'DEDUCTION');
  const row = (label: string, amount: number, bold = false) => (
    <Stack direction="row" justifyContent="space-between" key={label}>
      <Typography fontWeight={bold ? 700 : 400}>{label}</Typography>
      <Typography fontWeight={bold ? 700 : 400}>{money(amount)}</Typography>
    </Stack>
  );
  return (
    <Stack spacing={0.5}>
      <Typography variant="subtitle2" color="text.secondary">
        {payslip.staffName} ({payslip.staffNumber}) · {payslip.period}
      </Typography>
      {row('Basic salary', payslip.basic)}
      {allowances.map((l) => row(l.name, l.amount))}
      <Divider />
      {row('Gross pay', payslip.gross, true)}
      {deductions.map((l) => row(l.name, -l.amount))}
      <Divider />
      {row('Net pay', payslip.net, true)}
    </Stack>
  );
}
