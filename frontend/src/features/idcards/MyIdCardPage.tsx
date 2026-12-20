import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography,
} from '@mui/material';
import BadgeIcon from '@mui/icons-material/BadgeOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { PhotoBox } from './PhotoBox';
import {
  CARD_STATUS, PHOTO_HINT, REASON, REQUEST_STATUS, errorMessage, formatDate, useApiImage, type MyCards, type RequestReason,
} from './types';

/** A staff member's ID card: whether it is valid, asking HR for a new one, and reporting it lost. */
export function MyIdCardPage() {
  const confirm = useConfirm();
  const [data, setData] = useState<MyCards | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [asking, setAsking] = useState<RequestReason | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<MyCards>('/api/id-cards/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your ID card.')));
  }, []);

  useEffect(load, [load]);
  const photo = useApiImage(data?.hasPhoto ? '/api/id-cards/mine/photo' : null, data?.cards.length ?? 0);

  const current = data?.cards.find((c) => c.status === 'ACTIVE') ?? null;
  const waiting = data?.requests.find((r) => r.status === 'REQUESTED') ?? null;

  async function withdraw(id: number) {
    const ok = await confirm({
      title: 'Withdraw this request?',
      message: 'HR will not make the card. You can ask again later.',
      confirmText: 'Withdraw request',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/id-cards/mine/requests/${id}/cancel`);
      setNotice('Request withdrawn.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not withdraw the request.'));
    }
  }

  function sent(lost: boolean) {
    setAsking(null);
    setNotice(
      lost
        ? 'Your card has been stopped so nobody else can use it. HR has been asked for a replacement.'
        : 'Request sent. HR will tell you when your card is ready to collect.',
    );
    load();
  }

  return (
    <Box>
      <PageHeader title="My ID card" subtitle="Your staff identity card and requests for a new one" />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      {data === null && !error && <LoadingState variant="detail" />}
      {data && (
        <Stack spacing={3}>
          <Card>
            <CardContent>
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={3} alignItems={{ sm: 'flex-start' }}>
                <PhotoBox src={photo} width={108} label="Your ID card photo" />
                <Box sx={{ flex: 1 }}>
                  {current ? (
                    <>
                      <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                        <Typography variant="h6">Card {current.cardNumber}</Typography>
                        <Chip
                          size="small"
                          label={CARD_STATUS[current.displayStatus].label}
                          color={CARD_STATUS[current.displayStatus].color}
                        />
                      </Stack>
                      <Typography variant="body2" color="text.secondary">
                        Issued {formatDate(current.issuedOn)} · valid until {formatDate(current.expiresOn)}
                      </Typography>
                      <Typography variant="body2" color="text.secondary">
                        {[current.designation, current.unitName].filter(Boolean).join(' · ')}
                      </Typography>
                    </>
                  ) : (
                    <>
                      <Typography variant="h6" sx={{ mb: 1 }}>
                        You have no valid ID card
                      </Typography>
                      <Typography variant="body2" color="text.secondary">
                        Ask HR for one below.{data.hasPhoto ? '' : ' You will need to add a passport photo.'}
                      </Typography>
                    </>
                  )}
                  {waiting ? (
                    <Alert severity="info" sx={{ mt: 2 }}>
                      Your request ({REASON[waiting.reason].toLowerCase()}) is with HR, sent {formatDate(waiting.createdAt)}.
                      <Button size="small" sx={{ ml: 1 }} onClick={() => withdraw(waiting.id)}>
                        Withdraw
                      </Button>
                    </Alert>
                  ) : (
                    <Stack direction="row" spacing={1} sx={{ mt: 2, flexWrap: 'wrap', rowGap: 1 }}>
                      {current ? (
                        <>
                          <Button variant="outlined" color="error" onClick={() => setAsking('LOST')}>
                            Report it lost
                          </Button>
                          <Button variant="outlined" onClick={() => setAsking('DAMAGED')}>
                            Ask for a replacement
                          </Button>
                        </>
                      ) : (
                        <Button
                          variant="contained"
                          startIcon={<BadgeIcon />}
                          onClick={() => setAsking(data.cards.length === 0 ? 'FIRST_CARD' : 'EXPIRED')}
                        >
                          Request a card
                        </Button>
                      )}
                    </Stack>
                  )}
                </Box>
              </Stack>
            </CardContent>
          </Card>

          {(data.cards.length > 0 || data.requests.length > 0) && (
            <Card>
              <CardContent>
                <Typography variant="h6" gutterBottom>
                  History
                </Typography>
                <Box sx={{ overflowX: 'auto' }}>
                  <Table size="small">
                    <TableHead>
                      <TableRow>
                        <TableCell>Date</TableCell>
                        <TableCell>What</TableCell>
                        <TableCell>Status</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {data.cards.map((c) => (
                        <TableRow key={`c${c.id}`}>
                          <TableCell>{formatDate(c.issuedOn)}</TableCell>
                          <TableCell>
                            Card {c.cardNumber}
                            {c.endReason && (
                              <Typography variant="caption" color="text.secondary" display="block">
                                {c.endReason}
                              </Typography>
                            )}
                          </TableCell>
                          <TableCell>
                            <Chip size="small" label={CARD_STATUS[c.displayStatus].label} color={CARD_STATUS[c.displayStatus].color} />
                          </TableCell>
                        </TableRow>
                      ))}
                      {data.requests.map((r) => (
                        <TableRow key={`r${r.id}`}>
                          <TableCell>{formatDate(r.createdAt)}</TableCell>
                          <TableCell>
                            Request: {REASON[r.reason].toLowerCase()}
                            {r.decisionComment && (
                              <Typography variant="caption" color="text.secondary" display="block">
                                HR: {r.decisionComment}
                              </Typography>
                            )}
                          </TableCell>
                          <TableCell>
                            <Chip size="small" label={REQUEST_STATUS[r.status].label} color={REQUEST_STATUS[r.status].color} />
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </Box>
              </CardContent>
            </Card>
          )}
        </Stack>
      )}

      {asking && data && (
        <RequestDialog
          initialReason={asking}
          hasCard={!!current}
          hasPhoto={data.hasPhoto}
          onClose={() => setAsking(null)}
          onSent={sent}
        />
      )}
    </Box>
  );
}

function RequestDialog({
  initialReason, hasCard, hasPhoto, onClose, onSent,
}: {
  initialReason: RequestReason;
  hasCard: boolean;
  hasPhoto: boolean;
  onClose: () => void;
  onSent: (lost: boolean) => void;
}) {
  const [reason, setReason] = useState<RequestReason>(initialReason);
  const [note, setNote] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [preview, setPreview] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!file) {
      setPreview(null);
      return;
    }
    const url = URL.createObjectURL(file);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);

  const reasons: RequestReason[] = hasCard ? ['LOST', 'DAMAGED', 'CHANGE_OF_DETAILS'] : ['FIRST_CARD', 'LOST', 'EXPIRED'];
  const needsPhoto = !hasPhoto && !file;

  async function send() {
    setSaving(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('reason', reason);
      if (note.trim()) form.append('note', note.trim());
      if (file) form.append('photo', file);
      await httpClient.post('/api/id-cards/mine/requests', form);
      onSent(reason === 'LOST' && hasCard);
    } catch (e) {
      setError(errorMessage(e, 'Could not send the request.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{reason === 'LOST' && hasCard ? 'Report your card lost' : 'Ask HR for an ID card'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {reason === 'LOST' && hasCard && (
            <Alert severity="warning">Your current card will stop working as soon as you send this.</Alert>
          )}
          <TextField select label="Why do you need a card?" value={reason} onChange={(e) => setReason(e.target.value as RequestReason)}>
            {reasons.map((r) => (
              <MenuItem key={r} value={r}>
                {REASON[r]}
              </MenuItem>
            ))}
          </TextField>
          <TextField
            label="Anything HR should know (optional)"
            value={note}
            onChange={(e) => setNote(e.target.value)}
            multiline
            minRows={2}
            slotProps={{ htmlInput: { maxLength: 500 } }}
          />
          <Stack direction="row" spacing={2} alignItems="center">
            <PhotoBox src={preview} width={72} label="New photo" />
            <Box>
              <Button component="label" variant="outlined" size="small">
                {file ? 'Choose another photo' : hasPhoto ? 'Send a new photo (optional)' : 'Add a passport photo'}
                <input
                  hidden
                  type="file"
                  accept="image/jpeg,image/png"
                  aria-label="Passport photo"
                  onChange={(e) => setFile(e.target.files?.[0] ?? null)}
                />
              </Button>
              <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 0.5 }}>
                {PHOTO_HINT}
              </Typography>
            </Box>
          </Stack>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>
          Cancel
        </Button>
        <Button
          variant="contained"
          color={reason === 'LOST' && hasCard ? 'error' : 'primary'}
          onClick={send}
          disabled={saving || needsPhoto}
        >
          {reason === 'LOST' && hasCard ? 'Report lost and ask for a new card' : 'Send request'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}
