import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, Table, TableBody, TableCell, TableHead, TableRow } from '@mui/material';
import SchoolIcon from '@mui/icons-material/SchoolOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { DecisionDialog, SabbaticalDetailsDialog, StatusChips } from './SabbaticalDetails';
import { KIND, errorMessage, period, title, type Application } from './types';

/** The head of department's and the dean's queue of sabbatical and study fellowship applications. */
export function SabbaticalApprovalsPage() {
  const [items, setItems] = useState<Application[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewing, setViewing] = useState<Application | null>(null);
  const [deciding, setDeciding] = useState<Application | null>(null);

  const load = useCallback(() => {
    httpClient.get<Application[]>('/api/sabbatical/queue')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the applications.')));
  }, []);

  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader
        title="Sabbaticals to review"
        subtitle="Recommend or decline sabbatical and study fellowship applications as head of department or dean"
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState icon={<SchoolIcon />} title="Nothing to review" description="Applications from your staff will appear here." />
      )}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff member</TableCell>
                  <TableCell>Application</TableCell>
                  <TableCell>Type</TableCell>
                  <TableCell>Period</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((a) => (
                  <TableRow key={a.id} hover>
                    <TableCell>{a.staffName}</TableCell>
                    <TableCell>{title(a)}</TableCell>
                    <TableCell>{KIND[a.kind]}</TableCell>
                    <TableCell>{period(a)}</TableCell>
                    <TableCell><StatusChips application={a} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(a)}>View</Button>
                      <Button size="small" variant="outlined" onClick={() => setDeciding(a)}>Decide</Button>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {viewing && <SabbaticalDetailsDialog application={viewing} onClose={() => setViewing(null)} />}
      {deciding && (
        <DecisionDialog
          application={deciding}
          url={`/api/sabbatical/queue/${deciding.id}/decide`}
          approveLabel="Recommend"
          onClose={() => setDeciding(null)}
          onDone={(a) => {
            setDeciding(null);
            setNotice(a.status === 'REJECTED' ? 'Application declined.' : 'Application recommended and passed on.');
            load();
          }}
        />
      )}
    </Box>
  );
}
