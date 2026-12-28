import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Link, Stack, Switch, Tab, Tabs, Table, TableBody, TableCell, TableHead, TableRow,
  Tooltip, Typography,
} from '@mui/material';
import ScienceIcon from '@mui/icons-material/ScienceOutlined';
import VerifiedIcon from '@mui/icons-material/Verified';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { GrantDialog, ImportDialog, PublicationDialog, ReportDialog, emptyGrant, grantToInput } from './ResearchDialogs';
import {
  CATEGORY_LABELS, FUNDER_LABELS, GRANT_STATUS_LABELS, REPORT_STATE_LABELS, ROLE_LABELS, citation, download, emptyPublication,
  errorMessage, money, naira, toInput,
  type Grant, type GrantInput, type GrantReport, type Publication, type PublicationInput, type StaffOption,
} from './types';

export function VerifiedChip({ p }: { p: Publication }) {
  return p.verified ? (
    <Tooltip title={`Verified by ${p.verifiedByName ?? 'the research office'}`}>
      <Chip size="small" color="success" icon={<VerifiedIcon />} label="Verified" />
    </Tooltip>
  ) : (
    <Chip size="small" variant="outlined" label="Not verified yet" />
  );
}

export function IndexChips({ p }: { p: Publication }) {
  return (
    <>
      {p.indexedScopus && <Chip size="small" label="Scopus" sx={{ mr: 0.5 }} />}
      {p.indexedWos && <Chip size="small" label="Web of Science" sx={{ mr: 0.5 }} />}
      {p.indexedOther && <Chip size="small" variant="outlined" label={p.indexedOther} />}
    </>
  );
}

export function reportChipColor(state: GrantReport['state']): 'success' | 'error' | 'warning' | 'default' {
  return state === 'SUBMITTED' ? 'success' : state === 'OVERDUE' ? 'error' : state === 'DUE' ? 'warning' : 'default';
}

/** A staff member's publications (their own and those colleagues linked them to) and grants. */
export function MyResearchPage() {
  const confirm = useConfirm();
  const [tab, setTab] = useState(0);
  const [pubs, setPubs] = useState<Publication[] | null>(null);
  const [grants, setGrants] = useState<Grant[] | null>(null);
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [pubDialog, setPubDialog] = useState<{ initial: PublicationInput; editing: Publication | null } | null>(null);
  const [importing, setImporting] = useState(false);
  const [grantDialog, setGrantDialog] = useState<{ initial: GrantInput; editing: Grant | null } | null>(null);
  const [filing, setFiling] = useState<{ grant: Grant; report: GrantReport } | null>(null);

  const load = useCallback(() => {
    httpClient.get<Publication[]>('/api/research/publications/mine').then((r) => setPubs(r.data)).catch((e) => setError(errorMessage(e, 'Could not load your publications.')));
    httpClient.get<Grant[]>('/api/research/grants/mine').then((r) => setGrants(r.data)).catch((e) => setError(errorMessage(e, 'Could not load your grants.')));
  }, []);

  useEffect(() => {
    load();
    httpClient.get<StaffOption[]>('/api/research/staff').then((r) => setStaff(r.data)).catch(() => setStaff([]));
  }, [load]);

  async function removePublication(p: Publication) {
    if (!(await confirm({ title: 'Delete this publication?', message: p.title, confirmText: 'Delete', tone: 'danger' }))) return;
    try {
      await httpClient.delete(`/api/research/publications/${p.id}`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the publication.'));
    }
  }

  async function toggleProfile(p: Publication, show: boolean) {
    try {
      const res = await httpClient.put<Publication>(`/api/research/publications/${p.id}/profile`, { show });
      setPubs((list) => (list ?? []).map((x) => (x.id === p.id ? res.data : x)));
    } catch (e) {
      setError(errorMessage(e, 'Could not change what your profile shows.'));
    }
  }

  async function removeGrant(g: Grant) {
    if (!(await confirm({ title: 'Delete this grant?', message: g.title, confirmText: 'Delete', tone: 'danger' }))) return;
    try {
      await httpClient.delete(`/api/research/grants/${g.id}`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the grant.'));
    }
  }

  const dueReports = (grants ?? []).flatMap((g) => (g.reportingLead ? g.reports.filter((r) => r.state === 'OVERDUE' || r.state === 'DUE') : []));

  return (
    <Box>
      <PageHeader
        title="My research"
        subtitle="Your publications and research grants. The research office verifies publications; verified ones count in promotion assessments."
        actions={
          tab === 0 ? (
            <Stack direction="row" spacing={1}>
              <Button variant="outlined" onClick={() => setImporting(true)}>Import BibTeX / RIS</Button>
              <Button variant="contained" onClick={() => setPubDialog({ initial: emptyPublication(), editing: null })}>Add publication</Button>
            </Stack>
          ) : (
            <Button variant="contained" onClick={() => setGrantDialog({ initial: emptyGrant(), editing: null })}>Record a grant</Button>
          )
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {dueReports.length > 0 && (
        <Alert severity={dueReports.some((r) => r.state === 'OVERDUE') ? 'error' : 'warning'} sx={{ mb: 2 }}>
          {dueReports.length === 1 ? 'A grant report is' : `${dueReports.length} grant reports are`} due. Open the Grants tab to file {dueReports.length === 1 ? 'it' : 'them'}.
        </Alert>
      )}
      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }}>
        <Tab label={`Publications${pubs ? ` (${pubs.length})` : ''}`} />
        <Tab label={`Grants${grants ? ` (${grants.length})` : ''}`} />
      </Tabs>

      {tab === 0 && (pubs === null ? <LoadingState /> : pubs.length === 0 ? (
        <EmptyState icon={<ScienceIcon />} title="No publications yet" description="Add a publication, or import your references from a BibTeX or RIS file." />
      ) : (
        <Stack spacing={1.5}>
          {pubs.map((p) => (
            <Card key={p.id} variant="outlined">
              <CardContent>
                <Stack direction={{ xs: 'column', md: 'row' }} spacing={2}>
                  <Box sx={{ flexGrow: 1 }}>
                    <Stack direction="row" spacing={1} sx={{ mb: 0.5, flexWrap: 'wrap', alignItems: 'center' }}>
                      <Chip size="small" color="primary" variant="outlined" label={CATEGORY_LABELS[p.category]} />
                      <VerifiedChip p={p} />
                      <IndexChips p={p} />
                    </Stack>
                    <Typography fontWeight={600}>{p.title}</Typography>
                    <Typography variant="body2" color="text.secondary">{citation(p)}</Typography>
                    <Typography variant="caption" color="text.secondary">
                      {p.doi && <>DOI <Link href={`https://doi.org/${p.doi}`} target="_blank" rel="noopener">{p.doi}</Link> · </>}
                      {p.url && <><Link href={p.url} target="_blank" rel="noopener">Link</Link> · </>}
                      {p.documentUrl && <><Link href={p.documentUrl} target="_blank" rel="noopener">PDF</Link> · </>}
                      {p.recordedByMe ? 'Recorded by you' : `Recorded by ${p.ownerName}; you are a linked co-author`}
                    </Typography>
                  </Box>
                  <Stack spacing={1} sx={{ alignItems: { md: 'flex-end' }, minWidth: 200 }}>
                    <Tooltip title={p.verified ? '' : 'Only verified publications show on your profile'}>
                      <Stack direction="row" sx={{ alignItems: 'center' }}>
                        <Typography variant="body2">Show on my profile</Typography>
                        <Switch size="small" checked={p.showOnProfile} onChange={(e) => toggleProfile(p, e.target.checked)}
                          slotProps={{ input: { 'aria-label': `Show ${p.title} on my profile` } }} />
                      </Stack>
                    </Tooltip>
                    {p.recordedByMe && (
                      <Stack direction="row" spacing={1}>
                        <Button size="small" onClick={() => setPubDialog({ initial: toInput(p), editing: p })}>Edit</Button>
                        <Button size="small" color="error" onClick={() => removePublication(p)}>Delete</Button>
                      </Stack>
                    )}
                  </Stack>
                </Stack>
              </CardContent>
            </Card>
          ))}
        </Stack>
      ))}

      {tab === 1 && (grants === null ? <LoadingState /> : grants.length === 0 ? (
        <EmptyState icon={<ScienceIcon />} title="No grants yet" description="Record the grants and research projects you applied for or hold." />
      ) : (
        <Stack spacing={1.5}>
          {grants.map((g) => (
            <Card key={g.id} variant="outlined">
              <CardContent>
                <Stack direction={{ xs: 'column', md: 'row' }} spacing={2}>
                  <Box sx={{ flexGrow: 1 }}>
                    <Stack direction="row" spacing={1} sx={{ mb: 0.5, alignItems: 'center' }}>
                      <Chip size="small" label={GRANT_STATUS_LABELS[g.status]} color={g.status === 'DECLINED' ? 'default' : 'primary'} />
                      {g.myRole && <Chip size="small" variant="outlined" label={ROLE_LABELS[g.myRole]} />}
                    </Stack>
                    <Typography fontWeight={600}>{g.title}</Typography>
                    <Typography variant="body2" color="text.secondary">
                      {g.funder} ({FUNDER_LABELS[g.funderType]}) · {money(g.amount, g.currency)}
                      {g.currency !== 'NGN' && ` (${naira(g.amountNaira)})`}
                      {g.startDate && ` · ${g.startDate} to ${g.endDate ?? '…'}`}
                    </Typography>
                    <Typography variant="caption" color="text.secondary">
                      PI: {g.piName ?? '—'}
                      {g.investigators.filter((i) => i.role === 'CO_INVESTIGATOR').length > 0 &&
                        ` · Co-investigators: ${g.investigators.filter((i) => i.role === 'CO_INVESTIGATOR').map((i) => i.name).join(', ')}`}
                    </Typography>
                    {g.reports.length > 0 && (
                      <Table size="small" sx={{ mt: 1 }}>
                        <TableHead>
                          <TableRow><TableCell>Report</TableCell><TableCell>Due</TableCell><TableCell>State</TableCell><TableCell /></TableRow>
                        </TableHead>
                        <TableBody>
                          {g.reports.map((r) => (
                            <TableRow key={r.id}>
                              <TableCell>{r.kind === 'FINAL' ? 'Final' : 'Interim'}</TableCell>
                              <TableCell>{r.dueDate}</TableCell>
                              <TableCell><Chip size="small" color={reportChipColor(r.state)} label={REPORT_STATE_LABELS[r.state]} /></TableCell>
                              <TableCell align="right">
                                {r.state !== 'SUBMITTED' && g.reportingLead && (
                                  <Button size="small" variant="outlined" onClick={() => setFiling({ grant: g, report: r })}>File report</Button>
                                )}
                                {r.hasDocument && (
                                  <Button size="small" onClick={() => download(`/api/research/grants/${g.id}/reports/${r.id}/file`, `grant-report-${r.id}`)
                                    .catch((e) => setError(errorMessage(e, 'Could not download the report.')))}>Download</Button>
                                )}
                              </TableCell>
                            </TableRow>
                          ))}
                        </TableBody>
                      </Table>
                    )}
                  </Box>
                  {g.canEdit && (
                    <Stack direction="row" spacing={1} sx={{ alignItems: 'flex-start' }}>
                      <Button size="small" onClick={() => setGrantDialog({ initial: grantToInput(g), editing: g })}>Edit</Button>
                      <Button size="small" color="error" onClick={() => removeGrant(g)}>Delete</Button>
                    </Stack>
                  )}
                </Stack>
              </CardContent>
            </Card>
          ))}
        </Stack>
      ))}

      {pubDialog && (
        <PublicationDialog initial={pubDialog.initial} editing={pubDialog.editing} staff={staff} onClose={() => setPubDialog(null)}
          onSaved={() => { setPubDialog(null); load(); }} />
      )}
      {importing && (
        <ImportDialog staff={staff} onClose={() => setImporting(false)}
          onSaved={(r) => {
            setImporting(false);
            setNotice(`${r.saved} ${r.saved === 1 ? 'publication' : 'publications'} imported${r.skipped > 0 ? `; ${r.skipped} skipped as already on your list` : ''}.`);
            load();
          }} />
      )}
      {grantDialog && (
        <GrantDialog initial={grantDialog.initial} editing={grantDialog.editing} staff={staff} onClose={() => setGrantDialog(null)}
          onSaved={() => { setGrantDialog(null); load(); }} />
      )}
      {filing && (
        <ReportDialog grant={filing.grant} report={filing.report} onClose={() => setFiling(null)}
          onSaved={() => { setFiling(null); setNotice('Report filed.'); load(); }} />
      )}
    </Box>
  );
}
