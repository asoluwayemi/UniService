import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Grid, IconButton, MenuItem, Stack,
  Tab, Tabs, Table, TableBody, TableCell, TableHead, TableRow, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { IndexChips, VerifiedChip, reportChipColor } from './MyResearchPage';
import {
  CATEGORY_LABELS, FUNDER_LABELS, GRANT_STATUS_LABELS, REPORT_STATE_LABELS, citation, download, errorMessage, money, naira,
  type Grant, type GrantTotals, type Publication, type PublicationStats, type ReportKind, type TotalRow,
} from './types';

type Filter = 'unverified' | 'verified' | 'all';

/** The research office: verify publications, set grant reporting dates, and read totals with CSV exports. */
export function ResearchManagePage() {
  const [tab, setTab] = useState(0);
  const [error, setError] = useState<string | null>(null);

  return (
    <Box>
      <PageHeader
        title="Research office"
        subtitle="Verify the publications staff record, set reporting dates on awarded grants and follow research output across the university."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }}>
        <Tab label="Publications" />
        <Tab label="Grants & reports" />
        <Tab label="Totals" />
      </Tabs>
      {tab === 0 && <PublicationsTab onError={setError} />}
      {tab === 1 && <GrantsTab onError={setError} />}
      {tab === 2 && <TotalsTab onError={setError} />}
    </Box>
  );
}

function PublicationsTab({ onError }: { onError: (m: string) => void }) {
  const [filter, setFilter] = useState<Filter>('unverified');
  const [list, setList] = useState<Publication[] | null>(null);

  useEffect(() => {
    setList(null);
    const q = filter === 'all' ? '' : `?verified=${filter === 'verified'}`;
    httpClient.get<Publication[]>(`/api/research/office/publications${q}`).then((r) => setList(r.data))
      .catch((e) => onError(errorMessage(e, 'Could not load publications.')));
  }, [filter, onError]);

  async function verify(p: Publication, verified: boolean) {
    try {
      const res = await httpClient.post<Publication>(`/api/research/office/publications/${p.id}/verify`, { verified });
      setList((l) => (l ?? []).map((x) => (x.id === p.id ? res.data : x)).filter((x) => filter === 'all' || x.verified === (filter === 'verified')));
    } catch (e) {
      onError(errorMessage(e, 'Could not change the verification.'));
    }
  }

  return (
    <Stack spacing={2}>
      <ToggleButtonGroup size="small" exclusive value={filter} onChange={(_, v) => v && setFilter(v)}>
        <ToggleButton value="unverified">To verify</ToggleButton>
        <ToggleButton value="verified">Verified</ToggleButton>
        <ToggleButton value="all">All</ToggleButton>
      </ToggleButtonGroup>
      {list === null ? <LoadingState /> : list.length === 0 ? (
        <EmptyState title={filter === 'unverified' ? 'Nothing to verify' : 'No publications'} description="Publications staff record appear here." />
      ) : (
        <Box sx={{ overflowX: 'auto' }}>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Publication</TableCell>
                <TableCell>Recorded by</TableCell>
                <TableCell>Indexed</TableCell>
                <TableCell>Status</TableCell>
                <TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {list.map((p) => (
                <TableRow key={p.id} hover>
                  <TableCell sx={{ maxWidth: 480 }}>
                    <Typography variant="body2" fontWeight={600}>{p.title}</Typography>
                    <Typography variant="caption" color="text.secondary" display="block">{CATEGORY_LABELS[p.category]} · {citation(p)}</Typography>
                    {p.doi && <Typography variant="caption" display="block">DOI {p.doi}</Typography>}
                    {p.documentUrl && <Typography variant="caption" display="block"><a href={p.documentUrl} target="_blank" rel="noopener noreferrer">PDF</a></Typography>}
                  </TableCell>
                  <TableCell>{p.ownerName}<Typography variant="caption" display="block" color="text.secondary">{p.department}</Typography></TableCell>
                  <TableCell><IndexChips p={p} /></TableCell>
                  <TableCell><VerifiedChip p={p} /></TableCell>
                  <TableCell align="right">
                    {p.verified
                      ? <Button size="small" onClick={() => verify(p, false)}>Remove verification</Button>
                      : <Button size="small" variant="contained" onClick={() => verify(p, true)}>Verify</Button>}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Box>
      )}
    </Stack>
  );
}

function GrantsTab({ onError }: { onError: (m: string) => void }) {
  const [list, setList] = useState<Grant[] | null>(null);
  const [dating, setDating] = useState<Grant | null>(null);
  const [kind, setKind] = useState<ReportKind>('INTERIM');
  const [due, setDue] = useState('');

  const load = useCallback(() => {
    httpClient.get<Grant[]>('/api/research/office/grants').then((r) => setList(r.data)).catch((e) => onError(errorMessage(e, 'Could not load grants.')));
  }, [onError]);
  useEffect(load, [load]);

  const replace = (g: Grant) => setList((l) => (l ?? []).map((x) => (x.id === g.id ? g : x)));

  async function addDate() {
    if (!dating) return;
    try {
      const res = await httpClient.post<Grant>(`/api/research/office/grants/${dating.id}/reports`, { kind, dueDate: due });
      replace(res.data);
      setDating(null);
    } catch (e) {
      onError(errorMessage(e, 'Could not set the reporting date.'));
    }
  }

  async function removeDate(g: Grant, reportId: number) {
    try {
      replace((await httpClient.delete<Grant>(`/api/research/office/grants/${g.id}/reports/${reportId}`)).data);
    } catch (e) {
      onError(errorMessage(e, 'Could not remove the reporting date.'));
    }
  }

  const funded = (g: Grant) => g.status === 'AWARDED' || g.status === 'ONGOING' || g.status === 'COMPLETED';

  return list === null ? <LoadingState /> : list.length === 0 ? (
    <EmptyState title="No grants recorded" description="Grants staff record appear here." />
  ) : (
    <>
      <Box sx={{ overflowX: 'auto' }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Grant</TableCell>
              <TableCell>PI</TableCell>
              <TableCell align="right">Amount</TableCell>
              <TableCell>Status</TableCell>
              <TableCell>Reports</TableCell>
              <TableCell />
            </TableRow>
          </TableHead>
          <TableBody>
            {list.map((g) => (
              <TableRow key={g.id} hover>
                <TableCell sx={{ maxWidth: 360 }}>
                  <Typography variant="body2" fontWeight={600}>{g.title}</Typography>
                  <Typography variant="caption" color="text.secondary">{g.funder} ({FUNDER_LABELS[g.funderType]}) · {g.department}</Typography>
                </TableCell>
                <TableCell>{g.piName ?? '—'}</TableCell>
                <TableCell align="right">
                  {money(g.amount, g.currency)}
                  {g.currency !== 'NGN' && <Typography variant="caption" display="block" color="text.secondary">{naira(g.amountNaira)} at {g.rateToNaira}</Typography>}
                </TableCell>
                <TableCell>{GRANT_STATUS_LABELS[g.status]}</TableCell>
                <TableCell>
                  <Stack spacing={0.5}>
                    {g.reports.map((r) => (
                      <Stack key={r.id} direction="row" spacing={0.5} sx={{ alignItems: 'center' }}>
                        <Chip size="small" color={reportChipColor(r.state)} label={`${r.kind === 'FINAL' ? 'Final' : 'Interim'} ${r.dueDate}: ${REPORT_STATE_LABELS[r.state]}`} />
                        {r.hasDocument && (
                          <Button size="small" onClick={() => download(`/api/research/grants/${g.id}/reports/${r.id}/file`, `grant-report-${r.id}`)
                            .catch((e) => onError(errorMessage(e, 'Could not download the report.')))}>Open</Button>
                        )}
                        {r.state !== 'SUBMITTED' && (
                          <IconButton size="small" aria-label={`Remove report due ${r.dueDate}`} onClick={() => removeDate(g, r.id)}><DeleteIcon fontSize="small" /></IconButton>
                        )}
                      </Stack>
                    ))}
                  </Stack>
                </TableCell>
                <TableCell align="right">
                  {funded(g) && <Button size="small" onClick={() => { setDating(g); setKind('INTERIM'); setDue(''); }}>Set reporting date</Button>}
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Box>
      <Dialog open={dating !== null} onClose={() => setDating(null)} maxWidth="xs" fullWidth>
        <DialogTitle>Set a reporting date</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            <Typography variant="body2" color="text.secondary">{dating?.title}. The PI is told and sees it in “Waiting for you” 30 days before.</Typography>
            <TextField select label="Report" value={kind} onChange={(e) => setKind(e.target.value as ReportKind)}>
              <MenuItem value="INTERIM">Interim report</MenuItem>
              <MenuItem value="FINAL">Final report</MenuItem>
            </TextField>
            <TextField label="Due date" type="date" value={due} onChange={(e) => setDue(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDating(null)}>Cancel</Button>
          <Button variant="contained" onClick={addDate} disabled={!due}>Save</Button>
        </DialogActions>
      </Dialog>
    </>
  );
}

function TotalsTable({ title, rows, label }: { title: string; rows: TotalRow[]; label?: (k: string) => string }) {
  return (
    <Card variant="outlined">
      <CardContent>
        <Typography variant="subtitle1" fontWeight={600} sx={{ mb: 1 }}>{title}</Typography>
        {rows.length === 0 ? <Typography variant="body2" color="text.secondary">None</Typography> : (
          <Table size="small">
            <TableBody>
              {rows.map((r) => (
                <TableRow key={r.key}>
                  <TableCell>{label ? label(r.key) : r.key}</TableCell>
                  <TableCell align="right">{r.count}</TableCell>
                  <TableCell align="right">{naira(r.naira)}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </CardContent>
    </Card>
  );
}

function TotalsTab({ onError }: { onError: (m: string) => void }) {
  const [year, setYear] = useState<number | ''>('');
  const [totals, setTotals] = useState<GrantTotals | null>(null);
  const [stats, setStats] = useState<PublicationStats | null>(null);

  useEffect(() => {
    httpClient.get<GrantTotals>(`/api/research/office/grants/totals${year ? `?year=${year}` : ''}`).then((r) => setTotals(r.data))
      .catch((e) => onError(errorMessage(e, 'Could not load grant totals.')));
  }, [year, onError]);
  useEffect(() => {
    httpClient.get<PublicationStats>('/api/research/office/publications/stats').then((r) => setStats(r.data))
      .catch((e) => onError(errorMessage(e, 'Could not load publication figures.')));
  }, [onError]);

  const thisYear = new Date().getFullYear();
  const years = Array.from({ length: 8 }, (_, i) => thisYear - i);
  const exportCsv = (url: string, name: string) => download(url, name).catch((e) => onError(errorMessage(e, 'Could not export.')));

  return (
    <Stack spacing={3}>
      <Box>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2, alignItems: { sm: 'center' } }}>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>Grants awarded</Typography>
          <TextField select size="small" label="Year" value={year} onChange={(e) => setYear(e.target.value === '' ? '' : Number(e.target.value))} sx={{ minWidth: 140 }}>
            <MenuItem value="">All years</MenuItem>
            {years.map((y) => <MenuItem key={y} value={y}>{y}</MenuItem>)}
          </TextField>
          <Button variant="outlined" onClick={() => exportCsv('/api/research/office/grants.csv', 'research-grants.csv')}>Export grants (CSV)</Button>
        </Stack>
        {totals === null ? <LoadingState variant="cards" rows={2} /> : (
          <Stack spacing={2}>
            <Card>
              <CardContent>
                <Typography variant="overline" color="text.secondary">Awarded, ongoing and completed grants</Typography>
                <Typography variant="h4">{naira(totals.totalNaira)}</Typography>
                <Typography variant="body2" color="text.secondary">
                  {totals.count} {totals.count === 1 ? 'grant' : 'grants'}; other currencies converted at the rate recorded on each grant.
                  {totals.byCurrency.map((c) => ` ${money(c.amount, c.currency)} (${c.count}).`).join('')}
                </Typography>
              </CardContent>
            </Card>
            <Grid container spacing={2}>
              <Grid size={{ xs: 12, md: 6 }}><TotalsTable title="By funder" rows={totals.byFunder} /></Grid>
              <Grid size={{ xs: 12, md: 6 }}><TotalsTable title="By type of funder" rows={totals.byFunderType} label={(k) => FUNDER_LABELS[k as keyof typeof FUNDER_LABELS] ?? k} /></Grid>
              <Grid size={{ xs: 12, md: 6 }}><TotalsTable title="By department" rows={totals.byDepartment} /></Grid>
              <Grid size={{ xs: 12, md: 6 }}><TotalsTable title="By year" rows={totals.byYear} /></Grid>
            </Grid>
          </Stack>
        )}
      </Box>

      <Box>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2, alignItems: { sm: 'center' } }}>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>Publications</Typography>
          <Button variant="outlined" onClick={() => exportCsv('/api/research/office/publications.csv', 'publications.csv')}>Export publications (CSV)</Button>
        </Stack>
        {stats === null ? <LoadingState variant="cards" rows={2} /> : (
          <Stack spacing={2}>
            <Card>
              <CardContent>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={4}>
                  <Box><Typography variant="overline" color="text.secondary">Recorded</Typography><Typography variant="h4">{stats.total}</Typography></Box>
                  <Box><Typography variant="overline" color="text.secondary">Verified</Typography><Typography variant="h4">{stats.verified}</Typography></Box>
                  <Box><Typography variant="overline" color="text.secondary">Indexed (Scopus or Web of Science)</Typography><Typography variant="h4">{stats.indexedShare}%</Typography></Box>
                </Stack>
              </CardContent>
            </Card>
            <Grid container spacing={2}>
              <Grid size={{ xs: 12, md: 6 }}>
                <StatTable title="Per department per year" rows={stats.byDepartment.map((r) => ({ key: `${r.department}|${r.year}`, who: r.department, year: r.year, count: r.count, indexed: r.indexed }))} />
              </Grid>
              <Grid size={{ xs: 12, md: 6 }}>
                <StatTable title="Per staff member per year" rows={stats.byStaff.map((r) => ({ key: `${r.staffProfileId}|${r.year}`, who: `${r.staffName} (${r.department})`, year: r.year, count: r.count, indexed: r.indexed }))} />
              </Grid>
            </Grid>
          </Stack>
        )}
      </Box>
    </Stack>
  );
}

function StatTable({ title, rows }: { title: string; rows: { key: string; who: string; year: number; count: number; indexed: number }[] }) {
  return (
    <Card variant="outlined">
      <CardContent>
        <Typography variant="subtitle1" fontWeight={600} sx={{ mb: 1 }}>{title}</Typography>
        {rows.length === 0 ? <Typography variant="body2" color="text.secondary">None</Typography> : (
          <Box sx={{ maxHeight: 420, overflowY: 'auto' }}>
            <Table size="small" stickyHeader>
              <TableHead>
                <TableRow><TableCell /><TableCell>Year</TableCell><TableCell align="right">Publications</TableCell><TableCell align="right">Indexed</TableCell></TableRow>
              </TableHead>
              <TableBody>
                {rows.map((r) => (
                  <TableRow key={r.key}>
                    <TableCell>{r.who}</TableCell>
                    <TableCell>{r.year}</TableCell>
                    <TableCell align="right">{r.count}</TableCell>
                    <TableCell align="right">{r.indexed}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </CardContent>
    </Card>
  );
}
