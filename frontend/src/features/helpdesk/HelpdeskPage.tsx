import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel, MenuItem,
  Stack, Switch, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import SupportIcon from '@mui/icons-material/SupportAgentOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { AttachButton, MessageThread, PriorityChip, StatusChip } from './TicketParts';
import {
  CATEGORY, PRIORITY, STATUS, errorMessage, formatDate, hours, type HelpdeskCategory, type Officer, type Report,
  type ServiceTarget, type TicketDetail, type TicketPriority, type TicketStatus, type TicketSummary,
} from './types';

type TabKey = 'queue' | 'report' | 'targets';
type Assignee = '' | 'unassigned' | number;

/** HR: the helpdesk queue with filters, ticket handling (assign, reply, internal notes, resolve), a report and targets. */
export function HelpdeskPage() {
  const [tab, setTab] = useState<TabKey>('queue');
  const [items, setItems] = useState<TicketSummary[] | null>(null);
  const [officers, setOfficers] = useState<Officer[]>([]);
  const [status, setStatus] = useState<TicketStatus | 'ACTIVE' | ''>('ACTIVE');
  const [category, setCategory] = useState<HelpdeskCategory | ''>('');
  const [assignee, setAssignee] = useState<Assignee>('');
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [openId, setOpenId] = useState<number | null>(null);

  const load = useCallback(() => {
    const params: Record<string, string | number | boolean> = {};
    if (status && status !== 'ACTIVE') params.status = status;
    if (category) params.category = category;
    if (assignee === 'unassigned') params.unassigned = true;
    else if (assignee !== '') params.assigneeId = assignee;
    if (overdueOnly) params.overdue = true;
    httpClient.get<TicketSummary[]>('/api/helpdesk/manage', { params })
      .then((r) => setItems(status === 'ACTIVE' ? r.data.filter((t) => t.status !== 'RESOLVED' && t.status !== 'CLOSED') : r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the helpdesk queue.')));
  }, [status, category, assignee, overdueOnly]);

  useEffect(load, [load]);
  useEffect(() => {
    httpClient.get<Officer[]>('/api/helpdesk/manage/officers').then((r) => setOfficers(r.data)).catch(() => setOfficers([]));
  }, []);

  const overdueCount = items?.filter((t) => t.overdue).length ?? 0;

  return (
    <Box>
      <PageHeader title="Helpdesk" subtitle="Staff questions and requests to HR, with service targets for each category" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="queue" label="Queue" />
        <Tab value="report" label="Report" />
        <Tab value="targets" label="Service targets" />
      </Tabs>

      {tab === 'queue' && (
        <Stack spacing={2}>
          <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} alignItems={{ md: 'center' }}>
            <TextField select label="Status" value={status} onChange={(e) => setStatus(e.target.value as TicketStatus | 'ACTIVE' | '')} sx={{ minWidth: 180 }}>
              <MenuItem value="ACTIVE">Not yet resolved</MenuItem>
              <MenuItem value="">All</MenuItem>
              {(Object.keys(STATUS) as TicketStatus[]).map((s) => <MenuItem key={s} value={s}>{STATUS[s].label}</MenuItem>)}
            </TextField>
            <TextField select label="Category" value={category} onChange={(e) => setCategory(e.target.value as HelpdeskCategory | '')} sx={{ minWidth: 200 }}>
              <MenuItem value="">All categories</MenuItem>
              {(Object.keys(CATEGORY) as HelpdeskCategory[]).map((c) => <MenuItem key={c} value={c}>{CATEGORY[c]}</MenuItem>)}
            </TextField>
            <TextField select label="Assigned to" value={assignee} sx={{ minWidth: 200 }}
              onChange={(e) => setAssignee(e.target.value === '' || e.target.value === 'unassigned' ? e.target.value as Assignee : Number(e.target.value))}>
              <MenuItem value="">Anyone</MenuItem>
              <MenuItem value="unassigned">Not assigned</MenuItem>
              {officers.map((o) => <MenuItem key={o.id} value={o.id}>{o.name}</MenuItem>)}
            </TextField>
            <FormControlLabel control={<Switch checked={overdueOnly} onChange={(e) => setOverdueOnly(e.target.checked)} />} label="Overdue only" />
          </Stack>
          {overdueCount > 0 && !overdueOnly && (
            <Alert severity="warning">{overdueCount} ticket{overdueCount === 1 ? ' is' : 's are'} past a service target.</Alert>
          )}
          {items === null ? <LoadingState /> : items.length === 0 ? (
            <EmptyState icon={<SupportIcon />} title="No tickets match these filters" />
          ) : (
            <Card>
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Reference</TableCell>
                      <TableCell>Staff</TableCell>
                      <TableCell>Subject</TableCell>
                      <TableCell>Category</TableCell>
                      <TableCell>Priority</TableCell>
                      <TableCell>Assigned to</TableCell>
                      <TableCell>Target</TableCell>
                      <TableCell>Status</TableCell>
                      <TableCell />
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {items.map((t) => (
                      <TableRow key={t.id} hover data-testid={t.overdue ? 'overdue-row' : undefined}
                        sx={t.overdue ? { bgcolor: 'action.hover', '& td:first-of-type': { borderLeft: 3, borderLeftColor: 'error.main' } } : undefined}>
                        <TableCell sx={{ whiteSpace: 'nowrap' }}>{t.reference}</TableCell>
                        <TableCell>{t.staffName}<Typography variant="caption" display="block" color="text.secondary">{t.staffNumber}</Typography></TableCell>
                        <TableCell>{t.subject}</TableCell>
                        <TableCell>{CATEGORY[t.category]}</TableCell>
                        <TableCell><PriorityChip ticket={t} /></TableCell>
                        <TableCell>{t.assigneeName ?? <Typography variant="body2" color="text.secondary">Not assigned</Typography>}</TableCell>
                        <TableCell sx={{ whiteSpace: 'nowrap' }}><TargetText ticket={t} /></TableCell>
                        <TableCell><StatusChip ticket={t} /></TableCell>
                        <TableCell align="right"><Button size="small" onClick={() => setOpenId(t.id)}>Open</Button></TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            </Card>
          )}
        </Stack>
      )}

      {tab === 'report' && <ReportTab />}
      {tab === 'targets' && <TargetsTab />}

      {openId !== null && (
        <HrTicketDialog id={openId} officers={officers} onClose={() => setOpenId(null)} onChanged={load} />
      )}
    </Box>
  );
}

function TargetText({ ticket: t }: { ticket: TicketSummary }) {
  if (t.status === 'RESOLVED' || t.status === 'CLOSED') return <Typography variant="body2" color="text.secondary">—</Typography>;
  if (t.firstReplyOverdue) return <Typography variant="body2" color="error">Reply was due {formatDate(t.firstReplyDue)}</Typography>;
  if (t.resolutionOverdue) return <Typography variant="body2" color="error">Resolution was due {formatDate(t.resolutionDue)}</Typography>;
  if (!t.firstRepliedAt) return <Typography variant="body2">Reply by {formatDate(t.firstReplyDue)}</Typography>;
  return <Typography variant="body2">Resolve by {formatDate(t.resolutionDue)}</Typography>;
}

function HrTicketDialog({ id, officers, onClose, onChanged }: {
  id: number; officers: Officer[]; onClose: () => void; onChanged: () => void;
}) {
  const [detail, setDetail] = useState<TicketDetail | null>(null);
  const [mode, setMode] = useState<'reply' | 'note' | 'resolve'>('reply');
  const [text, setText] = useState('');
  const [waitingOnStaff, setWaitingOnStaff] = useState(false);
  const [file, setFile] = useState<File | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<TicketDetail>(`/api/helpdesk/manage/${id}`).then((r) => setDetail(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not open the ticket.')));
  }, [id]);

  async function act(run: () => Promise<{ data: TicketDetail }>, done: string, fallback: string) {
    setSaving(true);
    setError(null);
    try {
      const res = await run();
      setDetail(res.data);
      setText('');
      setFile(null);
      setNotice(done);
      onChanged();
    } catch (e) {
      setError(errorMessage(e, fallback));
    } finally {
      setSaving(false);
    }
  }

  function submit() {
    if (mode === 'resolve') {
      return act(() => httpClient.post<TicketDetail>(`/api/helpdesk/manage/${id}/resolve`, { message: text.trim() }),
        'Resolved. The staff member has been told.', 'Could not resolve the ticket.');
    }
    const form = new FormData();
    form.append('message', text.trim());
    if (mode === 'reply') form.append('waitingOnStaff', String(waitingOnStaff));
    if (file) form.append('file', file);
    return act(() => httpClient.post<TicketDetail>(`/api/helpdesk/manage/${id}/${mode}`, form),
      mode === 'reply' ? 'Reply sent. The staff member has been told.' : 'Internal note added.',
      mode === 'reply' ? 'Could not send the reply.' : 'Could not add the note.');
  }

  const t = detail?.ticket;
  const active = t && (t.status === 'OPEN' || t.status === 'IN_PROGRESS' || t.status === 'WAITING_ON_STAFF');
  const effectiveMode = active ? mode : 'note';

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{t ? `${t.reference}: ${t.subject}` : 'Ticket'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
        {!detail && !error && <LoadingState variant="detail" />}
        {t && detail && (
          <Stack spacing={2}>
            <Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap" useFlexGap>
              <StatusChip ticket={t} />
              <PriorityChip ticket={t} />
              <Typography variant="body2" color="text.secondary">
                {t.staffName} ({t.staffNumber}){t.unitName ? `, ${t.unitName}` : ''} · {CATEGORY[t.category]} · raised {formatDate(t.createdAt)}
              </Typography>
            </Stack>
            {t.overdue && (
              <Alert severity="error">
                {t.firstReplyOverdue ? `First reply was due ${formatDate(t.firstReplyDue)}.` : `Resolution was due ${formatDate(t.resolutionDue)}.`}
              </Alert>
            )}
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
              <TextField select size="small" label="Assigned to" value={t.assigneeId ?? ''} sx={{ minWidth: 220 }} disabled={saving || t.status === 'CLOSED'}
                onChange={(e) => act(() => httpClient.post<TicketDetail>(`/api/helpdesk/manage/${id}/assign`,
                  { assigneeId: e.target.value === '' ? null : Number(e.target.value) }), 'Assignment saved.', 'Could not assign the ticket.')}>
                <MenuItem value="">Not assigned</MenuItem>
                {officers.map((o) => <MenuItem key={o.id} value={o.id}>{o.name}</MenuItem>)}
              </TextField>
              <TextField select size="small" label="Priority" value={t.priority} sx={{ minWidth: 160 }} disabled={saving}
                onChange={(e) => act(() => httpClient.post<TicketDetail>(`/api/helpdesk/manage/${id}/priority`,
                  { priority: e.target.value as TicketPriority }), 'Priority saved.', 'Could not change the priority.')}>
                {(Object.keys(PRIORITY) as TicketPriority[]).map((p) => <MenuItem key={p} value={p}>{PRIORITY[p].label}</MenuItem>)}
              </TextField>
            </Stack>
            <MessageThread messages={detail.messages} scope="manage" />
            <Card variant="outlined">
              <CardContent>
                <Tabs value={effectiveMode} onChange={(_, v: 'reply' | 'note' | 'resolve') => setMode(v)} sx={{ mb: 1 }}>
                  {active && <Tab value="reply" label="Reply to staff" />}
                  <Tab value="note" label="Internal note" />
                  {active && <Tab value="resolve" label="Resolve" />}
                </Tabs>
                <Stack spacing={1}>
                  {effectiveMode === 'note' && (
                    <Typography variant="caption" color="text.secondary">Only HR sees internal notes. The staff member is not told.</Typography>
                  )}
                  {effectiveMode === 'resolve' && (
                    <Typography variant="caption" color="text.secondary">
                      Say how it was resolved. The staff member can confirm or reopen within 7 days; then it closes on its own.
                    </Typography>
                  )}
                  <TextField
                    label={effectiveMode === 'reply' ? 'Reply' : effectiveMode === 'note' ? 'Note' : 'Resolution'}
                    value={text} onChange={(e) => setText(e.target.value)} multiline minRows={3}
                    slotProps={{ htmlInput: { maxLength: 4000 } }}
                  />
                  <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} justifyContent="space-between" alignItems={{ sm: 'center' }}>
                    <Stack direction="row" spacing={1} alignItems="center">
                      {effectiveMode !== 'resolve' && <AttachButton file={file} onChange={setFile} />}
                      {effectiveMode === 'reply' && (
                        <FormControlLabel control={<Switch checked={waitingOnStaff} onChange={(e) => setWaitingOnStaff(e.target.checked)} />}
                          label="Waiting on staff" />
                      )}
                    </Stack>
                    <Button variant="contained" disabled={saving || !text.trim()} onClick={submit}>
                      {effectiveMode === 'reply' ? 'Send reply' : effectiveMode === 'note' ? 'Add note' : 'Resolve'}
                    </Button>
                  </Stack>
                </Stack>
              </CardContent>
            </Card>
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}

function ReportTab() {
  const [report, setReport] = useState<Report | null>(null);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const params: Record<string, string> = {};
    if (from) params.from = from;
    if (to) params.to = to;
    httpClient.get<Report>('/api/helpdesk/manage/report', { params }).then((r) => setReport(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the report.')));
  }, [from, to]);

  const months = report ? [...new Set(report.byMonth.map((m) => m.month))] : [];
  const categories = report ? (Object.keys(CATEGORY) as HelpdeskCategory[]).filter((c) => report.byMonth.some((m) => m.category === c)) : [];
  const count = (month: string, c: HelpdeskCategory) => report?.byMonth.find((m) => m.month === month && m.category === c)?.count ?? 0;

  return (
    <Stack spacing={2}>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
        <TextField label="From" type="date" value={from} onChange={(e) => setFrom(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField label="To" type="date" value={to} onChange={(e) => setTo(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
      </Stack>
      {report === null ? <LoadingState /> : (
        <>
          <Typography variant="body2" color="text.secondary">Tickets raised {formatDate(report.from)} to {formatDate(report.to)}</Typography>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <Total label="Tickets" value={String(report.tickets)} />
            <Total label="Average first reply" value={hours(report.averageFirstReplyHours)} />
            <Total label="Average resolution" value={hours(report.averageResolutionHours)} />
          </Stack>
          {report.tickets === 0 ? <EmptyState icon={<SupportIcon />} title="No tickets in this period" /> : (
            <>
              <Card>
                <Box sx={{ overflowX: 'auto' }}>
                  <Table size="small" aria-label="Tickets by category">
                    <TableHead>
                      <TableRow>
                        <TableCell>Category</TableCell>
                        <TableCell align="right">Tickets</TableCell>
                        <TableCell align="right">Average first reply</TableCell>
                        <TableCell align="right">Average resolution</TableCell>
                        <TableCell align="right">First reply on target</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {report.byCategory.map((c) => (
                        <TableRow key={c.category}>
                          <TableCell>{CATEGORY[c.category]}</TableCell>
                          <TableCell align="right">{c.tickets}</TableCell>
                          <TableCell align="right">{hours(c.averageFirstReplyHours)}</TableCell>
                          <TableCell align="right">{hours(c.averageResolutionHours)}</TableCell>
                          <TableCell align="right">{c.firstReplyTargetMetPercent == null ? '—' : `${c.firstReplyTargetMetPercent}%`}</TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </Box>
              </Card>
              <Card>
                <Box sx={{ overflowX: 'auto' }}>
                  <Table size="small" aria-label="Tickets by month">
                    <TableHead>
                      <TableRow>
                        <TableCell>Month</TableCell>
                        {categories.map((c) => <TableCell key={c} align="right">{CATEGORY[c]}</TableCell>)}
                        <TableCell align="right">Total</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {months.map((m) => (
                        <TableRow key={m}>
                          <TableCell>{new Date(`${m}-01`).toLocaleDateString('en-GB', { month: 'short', year: 'numeric' })}</TableCell>
                          {categories.map((c) => <TableCell key={c} align="right">{count(m, c) || ''}</TableCell>)}
                          <TableCell align="right">{categories.reduce((s, c) => s + count(m, c), 0)}</TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                </Box>
              </Card>
            </>
          )}
        </>
      )}
    </Stack>
  );
}

function TargetsTab() {
  const [targets, setTargets] = useState<ServiceTarget[] | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<ServiceTarget[]>('/api/helpdesk/manage/targets').then((r) => setTargets(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the service targets.')));
  }, []);

  function change(i: number, patch: Partial<ServiceTarget>) {
    setTargets((ts) => ts && ts.map((t, j) => (j === i ? { ...t, ...patch } : t)));
  }

  async function save() {
    if (!targets) return;
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.put<ServiceTarget[]>('/api/helpdesk/manage/targets', { targets });
      setTargets(res.data);
      setNotice('Service targets saved. They apply to tickets raised from now on.');
    } catch (e) {
      setError(errorMessage(e, 'Could not save the service targets.'));
    } finally {
      setSaving(false);
    }
  }

  if (targets === null) return error ? <Alert severity="error">{error}</Alert> : <LoadingState />;
  return (
    <Stack spacing={2}>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      <Typography variant="body2" color="text.secondary">In working days (Monday to Friday) from the day a ticket is raised.</Typography>
      <Card>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Category</TableCell>
              <TableCell>First reply within</TableCell>
              <TableCell>Resolve within</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {targets.map((t, i) => (
              <TableRow key={t.category}>
                <TableCell>{CATEGORY[t.category]}</TableCell>
                <TableCell>
                  <TextField size="small" type="number" value={t.firstReplyDays} sx={{ width: 110 }}
                    slotProps={{ htmlInput: { min: 1, max: 60, 'aria-label': `${CATEGORY[t.category]} first reply days` } }}
                    onChange={(e) => change(i, { firstReplyDays: Number(e.target.value) })} />
                </TableCell>
                <TableCell>
                  <TextField size="small" type="number" value={t.resolutionDays} sx={{ width: 110 }}
                    slotProps={{ htmlInput: { min: 1, max: 120, 'aria-label': `${CATEGORY[t.category]} resolution days` } }}
                    onChange={(e) => change(i, { resolutionDays: Number(e.target.value) })} />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </Card>
      <Box><Button variant="contained" onClick={save} disabled={saving}>Save targets</Button></Box>
    </Stack>
  );
}

function Total({ label, value }: { label: string; value: string }) {
  return (
    <Card sx={{ flex: 1 }}>
      <CardContent>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
        <Typography variant="h6">{value}</Typography>
      </CardContent>
    </Card>
  );
}
