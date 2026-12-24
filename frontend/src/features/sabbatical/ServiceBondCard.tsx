import { useEffect, useState } from 'react';
import { Alert, Card, CardContent, Stack, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { bondSummary, type ServiceBond } from './types';

/** On a staff record: return of service still owed under study fellowship bonds. Shows nothing once it is served. */
export function ServiceBondCard({ staffProfileId }: { staffProfileId: number }) {
  const [bonds, setBonds] = useState<ServiceBond[]>([]);

  useEffect(() => {
    httpClient.get<ServiceBond[]>(`/api/sabbatical/staff/${staffProfileId}/bonds`)
      .then((r) => setBonds(Array.isArray(r.data) ? r.data : []))
      .catch(() => setBonds([]));
  }, [staffProfileId]);

  if (bonds.length === 0) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h6" sx={{ fontWeight: 800, mb: 1 }}>Study fellowship bond</Typography>
        <Stack spacing={1}>
          {bonds.map((b) => (
            <Alert key={b.applicationId} severity={b.leftOwing ? 'error' : 'warning'}>
              {b.leftOwing ? 'Left owing bond. ' : 'Return of service owed. '}
              {bondSummary(b)}
              {!b.signed && ' The signed bond has not been recorded.'}
            </Alert>
          ))}
        </Stack>
      </CardContent>
    </Card>
  );
}
