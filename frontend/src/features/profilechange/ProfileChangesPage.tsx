import { usePageTitle } from '../../app/BrandingContext';
import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Link, Paper, Stack, Tab, Table,
  TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { STATUS_COLOR, displayValue, errorMessage, fieldLabel, type ChangeRequest } from './types';

function statusLabel(s: string): string {
  return s.charAt(0) + s.slice(1).toLowerCase();
}

/** HR review of staff requests to change sensitive record details. */
export function ProfileChangesPage() {
  usePageTitle('Profile change requests');
  const [tab, setTab] = useState<'pending' | 'all'>('pending');
  const [rows, setRows] = useState<ChangeRequest[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [reviewing, setReviewing] = useState<ChangeRequest | null>(null);

  const load = useCallback(() => {
    setRows(null);
    httpClient.get<ChangeRequest[]>('/api/profile-changes', { params: { pending: tab === 'pending' } })
      .then((r) => setRows(r.data))
      .catch((e) => { setRows([]); setError(errorMessage(e, 'Could not load change requests.')); });
  }, [tab]);

  useEffect(() => { load(); }, [load]);

  return (
    <Stack spacing={3}>
      <Box>
        <Typography variant="h4" component="h1">Profile change requests</Typography>
        <Typography color="text.secondary">
          Check each change against evidence before approving. Approved changes update the record at once; bank
          changes apply from the next payroll. Nobody can approve a change to their own record.
        </Typography>
      </Box>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      <Card>
        <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ px: 2, borderBottom: 1, borderColor: 'divider' }}>
          <Tab value="pending" label="Waiting for review" />
          <Tab value="all" label="History" />
        </Tabs>
        <TableContainer component={Paper} elevation={0}>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Staff</TableCell><TableCell>Change</TableCell><TableCell>Requested</TableCell>
                <TableCell>Asked on</TableCell><TableCell>Status</TableCell><TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {rows?.map((r) => (
                <TableRow key={r.id} hover>
                  <TableCell>
                    <Link component={RouterLink} to={`/staff/${r.staffProfileId}`}>{r.staffName}</Link>
                    <Typography variant="caption" display="block" color="text.secondary">{r.staffNumber}</Typography>
                  </TableCell>
                  <TableCell>{r.changeLabel}</TableCell>
                  <TableCell sx={{ maxWidth: 320 }}>
                    {Object.entries(r.requestedValues).map(([k, v]) => `${fieldLabel(k)}: ${displayValue(v)}`).join(' · ')}
                  </TableCell>
                  <TableCell>{r.createdAt.slice(0, 10)}</TableCell>
                  <TableCell>
                    <Chip size="small" label={statusLabel(r.status)} color={STATUS_COLOR[r.status]} />
                    {r.reviewedBy && <Typography variant="caption" display="block" color="text.secondary">by {r.reviewedBy}</Typography>}
                  </TableCell>
                  <TableCell align="right">
                    <Button size="small" variant={r.status === 'PENDING' ? 'contained' : 'text'} onClick={() => setReviewing(r)}>
                      {r.status === 'PENDING' ? 'Review' : 'View'}
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
              {rows?.length === 0 && (
                <TableRow><TableCell colSpan={6}>{tab === 'pending' ? 'Nothing waiting for review.' : 'No change requests yet.'}</TableCell></TableRow>
              )}
              {rows === null && <TableRow><TableCell colSpan={6}>Loading…</TableCell></TableRow>}
            </TableBody>
          </Table>
        </TableContainer>
      </Card>
      {reviewing && (
        <ReviewDialog
          request={reviewing}
          onClose={() => setReviewing(null)}
          onDone={() => { setReviewing(null); load(); }}
        />
      )}
    </Stack>
  );
}

function ReviewDialog({ request, onClose, onDone }: { request: ChangeRequest; onClose: () => void; onDone: () => void }) {
  const [comment, setComment] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const pending = request.status === 'PENDING';
  const before = pending ? request.currentValues : request.previousValues;

  async function decide(action: 'approve' | 'reject') {
    setError(null);
    if (action === 'reject' && !comment.trim()) {
      setError('Say why it is rejected, so the staff member can put it right.');
      return;
    }
    setSaving(true);
    try {
      await httpClient.post(`/api/profile-changes/${request.id}/${action}`, { comment: comment.trim() || null });
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the decision.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle sx={{ fontWeight: 800 }}>{request.changeLabel}: {request.staffName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          {error && <Alert severity="error">{error}</Alert>}
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell />
                <TableCell>{pending ? 'On record now' : 'Before'}</TableCell>
                <TableCell>{pending ? 'Requested' : 'After'}</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {Object.entries(request.requestedValues).map(([k, v]) => {
                const old = before?.[k];
                const changed = (old ?? '') !== v;
                return (
                  <TableRow key={k}>
                    <TableCell sx={{ fontWeight: 600 }}>{fieldLabel(k)}</TableCell>
                    <TableCell>{before ? displayValue(old) : '—'}</TableCell>
                    <TableCell sx={{ fontWeight: changed ? 700 : 400, color: changed ? 'warning.dark' : undefined }}>{displayValue(v)}</TableCell>
                  </TableRow>
                );
              })}
            </TableBody>
          </Table>
          <Box>
            <Typography variant="subtitle2">Reason given</Typography>
            <Typography variant="body2">{request.reason}</Typography>
            <Typography variant="caption" color="text.secondary">
              Asked by {request.requestedByUsername} on {request.createdAt.slice(0, 10)}
            </Typography>
          </Box>
          {request.changeType === 'BANK_DETAILS' && pending && (
            <Alert severity="warning">
              Confirm the new account with the staff member directly (not by replying to a message) and check that the
              account name matches theirs. Redirected salaries are a common fraud.
            </Alert>
          )}
          {pending ? (
            <TextField label="Comment (required to reject)" value={comment} onChange={(e) => setComment(e.target.value)}
              multiline minRows={2} fullWidth slotProps={{ htmlInput: { maxLength: 1000 } }} />
          ) : (
            request.reviewedBy && (
              <Typography variant="body2">
                {statusLabel(request.status)} by {request.reviewedBy}{request.reviewedAt ? ` on ${request.reviewedAt.slice(0, 10)}` : ''}
                {request.reviewComment ? `: ${request.reviewComment}` : ''}
              </Typography>
            )
          )}
        </Stack>
      </DialogContent>
      <DialogActions sx={{ p: 2.5 }}>
        <Button onClick={onClose} disabled={saving}>{pending ? 'Cancel' : 'Close'}</Button>
        {pending && <Button color="error" onClick={() => decide('reject')} disabled={saving}>Reject</Button>}
        {pending && <Button variant="contained" onClick={() => decide('approve')} disabled={saving}>Approve and update record</Button>}
      </DialogActions>
    </Dialog>
  );
}
