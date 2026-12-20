import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem, Stack, Tab,
  Table, TableBody, TableCell, TableHead, TableRow, Tabs, TextField, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import BadgeIcon from '@mui/icons-material/BadgeOutlined';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import InboxIcon from '@mui/icons-material/InboxOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { IssueCardDialog } from './IssueCardDialog';
import { PhotoBox } from './PhotoBox';
import {
  CARD_STATUS, REASON, downloadCard, errorMessage, formatDate, useApiImage, type CardRequest, type IdCard,
  type StaffOption,
} from './types';

type TabKey = 'requests' | 'cards';

/** HR issues and prints staff ID cards, deals with requests, and stops lost or cancelled cards. */
export function IdCardsPage() {
  const [tab, setTab] = useState<TabKey>('requests');
  const [requests, setRequests] = useState<CardRequest[] | null>(null);
  const [cards, setCards] = useState<IdCard[] | null>(null);
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [issuing, setIssuing] = useState<{ request: CardRequest | null } | null>(null);
  const [ending, setEnding] = useState<IdCard | null>(null);
  const [declining, setDeclining] = useState<CardRequest | null>(null);

  const load = useCallback(() => {
    const fail = (e: unknown) => setError(errorMessage(e, 'Could not load ID cards.'));
    httpClient.get<CardRequest[]>('/api/id-cards/requests', { params: { status: 'REQUESTED' } }).then((r) => setRequests(r.data)).catch(fail);
    httpClient.get<IdCard[]>('/api/id-cards').then((r) => setCards(r.data)).catch(fail);
    httpClient.get<StaffOption[]>('/api/id-cards/staff').then((r) => setStaff(r.data)).catch(fail);
  }, []);

  useEffect(load, [load]);

  async function download(card: IdCard) {
    try {
      await downloadCard(card);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the card.'));
    }
  }

  function issued(card: IdCard) {
    setIssuing(null);
    setNotice(`Issued card ${card.cardNumber} to ${card.staffName}. Download it below to print; they have been told to collect it.`);
    setTab('cards');
    load();
  }

  return (
    <Box>
      <PageHeader
        title="ID cards"
        subtitle="Issue and print staff identity cards; each has a QR code anyone can scan to check it"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setIssuing({ request: null })}>
            Issue a card
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="requests" label={`Requests${requests?.length ? ` (${requests.length})` : ''}`} />
        <Tab value="cards" label="Cards" />
      </Tabs>

      {tab === 'requests' && (
        <>
          {requests === null && !error && <LoadingState />}
          {requests?.length === 0 && (
            <Card>
              <EmptyState icon={<InboxIcon />} title="No card requests" description="Requests from staff for a new or replacement card appear here." />
            </Card>
          )}
          {requests && requests.length > 0 && (
            <Card>
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Photo sent</TableCell>
                      <TableCell>Staff</TableCell>
                      <TableCell>Reason</TableCell>
                      <TableCell>Asked</TableCell>
                      <TableCell align="right">Actions</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {requests.map((r) => (
                      <TableRow key={r.id} hover>
                        <TableCell>{r.hasPhoto ? <RequestPhoto id={r.id} /> : <Typography variant="caption" color="text.secondary">Uses photo on file</Typography>}</TableCell>
                        <TableCell>
                          <Typography variant="body2" fontWeight={600}>{r.staffName}</Typography>
                          <Typography variant="caption" color="text.secondary">
                            {[r.staffNumber, r.unitName].filter(Boolean).join(' · ')}
                          </Typography>
                        </TableCell>
                        <TableCell>
                          <Chip size="small" label={REASON[r.reason]} color={r.reason === 'LOST' ? 'error' : 'default'} />
                          {r.note && (
                            <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 0.5 }}>
                              {r.note}
                            </Typography>
                          )}
                        </TableCell>
                        <TableCell>{formatDate(r.createdAt)}</TableCell>
                        <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                          <Button size="small" onClick={() => setDeclining(r)}>Decline</Button>
                          <Button size="small" variant="contained" onClick={() => setIssuing({ request: r })}>Issue card</Button>
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            </Card>
          )}
        </>
      )}

      {tab === 'cards' && (
        <>
          {cards === null && !error && <LoadingState />}
          {cards?.length === 0 && (
            <Card>
              <EmptyState icon={<BadgeIcon />} title="No cards issued yet" description="Issue a card to a member of staff to print it." />
            </Card>
          )}
          {cards && cards.length > 0 && (
            <Card>
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Card</TableCell>
                      <TableCell>Staff</TableCell>
                      <TableCell>Valid</TableCell>
                      <TableCell>Status</TableCell>
                      <TableCell align="right">Actions</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {cards.map((c) => (
                      <TableRow key={c.id} hover>
                        <TableCell sx={{ fontFamily: 'monospace' }}>{c.cardNumber}</TableCell>
                        <TableCell>
                          <Typography variant="body2" fontWeight={600}>{c.staffName}</Typography>
                          <Typography variant="caption" color="text.secondary">{c.staffNumber}</Typography>
                        </TableCell>
                        <TableCell>
                          {formatDate(c.issuedOn)} – {formatDate(c.expiresOn)}
                        </TableCell>
                        <TableCell>
                          <Chip size="small" label={CARD_STATUS[c.displayStatus].label} color={CARD_STATUS[c.displayStatus].color} />
                          {c.endReason && (
                            <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 0.5 }}>
                              {c.endReason}
                            </Typography>
                          )}
                        </TableCell>
                        <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                          <Tooltip title="Download to print">
                            <IconButton size="small" aria-label={`Download card ${c.cardNumber}`} onClick={() => download(c)}>
                              <DownloadIcon fontSize="small" />
                            </IconButton>
                          </Tooltip>
                          {c.status === 'ACTIVE' && (
                            <Button size="small" color="error" onClick={() => setEnding(c)}>Stop card</Button>
                          )}
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            </Card>
          )}
        </>
      )}

      {issuing && (
        <IssueCardDialog staff={staff} request={issuing.request} onClose={() => setIssuing(null)} onIssued={issued} />
      )}
      {ending && (
        <ReasonDialog
          title={`Stop card ${ending.cardNumber}`}
          withStatus
          confirmText="Stop card"
          onClose={() => setEnding(null)}
          onSubmit={async (reason, status) => {
            await httpClient.post(`/api/id-cards/${ending.id}/end`, { status, reason });
            setEnding(null);
            setNotice(`Card ${ending.cardNumber} has been stopped. Anyone who scans it will see that.`);
            load();
          }}
        />
      )}
      {declining && (
        <ReasonDialog
          title={`Decline ${declining.staffName}'s request`}
          confirmText="Decline request"
          onClose={() => setDeclining(null)}
          onSubmit={async (reason) => {
            await httpClient.post(`/api/id-cards/requests/${declining.id}/decline`, { reason });
            setDeclining(null);
            setNotice('Request declined. The staff member has been told why.');
            load();
          }}
        />
      )}
    </Box>
  );
}

function RequestPhoto({ id }: { id: number }) {
  const src = useApiImage(`/api/id-cards/requests/${id}/photo`);
  return <PhotoBox src={src} width={42} label="Photo sent with the request" />;
}

function ReasonDialog({
  title, confirmText, withStatus = false, onClose, onSubmit,
}: {
  title: string;
  confirmText: string;
  withStatus?: boolean;
  onClose: () => void;
  onSubmit: (reason: string, status: 'LOST' | 'CANCELLED') => Promise<void>;
}) {
  const [reason, setReason] = useState('');
  const [status, setStatus] = useState<'LOST' | 'CANCELLED'>('CANCELLED');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    setSaving(true);
    setError(null);
    try {
      await onSubmit(reason.trim(), status);
    } catch (e) {
      setError(errorMessage(e, 'Could not save.'));
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {withStatus && (
            <TextField select label="Why" value={status} onChange={(e) => setStatus(e.target.value as 'LOST' | 'CANCELLED')}>
              <MenuItem value="LOST">Lost or stolen</MenuItem>
              <MenuItem value="CANCELLED">Cancelled (left, transferred, issued in error)</MenuItem>
            </TextField>
          )}
          <TextField
            label="Reason"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            multiline
            minRows={2}
            required
            slotProps={{ htmlInput: { maxLength: 500 } }}
          />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>Cancel</Button>
        <Button variant="contained" color="error" onClick={submit} disabled={saving || !reason.trim()}>
          {confirmText}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
