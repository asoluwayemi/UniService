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
      {(payslip.pensionEmployer > 0 || payslip.benefitsEmployer > 0) && (
        <Typography variant="caption" color="text.secondary" sx={{ pt: 1 }}>
          Paid by the university on top of your pay:
          {payslip.pensionEmployer > 0 && ` pension ${money(payslip.pensionEmployer)}`}
          {payslip.benefitsEmployer > 0 && ` · benefits ${money(payslip.benefitsEmployer)}`}
        </Typography>
      )}
    </Stack>
  );
}
