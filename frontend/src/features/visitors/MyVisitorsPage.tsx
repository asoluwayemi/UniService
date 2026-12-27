import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Stack, Tab, Tabs,
  Typography,
} from '@mui/material';
import PersonAddIcon from '@mui/icons-material/PersonAddAlt1';
import QrCodeIcon from '@mui/icons-material/QrCode2';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { RegisterVisitorDialog } from './RegisterVisitorDialog';
import {
  STAGE, dateRange, download, errorMessage, formatDate, shortTime, time, useApiImage, type Visit, type VisitEntry,
} from './types';

/** The visitors a staff member is hosting: register, share the code, confirm walk-ins and see arrivals. */
export function MyVisitorsPage() {
  const confirm = useConfirm();
  const [past, setPast] = useState(false);
  const [visits, setVisits] = useState<Visit[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [registering, setRegistering] = useState(false);
  const [sharing, setSharing] = useState<Visit | null>(null);

  const load = useCallback(() => {
    setVisits(null);
    httpClient
      .get<Visit[]>('/api/visitors/mine', { params: { past } })
      .then((r) => setVisits(r.data))
      .catch((e) => {
        setVisits([]);
        setError(errorMessage(e, 'Could not load your visitors.'));
      });
  }, [past]);

  useEffect(load, [load]);

  async function act(v: Visit, action: 'confirm' | 'decline' | 'cancel') {
    if (action !== 'confirm') {
      const ok = await confirm(
        action === 'decline'
          ? { title: `Turn ${v.visitorName} away?`, message: 'Reception will be told not to let them in.', confirmText: 'Turn away', tone: 'danger' }
          : { title: 'Cancel this visit?', message: 'Reception will not let the visitor in with this code.', confirmText: 'Cancel visit', tone: 'danger' },
      );
      if (!ok) return;
    }
    try {
      await httpClient.post(`/api/visitors/mine/${v.id}/${action}`);
      setNotice(
        action === 'confirm' ? `Reception can now let ${v.visitorName} in.`
          : action === 'decline' ? `Reception has been told not to let ${v.visitorName} in.` : 'Visit cancelled.',
      );
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not update the visit.'));
    }
  }

  const waiting = (visits ?? []).filter((v) => v.status === 'AWAITING_HOST');
  const others = (visits ?? []).filter((v) => v.status !== 'AWAITING_HOST');

  return (
    <Box>
      <PageHeader
        title="My visitors"
        subtitle="Register the people you expect so reception can let them in quickly"
        actions={
          <Button variant="contained" startIcon={<PersonAddIcon />} onClick={() => setRegistering(true)}>
            Register a visitor
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}

      {waiting.map((v) => (
        <Alert
          key={v.id}
          severity="warning"
          sx={{ mb: 2 }}
          action={
            <Stack direction="row" spacing={1}>
              <Button color="inherit" size="small" variant="outlined" onClick={() => act(v, 'confirm')}>Let them in</Button>
              <Button color="inherit" size="small" onClick={() => act(v, 'decline')}>Turn away</Button>
            </Stack>
          }
        >
          <strong>{v.visitorName}</strong>{v.organisation ? ` (${v.organisation})` : ''} is at reception, {v.building}, to see you.
          {' '}Purpose: {v.purpose}
        </Alert>
      ))}

      <Tabs value={past ? 1 : 0} onChange={(_, i) => setPast(i === 1)} sx={{ mb: 2 }}>
        <Tab label="Today and upcoming" />
        <Tab label="Past visits" />
      </Tabs>

      {visits === null && <LoadingState variant="cards" />}
      {visits && others.length === 0 && waiting.length === 0 && (
        <EmptyState
          title={past ? 'No past visitors' : 'No visitors expected'}
          description={past ? 'Visits you hosted appear here for a while, then are deleted.' : 'Register a visitor and share the visit code with them.'}
        />
      )}
      <Stack spacing={2}>
        {others.map((v) => (
          <Card key={v.id}>
            <CardContent>
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between">
                <Box>
                  <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 0.5 }}>
                    <Typography variant="h6" component="h2">{v.visitorName}</Typography>
                    <Chip size="small" label={STAGE[v.stage].label} color={STAGE[v.stage].color} />
                    {v.walkIn && <Chip size="small" variant="outlined" label="Walk-in" />}
                  </Stack>
                  <Typography variant="body2" color="text.secondary">
                    {[v.organisation, v.purpose].filter(Boolean).join(' · ')}
                  </Typography>
                  <Typography variant="body2" sx={{ mt: 1 }}>
                    {dateRange(v, formatDate)}{v.expectedTime ? ` at ${shortTime(v.expectedTime)}` : ''} · {v.building}
                    {v.office ? `, ${v.office}` : ''}
                  </Typography>
                  <Typography variant="body2" sx={{ mt: 0.5 }}>
                    Visit code <strong>{v.visitCode}</strong>
                    {v.vehiclePlate ? ` · Vehicle ${v.vehiclePlate}` : ''}
                  </Typography>
                  {v.entries.map((e) => <EntryLine key={e.id} entry={e} />)}
                </Box>
                {!past && v.status === 'SCHEDULED' && (
                  <Stack direction={{ xs: 'row', sm: 'column' }} spacing={1} alignItems="flex-end">
                    <Button startIcon={<QrCodeIcon />} onClick={() => setSharing(v)}>Share code</Button>
                    {v.stage !== 'ON_SITE' && <Button color="error" onClick={() => act(v, 'cancel')}>Cancel visit</Button>}
                  </Stack>
                )}
              </Stack>
            </CardContent>
          </Card>
        ))}
      </Stack>

      {registering && (
        <RegisterVisitorDialog
          open
          onClose={() => setRegistering(false)}
          onSaved={(v) => {
            setRegistering(false);
            setNotice(`${v.visitorName} is registered. Their visit code is ${v.visitCode}.`);
            setPast(false);
            load();
            setSharing(v);
          }}
        />
      )}
      {sharing && <ShareDialog visit={sharing} onClose={() => setSharing(null)} />}
    </Box>
  );
}

function EntryLine({ entry }: { entry: VisitEntry }) {
  const [show, setShow] = useState(false);
  const photo = useApiImage(show ? `/api/visitors/entries/${entry.id}/photo` : null);
  return (
    <Box sx={{ mt: 1 }}>
      <Typography variant="body2" color="text.secondary">
        Arrived {formatDate(entry.checkedInAt)} {time(entry.checkedInAt)}
        {entry.checkedOutAt ? `, left ${time(entry.checkedOutAt)}` : ', still on site'} · badge {entry.badgeNumber}
        {entry.hasPhoto && !show && (
          <Button size="small" onClick={() => setShow(true)} sx={{ ml: 1 }}>Show photo</Button>
        )}
      </Typography>
      {photo && <Box component="img" src={photo} alt="Photo taken at reception" sx={{ width: 96, borderRadius: 1, mt: 1 }} />}
    </Box>
  );
}

function ShareDialog({ visit, onClose }: { visit: Visit; onClose: () => void }) {
  const qr = useApiImage(`/api/visitors/mine/${visit.id}/qr`);
  return (
    <Dialog open onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle>Share the visit code</DialogTitle>
      <DialogContent>
        <Stack spacing={2} alignItems="center">
          <Typography variant="h4" component="p" sx={{ fontWeight: 700, letterSpacing: 2 }}>{visit.visitCode}</Typography>
          {qr && <Box component="img" src={qr} alt={`QR code for ${visit.visitCode}`} sx={{ width: 200, height: 200 }} />}
          <Typography variant="body2" color="text.secondary" textAlign="center">
            Send {visit.visitorName} this code or the QR picture. Reception asks for it on arrival, with an ID.
          </Typography>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={() => download(`/api/visitors/mine/${visit.id}/qr`, `visit-${visit.visitCode}.png`)}>
          Download QR
        </Button>
        <Button variant="contained" onClick={onClose}>Done</Button>
      </DialogActions>
    </Dialog>
  );
}
