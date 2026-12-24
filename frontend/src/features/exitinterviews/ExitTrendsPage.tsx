import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, MenuItem, Stack, Table, TableBody, TableCell, TableContainer, TableHead,
  TableRow, TextField, Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { downloadTrendsCsv, errorMessage, type GroupBy, type GroupTotals, type Trends } from './types';

const GROUP_LABEL: Record<GroupBy, string> = { UNIT: 'Unit', CATEGORY: 'Staff category', YEAR: 'Year' };

const pct = (v: number | null) => (v == null ? '—' : `${v}%`);

/** HR: why people leave, as totals only. Groups with too few responses are hidden. */
export function ExitTrendsPage() {
  const [groupBy, setGroupBy] = useState<GroupBy>('UNIT');
  const [year, setYear] = useState<number | null>(null);
  const [trends, setTrends] = useState<Trends | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setTrends(null);
    const params: Record<string, string | number> = { groupBy };
    if (year != null) params.year = year;
    httpClient
      .get<Trends>('/api/exit-interviews/trends', { params })
      .then((r) => setTrends(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the trends.')));
  }, [groupBy, year]);

  async function download() {
    try {
      await downloadTrendsCsv(groupBy, groupBy === 'YEAR' ? null : year);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the totals.'));
    }
  }

  const overall = trends?.overall;

  return (
    <Box>
      <PageHeader
        title="Exit interview trends"
        subtitle="Reasons for leaving and ratings, as totals only."
        back={{ to: '/exit-interviews', label: 'Exit interviews' }}
        actions={
            <Button variant="outlined" startIcon={<DownloadIcon />} onClick={download} disabled={!trends}>
              Download CSV
            </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }}>
        <TextField
          select
          size="small"
          label="Group by"
          value={groupBy}
          onChange={(e) => setGroupBy(e.target.value as GroupBy)}
          sx={{ minWidth: 180 }}
        >
          {(Object.keys(GROUP_LABEL) as GroupBy[]).map((g) => <MenuItem key={g} value={g}>{GROUP_LABEL[g]}</MenuItem>)}
        </TextField>
        {groupBy !== 'YEAR' && (
          <TextField
            select
            size="small"
            label="Year of leaving"
            value={year ?? ''}
            onChange={(e) => setYear(e.target.value === '' ? null : Number(e.target.value))}
            sx={{ minWidth: 160 }}
          >
            <MenuItem value="">All years</MenuItem>
            {trends?.years.map((y) => <MenuItem key={y} value={y}>{y}</MenuItem>)}
          </TextField>
        )}
      </Stack>

      {!trends && !error && <LoadingState variant="cards" rows={2} />}
      {trends && overall && overall.invited === 0 && (
        <EmptyState title="No exit interviews yet" description="Totals appear once leavers have been invited." />
      )}
      {trends && overall && overall.invited > 0 && (
        <Stack spacing={2}>
          <Alert severity="info">
            To protect confidentiality, a group&apos;s reasons and ratings are hidden until at least{' '}
            {trends.minGroupSize} people in it have answered.
          </Alert>
          <Stack direction={{ xs: 'column', md: 'row' }} spacing={2}>
            <Stat label="Invited" value={String(overall.invited)} />
            <Stat label="Answered" value={String(overall.responded)} />
            <Stat label="Response rate" value={`${overall.responseRate}%`} />
            <Stat label="Would recommend" value={overall.hidden ? 'Hidden' : pct(overall.wouldRecommendPercent)} />
          </Stack>
          {!overall.hidden && (
            <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} alignItems="stretch">
              <Card sx={{ flex: 1 }}>
                <CardContent>
                  <Typography variant="subtitle1" component="h2" sx={{ mb: 1 }}>Main reasons for leaving</Typography>
                  {overall.mainReasons.filter((r) => r.count > 0).map((r) => (
                    <Stack key={r.reason} direction="row" justifyContent="space-between">
                      <Typography>{r.label}</Typography>
                      <Typography color="text.secondary">{r.count} ({r.percent}%)</Typography>
                    </Stack>
                  ))}
                </CardContent>
              </Card>
              <Card sx={{ flex: 1 }}>
                <CardContent>
                  <Typography variant="subtitle1" component="h2" sx={{ mb: 1 }}>Average ratings (out of 5)</Typography>
                  {overall.ratings.map((r) => (
                    <Stack key={r.key} direction="row" justifyContent="space-between">
                      <Typography>{r.label}</Typography>
                      <Typography color="text.secondary">{r.average ?? '—'}</Typography>
                    </Stack>
                  ))}
                  <Stack direction="row" justifyContent="space-between">
                    <Typography>Would work here again</Typography>
                    <Typography color="text.secondary">{pct(overall.wouldReturnPercent)}</Typography>
                  </Stack>
                </CardContent>
              </Card>
            </Stack>
          )}
          <Card>
            <TableContainer>
              <Table size="small" aria-label={`Totals by ${GROUP_LABEL[trends.groupBy].toLowerCase()}`}>
                <TableHead>
                  <TableRow>
                    <TableCell>{GROUP_LABEL[trends.groupBy]}</TableCell>
                    <TableCell align="right">Invited</TableCell>
                    <TableCell align="right">Answered</TableCell>
                    <TableCell align="right">Response rate</TableCell>
                    <TableCell>Top reason</TableCell>
                    <TableCell align="right">Avg. satisfaction</TableCell>
                    <TableCell align="right">Would recommend</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {trends.groups.map((g) => <GroupRow key={g.label} g={g} min={trends.minGroupSize} />)}
                </TableBody>
              </Table>
            </TableContainer>
          </Card>
        </Stack>
      )}
    </Box>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return (
    <Card sx={{ flex: 1 }}>
      <CardContent>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
        <Typography variant="h5" component="p">{value}</Typography>
      </CardContent>
    </Card>
  );
}

function GroupRow({ g, min }: { g: GroupTotals; min: number }) {
  const top = [...g.mainReasons].sort((a, b) => b.count - a.count)[0];
  const satisfaction = g.ratings.find((r) => r.key === 'jobSatisfaction')?.average;
  return (
    <TableRow>
      <TableCell>{g.label}</TableCell>
      <TableCell align="right">{g.invited}</TableCell>
      <TableCell align="right">{g.responded}</TableCell>
      <TableCell align="right">{g.responseRate}%</TableCell>
      {g.hidden ? (
        <TableCell colSpan={3}>
          <Typography variant="body2" color="text.secondary">Hidden: fewer than {min} responses</Typography>
        </TableCell>
      ) : (
        <>
          <TableCell>{top && top.count > 0 ? `${top.label} (${top.percent}%)` : '—'}</TableCell>
          <TableCell align="right">{satisfaction ?? '—'}</TableCell>
          <TableCell align="right">{pct(g.wouldRecommendPercent)}</TableCell>
        </>
      )}
    </TableRow>
  );
}
