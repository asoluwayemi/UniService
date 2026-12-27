import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, Table, TableBody, TableCell, TableHead, TableRow } from '@mui/material';
import CarIcon from '@mui/icons-material/DirectionsCarOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { StatusChip, TransportDetailsDialog, TripLogDialog, type LogMode } from './TransportShared';
import { errorMessage, tripTimes, type TransportRequest } from './types';

/** A driver's trips: where to go and when, and the trip log once on the road. */
export function MyTripsPage() {
  const [items, setItems] = useState<TransportRequest[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [viewing, setViewing] = useState<TransportRequest | null>(null);
  const [logging, setLogging] = useState<{ request: TransportRequest; mode: LogMode } | null>(null);

  const load = useCallback(() => {
    httpClient.get<TransportRequest[]>('/api/transport/trips')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your trips.')));
  }, []);

  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader title="My trips" subtitle="Trips you are driving. Log the odometer when you set out and when you are back, and any fuel you buy." />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && <EmptyState icon={<CarIcon />} title="No trips yet" description="Trips you are assigned to drive will appear here." />}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>When</TableCell>
                  <TableCell>From → to</TableCell>
                  <TableCell>Vehicle</TableCell>
                  <TableCell>For</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((t) => (
                  <TableRow key={t.id} hover>
                    <TableCell>{tripTimes(t)}</TableCell>
                    <TableCell>{t.pickup} → {t.destination}</TableCell>
                    <TableCell>{t.vehicleLabel}</TableCell>
                    <TableCell>{t.staffName} ({t.passengers})</TableCell>
                    <TableCell><StatusChip request={t} /></TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Button size="small" onClick={() => setViewing(t)}>View</Button>
                      <TripLogButtons request={t} onLog={(mode) => setLogging({ request: t, mode })} />
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}
      {viewing && <TransportDetailsDialog request={viewing} onClose={() => setViewing(null)} />}
      {logging && (
        <TripLogDialog
          request={logging.request} mode={logging.mode} onClose={() => setLogging(null)}
          onDone={(_, message) => { setLogging(null); setNotice(message); load(); }}
        />
      )}
    </Box>
  );
}

/** Start, finish and fuel buttons for whichever log steps the trip is ready for. */
export function TripLogButtons({ request, onLog }: { request: TransportRequest; onLog: (mode: LogMode) => void }) {
  return (
    <>
      {request.status === 'ASSIGNED' && <Button size="small" variant="contained" onClick={() => onLog('start')}>Start trip</Button>}
      {request.status === 'IN_PROGRESS' && <Button size="small" variant="contained" onClick={() => onLog('finish')}>Finish trip</Button>}
      {(request.status === 'IN_PROGRESS' || request.status === 'COMPLETED') && <Button size="small" onClick={() => onLog('fuel')}>Add fuel</Button>}
    </>
  );
}
