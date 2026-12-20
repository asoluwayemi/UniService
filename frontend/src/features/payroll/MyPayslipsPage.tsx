import { EmptyState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useEffect, useState } from 'react';
import { Alert, Box, Card, CardContent, Stack, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PayslipDetail } from './PayslipDetail';
import type { Payslip } from './types';

export function MyPayslipsPage() {
  const [slips, setSlips] = useState<Payslip[] | null>(null);
  const [error, setError] = useState(false);

  useEffect(() => {
    httpClient.get<Payslip[]>('/api/payroll/payslips/mine').then((r) => setSlips(r.data)).catch(() => setError(true));
  }, []);

  return (
    <Box>
      <PageHeader title="My payslips" subtitle="Your monthly payslips: earnings, deductions and net pay." />
      {error && <Alert severity="error">Could not load your payslips.</Alert>}
      {slips && slips.length === 0 && <EmptyState title="No payslips have been issued yet." description="Your payslip appears here once the month’s payroll is finalized." />}
      <Stack spacing={2}>
        {slips?.map((s) => (
          <Card key={s.id}><CardContent><PayslipDetail payslip={s} /></CardContent></Card>
        ))}
      </Stack>
    </Box>
  );
}
