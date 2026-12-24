import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Card, Chip, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs, Typography,
} from '@mui/material';
import ForwardToInboxIcon from '@mui/icons-material/ForwardToInboxOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { ComposeMessage } from './ComposeMessage';
import { MessageDetailDialog } from './MessageDetailDialog';
import {
  MESSAGE_STATUS, errorMessage, formatDateTime, type Counts, type MessageDetail, type MessageSummary, type Settings,
  type UnitOption,
} from './types';

function CountsCell({ counts }: { counts: Counts | null }) {
  if (!counts) return <Typography variant="body2" color="text.secondary">—</Typography>;
  if (counts.total === 0) return <Typography variant="body2" color="text.secondary">Not started</Typography>;
  return (
    <Stack direction="row" spacing={0.5} useFlexGap flexWrap="wrap">
      <Chip size="small" color="success" variant="outlined" label={`${counts.sent} sent`} />
      {counts.failed > 0 && <Chip size="small" color="error" variant="outlined" label={`${counts.failed} failed`} />}
      {counts.skipped > 0 && <Chip size="small" variant="outlined" label={`${counts.skipped} skipped`} />}
      {counts.pending > 0 && <Chip size="small" color="warning" variant="outlined" label={`${counts.pending} waiting`} />}
    </Stack>
  );
}

/** HR sends emails and SMS to many staff at once and follows what was delivered. */
export function BulkMessagesPage() {
  const confirm = useConfirm();
  const [tab, setTab] = useState<'compose' | 'history'>('compose');
  const [settings, setSettings] = useState<Settings | null>(null);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [history, setHistory] = useState<MessageSummary[] | null>(null);
  const [detail, setDetail] = useState<MessageDetail | null>(null);
  const [composeKey, setComposeKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const loadHistory = useCallback(() => {
    httpClient
      .get<MessageSummary[]>('/api/bulk-messages')
      .then((r) => setHistory(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load sent messages.')));
  }, []);

  useEffect(() => {
    httpClient
      .get<Settings>('/api/bulk-messages/settings')
      .then((r) => setSettings(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the message settings.')));
    httpClient.get<UnitOption[]>('/api/bulk-messages/units').then((r) => setUnits(r.data)).catch(() => {});
    loadHistory();
  }, [loadHistory]);

  // Follow progress while anything is still going out.
  const active = history?.some((m) => m.status === 'QUEUED' || m.status === 'SENDING') ?? false;
  useEffect(() => {
    if (!active) return;
    const timer = setInterval(loadHistory, 5000);
    return () => clearInterval(timer);
  }, [active, loadHistory]);

  async function open(id: number) {
    try {
      const res = await httpClient.get<MessageDetail>(`/api/bulk-messages/${id}`);
      setDetail(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not load the delivery log.'));
    }
  }

  async function act(action: 'retry' | 'cancel') {
    if (!detail) return;
    const ok = await confirm(
      action === 'retry'
        ? { title: 'Retry the failed deliveries?', message: 'They are sent again in the background, to each person\'s current address.', confirmText: 'Retry' }
        : { title: 'Cancel this scheduled message?', message: 'Nobody will receive it.', confirmText: 'Cancel sending', tone: 'danger' },
    );
    if (!ok) return;
    setBusy(true);
    try {
      await httpClient.post(`/api/bulk-messages/${detail.summary.id}/${action}`);
      setNotice(action === 'retry' ? 'Retrying the failed deliveries.' : 'The scheduled message was cancelled.');
      setDetail(null);
      loadHistory();
    } catch (e) {
      setError(errorMessage(e, action === 'retry' ? 'Could not retry.' : 'Could not cancel the message.'));
    } finally {
      setBusy(false);
    }
  }

  function sent(m: MessageSummary) {
    setNotice(
      m.status === 'SCHEDULED'
        ? `"${m.subject}" is scheduled for ${formatDateTime(m.scheduledFor)}.`
        : `"${m.subject}" is being sent in the background. Follow it here.`,
    );
    setComposeKey((k) => k + 1);
    setTab('history');
    loadHistory();
  }

  return (
    <Box>
      <PageHeader title="Bulk messages" subtitle="Email and SMS many staff at once, now or at a set time" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="compose" label="New message" />
        <Tab value="history" label="Sent and scheduled" />
      </Tabs>

      {tab === 'compose' &&
        (settings ? <ComposeMessage key={composeKey} settings={settings} units={units} onSent={sent} /> : !error && <LoadingState />)}

      {tab === 'history' && (
        <>
          {history === null && !error && <LoadingState />}
          {history?.length === 0 && (
            <Card>
              <EmptyState icon={<ForwardToInboxIcon />} title="No messages yet" description="Messages you send or schedule appear here." />
            </Card>
          )}
          {history && history.length > 0 && (
            <Card>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Subject</TableCell>
                    <TableCell>Recipients</TableCell>
                    <TableCell>Status</TableCell>
                    <TableCell>Email</TableCell>
                    <TableCell>SMS</TableCell>
                    <TableCell>When</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {history.map((m) => (
                    <TableRow key={m.id} hover sx={{ cursor: 'pointer' }} onClick={() => open(m.id)}>
                      <TableCell>{m.subject}</TableCell>
                      <TableCell>{m.audienceLabel}</TableCell>
                      <TableCell>
                        <Chip size="small" color={MESSAGE_STATUS[m.status].color} label={MESSAGE_STATUS[m.status].label} />
                      </TableCell>
                      <TableCell><CountsCell counts={m.email} /></TableCell>
                      <TableCell><CountsCell counts={m.sms} /></TableCell>
                      <TableCell>{formatDateTime(m.status === 'SCHEDULED' ? m.scheduledFor : m.startedAt ?? m.createdAt)}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Card>
          )}
        </>
      )}

      {detail && (
        <MessageDetailDialog
          detail={detail}
          busy={busy}
          onClose={() => setDetail(null)}
          onRetry={() => act('retry')}
          onCancel={() => act('cancel')}
        />
      )}
    </Box>
  );
}
