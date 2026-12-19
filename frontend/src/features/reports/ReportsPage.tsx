import { LoadingState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useEffect, useState } from 'react';
import {
  Alert, Box, Card, CardContent, LinearProgress, Paper, Stack, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';

interface HrSummary {
  headcount: number;
  byCategory: Record<string, number>;
  byEmploymentType: Record<string, number>;
  byEmploymentStatus: Record<string, number>;
  byUnit: { unit: string; count: number }[];
  hiresByMonth: Record<string, number>;
  contractsExpiring: { staffProfileId: number; staffName: string; staffNumber: string; contractEndDate: string }[];
  pendingLeaveRequests: number;
  documentsExpiringSoon: number;
}

function label(key: string): string {
  return key.toLowerCase().split('_').map((w) => w[0].toUpperCase() + w.slice(1)).join(' ');
}

function Breakdown({ title, data, total }: { title: string; data: [string, number][]; total: number }) {
  return (
    <Card sx={{ flex: 1, minWidth: 260 }}>
      <CardContent>
        <Typography variant="subtitle1" gutterBottom>{title}</Typography>
        <Stack spacing={1.5}>
          {data.map(([name, count]) => (
            <Box key={name}>
              <Stack direction="row" justifyContent="space-between">
                <Typography variant="body2">{name}</Typography>
                <Typography variant="body2">{count}</Typography>
              </Stack>
              <LinearProgress variant="determinate" value={total > 0 ? Math.min(100, (count / total) * 100) : 0} />
            </Box>
          ))}
          {data.length === 0 && <Typography variant="body2">No data.</Typography>}
        </Stack>
      </CardContent>
    </Card>
  );
}

export function ReportsPage() {
  const [data, setData] = useState<HrSummary | null>(null);
  const [error, setError] = useState(false);

  useEffect(() => {
    httpClient.get<HrSummary>('/api/reports/hr-summary').then((r) => setData(r.data)).catch(() => setError(true));
  }, []);

  if (error) return <Alert severity="error">Could not load the HR summary.</Alert>;
  if (!data) return <LoadingState variant="cards" />;

  const hires = Object.entries(data.hiresByMonth);
  const maxHires = Math.max(1, ...hires.map(([, n]) => n));
  const entries = (m: Record<string, number>): [string, number][] => Object.entries(m).map(([k, v]) => [label(k), v]);

  return (
    <Box>
      <PageHeader title="HR reports" subtitle="Headcount, leave, contracts and other figures across the university." />
      <Stack direction="row" spacing={2} sx={{ mb: 3 }} flexWrap="wrap" useFlexGap>
        <Card><CardContent><Typography variant="h4">{data.headcount}</Typography><Typography variant="body2">Current headcount</Typography></CardContent></Card>
        <Card><CardContent><Typography variant="h4">{data.pendingLeaveRequests}</Typography><Typography variant="body2">Pending leave requests</Typography></CardContent></Card>
        <Card><CardContent><Typography variant="h4">{data.contractsExpiring.length}</Typography><Typography variant="body2">Contracts ending in 90 days</Typography></CardContent></Card>
        <Card><CardContent><Typography variant="h4">{data.documentsExpiringSoon}</Typography><Typography variant="body2">Documents expired or expiring in 60 days</Typography></CardContent></Card>
      </Stack>

      <Stack direction="row" spacing={2} sx={{ mb: 3 }} flexWrap="wrap" useFlexGap>
        <Breakdown title="By category" data={entries(data.byCategory)} total={data.headcount} />
        <Breakdown title="By employment type" data={entries(data.byEmploymentType)} total={data.headcount} />
        <Breakdown title="By department / unit" data={data.byUnit.map((u) => [u.unit, u.count])} total={data.headcount} />
      </Stack>

      <Card sx={{ mb: 3 }}>
        <CardContent>
          <Typography variant="subtitle1" gutterBottom>Hires, last 12 months</Typography>
          <Stack direction="row" spacing={1} alignItems="flex-end" sx={{ height: 140 }}>
            {hires.map(([month, n]) => (
              <Stack key={month} alignItems="center" sx={{ flex: 1 }}>
                <Typography variant="caption">{n}</Typography>
                <Box sx={{ width: '100%', bgcolor: 'primary.main', height: `${(n / maxHires) * 90}px`, minHeight: n > 0 ? 4 : 1, borderRadius: 0.5 }} />
                <Typography variant="caption" color="text.secondary">{month.slice(5)}</Typography>
              </Stack>
            ))}
          </Stack>
        </CardContent>
      </Card>

      <Typography variant="subtitle1" gutterBottom>Contracts ending in the next 90 days</Typography>
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead><TableRow><TableCell>Staff</TableCell><TableCell>Staff number</TableCell><TableCell>Contract ends</TableCell></TableRow></TableHead>
          <TableBody>
            {data.contractsExpiring.map((c) => (
              <TableRow key={c.staffProfileId}><TableCell>{c.staffName}</TableCell><TableCell>{c.staffNumber}</TableCell><TableCell>{c.contractEndDate}</TableCell></TableRow>
            ))}
            {data.contractsExpiring.length === 0 && <TableRow><TableCell colSpan={3}>None.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}
