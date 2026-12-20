import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, Stack, Table, TableBody, TableCell,
  TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { DAY_LABEL, dayLabel, errorMessage, hoursLabel, naira, timeRange, type Claim } from './types';

type Decision = { kind: 'approve' | 'reject'; claim: Claim };

/** Heads of unit: approve or reject the overtime claims of the staff in their unit. */
export function OvertimeApprovalsPage() {
  const [claims, setClaims] = useState<Claim[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [decision, setDecision] = useState<Decision | null>(null);
  const [comment, setComment] = useState('');
  const [decisionError, setDecisionError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const load = useCallback(() => {
    httpClient.get<Claim[]>('/api/overtime/approvals')
      .then((r) => setClaims(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the claims.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function open(next: Decision) {
    setComment('');
    setDecisionError(null);
    setDecision(next);
  }

  async function submit() {
    if (!decision) return;
    setSaving(true);
    setDecisionError(null);
    try {
      const { kind, claim } = decision;
      await httpClient.post(`/api/overtime/${claim.id}/${kind}`, kind === 'approve' ? { comment: comment.trim() || null } : { reason: comment.trim() });
      setDecision(null);
      setNotice(kind === 'approve'
        ? `Approved ${claim.staffName}'s claim. It will be paid with the next payroll.`
        : `Rejected ${claim.staffName}'s claim.`);
      load();
    } catch (e) {
      setDecisionError(errorMessage(e, 'Could not save the decision.'));
    } finally {
      setSaving(false);
    }
  }

  const rejecting = decision?.kind === 'reject';

  return (
    <Stack spacing={3}>
      <PageHeader title="Overtime approvals" subtitle="Overtime claimed by staff in your unit, waiting for your decision." mb={0} />
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}

      <Card><CardContent>
        {!claims && !error && <LoadingState rows={3} />}
        {claims && claims.length === 0 && <EmptyState title="No overtime claims are waiting for you." bare />}
        {claims && claims.length > 0 && (
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Staff</TableCell><TableCell>Date</TableCell><TableCell>Hours</TableCell><TableCell>Day</TableCell>
                <TableCell>Work</TableCell><TableCell align="right">About</TableCell><TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {claims.map((c) => (
                <TableRow key={c.id}>
                  <TableCell>
                    {c.staffName}
                    <Typography variant="caption" display="block" color="text.secondary">{c.staffNumber}{c.unitName ? ` · ${c.unitName}` : ''}</Typography>
                  </TableCell>
                  <TableCell>{dayLabel(c.workDate)}</TableCell>
                  <TableCell>{hoursLabel(c.hours)}{timeRange(c) && <Typography variant="caption" display="block" color="text.secondary">{timeRange(c)}</Typography>}</TableCell>
                  <TableCell>{DAY_LABEL[c.dayType]} ({c.multiplier}×)</TableCell>
                  <TableCell sx={{ maxWidth: 300 }}>{c.reason}</TableCell>
                  <TableCell align="right">{c.estimatedAmount != null ? naira(c.estimatedAmount) : '—'}</TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    <Button size="small" onClick={() => open({ kind: 'approve', claim: c })}>Approve</Button>
                    <Button size="small" color="error" onClick={() => open({ kind: 'reject', claim: c })}>Reject</Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </CardContent></Card>

      <Dialog open={decision !== null} onClose={() => setDecision(null)} fullWidth maxWidth="sm">
        <DialogTitle>{rejecting ? 'Reject overtime claim' : 'Approve overtime claim'}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {decisionError && <Alert severity="error">{decisionError}</Alert>}
            {decision && (
              <Typography>
                {decision.claim.staffName}: {hoursLabel(decision.claim.hours)} on {dayLabel(decision.claim.workDate)}. {decision.claim.reason}
              </Typography>
            )}
            <TextField
              label={rejecting ? 'Reason' : 'Comment (optional)'} multiline minRows={2} required={rejecting}
              value={comment} onChange={(e) => setComment(e.target.value)}
              helperText={rejecting ? 'The staff member will see this.' : ' '}
            />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDecision(null)}>Cancel</Button>
          <Button variant="contained" color={rejecting ? 'error' : 'primary'} onClick={submit}
            disabled={saving || (rejecting && comment.trim() === '')}>
            {rejecting ? 'Reject' : 'Approve'}
          </Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}
