import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Paper, Stack, Tab, Table, TableBody, TableCell, TableContainer, TableHead,
  TableRow, Tabs, TextField, MenuItem, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { RELATIONSHIP, errorMessage, formatDate } from '../medical/types';
import {
  AdminEnrolDialog, CardsDialog, DecisionDialog, EndDialog, ProviderDialog, SchemeDialog, type Decision,
} from './HealthInsuranceDialogs';
import {
  PROVIDER_TYPE, coverText, downloadPremiumsCsv, formatMoney, premiumText, thisMonth,
  type DeductionConflict, type EnrolmentView, type HealthProvider, type HealthScheme, type NotEnrolled,
  type PremiumSchedule, type ProviderChange, type Summary,
} from './types';

type TabKey = 'overview' | 'enrolments' | 'changes' | 'premiums' | 'schemes' | 'providers';

/** HR's health insurance desk: who is covered, cards to record, provider changes, premiums, schemes and providers. */
export function HealthInsurancePage() {
  const [tab, setTab] = useState<TabKey>('overview');
  const [summary, setSummary] = useState<Summary | null>(null);
  const [enrolments, setEnrolments] = useState<EnrolmentView[]>([]);
  const [changes, setChanges] = useState<ProviderChange[]>([]);
  const [schemes, setSchemes] = useState<HealthScheme[]>([]);
  const [providers, setProviders] = useState<HealthProvider[]>([]);
  const [notEnrolled, setNotEnrolled] = useState<NotEnrolled[]>([]);
  const [conflicts, setConflicts] = useState<DeductionConflict[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [cards, setCards] = useState<EnrolmentView | null>(null);
  const [ending, setEnding] = useState<EnrolmentView | null>(null);
  const [enrolFor, setEnrolFor] = useState<NotEnrolled | null | 'pick'>(null);
  const [decision, setDecision] = useState<Decision | null>(null);
  const [editingScheme, setEditingScheme] = useState<HealthScheme | 'new' | null>(null);
  const [editingProvider, setEditingProvider] = useState<HealthProvider | 'new' | null>(null);

  const load = useCallback(() => {
    Promise.all([
      httpClient.get<Summary>('/api/health-insurance/reports/summary'),
      httpClient.get<EnrolmentView[]>('/api/health-insurance/enrolments'),
      httpClient.get<ProviderChange[]>('/api/health-insurance/provider-changes'),
      httpClient.get<HealthScheme[]>('/api/health-insurance/schemes'),
      httpClient.get<HealthProvider[]>('/api/health-insurance/providers'),
      httpClient.get<NotEnrolled[]>('/api/health-insurance/reports/not-enrolled'),
      httpClient.get<DeductionConflict[]>('/api/health-insurance/reports/conflicts'),
    ]).then(([s, e, c, sc, p, n, d]) => {
      setSummary(s.data);
      setEnrolments(e.data);
      setChanges(c.data);
      setSchemes(sc.data);
      setProviders(p.data);
      setNotEnrolled(n.data);
      setConflicts(d.data);
    }).catch((e) => setError(errorMessage(e, 'Could not load health insurance records.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  function done(message: string) {
    setCards(null);
    setEnding(null);
    setEnrolFor(null);
    setDecision(null);
    setEditingScheme(null);
    setEditingProvider(null);
    setError(null);
    setNotice(message);
    load();
  }

  const awaiting = enrolments.filter((e) => e.active && e.schemeId !== null && e.awaitingCards).length;

  return (
    <Box>
      <PageHeader title="Health insurance" subtitle="NHIS and HMO enrolment: schemes, accredited providers, cards, provider changes and premiums" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {summary === null && !error && <LoadingState />}
      {summary && (
        <>
          <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} variant="scrollable" sx={{ mb: 2 }}>
            <Tab value="overview" label="Overview" />
            <Tab value="enrolments" label={awaiting ? `Enrolments (${awaiting} awaiting cards)` : 'Enrolments'} />
            <Tab value="changes" label={changes.length ? `Provider changes (${changes.length})` : 'Provider changes'} />
            <Tab value="premiums" label="Premium schedule" />
            <Tab value="schemes" label="Schemes" />
            <Tab value="providers" label="Providers" />
          </Tabs>

          {tab === 'overview' && (
            <Overview summary={summary} notEnrolled={notEnrolled} conflicts={conflicts}
              onEnrol={(n) => setEnrolFor(n)} />
          )}

          {tab === 'enrolments' && (
            <Stack spacing={2}>
              <Box><Button variant="contained" onClick={() => setEnrolFor('pick')} disabled={schemes.length === 0}>Enrol a member of staff</Button></Box>
              {enrolments.length === 0 ? <EmptyState title="Nobody is enrolled yet" /> : (
                <TableContainer component={Paper}>
                  <Table size="small" aria-label="Enrolments">
                    <TableHead>
                      <TableRow>
                        <TableCell>Member</TableCell>
                        <TableCell>Scheme</TableCell>
                        <TableCell>Provider</TableCell>
                        <TableCell>Card number</TableCell>
                        <TableCell>Dependants</TableCell>
                        <TableCell align="right">Staff share</TableCell>
                        <TableCell>Status</TableCell>
                        <TableCell />
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {enrolments.map((e) => (
                        <TableRow key={e.id}>
                          <TableCell>{e.staffName}<Typography variant="caption" display="block" color="text.secondary">{e.staffNumber}</Typography></TableCell>
                          <TableCell>{e.schemeName ?? 'Recorded by hand'}</TableCell>
                          <TableCell>{e.providerName ?? '—'}</TableCell>
                          <TableCell>{e.membershipNumber ?? '—'}</TableCell>
                          <TableCell>
                            {e.dependants.map((d) => `${d.fullName} (${RELATIONSHIP[d.relationship]})`).join(', ') || '—'}
                          </TableCell>
                          <TableCell align="right">{formatMoney(e.employeeShare) || '—'}</TableCell>
                          <TableCell>
                            <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                              {!e.active && <Chip size="small" label={`Ended ${formatDate(e.endDate)}`} />}
                              {e.active && e.awaitingCards && <Chip size="small" color="warning" label="Awaiting cards" />}
                              {e.active && e.manualDeductions.length > 0 && <Chip size="small" color="error" label="Manual deduction too" />}
                            </Stack>
                          </TableCell>
                          <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                            {e.active && <Button size="small" onClick={() => setCards(e)}>Record cards</Button>}
                            {e.active && <Button size="small" color="error" onClick={() => setEnding(e)}>End cover</Button>}
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TableContainer>
              )}
            </Stack>
          )}

          {tab === 'changes' && (
            changes.length === 0 ? <EmptyState title="No provider changes waiting" /> : (
              <Stack spacing={1.5}>
                {changes.map((c) => (
                  <Card key={c.id}>
                    <CardContent>
                      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
                        <Box sx={{ flex: 1 }}>
                          <Typography variant="subtitle2">{c.staffName} ({c.staffNumber}) · {c.schemeName}</Typography>
                          <Typography variant="body2">
                            From {c.fromProviderName ?? 'no provider'} to {c.toProviderName} · asked {formatDate(c.createdAt)}
                          </Typography>
                          <Typography variant="body2" color="text.secondary">{c.reason}</Typography>
                        </Box>
                        <Button variant="contained" onClick={() => setDecision({ id: c.id, approve: true, name: c.staffName })}>Approve</Button>
                        <Button color="error" onClick={() => setDecision({ id: c.id, approve: false, name: c.staffName })}>Decline</Button>
                      </Stack>
                    </CardContent>
                  </Card>
                ))}
              </Stack>
            )
          )}

          {tab === 'premiums' && <Premiums schemes={schemes} onError={setError} />}

          {tab === 'schemes' && (
            <Stack spacing={2}>
              <Box><Button variant="contained" onClick={() => setEditingScheme('new')}>Add a scheme</Button></Box>
              {schemes.length === 0 ? <EmptyState title="No schemes yet" /> : schemes.map((s) => (
                <Card key={s.id}>
                  <CardContent>
                    <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
                      <Box sx={{ flex: 1 }}>
                        <Typography variant="subtitle1">{s.name}{s.hmoName ? ` · ${s.hmoName}` : ''}{s.plan ? ` · ${s.plan}` : ''}</Typography>
                        <Typography variant="body2" color="text.secondary">
                          {premiumText(s.premiumBasis, s.premiumValue)} · staff pay {s.employeeSharePercent}% · {coverText(s)} ·
                          {s.providerChangeMonths === 0 ? ' provider can change any time' : ` provider change every ${s.providerChangeMonths} months`} ·
                          {` ${s.providerIds.length} providers · ${s.members} members`}
                        </Typography>
                        <Typography variant="caption" color="text.secondary">
                          From {formatDate(s.effectiveFrom)}{s.effectiveTo ? ` to ${formatDate(s.effectiveTo)}` : ''}
                        </Typography>
                      </Box>
                      <Chip size="small" color={s.openForEnrolment ? 'success' : 'default'} label={s.openForEnrolment ? 'Open' : 'Closed'} />
                      <Button onClick={() => setEditingScheme(s)}>Edit</Button>
                    </Stack>
                  </CardContent>
                </Card>
              ))}
            </Stack>
          )}

          {tab === 'providers' && (
            <Stack spacing={2}>
              <Box><Button variant="contained" onClick={() => setEditingProvider('new')}>Add a provider</Button></Box>
              {providers.length === 0 ? <EmptyState title="No providers yet" /> : (
                <TableContainer component={Paper}>
                  <Table size="small" aria-label="Providers">
                    <TableHead>
                      <TableRow>
                        <TableCell>Name</TableCell>
                        <TableCell>Type</TableCell>
                        <TableCell>Location</TableCell>
                        <TableCell>Accreditation</TableCell>
                        <TableCell>Schemes</TableCell>
                        <TableCell align="right">Members</TableCell>
                        <TableCell />
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {providers.map((p) => (
                        <TableRow key={p.id}>
                          <TableCell>{p.name}{!p.active && <Chip size="small" label="Inactive" sx={{ ml: 1 }} />}</TableCell>
                          <TableCell>{PROVIDER_TYPE[p.providerType]}</TableCell>
                          <TableCell>{[p.address, p.city].filter(Boolean).join(', ') || '—'}</TableCell>
                          <TableCell>{p.accreditationCode ?? '—'}</TableCell>
                          <TableCell>{schemes.filter((s) => p.schemeIds.includes(s.id)).map((s) => s.name).join(', ') || '—'}</TableCell>
                          <TableCell align="right">{p.members}</TableCell>
                          <TableCell align="right"><Button size="small" onClick={() => setEditingProvider(p)}>Edit</Button></TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </TableContainer>
              )}
            </Stack>
          )}
        </>
      )}

      <CardsDialog enrolment={cards} onClose={() => setCards(null)} onDone={() => done('Card numbers saved.')} />
      <EndDialog enrolment={ending} onClose={() => setEnding(null)} onDone={() => done('Cover ended.')} />
      <AdminEnrolDialog
        target={enrolFor}
        notEnrolled={notEnrolled}
        schemes={schemes.filter((s) => s.openForEnrolment)}
        providers={providers}
        onClose={() => setEnrolFor(null)}
        onDone={() => done('Member enrolled.')}
      />
      <DecisionDialog decision={decision} onClose={() => setDecision(null)}
        onDone={(approved) => done(approved ? 'Provider change approved.' : 'Provider change declined.')} />
      <SchemeDialog scheme={editingScheme} providers={providers} onClose={() => setEditingScheme(null)} onDone={() => done('Scheme saved.')} />
      <ProviderDialog provider={editingProvider} onClose={() => setEditingProvider(null)} onDone={() => done('Provider saved.')} />
    </Box>
  );
}

function Stat({ label, value, tone }: { label: string; value: number; tone?: 'warning' | 'error' }) {
  return (
    <Paper sx={{ p: 2, flex: 1, minWidth: 140 }}>
      <Typography variant="caption" color="text.secondary">{label}</Typography>
      <Typography variant="h5" color={tone && value > 0 ? `${tone}.main` : undefined}>{value}</Typography>
    </Paper>
  );
}

function Overview({ summary, notEnrolled, conflicts, onEnrol }: {
  summary: Summary; notEnrolled: NotEnrolled[]; conflicts: DeductionConflict[]; onEnrol: (n: NotEnrolled) => void;
}) {
  return (
    <Stack spacing={3}>
      <Stack direction="row" spacing={2} flexWrap="wrap" useFlexGap>
        <Stat label="Staff on payroll" value={summary.staffOnPayroll} />
        <Stat label="Enrolled" value={summary.enrolled} />
        <Stat label="Not enrolled" value={summary.notEnrolled} />
        <Stat label="Awaiting cards" value={summary.awaitingCards} tone="warning" />
        <Stat label="Manual deduction too" value={summary.deductionConflicts} tone="error" />
      </Stack>

      {conflicts.length > 0 && (
        <Alert severity="warning">
          <Typography variant="subtitle2">These members also have a health deduction set up by hand</Typography>
          Payroll leaves out their scheme deduction so they are not charged twice. End the manual deduction to let the scheme
          deduction start.
          <Box component="ul" sx={{ mb: 0 }}>
            {conflicts.map((c) => (
              <li key={c.enrolmentId}>{c.staffName} ({c.staffNumber}), {c.schemeName}: {c.manualDeductions.join('; ')}</li>
            ))}
          </Box>
        </Alert>
      )}

      <Stack direction={{ xs: 'column', md: 'row' }} spacing={2}>
        <GroupTable title="Members per scheme" rows={summary.byScheme} />
        <GroupTable title="Members per provider" rows={summary.byProvider} />
      </Stack>

      <Card>
        <CardContent>
          <Typography variant="h6" component="h2" sx={{ mb: 1 }}>Not enrolled ({notEnrolled.length})</Typography>
          {notEnrolled.length === 0 ? <Typography variant="body2" color="text.secondary">Everyone on the payroll is enrolled.</Typography> : (
            <Table size="small" aria-label="Not enrolled">
              <TableBody>
                {notEnrolled.map((n) => (
                  <TableRow key={n.staffProfileId}>
                    <TableCell>{n.staffName}</TableCell>
                    <TableCell>{n.staffNumber}</TableCell>
                    <TableCell>{n.unitName ?? '—'}</TableCell>
                    <TableCell align="right"><Button size="small" onClick={() => onEnrol(n)}>Enrol</Button></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </CardContent>
      </Card>
    </Stack>
  );
}

function GroupTable({ title, rows }: { title: string; rows: Summary['byScheme'] }) {
  return (
    <Card sx={{ flex: 1 }}>
      <CardContent>
        <Typography variant="h6" component="h2" sx={{ mb: 1 }}>{title}</Typography>
        {rows.length === 0 ? <Typography variant="body2" color="text.secondary">Nobody yet.</Typography> : (
          <Table size="small" aria-label={title}>
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell>
                <TableCell align="right">Members</TableCell>
                <TableCell align="right">Dependants</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {rows.map((r) => (
                <TableRow key={r.name}>
                  <TableCell>{r.name}</TableCell>
                  <TableCell align="right">{r.members}</TableCell>
                  <TableCell align="right">{r.dependants}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </CardContent>
    </Card>
  );
}

function Premiums({ schemes, onError }: { schemes: HealthScheme[]; onError: (m: string) => void }) {
  const [period, setPeriod] = useState(thisMonth());
  const [schemeId, setSchemeId] = useState<number | ''>('');
  const [data, setData] = useState<PremiumSchedule | null>(null);

  useEffect(() => {
    if (!/^\d{4}-\d{2}$/.test(period)) return;
    const params: Record<string, string | number> = { period };
    if (schemeId !== '') params.schemeId = schemeId;
    httpClient.get<PremiumSchedule>('/api/health-insurance/reports/premiums', { params })
      .then((r) => setData(r.data))
      .catch((e) => onError(errorMessage(e, 'Could not load the premium schedule.')));
  }, [period, schemeId, onError]);

  return (
    <Stack spacing={2}>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
        <TextField label="Month" type="month" value={period} onChange={(e) => setPeriod(e.target.value)}
          slotProps={{ inputLabel: { shrink: true } }} size="small" />
        <TextField select label="Scheme" value={schemeId} size="small" sx={{ minWidth: 220 }}
          onChange={(e) => setSchemeId(e.target.value === '' ? '' : Number(e.target.value))}>
          <MenuItem value="">All schemes</MenuItem>
          {schemes.map((s) => <MenuItem key={s.id} value={s.id}>{s.name}</MenuItem>)}
        </TextField>
        <Button variant="outlined" onClick={() => downloadPremiumsCsv(period, schemeId).catch((e) => onError(errorMessage(e, 'Could not download the CSV.')))}>
          Export CSV
        </Button>
      </Stack>
      {data && data.totals.length === 0 && <EmptyState title="No premiums for this month" />}
      {data && data.totals.length > 0 && (
        <>
          <TableContainer component={Paper}>
            <Table size="small" aria-label="Premium totals">
              <TableHead>
                <TableRow>
                  <TableCell>Scheme</TableCell>
                  <TableCell align="right">Members</TableCell>
                  <TableCell align="right">Lives</TableCell>
                  <TableCell align="right">Premium</TableCell>
                  <TableCell align="right">Staff share</TableCell>
                  <TableCell align="right">University share</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {data.totals.map((t) => (
                  <TableRow key={t.schemeId}>
                    <TableCell>{t.schemeName}{t.hmoName ? ` · ${t.hmoName}` : ''}</TableCell>
                    <TableCell align="right">{t.members}</TableCell>
                    <TableCell align="right">{t.lives}</TableCell>
                    <TableCell align="right">{formatMoney(t.premium)}</TableCell>
                    <TableCell align="right">{formatMoney(t.employeeShare)}</TableCell>
                    <TableCell align="right">{formatMoney(t.employerShare)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
          <TableContainer component={Paper}>
            <Table size="small" aria-label="Premiums per member">
              <TableHead>
                <TableRow>
                  <TableCell>Member</TableCell>
                  <TableCell>Scheme</TableCell>
                  <TableCell align="right">Dependants</TableCell>
                  <TableCell align="right">Premium</TableCell>
                  <TableCell align="right">Staff share</TableCell>
                  <TableCell align="right">University share</TableCell>
                  <TableCell>Payroll</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {data.lines.map((l) => (
                  <TableRow key={`${l.schemeId}-${l.staffProfileId}`}>
                    <TableCell>{l.staffName} ({l.staffNumber})</TableCell>
                    <TableCell>{l.schemeName}</TableCell>
                    <TableCell align="right">{l.dependants}</TableCell>
                    <TableCell align="right">{formatMoney(l.premium)}</TableCell>
                    <TableCell align="right">{formatMoney(l.employeeShare)}</TableCell>
                    <TableCell align="right">{formatMoney(l.employerShare)}</TableCell>
                    <TableCell>{l.deducted ? 'Deducted' : <Chip size="small" color="error" label="Manual deduction instead" />}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        </>
      )}
    </Stack>
  );
}
