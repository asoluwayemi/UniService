import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import WorkHistoryIcon from '@mui/icons-material/WorkHistoryOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { NoteDialog, StateChip } from './EngagementDialogs';
import { TYPE_LABEL, daysLeftText, errorMessage, formatDate, type Engagement, type HeadRecommendation } from './types';

/** Temporary staff in the units the user heads, with advice to HR on renewing those ending soon. */
export function UnitEngagementsPage() {
  const [items, setItems] = useState<Engagement[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [advising, setAdvising] = useState<{ engagement: Engagement; recommendation: HeadRecommendation } | null>(null);

  const load = useCallback(() => {
    httpClient.get<Engagement[]>('/api/engagements/unit')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your unit\'s temporary staff.')));
  }, []);
  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader title="Temporary staff in my unit"
        subtitle="Casual, contract, visiting and consultant engagements in the units you head. Tell HR whether to renew those ending soon; HR makes the decision." />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      <Card variant="outlined">
        {items == null ? <LoadingState /> : items.length === 0 ? (
          <EmptyState icon={<WorkHistoryIcon />} title="No temporary staff" description="No casual or contract engagements are running in the units you head." />
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Person</TableCell>
                  <TableCell>Type and role</TableCell>
                  <TableCell>Ends</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell align="right">Your advice</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((e) => (
                  <TableRow key={e.id}>
                    <TableCell>{e.staffName}<Typography variant="caption" display="block" color="text.secondary">{e.staffNumber}</Typography></TableCell>
                    <TableCell>{TYPE_LABEL[e.type]}<Typography variant="caption" display="block" color="text.secondary">{e.roleTitle}, {e.orgUnitName}</Typography></TableCell>
                    <TableCell>{formatDate(e.endDate)}<Typography variant="caption" display="block" color="text.secondary">{daysLeftText(e)}</Typography></TableCell>
                    <TableCell><StateChip engagement={e} /></TableCell>
                    <TableCell align="right">
                      {e.letExpire ? <Typography variant="body2">HR will let it end</Typography> : (
                        <Stack spacing={0.5} alignItems="flex-end">
                          {e.headRecommendation && (
                            <Typography variant="body2">You advised {e.headRecommendation === 'RENEW' ? 'renewing' : 'not renewing'}</Typography>
                          )}
                          <Stack direction="row" spacing={1}>
                            <Button size="small" onClick={() => setAdvising({ engagement: e, recommendation: 'RENEW' })}>Renew</Button>
                            <Button size="small" color="warning" onClick={() => setAdvising({ engagement: e, recommendation: 'LET_EXPIRE' })}>Let it end</Button>
                          </Stack>
                        </Stack>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </Card>
      {advising && (
        <NoteDialog
          title={advising.recommendation === 'RENEW' ? `Advise renewing ${advising.engagement.staffName}` : `Advise letting ${advising.engagement.staffName}'s engagement end`}
          intro={`The engagement ends on ${formatDate(advising.engagement.endDate)}. HR will see your advice and decide.`}
          label={advising.recommendation === 'RENEW' ? 'Comment (optional)' : 'Why should it not be renewed?'}
          required={advising.recommendation === 'LET_EXPIRE'}
          confirm="Send to HR"
          onClose={() => setAdvising(null)}
          onConfirm={async (comment) => {
            await httpClient.post(`/api/engagements/unit/${advising.engagement.id}/recommend`, { recommendation: advising.recommendation, comment: comment || null });
            setAdvising(null);
            setNotice('Your advice has been sent to HR.');
            load();
          }} />
      )}
    </Box>
  );
}
