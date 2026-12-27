import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem, Stack, Table,
  TableBody, TableContainer, TableCell, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import MailIcon from '@mui/icons-material/MarkEmailReadOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { REQUEST_STATUS, downloadLetter, errorMessage, formatDate, type MyLetters } from './types';

/** A staff member's official letters, and a form to ask HR for one. */
export function MyLettersPage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyLetters | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState({ templateId: '', purpose: '', addressee: '' });
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const load = useCallback(() => {
    httpClient.get<MyLetters>('/api/letters/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your letters.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function openForm() {
    setForm({ templateId: data?.requestable[0] ? String(data.requestable[0].id) : '', purpose: '', addressee: '' });
    setFormError(null);
    setOpen(true);
  }

  async function submit() {
    setSaving(true);
    setFormError(null);
    try {
      await httpClient.post('/api/letters/mine/requests', {
        templateId: Number(form.templateId), purpose: form.purpose.trim(), addressee: form.addressee.trim() || null,
      });
      setOpen(false);
      setNotice('Request sent. HR will prepare the letter and you will be notified when it is ready to download.');
      load();
    } catch (e) {
      setFormError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  async function withdraw(id: number, name: string) {
    const ok = await confirm({
      title: 'Withdraw this request?',
      message: `HR will no longer prepare your ${name.toLowerCase()}. You can ask again later.`,
      confirmText: 'Withdraw request',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/letters/mine/requests/${id}/cancel`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  async function download(id: number, referenceNo: string) {
    try {
      await downloadLetter({ id, referenceNo }, true);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the letter.'));
    }
  }

  const openRequests = data?.requests.filter((r) => r.status !== 'ISSUED') ?? [];

  return (
    <Box>
      <PageHeader
        title="My letters"
        subtitle="Official letters HR has issued to you, such as letters of introduction and certificates of service. Each carries a code anyone can check online."
        actions={data && data.requestable.length > 0 && (
          <Button variant="contained" onClick={openForm}>Request a letter</Button>
        )}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {!data && !error && <LoadingState />}

      {data && openRequests.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <Box sx={{ px: 2.5, pt: 2 }}><Typography variant="h6">Requests</Typography></Box>
          <TableContainer>
            <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Letter</TableCell><TableCell>Purpose</TableCell><TableCell>Asked on</TableCell>
                <TableCell>Status</TableCell><TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {openRequests.map((r) => (
                <TableRow key={r.id}>
                  <TableCell>{r.templateName}</TableCell>
                  <TableCell>
                    {r.purpose}
                    {r.status === 'DECLINED' && r.decisionComment && (
                      <Typography variant="body2" color="error.main">HR: {r.decisionComment}</Typography>
                    )}
                  </TableCell>
                  <TableCell>{formatDate(r.createdAt)}</TableCell>
                  <TableCell><Chip size="small" label={REQUEST_STATUS[r.status].label} color={REQUEST_STATUS[r.status].color} variant="outlined" /></TableCell>
                  <TableCell align="right">
                    {r.status === 'REQUESTED' && <Button size="small" onClick={() => withdraw(r.id, r.templateName)}>Withdraw</Button>}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
            </Table>
          </TableContainer>
        </Card>
      )}

      {data && (
        <Card>
          {data.letters.length === 0 ? (
            <EmptyState
              icon={<MailIcon />}
              title="No letters yet"
              description={data.requestable.length > 0
                ? 'Letters HR issues to you appear here. You can ask for a letter of introduction, a certificate of service or an employment confirmation.'
                : 'Letters HR issues to you appear here.'}
              action={data.requestable.length > 0 ? <Button variant="outlined" onClick={openForm}>Request a letter</Button> : undefined}
              bare
            />
          ) : (
            <TableContainer>
              <Table>
              <TableHead>
                <TableRow>
                  <TableCell>Reference</TableCell><TableCell>Letter</TableCell><TableCell>Issued</TableCell>
                  <TableCell>Status</TableCell><TableCell align="right">PDF</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {data.letters.map((l) => (
                  <TableRow key={l.id}>
                    <TableCell sx={{ fontFamily: 'monospace', whiteSpace: 'nowrap' }}>{l.referenceNo}</TableCell>
                    <TableCell>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>{l.templateName ?? l.heading}</Typography>
                      {l.addressee && <Typography variant="body2" color="text.secondary" noWrap sx={{ maxWidth: 320 }}>To: {l.addressee.split('\n')[0]}</Typography>}
                    </TableCell>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatDate(l.issuedAt)}</TableCell>
                    <TableCell>
                      {l.revokedAt
                        ? <Tooltip title={l.revokeReason ?? ''}><Chip size="small" color="error" variant="outlined" label="Withdrawn" /></Tooltip>
                        : <Chip size="small" color="success" variant="outlined" label="Valid" />}
                    </TableCell>
                    <TableCell align="right">
                      <IconButton aria-label={`Download ${l.referenceNo}`} onClick={() => download(l.id, l.referenceNo)}>
                        <DownloadIcon fontSize="small" />
                      </IconButton>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
              </Table>
            </TableContainer>
          )}
        </Card>
      )}

      <Dialog open={open} onClose={() => setOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>Request a letter</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {formError && <Alert severity="error">{formError}</Alert>}
            <TextField select label="Letter" value={form.templateId} onChange={(e) => setForm({ ...form, templateId: e.target.value })}>
              {data?.requestable.map((t) => <MenuItem key={t.id} value={String(t.id)}>{t.name}</MenuItem>)}
            </TextField>
            <TextField
              label="What is it for?" required value={form.purpose} inputProps={{ maxLength: 500 }}
              onChange={(e) => setForm({ ...form, purpose: e.target.value })}
              helperText="Appears in the letter, e.g. “a UK visa application” or “opening a bank account”."
            />
            <TextField
              label="Addressed to (optional)" multiline minRows={2} value={form.addressee} inputProps={{ maxLength: 500 }}
              onChange={(e) => setForm({ ...form, addressee: e.target.value })}
              helperText="Leave blank for “To whom it may concern”. One line per address line."
            />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setOpen(false)}>Cancel</Button>
          <Button variant="contained" onClick={submit} disabled={saving || !form.templateId || !form.purpose.trim()}>
            Send request
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
