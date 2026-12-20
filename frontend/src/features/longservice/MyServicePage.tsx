import { useEffect, useState } from 'react';
import {
  Alert, Box, Card, CardContent, IconButton, Stack, Table, TableBody, TableCell, TableHead, TableRow, Tooltip, Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import EmojiEventsIcon from '@mui/icons-material/EmojiEventsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { awardSummary, downloadCertificate, errorMessage, formatDate, type MyService } from './types';

function plural(n: number, word: string) {
  return `${n} ${word}${n === 1 ? '' : 's'}`;
}

/** A staff member's length of service, their next milestone and the long-service awards they have received. */
export function MyServicePage() {
  const [data, setData] = useState<MyService | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient
      .get<MyService>('/api/long-service/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your service record.')));
  }, []);

  async function download(award: MyService['awards'][number]) {
    try {
      await downloadCertificate(award, true);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the certificate.'));
    }
  }

  return (
    <Box>
      <PageHeader title="My service" subtitle="How long you have served the university and your long-service awards" />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {data === null && !error && <LoadingState variant="detail" />}
      {data && (
        <Stack spacing={3}>
          <Card>
            <CardContent>
              {data.serviceStartDate && data.years != null ? (
                <>
                  <Typography variant="h4" component="p">
                    {plural(data.years, 'year')}
                    {data.months ? `, ${plural(data.months, 'month')}` : ''}
                  </Typography>
                  <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
                    Counted from your {data.startDateSource === 'HIRE' ? 'date of hire' : 'date of first appointment'},{' '}
                    {formatDate(data.serviceStartDate)}.
                  </Typography>
                  {data.nextMilestoneYears && (
                    <Typography variant="body2" sx={{ mt: 1.5 }}>
                      Your next long-service milestone is <strong>{data.nextMilestoneYears} years</strong> on{' '}
                      {formatDate(data.nextMilestoneDate)}.
                    </Typography>
                  )}
                </>
              ) : (
                <Typography color="text.secondary">
                  HR has not recorded when your service started. Ask HR to add your date of first appointment.
                </Typography>
              )}
            </CardContent>
          </Card>

          <Card>
            <CardContent>
              <Typography variant="h6" gutterBottom>
                Long-service awards
              </Typography>
              {data.awards.length === 0 ? (
                <EmptyState
                  bare
                  icon={<EmojiEventsIcon />}
                  title="No awards yet"
                  description="Awards HR records for your service milestones appear here, with a certificate to download."
                />
              ) : (
                <Box sx={{ overflowX: 'auto' }}>
                  <Table size="small">
                    <TableHead>
                      <TableRow>
                        <TableCell>Milestone</TableCell>
                        <TableCell>Presented</TableCell>
                        <TableCell>Award</TableCell>
                        <TableCell>Ceremony</TableCell>
                        <TableCell align="right">Certificate</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {data.awards.map((a) => (
                        <TableRow key={a.id}>
                          <TableCell>{a.milestoneYears} years</TableCell>
                          <TableCell>{formatDate(a.datePresented)}</TableCell>
                          <TableCell>{awardSummary(a)}</TableCell>
                          <TableCell>{a.ceremonyName}</TableCell>
                          <TableCell align="right">
                            <Tooltip title="Download certificate">
                              <IconButton aria-label={`Download ${a.milestoneYears}-year certificate`} onClick={() => download(a)}>
                                <DownloadIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </Box>
              )}
            </CardContent>
          </Card>
        </Stack>
      )}
    </Box>
  );
}
