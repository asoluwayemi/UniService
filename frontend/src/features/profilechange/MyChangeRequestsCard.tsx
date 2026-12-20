import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Stack, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import type { StaffProfile } from '../staff/types';
import { RequestChangeDialog } from './RequestChangeDialog';
import { STATUS_COLOR, displayValue, errorMessage, fieldLabel, type ChangeRequest } from './types';

/** On the staff member's own profile: their change requests to HR, and the button to make one. */
export function MyChangeRequestsCard({ profile, onChanged }: { profile: StaffProfile; onChanged?: () => void }) {
  const [requests, setRequests] = useState<ChangeRequest[] | null>(null);
  const [open, setOpen] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<ChangeRequest[]>('/api/profile-changes/mine')
      .then((r) => setRequests(Array.isArray(r.data) ? r.data : []))
      .catch(() => setRequests([]));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function withdraw(id: number) {
    setError(null);
    try {
      await httpClient.post(`/api/profile-changes/${id}/withdraw`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  return (
    <Card>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
          <Box>
            <Typography variant="h6" sx={{ fontWeight: 800 }}>Change requests</Typography>
            <Typography variant="body2" color="text.secondary">
              Bank details, legal name, date of birth, gender, nationality, NIN and TIN are changed by HR on request.
            </Typography>
          </Box>
          <Button variant="outlined" onClick={() => setOpen(true)} sx={{ flexShrink: 0, ml: 2 }}>Request a change</Button>
        </Stack>
        {error && <Alert severity="error" sx={{ mb: 1 }}>{error}</Alert>}
        {requests === null && <Typography color="text.secondary">Loading…</Typography>}
        {requests?.length === 0 && <Typography color="text.secondary">You have not asked for any changes.</Typography>}
        <Stack spacing={1.5} sx={{ mt: 1 }}>
          {requests?.map((r) => (
            <Box key={r.id} sx={{ p: 1.5, border: 1, borderColor: 'divider', borderRadius: 2 }}>
              <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 0.5 }}>
                <Typography sx={{ fontWeight: 700 }}>{r.changeLabel}</Typography>
                <Chip size="small" label={r.status.charAt(0) + r.status.slice(1).toLowerCase()} color={STATUS_COLOR[r.status]} />
                <Typography variant="caption" color="text.secondary" sx={{ ml: 'auto !important' }}>{r.createdAt.slice(0, 10)}</Typography>
              </Stack>
              <Typography variant="body2">
                {Object.entries(r.requestedValues).map(([k, v]) => `${fieldLabel(k)}: ${displayValue(v)}`).join(' · ')}
              </Typography>
              {r.reviewComment && (
                <Typography variant="body2" color={r.status === 'REJECTED' ? 'error' : 'text.secondary'} sx={{ mt: 0.5 }}>
                  HR: {r.reviewComment}
                </Typography>
              )}
              {r.status === 'PENDING' && (
                <Button size="small" color="inherit" onClick={() => withdraw(r.id)} sx={{ mt: 0.5, px: 0 }}>Withdraw</Button>
              )}
            </Box>
          ))}
        </Stack>
      </CardContent>
      {open && (
        <RequestChangeDialog
          profile={profile}
          onClose={() => setOpen(false)}
          onCreated={() => {
            setOpen(false);
            load();
            onChanged?.();
          }}
        />
      )}
    </Card>
  );
}
