import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, Stack, Table, TableBody, TableCell,
  TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { errorMessage, shiftLabel, type Swap } from './types';

/** Supervisors (heads of the roster's unit): approve or reject shift swaps both colleagues have agreed. */
export function SwapApprovalsPage() {
  const [swaps, setSwaps] = useState<Swap[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [deciding, setDeciding] = useState<{ swap: Swap; approve: boolean } | null>(null);
  const [comment, setComment] = useState('');
  const [dialogError, setDialogError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const load = useCallback(() => {
    httpClient.get<Swap[]>('/api/rosters/swaps/approvals')
      .then((r) => setSwaps(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the swaps.')));
  }, []);
  useEffect(() => { load(); }, [load]);

  function open(swap: Swap, approve: boolean) {
    setComment('');
    setDialogError(null);
    setDeciding({ swap, approve });
  }

  async function submit() {
    if (!deciding) return;
    setSaving(true);
    setDialogError(null);
    try {
      await httpClient.post(`/api/rosters/swaps/${deciding.swap.id}/decide`, { approve: deciding.approve, comment: comment.trim() || null });
      setNotice(deciding.approve ? 'Swap approved. The roster has been updated.' : 'Swap not approved. Both staff have been told.');
      setDeciding(null);
      load();
    } catch (e) {
      setDialogError(errorMessage(e, 'Could not save the decision.'));
    } finally {
      setSaving(false);
    }
  }

  const rejecting = deciding !== null && !deciding.approve;

  return (
    <Stack spacing={3}>
      <PageHeader title="Shift swaps to approve" subtitle="Swaps both colleagues have agreed, waiting for your decision." mb={0} />
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      <Card><CardContent>
        {!swaps && !error && <LoadingState rows={3} />}
        {swaps && swaps.length === 0 && <EmptyState title="No shift swaps are waiting for you." bare />}
        {swaps && swaps.length > 0 && (
          <Table size="small">
            <TableHead><TableRow><TableCell>Swap</TableCell><TableCell>Reason</TableCell><TableCell>Clashes</TableCell><TableCell /></TableRow></TableHead>
            <TableBody>
              {swaps.map((w) => (
                <TableRow key={w.id}>
                  <TableCell>
                    <strong>{w.requesterName}</strong> → <strong>{w.colleagueName}</strong>: {shiftLabel(w.shift)}
                    {w.colleagueShift && <Typography variant="caption" display="block">In exchange, {w.requesterName} takes {shiftLabel(w.colleagueShift)}</Typography>}
                    <Typography variant="caption" display="block" color="text.secondary">{w.shift.unitName} · {w.shift.rosterTitle}</Typography>
                  </TableCell>
                  <TableCell sx={{ maxWidth: 260 }}>{w.reason}{w.colleagueComment && <Typography variant="caption" display="block">{w.colleagueName}: {w.colleagueComment}</Typography>}</TableCell>
                  <TableCell sx={{ maxWidth: 300 }}>
                    {w.warnings.length === 0 ? <Typography variant="body2" color="text.secondary">None</Typography>
                      : w.warnings.map((x) => <Typography key={x} variant="body2" color="warning.main">{x}</Typography>)}
                  </TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    <Button size="small" onClick={() => open(w, true)}>Approve</Button>
                    <Button size="small" color="error" onClick={() => open(w, false)}>Reject</Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </CardContent></Card>

      <Dialog open={deciding !== null} onClose={() => setDeciding(null)} fullWidth maxWidth="sm">
        <DialogTitle>{rejecting ? 'Reject shift swap' : 'Approve shift swap'}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {dialogError && <Alert severity="error">{dialogError}</Alert>}
            {deciding && <Typography>{deciding.swap.requesterName} → {deciding.swap.colleagueName}: {shiftLabel(deciding.swap.shift)}</Typography>}
            {deciding && !rejecting && deciding.swap.warnings.length > 0 && <Alert severity="warning">{deciding.swap.warnings.join('; ')}</Alert>}
            <TextField label={rejecting ? 'Reason' : 'Comment (optional)'} required={rejecting} multiline minRows={2}
              value={comment} onChange={(e) => setComment(e.target.value)} helperText={rejecting ? 'Both staff will see this.' : ' '} />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDeciding(null)}>Cancel</Button>
          <Button variant="contained" color={rejecting ? 'error' : 'primary'} onClick={submit} disabled={saving || (rejecting && comment.trim() === '')}>
            {rejecting ? 'Reject' : 'Approve'}
          </Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}
