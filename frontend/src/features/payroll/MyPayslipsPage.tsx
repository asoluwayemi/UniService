import { EmptyState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Stack } from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import { httpClient } from '../../app/httpClient';
import { PayslipDetail } from './PayslipDetail';
import { downloadPayslipPdf, type Payslip } from './types';

export function MyPayslipsPage() {
  const [slips, setSlips] = useState<Payslip[] | null>(null);
  const [error, setError] = useState(false);
  const [downloadFailed, setDownloadFailed] = useState(false);

  useEffect(() => {
    httpClient.get<Payslip[]>('/api/payroll/payslips/mine').then((r) => setSlips(r.data)).catch(() => setError(true));
  }, []);

  function download(slip: Payslip) {
    setDownloadFailed(false);
    downloadPayslipPdf(slip).catch(() => setDownloadFailed(true));
  }

  return (
    <Box>
      <PageHeader title="My payslips" subtitle="Your monthly payslips: earnings, deductions and net pay." />
      {error && <Alert severity="error">Could not load your payslips.</Alert>}
      {downloadFailed && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setDownloadFailed(false)}>Could not download the payslip. Try again.</Alert>}
      {slips && slips.length === 0 && <EmptyState title="No payslips have been issued yet." description="Your payslip appears here once the month’s payroll is finalized." />}
      <Stack spacing={2}>
        {slips?.map((s) => (
          <Card key={s.id}>
            <CardContent>
              <PayslipDetail payslip={s} />
              <Button size="small" variant="outlined" startIcon={<DownloadIcon />} sx={{ mt: 2 }} onClick={() => download(s)}>
                Download PDF
              </Button>
            </CardContent>
          </Card>
        ))}
      </Stack>
    </Box>
  );
}
