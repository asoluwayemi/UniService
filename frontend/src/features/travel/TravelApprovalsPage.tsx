import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, Table, TableBody, TableCell, TableHead, TableRow } from '@mui/material';
import FlightIcon from '@mui/icons-material/FlightTakeoffOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { DecisionDialog, StatusChip, TravelDetailsDialog } from './TravelDetails';
import { PURPOSE, errorMessage, naira, tripDates, type TravelRequest } from './types';

/** A head of unit's queue: travel requests from their staff waiting for the first approval. */
export function TravelApprovalsPage() {
  const [items, setItems] = useState<TravelRequest[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewing, setViewing] = useState<TravelRequest | null>(null);
  const [deciding, setDeciding] = useState<TravelRequest | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<TravelRequest[]>('/api/travel/queue')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load travel requests.')));
  }, []);

  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader
        title="Travel to approve"
        subtitle="Duty travel requests from your staff. Once you approve, HR/finance make the final decision."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState icon={<FlightIcon />} title="Nothing to review" description="Travel requests from your staff will appear here." />
      )}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell>
                  <TableCell>Destination</TableCell>
                  <TableCell>Dates</TableCell>
                  <TableCell>Purpose</TableCell>
                  <TableCell align="right">Asked for</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((t) => (
                  <TableRow key={t.id} hover>
                    <TableCell>{t.staffName}</TableCell>
                    <TableCell>{t.destination}</TableCell>
                    <TableCell>{tripDates(t)}</TableCell>
                    <TableCell>{PURPOSE[t.purpose]}</TableCell>
                    <TableCell align="right">{naira(t.estimatedCost)}</TableCell>
                    <TableCell><StatusChip travel={t} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(t)}>View</Button>
                      <Button size="small" variant="contained" onClick={() => setDeciding(t)}>Decide</Button>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {viewing && (
        <TravelDetailsDialog
          travel={viewing}
          onClose={() => setViewing(null)}
          actions={<Button variant="contained" onClick={() => { setDeciding(viewing); setViewing(null); }}>Decide</Button>}
        />
      )}
      {deciding && (
        <DecisionDialog
          travel={deciding}
          step="head"
          url={`/api/travel/queue/${deciding.id}/decide`}
          onClose={() => setDeciding(null)}
          onDone={(t, approved) => {
            setDeciding(null);
            setNotice(approved ? `Approved ${t.staffName}'s trip. It now goes to HR/finance.` : `${t.staffName} has been told the trip was not approved.`);
            load();
          }}
        />
      )}
    </Box>
  );
}
