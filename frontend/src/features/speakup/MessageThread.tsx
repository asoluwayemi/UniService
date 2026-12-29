import { useState } from 'react';
import { Box, Button, Stack, TextField, Typography } from '@mui/material';
import { formatDate, type MessageView } from './types';

/** Messages between the reporter and the case handler, with a box for the next one. */
export function MessageThread({ messages, onSend, disabled }: {
  messages: MessageView[]; onSend?: (body: string) => Promise<boolean>; disabled?: boolean;
}) {
  const [body, setBody] = useState('');
  const [sending, setSending] = useState(false);

  async function send() {
    if (!onSend || !body.trim()) return;
    setSending(true);
    const ok = await onSend(body.trim());
    setSending(false);
    if (ok) setBody('');
  }

  return (
    <Stack spacing={1}>
      {messages.length === 0 && <Typography color="text.secondary" variant="body2">No messages yet.</Typography>}
      {messages.map((m) => (
        <Box key={m.id} sx={{ p: 1.5, borderRadius: 1, border: 1, borderColor: 'divider', bgcolor: m.fromReporter ? 'action.hover' : 'transparent' }}>
          <Typography variant="caption" color="text.secondary">{m.author} · {formatDate(m.sentAt)}</Typography>
          <Typography sx={{ whiteSpace: 'pre-wrap' }}>{m.body}</Typography>
        </Box>
      ))}
      {onSend && !disabled && (
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'flex-start' }}>
          <TextField label="Message" value={body} onChange={(e) => setBody(e.target.value)} multiline minRows={2}
            fullWidth inputProps={{ maxLength: 4000 }} />
          <Button variant="contained" onClick={send} disabled={sending || !body.trim()}>Send</Button>
        </Stack>
      )}
    </Stack>
  );
}
