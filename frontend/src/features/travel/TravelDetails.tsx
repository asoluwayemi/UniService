import { useState, type ReactNode } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Divider, Stack, Table, TableBody,
  TableCell, TableRow, TextField, Typography,
} from '@mui/material';
import AttachFileIcon from '@mui/icons-material/AttachFile';
import { httpClient } from '../../app/httpClient';
import {
  COST, PURPOSE, STATUS, TRANSPORT, downloadFile, errorMessage, formatDate, naira, tripDates, type TravelRequest,
} from './types';

/** Flags approved leave that falls within the trip. */
export function LeaveOverlapAlert({ travel }: { travel: TravelRequest }) {
  if (travel.leaveOverlaps.length === 0) return null;
  return (
    <Alert severity="warning">
      This trip overlaps approved leave:{' '}
      {travel.leaveOverlaps
        .map((l) => `${formatDate(l.startDate)} – ${formatDate(l.endDate)}${l.leaveType ? ` (${l.leaveType.toLowerCase().replace(/_/g, ' ')})` : ''}`)
        .join('; ')}
    </Alert>
  );
}

export function StatusChip({ travel }: { travel: TravelRequest }) {
  return (
    <Stack direction="row" spacing={0.5} sx={{ flexWrap: 'wrap', rowGap: 0.5 }}>
      <Chip size="small" label={STATUS[travel.status].label} color={STATUS[travel.status].color} />
      {travel.reportSubmittedAt && <Chip size="small" variant="outlined" label="Report filed" />}
      {travel.reportOverdue && <Chip size="small" color="error" label="Report overdue" />}
      {travel.leaveOverlaps.length > 0 && <Chip size="small" color="warning" variant="outlined" label="Overlaps leave" />}
    </Stack>
  );
}

/** Everything about one request: the trip, its costs, both decisions and the trip report. */
export function TravelDetailsDialog({
  travel, onClose, actions,
}: {
  travel: TravelRequest;
  onClose: () => void;
  actions?: ReactNode;
}) {
  const [error, setError] = useState<string | null>(null);

  async function download(which: 'document' | 'report-document') {
    try {
      await downloadFile(travel, which);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the file.'));
    }
  }

  const row = (label: string, value: ReactNode) => (
    <TableRow>
      <TableCell component="th" sx={{ width: 180, color: 'text.secondary', border: 0, py: 0.5, pl: 0 }}>{label}</TableCell>
      <TableCell sx={{ border: 0, py: 0.5 }}>{value}</TableCell>
    </TableRow>
  );

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>
        {travel.destination}
        <Typography variant="body2" color="text.secondary">
          {travel.staffName} · {travel.staffNumber}{travel.unitName ? ` · ${travel.unitName}` : ''}
        </Typography>
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          {error && <Alert severity="error">{error}</Alert>}
          <StatusChip travel={travel} />
          <LeaveOverlapAlert travel={travel} />
          <Table size="small">
            <TableBody>
              {row('Purpose', `${PURPOSE[travel.purpose]}: ${travel.purposeDetails}`)}
              {row('Destination', `${travel.destination} (${travel.international ? 'international' : 'local'})`)}
              {row('Dates', tripDates(travel))}
              {row('Transport', TRANSPORT[travel.transportMode])}
              {row('Funding', travel.fundingSource)}
              {travel.supportingDocument &&
                row(
                  'Supporting document',
                  <Button size="small" startIcon={<AttachFileIcon />} onClick={() => download('document')}>
                    {travel.supportingDocument.fileName}
                  </Button>,
                )}
            </TableBody>
          </Table>

          <Box>
            <Typography variant="subtitle2" gutterBottom>Estimated cost</Typography>
            <Table size="small">
              <TableBody>
                {travel.costLines.map((l, i) => (
                  <TableRow key={i}>
                    <TableCell>{COST[l.category]}{l.description ? ` – ${l.description}` : ''}</TableCell>
                    <TableCell align="right">{naira(l.amount)}</TableCell>
                  </TableRow>
                ))}
                <TableRow>
                  <TableCell sx={{ fontWeight: 600 }}>Total</TableCell>
                  <TableCell align="right" sx={{ fontWeight: 600 }}>{naira(travel.estimatedCost)}</TableCell>
                </TableRow>
              </TableBody>
            </Table>
          </Box>

          <Divider />
          <Box>
            <Typography variant="subtitle2" gutterBottom>Decisions</Typography>
            <Typography variant="body2">
              Head of unit{travel.headApproverName ? ` (${travel.headApproverName})` : ''}:{' '}
              {travel.headDecidedAt
                ? `${travel.headAmount != null ? `approved ${naira(travel.headAmount)}` : 'not approved'} by ${travel.headDecidedBy} on ${formatDate(travel.headDecidedAt)}`
                : travel.headApproverName ? 'not yet decided' : 'no head of unit on record'}
              {travel.headComment ? `. “${travel.headComment}”` : ''}
            </Typography>
            <Typography variant="body2">
              HR/finance:{' '}
              {travel.finalDecidedAt
                ? `${travel.approvedAmount != null ? `approved ${naira(travel.approvedAmount)}` : 'not approved'} by ${travel.finalDecidedBy} on ${formatDate(travel.finalDecidedAt)}`
                : 'not yet decided'}
              {travel.finalComment ? `. “${travel.finalComment}”` : ''}
            </Typography>
          </Box>

          {travel.status === 'APPROVED' && (
            <>
              <Divider />
              <Box>
                <Typography variant="subtitle2" gutterBottom>Trip report</Typography>
                {travel.reportSubmittedAt ? (
                  <>
                    <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{travel.reportSummary}</Typography>
                    <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                      Actual cost {naira(travel.reportActualCost)} · filed {formatDate(travel.reportSubmittedAt)}
                    </Typography>
                    {travel.reportDocument && (
                      <Button size="small" startIcon={<AttachFileIcon />} onClick={() => download('report-document')}>
                        {travel.reportDocument.fileName}
                      </Button>
                    )}
                  </>
                ) : (
                  <Typography variant="body2" color={travel.reportOverdue ? 'error' : 'text.secondary'}>
                    Due by {formatDate(travel.reportDueDate)}{travel.reportOverdue ? ' (overdue)' : ''}
                  </Typography>
                )}
              </Box>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        {actions}
      </DialogActions>
    </Dialog>
  );
}

/** Approve with an amount or decline with a reason; posts to {@code url} and hands back the updated request. */
export function DecisionDialog({
  travel, url, step, onClose, onDone,
}: {
  travel: TravelRequest;
  url: string;
  step: 'head' | 'final';
  onClose: () => void;
  onDone: (t: TravelRequest, approved: boolean) => void;
}) {
  const suggested = step === 'final' && travel.headAmount != null ? travel.headAmount : travel.estimatedCost;
  const [approve, setApprove] = useState(true);
  const [amount, setAmount] = useState(String(suggested));
  const [comment, setComment] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const value = Number(amount);
  const amountOk = amount.trim() !== '' && value > 0 && value <= travel.estimatedCost;
  const canSend = approve ? amountOk : comment.trim().length > 0;

  async function send() {
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<TravelRequest>(url, {
        approve,
        amount: approve ? value : null,
        comment: comment.trim() || null,
      });
      onDone(res.data, approve);
    } catch (e) {
      setError(errorMessage(e, 'Could not record the decision.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>
        {step === 'head' ? 'Review' : 'Final decision on'} {travel.staffName}'s trip to {travel.destination}
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <LeaveOverlapAlert travel={travel} />
          <Typography variant="body2" color="text.secondary">
            {tripDates(travel)} · asked for {naira(travel.estimatedCost)}
            {step === 'final' && travel.headAmount != null ? ` · head of unit approved ${naira(travel.headAmount)}` : ''}
          </Typography>
          <Stack direction="row" spacing={1}>
            <Button variant={approve ? 'contained' : 'outlined'} onClick={() => setApprove(true)}>Approve</Button>
            <Button variant={!approve ? 'contained' : 'outlined'} color="error" onClick={() => setApprove(false)}>
              Do not approve
            </Button>
          </Stack>
          {approve && (
            <TextField
              label="Approved amount (₦)"
              type="number"
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              error={!amountOk}
              helperText={amountOk ? 'You can approve less than was asked for.' : `Between ₦0 and ${naira(travel.estimatedCost)}`}
              slotProps={{ htmlInput: { min: 0, step: '0.01' } }}
            />
          )}
          <TextField
            label={approve ? 'Comment (optional)' : 'Reason'}
            value={comment}
            onChange={(e) => setComment(e.target.value)}
            multiline
            minRows={2}
            required={!approve}
            slotProps={{ htmlInput: { maxLength: 1000 } }}
          />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" color={approve ? 'primary' : 'error'} onClick={send} disabled={saving || !canSend}>
          {approve ? 'Approve' : 'Record decision'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
