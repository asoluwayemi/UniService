import { Box, Button, Chip, Paper, Stack, Typography } from '@mui/material';
import { alpha } from '@mui/material/styles';
import AttachFileIcon from '@mui/icons-material/AttachFile';
import LockIcon from '@mui/icons-material/LockOutlined';
import { PRIORITY, STATUS, downloadAttachment, formatDateTime, type MessageView, type TicketSummary } from './types';

export function StatusChip({ ticket }: { ticket: Pick<TicketSummary, 'status'> }) {
  const s = STATUS[ticket.status];
  return <Chip size="small" label={s.label} color={s.color} variant={ticket.status === 'CLOSED' ? 'outlined' : 'filled'} />;
}

export function PriorityChip({ ticket }: { ticket: Pick<TicketSummary, 'priority'> }) {
  const p = PRIORITY[ticket.priority];
  return <Chip size="small" label={p.label} color={p.color} variant="outlined" />;
}

/** The conversation on a ticket, oldest first. Internal notes are shaded and marked; staff never receive them. */
export function MessageThread({ messages, scope }: { messages: MessageView[]; scope: 'mine' | 'manage' }) {
  return (
    <Stack spacing={1.5}>
      {messages.map((m) => (
        <Paper
          key={m.id}
          variant="outlined"
          data-testid={m.internal ? 'internal-note' : 'message'}
          sx={{
            p: 1.5,
            ml: m.fromHr ? 0 : { sm: 6 },
            mr: m.fromHr ? { sm: 6 } : 0,
            bgcolor: (t) => (m.internal ? alpha(t.palette.warning.main, 0.08) : m.fromHr ? t.palette.action.hover : t.palette.background.paper),
            borderStyle: m.internal ? 'dashed' : 'solid',
          }}
        >
          <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 0.5 }}>
            <Typography variant="subtitle2">{m.authorName}{m.fromHr ? ' (HR)' : ''}</Typography>
            {m.internal && <Chip size="small" icon={<LockIcon />} label="Internal note" color="warning" variant="outlined" />}
            <Box sx={{ flex: 1 }} />
            <Typography variant="caption" color="text.secondary">{formatDateTime(m.createdAt)}</Typography>
          </Stack>
          <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{m.body}</Typography>
          {m.attachment && (
            <Button size="small" startIcon={<AttachFileIcon />} sx={{ mt: 0.5 }} onClick={() => downloadAttachment(m, scope)}>
              {m.attachment.fileName}
            </Button>
          )}
        </Paper>
      ))}
    </Stack>
  );
}

/** A small "attach a file" button around a hidden file input. */
export function AttachButton({ file, onChange, label = 'Attachment' }: { file: File | null; onChange: (f: File | null) => void; label?: string }) {
  return (
    <Button component="label" variant="outlined" size="small" startIcon={<AttachFileIcon />}>
      {file ? `Attached: ${file.name}` : 'Attach a file (optional)'}
      <input hidden type="file" aria-label={label} onChange={(e) => onChange(e.target.files?.[0] ?? null)} />
    </Button>
  );
}
