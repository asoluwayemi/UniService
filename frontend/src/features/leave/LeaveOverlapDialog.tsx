import { useEffect, useState } from 'react';
import {
  Alert, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, List, ListItem, ListItemText, Typography
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { LoadingState } from '../../components/PageStates';
import { humanType, type OverlapCheck } from './calendarTypes';

interface Props {
  request: { id: number; staffName: string; startDate: string; endDate: string } | null;
  onClose: () => void;
  onReview: (id: number, action: 'approve' | 'reject') => void;
}

/** Shown to a reviewer before deciding: who else in the same unit is away on the requested dates. */
export function LeaveOverlapDialog({ request, onClose, onReview }: Props) {
  const [check, setCheck] = useState<OverlapCheck | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!request) return;
    let live = true;
    setCheck(null);
    setError(null);
    httpClient
      .get<OverlapCheck>(`/api/leave-requests/${request.id}/overlaps`)
      .then((r) => live && setCheck(r.data))
      .catch(() => live && setError('Could not check who else is away.'));
    return () => {
      live = false;
    };
  }, [request]);

  if (!request) return null;
  const share = check && check.unitHeadcount > 0 ? Math.round((check.peakAway * 100) / check.unitHeadcount) : null;

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Who else is away</DialogTitle>
      <DialogContent>
        <Typography color="text.secondary" gutterBottom>
          {request.staffName} asked for {request.startDate} – {request.endDate}.
        </Typography>
        {error && <Alert severity="error">{error}</Alert>}
        {!check && !error && <LoadingState variant="detail" rows={2} />}
        {check && (
          <>
            {check.unitName === null ? (
              <Alert severity="info">This staff member is not in a unit, so there is nobody to compare with.</Alert>
            ) : check.overlaps.length === 0 ? (
              <Alert severity="success">Nobody else in {check.unitName} is away on these dates.</Alert>
            ) : (
              <Alert severity={share !== null && share > 30 ? 'warning' : 'info'}>
                At the busiest point {check.peakAway} of {check.unitHeadcount} people in {check.unitName} would be away
                {share !== null ? ` (${share}%)` : ''}, counting this request.
              </Alert>
            )}
            {check.overlaps.length > 0 && (
              <List dense>
                {check.overlaps.map((o) => (
                  <ListItem key={o.leaveRequestId} disableGutters sx={{ opacity: o.status === 'PENDING' ? 0.7 : 1 }}>
                    <ListItemText primary={o.staffName} secondary={`${humanType(o.leaveType)} · ${o.startDate} – ${o.endDate}`} />
                    <Chip size="small" variant={o.status === 'PENDING' ? 'outlined' : 'filled'}
                      color={o.status === 'PENDING' ? 'warning' : 'success'}
                      label={o.status === 'PENDING' ? 'Pending' : 'Approved'} />
                  </ListItem>
                ))}
              </List>
            )}
          </>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        <Button color="error" variant="outlined" onClick={() => { onClose(); onReview(request.id, 'reject'); }}>Reject</Button>
        <Button color="success" variant="contained" onClick={() => { onClose(); onReview(request.id, 'approve'); }}>Approve</Button>
      </DialogActions>
    </Dialog>
  );
}
