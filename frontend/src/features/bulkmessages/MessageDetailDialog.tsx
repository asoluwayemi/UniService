import { useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Stack, Tab, Table, TableBody, TableCell,
  TableHead, TableRow, Tabs, Typography,
} from '@mui/material';
import ReplayIcon from '@mui/icons-material/Replay';
import { DELIVERY_STATUS, MESSAGE_STATUS, formatDateTime, type DeliveryStatus, type MessageDetail } from './types';

interface Props {
  detail: MessageDetail;
  onClose: () => void;
  onRetry: () => void;
  onCancel: () => void;
  busy: boolean;
}

type Filter = 'ALL' | DeliveryStatus;

/** The delivery log of one message: who it went to on each channel, what failed and why, with retry. */
export function MessageDetailDialog({ detail, onClose, onRetry, onCancel, busy }: Props) {
  const [filter, setFilter] = useState<Filter>('ALL');
  const s = detail.summary;
  const failed = detail.deliveries.filter((d) => d.status === 'FAILED').length;
  const rows = filter === 'ALL' ? detail.deliveries : detail.deliveries.filter((d) => d.status === filter);
  const count = (st: DeliveryStatus) => detail.deliveries.filter((d) => d.status === st).length;

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="lg">
      <DialogTitle>{s.subject}</DialogTitle>
      <DialogContent dividers>
        <Stack spacing={2}>
          <Stack direction="row" spacing={1} alignItems="center" useFlexGap flexWrap="wrap">
            <Chip size="small" color={MESSAGE_STATUS[s.status].color} label={MESSAGE_STATUS[s.status].label} />
            <Typography variant="body2" color="text.secondary">
              {s.audienceLabel} · by {[s.sendEmail && 'email', s.sendSms && 'SMS'].filter(Boolean).join(' and ')}
              {s.requestedBy ? ` · from ${s.requestedBy}` : ''}
              {s.status === 'SCHEDULED' && s.scheduledFor ? ` · goes out ${formatDateTime(s.scheduledFor)}` : ''}
              {s.attachmentName ? ` · attachment: ${s.attachmentName}` : ''}
            </Typography>
          </Stack>
          {s.sendSms && s.smsProvider === 'log' && (
            <Alert severity="info">SMS was in log-only mode for this message: texts were written to the server log, not sent.</Alert>
          )}
          <Box sx={{ bgcolor: 'action.hover', borderRadius: 1, p: 2 }}>
            <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{detail.body}</Typography>
            {detail.smsText && (
              <Typography variant="body2" sx={{ mt: 1 }}><strong>SMS:</strong> {detail.smsText}</Typography>
            )}
          </Box>
          {detail.deliveries.length === 0 ? (
            <Typography color="text.secondary">
              {s.status === 'SCHEDULED' || s.status === 'QUEUED'
                ? 'Recipients are worked out when sending starts.'
                : 'No deliveries were recorded.'}
            </Typography>
          ) : (
            <>
              <Tabs value={filter} onChange={(_, v) => setFilter(v as Filter)} variant="scrollable">
                <Tab value="ALL" label={`All (${detail.deliveries.length})`} />
                <Tab value="SENT" label={`Sent (${count('SENT')})`} />
                <Tab value="FAILED" label={`Failed (${count('FAILED')})`} />
                <Tab value="SKIPPED" label={`Skipped (${count('SKIPPED')})`} />
                <Tab value="PENDING" label={`Waiting (${count('PENDING')})`} />
              </Tabs>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Staff</TableCell>
                    <TableCell>Channel</TableCell>
                    <TableCell>Address</TableCell>
                    <TableCell>Status</TableCell>
                    <TableCell>Details</TableCell>
                    <TableCell>Last try</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {rows.map((d) => (
                    <TableRow key={d.id}>
                      <TableCell>
                        {d.staffName}
                        <Typography variant="caption" color="text.secondary" display="block">
                          {d.staffNumber}{d.unitName ? ` · ${d.unitName}` : ''}
                        </Typography>
                      </TableCell>
                      <TableCell>{d.channel === 'EMAIL' ? 'Email' : `SMS${d.segments ? ` (${d.segments})` : ''}`}</TableCell>
                      <TableCell>{d.address ?? '—'}</TableCell>
                      <TableCell>
                        <Chip size="small" color={DELIVERY_STATUS[d.status].color} label={DELIVERY_STATUS[d.status].label} />
                      </TableCell>
                      <TableCell>
                        {d.reason}
                        {d.attempts > 1 && (
                          <Typography variant="caption" color="text.secondary" display="block">{d.attempts} tries</Typography>
                        )}
                      </TableCell>
                      <TableCell>{formatDateTime(d.lastAttemptAt)}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        {s.status === 'SCHEDULED' && (
          <Button color="error" onClick={onCancel} disabled={busy}>Cancel sending</Button>
        )}
        {failed > 0 && (
          <Button startIcon={<ReplayIcon />} onClick={onRetry} disabled={busy}>Retry failed ({failed})</Button>
        )}
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}
