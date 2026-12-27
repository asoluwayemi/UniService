import { useCallback, useEffect, useState, type FormEvent } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, IconButton, InputAdornment, Stack, Tab, Table, TableBody, TableCell,
  TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import ClearIcon from '@mui/icons-material/Clear';
import DirectionsWalkIcon from '@mui/icons-material/DirectionsWalk';
import WarningIcon from '@mui/icons-material/WarningAmber';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { CheckInDialog, DeniedDialog, WalkInDialog } from './DeskDialogs';
import {
  ID_TYPES, STAGE, dateRange, download, errorMessage, formatDate, localIsoDate, shortTime, time, useApiImage,
  type DeniedPerson, type DeskSettings, type OnSite, type Report, type Visit, type VisitEntry,
} from './types';

const REFRESH_MS = 30_000;

/** Reception and security: today's visitors, check in and out, walk-ins, badges, reports and the denied list. */
export function VisitorDeskPage() {
  const [tab, setTab] = useState(0);
  const [settings, setSettings] = useState<DeskSettings | null>(null);

  useEffect(() => {
    httpClient.get<DeskSettings>('/api/visitors/desk/settings').then((r) => setSettings(r.data)).catch(() => undefined);
  }, []);

  return (
    <Box>
      <PageHeader
        title="Visitor desk"
        subtitle={settings ? `Closing time ${settings.closingTime}. Visitor records are deleted after ${settings.retentionMonths} months.` : 'Check visitors in and out'}
      />
      <Tabs value={tab} onChange={(_, i) => setTab(i)} variant="scrollable" sx={{ mb: 2 }}>
        <Tab label="Today" />
        <Tab label="On site now" />
        <Tab label="Reports" />
        <Tab label="Denied entry" />
      </Tabs>
      {tab === 0 && <TodayTab />}
      {tab === 1 && <OnSiteTab />}
      {tab === 2 && <ReportsTab />}
      {tab === 3 && <DeniedTab />}
    </Box>
  );
}

function TodayTab() {
  const [visits, setVisits] = useState<Visit[] | null>(null);
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<Visit[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [checkingIn, setCheckingIn] = useState<Visit | null>(null);
  const [walkIn, setWalkIn] = useState(false);

  const load = useCallback(() => {
    httpClient
      .get<Visit[]>('/api/visitors/desk/today')
      .then((r) => setVisits(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load today’s visitors.')));
  }, []);

  useEffect(() => {
    load();
    const timer = setInterval(load, REFRESH_MS);
    return () => clearInterval(timer);
  }, [load]);

  async function search(e: FormEvent) {
    e.preventDefault();
    const q = query.trim();
    if (q.length < 2) return;
    setError(null);
    try {
      const r = await httpClient.post<Visit[]>('/api/visitors/desk/search', { query: q });
      setResults(r.data);
    } catch (err) {
      setError(errorMessage(err, 'Could not search.'));
    }
  }

  function refreshAfter(message: string) {
    setNotice(message);
    load();
    if (results) {
      httpClient.post<Visit[]>('/api/visitors/desk/search', { query: query.trim() }).then((r) => setResults(r.data)).catch(() => undefined);
    }
  }

  const shown = results ?? visits;

  return (
    <Box>
      <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} sx={{ mb: 2 }}>
        <Box component="form" onSubmit={search} sx={{ flex: 1 }}>
          <TextField
            fullWidth
            label="Search by name, visit code or phone"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            slotProps={{
              input: {
                endAdornment: (
                  <InputAdornment position="end">
                    {results && (
                      <IconButton aria-label="Clear search" onClick={() => { setResults(null); setQuery(''); }}>
                        <ClearIcon />
                      </IconButton>
                    )}
                    <IconButton type="submit" aria-label="Search"><SearchIcon /></IconButton>
                  </InputAdornment>
                ),
              },
            }}
          />
        </Box>
        <Button variant="contained" size="large" startIcon={<DirectionsWalkIcon />} onClick={() => setWalkIn(true)}>
          Walk-in visitor
        </Button>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {results && <Typography variant="subtitle2" sx={{ mb: 1 }}>{results.length} found</Typography>}
      {shown === null && <LoadingState variant="cards" />}
      {shown && shown.length === 0 && (
        <EmptyState title={results ? 'Nobody matches' : 'No visitors expected today'} description="Use “Walk-in visitor” for someone who was not registered." />
      )}
      <Stack spacing={1.5}>
        {shown?.map((v) => (
          <VisitCard
            key={v.id}
            visit={v}
            onCheckIn={() => setCheckingIn(v)}
            onChanged={refreshAfter}
            onError={setError}
          />
        ))}
      </Stack>
      {checkingIn && (
        <CheckInDialog
          visit={checkingIn}
          onClose={() => setCheckingIn(null)}
          onDone={(v) => {
            setCheckingIn(null);
            const entry = v.entries.find((e) => !e.checkedOutAt);
            refreshAfter(`${v.visitorName} is checked in${entry ? ` with badge ${entry.badgeNumber}` : ''}. ${v.hostName} has been told.`);
          }}
        />
      )}
      {walkIn && (
        <WalkInDialog
          onClose={() => setWalkIn(false)}
          onDone={(v) => {
            setWalkIn(false);
            refreshAfter(`${v.hostName} has been asked to confirm ${v.visitorName}. Check them in once they have.`);
          }}
        />
      )}
    </Box>
  );
}

function VisitCard({ visit: v, onCheckIn, onChanged, onError }: {
  visit: Visit;
  onCheckIn: () => void;
  onChanged: (message: string) => void;
  onError: (message: string) => void;
}) {
  const open = v.entries.find((e) => !e.checkedOutAt) ?? null;
  const today = localIsoDate();
  const canCheckIn = v.status === 'SCHEDULED' && !open && v.visitDate <= today && v.endDate >= today;

  async function checkOut(entry: VisitEntry) {
    try {
      await httpClient.post(`/api/visitors/desk/entries/${entry.id}/check-out`);
      onChanged(`${v.visitorName} is checked out.`);
    } catch (e) {
      onError(errorMessage(e, 'Could not check the visitor out.'));
    }
  }

  return (
    <Card variant="outlined" sx={v.deniedMatches.length ? { borderColor: 'error.main', borderWidth: 2 } : undefined}>
      <CardContent>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between" alignItems={{ sm: 'center' }}>
          <Box sx={{ minWidth: 0 }}>
            <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" useFlexGap>
              <Typography variant="h6" component="h3">{v.visitorName}</Typography>
              <Chip size="small" label={STAGE[v.stage].label} color={STAGE[v.stage].color} />
              {v.walkIn && <Chip size="small" variant="outlined" label="Walk-in" />}
              {open?.overstay && <Chip size="small" color="error" label="Past closing time" />}
            </Stack>
            <Typography variant="body2" color="text.secondary">
              {[v.organisation, v.purpose].filter(Boolean).join(' · ')}
            </Typography>
            <Typography variant="body2">
              Host <strong>{v.hostName}</strong> · {v.building}{v.office ? `, ${v.office}` : ''} · {v.visitCode}
              {v.expectedTime ? ` · expected ${shortTime(v.expectedTime)}` : ''}
              {v.visitDate !== v.endDate ? ` · ${dateRange(v, formatDate)}` : ''}
              {v.vehiclePlate ? ` · vehicle ${v.vehiclePlate}` : ''}
            </Typography>
            {v.visitorPhone && <Typography variant="body2" color="text.secondary">{v.visitorPhone}</Typography>}
            {open && <Typography variant="body2">In since {time(open.checkedInAt)} · badge {open.badgeNumber}</Typography>}
            {v.deniedMatches.length > 0 && (
              <Alert severity="error" icon={<WarningIcon />} sx={{ mt: 1 }}>
                On the denied-entry list: {v.deniedMatches.map((m) => m.reason).join('; ')}
              </Alert>
            )}
          </Box>
          <Stack direction="row" spacing={1} flexShrink={0}>
            {canCheckIn && <Button variant="contained" size="large" onClick={onCheckIn}>Check in</Button>}
            {open && (
              <>
                <Button size="large" onClick={() => download(`/api/visitors/desk/entries/${open.id}/badge`, `visitor-badge-${open.badgeNumber}.pdf`)}>
                  Badge
                </Button>
                <Button variant="contained" color="secondary" size="large" onClick={() => checkOut(open)}>Check out</Button>
              </>
            )}
          </Stack>
        </Stack>
      </CardContent>
    </Card>
  );
}

function OnSiteTab() {
  const [rows, setRows] = useState<OnSite[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [photoOf, setPhotoOf] = useState<number | null>(null);
  const photo = useApiImage(photoOf ? `/api/visitors/entries/${photoOf}/photo` : null);

  const load = useCallback(() => {
    httpClient
      .get<OnSite[]>('/api/visitors/desk/on-site')
      .then((r) => setRows(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load who is on site.')));
  }, []);

  useEffect(() => {
    load();
    const timer = setInterval(load, REFRESH_MS);
    return () => clearInterval(timer);
  }, [load]);

  async function checkOut(o: OnSite) {
    try {
      await httpClient.post(`/api/visitors/desk/entries/${o.entry.id}/check-out`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not check the visitor out.'));
    }
  }

  if (rows === null) return error ? <Alert severity="error">{error}</Alert> : <LoadingState />;
  const over = rows.filter((r) => r.entry.overstay).length;
  return (
    <Box>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {over > 0 && <Alert severity="warning" sx={{ mb: 2 }}>{over} visitor{over === 1 ? ' is' : 's are'} still on site after closing time.</Alert>}
      {rows.length === 0 ? (
        <EmptyState title="Nobody is on site" description="Visitors appear here from check-in until check-out." />
      ) : (
        <Card>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Visitor</TableCell>
                <TableCell>Host</TableCell>
                <TableCell>Building</TableCell>
                <TableCell>In since</TableCell>
                <TableCell>Badge</TableCell>
                <TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {rows.map((o) => (
                <TableRow key={o.entry.id} sx={o.entry.overstay ? { bgcolor: 'error.50', '& td': { color: 'error.dark' } } : undefined}>
                  <TableCell>
                    {o.visit.visitorName}
                    {o.entry.overstay && <Chip size="small" color="error" label="Overstay" sx={{ ml: 1 }} />}
                  </TableCell>
                  <TableCell>{o.visit.hostName}</TableCell>
                  <TableCell>{o.visit.building}</TableCell>
                  <TableCell>{formatDate(o.entry.checkedInAt)} {time(o.entry.checkedInAt)}</TableCell>
                  <TableCell>{o.entry.badgeNumber}</TableCell>
                  <TableCell align="right">
                    {o.entry.hasPhoto && <Button size="small" onClick={() => setPhotoOf(o.entry.id)}>Photo</Button>}
                    <Button size="small" variant="outlined" onClick={() => checkOut(o)}>Check out</Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      {photo && photoOf && (
        <Box sx={{ mt: 2 }}>
          <Box component="img" src={photo} alt="Visitor photo" sx={{ width: 160, borderRadius: 1 }} />
          <Button onClick={() => setPhotoOf(null)}>Hide photo</Button>
        </Box>
      )}
    </Box>
  );
}

function ReportsTab() {
  const today = localIsoDate();
  const [from, setFrom] = useState(localIsoDate(new Date(Date.now() - 6 * 86400000)));
  const [to, setTo] = useState(today);
  const [report, setReport] = useState<Report | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    setError(null);
    httpClient
      .get<Report>('/api/visitors/desk/report', { params: { from, to } })
      .then((r) => setReport(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the report.')));
  }, [from, to]);

  useEffect(load, [load]);

  return (
    <Box>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }} alignItems={{ sm: 'center' }}>
        <TextField label="From" type="date" value={from} onChange={(e) => setFrom(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField label="To" type="date" value={to} onChange={(e) => setTo(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <Button
          variant="outlined"
          onClick={() => download(`/api/visitors/desk/report.csv?from=${from}&to=${to}`, `visitors-${from}-to-${to}.csv`)
            .catch((e) => setError(errorMessage(e, 'Could not download the CSV.')))}
        >
          Export CSV
        </Button>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {!report && !error && <LoadingState />}
      {report && (
        <Stack spacing={2}>
          <Typography>
            <strong>{report.totalEntries}</strong> visit{report.totalEntries === 1 ? '' : 's'}
            {report.overstays > 0 && <>, <strong>{report.overstays}</strong> past closing time</>}
          </Typography>
          <Stack direction={{ xs: 'column', md: 'row' }} spacing={2}>
            <Card sx={{ flex: 1 }}>
              <Table size="small" aria-label="Visits by day">
                <TableHead><TableRow><TableCell>Day</TableCell><TableCell align="right">Visits</TableCell></TableRow></TableHead>
                <TableBody>
                  {report.byDay.map((d) => (
                    <TableRow key={d.day}><TableCell>{formatDate(d.day)}</TableCell><TableCell align="right">{d.visits}</TableCell></TableRow>
                  ))}
                </TableBody>
              </Table>
            </Card>
            <Card sx={{ flex: 1 }}>
              <Table size="small" aria-label="Visits by building">
                <TableHead><TableRow><TableCell>Building</TableCell><TableCell align="right">Visits</TableCell></TableRow></TableHead>
                <TableBody>
                  {report.byBuilding.map((b) => (
                    <TableRow key={b.building}><TableCell>{b.building}</TableCell><TableCell align="right">{b.visits}</TableCell></TableRow>
                  ))}
                </TableBody>
              </Table>
            </Card>
          </Stack>
          {report.entries.length > 0 && (
            <Card>
              <Table size="small" aria-label="Visits">
                <TableHead>
                  <TableRow>
                    <TableCell>Visitor</TableCell><TableCell>Host</TableCell><TableCell>Building</TableCell>
                    <TableCell>In</TableCell><TableCell>Out</TableCell><TableCell>ID</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {report.entries.map((o) => (
                    <TableRow key={o.entry.id} sx={o.entry.overstay ? { '& td': { color: 'error.dark', fontWeight: 600 } } : undefined}>
                      <TableCell>{o.visit.visitorName}{o.entry.overstay ? ' (overstay)' : ''}</TableCell>
                      <TableCell>{o.visit.hostName}</TableCell>
                      <TableCell>{o.visit.building}</TableCell>
                      <TableCell>{formatDate(o.entry.checkedInAt)} {time(o.entry.checkedInAt)}</TableCell>
                      <TableCell>{o.entry.checkedOutAt ? time(o.entry.checkedOutAt) : 'On site'}</TableCell>
                      <TableCell>{ID_TYPES[o.entry.idType]}</TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Card>
          )}
        </Stack>
      )}
    </Box>
  );
}

function DeniedTab() {
  const confirm = useConfirm();
  const [rows, setRows] = useState<DeniedPerson[] | null>(null);
  const [adding, setAdding] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<DeniedPerson[]>('/api/visitors/desk/denied')
      .then((r) => setRows(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the list.')));
  }, []);

  useEffect(load, [load]);

  async function remove(d: DeniedPerson) {
    const ok = await confirm({
      title: `Remove ${d.fullName} from the list?`,
      message: 'The desk will no longer be warned when they arrive.',
      confirmText: 'Remove',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.post(`/api/visitors/desk/denied/${d.id}/remove`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the person.'));
    }
  }

  return (
    <Box>
      <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
        <Typography variant="body2" color="text.secondary">
          The desk is warned at check-in when a visitor’s name or phone number matches someone here.
        </Typography>
        <Button variant="contained" color="error" onClick={() => setAdding(true)}>Add person</Button>
      </Stack>
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {rows === null && !error && <LoadingState />}
      {rows && rows.length === 0 && <EmptyState title="Nobody is on the denied-entry list" />}
      {rows && rows.length > 0 && (
        <Card>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell><TableCell>Phone</TableCell><TableCell>Reason</TableCell>
                <TableCell>Added</TableCell><TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {rows.map((d) => (
                <TableRow key={d.id}>
                  <TableCell>{d.fullName}</TableCell>
                  <TableCell>{d.phone ?? ''}</TableCell>
                  <TableCell>{d.reason}</TableCell>
                  <TableCell>{formatDate(d.createdAt)} by {d.addedBy}</TableCell>
                  <TableCell align="right"><Button size="small" onClick={() => remove(d)}>Remove</Button></TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}
      {adding && <DeniedDialog onClose={() => setAdding(false)} onDone={() => { setAdding(false); load(); }} />}
    </Box>
  );
}
