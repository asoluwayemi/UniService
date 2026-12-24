import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, Table, TableBody,
  TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import SupportIcon from '@mui/icons-material/SupportAgentOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { AttachButton, MessageThread, StatusChip } from './TicketParts';
import {
  CATEGORY, errorMessage, formatDate, type HelpdeskCategory, type TicketDetail, type TicketSummary,
} from './types';

/** A staff member's questions and requests to HR: raise one, follow the replies, confirm or reopen when resolved. */
export function MyHrRequestsPage() {
  const [items, setItems] = useState<TicketSummary[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [creating, setCreating] = useState(false);
  const [openId, setOpenId] = useState<number | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<TicketSummary[]>('/api/helpdesk/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your HR requests.')));
  }, []);

  useEffect(load, [load]);

  const waiting = items?.filter((t) => t.status === 'WAITING_ON_STAFF') ?? [];
  const toConfirm = items?.filter((t) => t.status === 'RESOLVED') ?? [];

  return (
    <Box>
      <PageHeader
        title="My HR requests"
        subtitle="Ask HR about pay, records, leave, letters, pensions or ID cards and follow the replies here"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setCreating(true)}>
            New request
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {waiting.map((t) => (
        <Alert key={t.id} severity="warning" sx={{ mb: 2 }}
          action={<Button color="inherit" size="small" onClick={() => setOpenId(t.id)}>Reply</Button>}>
          HR is waiting for your reply on {t.reference}: {t.subject}
        </Alert>
      ))}
      {toConfirm.map((t) => (
        <Alert key={t.id} severity="info" sx={{ mb: 2 }}
          action={<Button color="inherit" size="small" onClick={() => setOpenId(t.id)}>Open</Button>}>
          {t.reference} was resolved. Confirm it, or reopen it by {formatDate(t.reopenUntil)} if it is not sorted out.
        </Alert>
      ))}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState
          icon={<SupportIcon />}
          title="No HR requests yet"
          description="Send HR a question or request. You will be told by notification and email when they reply."
        />
      )}
      {items && items.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Reference</TableCell>
                  <TableCell>Subject</TableCell>
                  <TableCell>Category</TableCell>
                  <TableCell>Raised</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((t) => (
                  <TableRow key={t.id} hover>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{t.reference}</TableCell>
                    <TableCell>{t.subject}</TableCell>
                    <TableCell>{CATEGORY[t.category]}</TableCell>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatDate(t.createdAt)}</TableCell>
                    <TableCell><StatusChip ticket={t} /></TableCell>
                    <TableCell align="right">
                      <Button size="small" onClick={() => setOpenId(t.id)}>Open</Button>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}

      {creating && (
        <NewRequestDialog
          onClose={() => setCreating(false)}
          onSent={(d) => {
            setCreating(false);
            setNotice(`Request ${d.ticket.reference} sent to HR. They aim to reply by ${formatDate(d.ticket.firstReplyDue)}.`);
            load();
          }}
        />
      )}
      {openId !== null && <MyTicketDialog id={openId} onClose={() => setOpenId(null)} onChanged={load} />}
    </Box>
  );
}

export function NewRequestDialog({ onClose, onSent }: { onClose: () => void; onSent: (d: TicketDetail) => void }) {
  const [category, setCategory] = useState<HelpdeskCategory>('PAYSLIP_SALARY');
  const [subject, setSubject] = useState('');
  const [message, setMessage] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function send() {
    setSaving(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('data', new Blob([JSON.stringify({ category, subject: subject.trim(), message: message.trim() })], { type: 'application/json' }));
      if (file) form.append('file', file);
      const res = await httpClient.post<TicketDetail>('/api/helpdesk/mine', form);
      onSent(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>New HR request</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField select label="Category" value={category} onChange={(e) => setCategory(e.target.value as HelpdeskCategory)}>
            {(Object.keys(CATEGORY) as HelpdeskCategory[]).map((c) => <MenuItem key={c} value={c}>{CATEGORY[c]}</MenuItem>)}
          </TextField>
          <TextField label="Subject" value={subject} onChange={(e) => setSubject(e.target.value)} required
            slotProps={{ htmlInput: { maxLength: 200 } }} />
          <TextField label="Message" value={message} onChange={(e) => setMessage(e.target.value)} required multiline minRows={4}
            slotProps={{ htmlInput: { maxLength: 4000 } }} />
          <Box><AttachButton file={file} onChange={setFile} /></Box>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" onClick={send} disabled={saving || !subject.trim() || !message.trim()}>Send to HR</Button>
      </DialogActions>
    </Dialog>
  );
}

function MyTicketDialog({ id, onClose, onChanged }: { id: number; onClose: () => void; onChanged: () => void }) {
  const [detail, setDetail] = useState<TicketDetail | null>(null);
  const [reply, setReply] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [reopening, setReopening] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<TicketDetail>(`/api/helpdesk/mine/${id}`).then((r) => setDetail(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not open the request.')));
  }, [id]);

  async function act(run: () => Promise<{ data: TicketDetail }>, fallback: string) {
    setSaving(true);
    setError(null);
    try {
      const res = await run();
      setDetail(res.data);
      setReply('');
      setFile(null);
      setReopening(false);
      onChanged();
    } catch (e) {
      setError(errorMessage(e, fallback));
    } finally {
      setSaving(false);
    }
  }

  function sendReply() {
    const form = new FormData();
    form.append('message', reply.trim());
    if (file) form.append('file', file);
    return act(() => httpClient.post<TicketDetail>(`/api/helpdesk/mine/${id}/reply`, form), 'Could not send your reply.');
  }

  const t = detail?.ticket;
  const active = t && (t.status === 'OPEN' || t.status === 'IN_PROGRESS' || t.status === 'WAITING_ON_STAFF');

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{t ? `${t.reference}: ${t.subject}` : 'HR request'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {!detail && !error && <LoadingState variant="detail" />}
        {t && detail && (
          <Stack spacing={2}>
            <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap">
              <StatusChip ticket={t} />
              <Typography variant="body2" color="text.secondary">
                {CATEGORY[t.category]} · raised {formatDate(t.createdAt)}
                {t.assigneeName ? ` · handled by ${t.assigneeName}` : ''}
              </Typography>
            </Stack>
            {t.status === 'CLOSED' && (
              <Alert severity="info">This request is closed{t.autoClosed ? ' (it closed on its own after the 7-day window)' : ''}. Raise a new request if you need more help.</Alert>
            )}
            <MessageThread messages={detail.messages} scope="mine" />
            {active && (
              <Stack spacing={1}>
                <TextField label="Your reply" value={reply} onChange={(e) => setReply(e.target.value)} multiline minRows={3}
                  slotProps={{ htmlInput: { maxLength: 4000 } }} />
                <Stack direction="row" spacing={1} justifyContent="space-between">
                  <AttachButton file={file} onChange={setFile} />
                  <Button variant="contained" disabled={saving || !reply.trim()} onClick={sendReply}>Send reply</Button>
                </Stack>
              </Stack>
            )}
            {t.status === 'RESOLVED' && detail.canReopen && !reopening && (
              <Alert severity="success" action={
                <Stack direction="row" spacing={1}>
                  <Button color="inherit" size="small" disabled={saving}
                    onClick={() => act(() => httpClient.post<TicketDetail>(`/api/helpdesk/mine/${id}/confirm`), 'Could not confirm.')}>
                    Confirm resolved
                  </Button>
                  <Button color="inherit" size="small" onClick={() => setReopening(true)}>Reopen</Button>
                </Stack>
              }>
                Is this sorted out? You can reopen it until {formatDate(t.reopenUntil)}.
              </Alert>
            )}
            {reopening && (
              <Stack spacing={1}>
                <TextField label="Why is it not sorted out?" value={reply} onChange={(e) => setReply(e.target.value)} multiline minRows={2}
                  slotProps={{ htmlInput: { maxLength: 3900 } }} />
                <Stack direction="row" spacing={1} justifyContent="flex-end">
                  <Button onClick={() => setReopening(false)}>Cancel</Button>
                  <Button variant="contained" disabled={saving || !reply.trim()}
                    onClick={() => act(() => httpClient.post<TicketDetail>(`/api/helpdesk/mine/${id}/reopen`, { reason: reply.trim() }), 'Could not reopen.')}>
                    Reopen request
                  </Button>
                </Stack>
              </Stack>
            )}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}
