import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, Table, TableBody, TableCell, TableHead, TableRow } from '@mui/material';
import CarIcon from '@mui/icons-material/DirectionsCarOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { ReasonDialog, TransportDetailsDialog } from './TransportShared';
import { errorMessage, tripTimes, type TransportRequest } from './types';

/** A head of unit's queue: transport requests from their staff waiting for the first approval. */
export function TransportApprovalsPage() {
  const [items, setItems] = useState<TransportRequest[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewing, setViewing] = useState<TransportRequest | null>(null);
  const [refusing, setRefusing] = useState<TransportRequest | null>(null);

  const load = useCallback(() => {
    httpClient.get<TransportRequest[]>('/api/transport/queue')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load transport requests.')));
  }, []);

  useEffect(load, [load]);

  async function decide(t: TransportRequest, approve: boolean, comment: string | null) {
    await httpClient.post(`/api/transport/queue/${t.id}/decide`, { approve, comment });
    setViewing(null);
    setRefusing(null);
    setNotice(approve ? `Approved ${t.staffName}'s request. It now goes to the transport officer.` : `${t.staffName} has been told the request was not approved.`);
    load();
  }

  async function approve(t: TransportRequest) {
    try {
      await decide(t, true, null);
    } catch (e) {
      setError(errorMessage(e, 'Could not approve the request.'));
    }
  }

  return (
    <Box>
      <PageHeader title="Transport to approve" subtitle="Transport requests from your staff. Once you approve, the transport officer assigns a vehicle and driver." />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState icon={<CarIcon />} title="Nothing to review" description="Transport requests from your staff will appear here." />
      )}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell>
                  <TableCell>Destination</TableCell>
                  <TableCell>Time out and back</TableCell>
                  <TableCell align="right">Passengers</TableCell>
                  <TableCell>Purpose</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((t) => (
                  <TableRow key={t.id} hover>
                    <TableCell>{t.staffName}</TableCell>
                    <TableCell>{t.destination}</TableCell>
                    <TableCell>{tripTimes(t)}</TableCell>
                    <TableCell align="right">{t.passengers}</TableCell>
                    <TableCell>{t.purpose}</TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(t)}>View</Button>
                      <Button size="small" color="error" onClick={() => setRefusing(t)}>Refuse</Button>
                      <Button size="small" variant="contained" onClick={() => approve(t)}>Approve</Button>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {viewing && <TransportDetailsDialog request={viewing} onClose={() => setViewing(null)} />}
      {refusing && (
        <ReasonDialog
          title={`Refuse ${refusing.staffName}'s request`} label="Reason" confirmText="Refuse request"
          onClose={() => setRefusing(null)} onSubmit={(text) => decide(refusing, false, text)}
        />
      )}
    </Box>
  );
}
