import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Divider, MenuItem, Paper, Stack, Tab,
  Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  CASE_CATEGORIES, CASE_COLOR, CASE_STATUSES, GRIEVANCE_COLOR, GRIEVANCE_STATUSES, OUTCOMES, day, errorMessage, label,
  type CaseStatus, type DisciplinaryCase, type Grievance, type GrievanceStatus,
} from './types';

interface StaffSummary { id: number; staffNumber: string; firstName: string; lastName: string }

type Dialogs =
  | { kind: 'open'; staffProfileId: string; category: string; allegation: string; incidentDate: string; responseDueDate: string }
  | { kind: 'hearing'; item: DisciplinaryCase; hearingDate: string; panel: string }
  | { kind: 'decide'; item: DisciplinaryCase; outcome: string; outcomeNotes: string; hearingNotes: string; suspensionStart: string; suspensionEnd: string }
  | { kind: 'appeal'; item: DisciplinaryCase; outcome: string; notes: string }
  | { kind: 'grievance'; item: Grievance; action: 'resolve' | 'dismiss'; resolution: string };

const READY = (c: DisciplinaryCase, today: string) =>
  c.status === 'RESPONDED' || c.status === 'HEARING_SCHEDULED' || (c.status === 'QUERY_ISSUED' && c.responseDueDate < today);

export function DisciplinePage() {
  const confirm = useConfirm();
  const [tab, setTab] = useState(0);
  const [caseFilter, setCaseFilter] = useState<CaseStatus | ''>('');
  const [grievanceFilter, setGrievanceFilter] = useState<GrievanceStatus | ''>('');
  const [cases, setCases] = useState<DisciplinaryCase[]>([]);
  const [grievances, setGrievances] = useState<Grievance[]>([]);
  const [staff, setStaff] = useState<StaffSummary[]>([]);
  const [selected, setSelected] = useState<DisciplinaryCase | null>(null);
  const [dialog, setDialog] = useState<Dialogs | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const today = new Date().toISOString().slice(0, 10);

  const load = useCallback(() => {
    httpClient.get<DisciplinaryCase[]>('/api/discipline/cases', { params: caseFilter ? { status: caseFilter } : {} })
      .then((r) => {
        setCases(r.data);
        setSelected((prev) => (prev ? r.data.find((c) => c.id === prev.id) ?? prev : null));
      })
      .catch((e) => setError(errorMessage(e, 'Could not load cases.')));
    httpClient.get<Grievance[]>('/api/discipline/grievances', { params: grievanceFilter ? { status: grievanceFilter } : {} })
      .then((r) => setGrievances(r.data)).catch((e) => setError(errorMessage(e, 'Could not load grievances.')));
  }, [caseFilter, grievanceFilter]);

  useEffect(load, [load]);
  useEffect(() => {
    httpClient.get<StaffSummary[]>('/api/staff').then((r) => setStaff(r.data)).catch(() => {});
  }, []);

  async function run<T>(request: () => Promise<{ data: T }>, success: string): Promise<T | null> {
    setError(null);
    try {
      const res = await request();
      setInfo(success);
      load();
      return res.data;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return null;
    }
  }

  async function caseAction(c: DisciplinaryCase, path: string, body: unknown, success: string): Promise<boolean> {
    const updated = await run<DisciplinaryCase>(() => httpClient.post(`/api/discipline/cases/${c.id}/${path}`, body), success);
    if (updated) setSelected(updated);
    return !!updated;
  }

  async function submitDialog() {
    if (!dialog) return;
    let ok = false;
    if (dialog.kind === 'open') {
      const created = await run<DisciplinaryCase>(() => httpClient.post(`/api/discipline/cases/staff/${dialog.staffProfileId}`, {
        category: dialog.category, allegation: dialog.allegation, incidentDate: dialog.incidentDate, responseDueDate: dialog.responseDueDate,
      }), 'Query issued. The staff member has been notified.');
      if (created) setSelected(created);
      ok = !!created;
    } else if (dialog.kind === 'hearing') {
      ok = await caseAction(dialog.item, 'hearing', { hearingDate: dialog.hearingDate, panel: dialog.panel }, 'Hearing scheduled.');
    } else if (dialog.kind === 'decide') {
      const suspension = dialog.outcome === 'SUSPENSION';
      ok = await caseAction(dialog.item, 'decide', {
        outcome: dialog.outcome, outcomeNotes: dialog.outcomeNotes || null, hearingNotes: dialog.hearingNotes || null,
        suspensionStart: suspension ? dialog.suspensionStart : null, suspensionEnd: suspension ? dialog.suspensionEnd : null,
      }, 'Decision recorded.');
    } else if (dialog.kind === 'appeal') {
      ok = await caseAction(dialog.item, 'appeal-decision', { outcome: dialog.outcome, notes: dialog.notes || null }, 'Appeal decided.');
    } else {
      ok = !!(await run(() => httpClient.post(`/api/discipline/grievances/${dialog.item.id}/${dialog.action}`, { resolution: dialog.resolution }),
        dialog.action === 'resolve' ? 'Grievance resolved.' : 'Grievance dismissed.'));
    }
    if (ok) setDialog(null);
  }

  function dialogValid(): boolean {
    if (!dialog) return false;
    switch (dialog.kind) {
      case 'open': return !!dialog.staffProfileId && !!dialog.allegation.trim() && !!dialog.incidentDate && !!dialog.responseDueDate;
      case 'hearing': return !!dialog.hearingDate && !!dialog.panel.trim();
      case 'decide': return dialog.outcome !== 'SUSPENSION' || (!!dialog.suspensionStart && !!dialog.suspensionEnd);
      case 'appeal': return true;
      case 'grievance': return !!dialog.resolution.trim();
    }
  }

  const s = selected;

  return (
    <Box>
      <PageHeader title="Discipline & grievances" subtitle="Disciplinary cases from query to outcome, and grievances raised by staff." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Tabs value={tab} onChange={(_, v: number) => setTab(v)} sx={{ mb: 2 }}>
        <Tab label="Disciplinary cases" />
        <Tab label={`Grievances (${grievances.filter((g) => g.status === 'SUBMITTED' || g.status === 'UNDER_REVIEW').length} open)`} />
      </Tabs>

      {tab === 0 && (
        <Box>
          <Stack direction="row" spacing={2} sx={{ mb: 2 }}>
            <TextField select size="small" label="Status" value={caseFilter} onChange={(e) => setCaseFilter(e.target.value as CaseStatus | '')} sx={{ minWidth: 200 }}>
              <MenuItem value="">All</MenuItem>
              {CASE_STATUSES.map((st) => <MenuItem key={st} value={st}>{label(st)}</MenuItem>)}
            </TextField>
            <Button variant="contained" onClick={() => setDialog({ kind: 'open', staffProfileId: '', category: 'MISCONDUCT', allegation: '', incidentDate: '', responseDueDate: '' })}>
              Issue a query
            </Button>
          </Stack>

          <TableContainer component={Paper} sx={{ mb: 3 }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>#</TableCell><TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Category</TableCell>
                  <TableCell>Opened</TableCell><TableCell>Status</TableCell><TableCell>Outcome</TableCell><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {cases.map((c) => (
                  <TableRow key={c.id} hover selected={s?.id === c.id}>
                    <TableCell>{c.id}</TableCell>
                    <TableCell>{c.staffName} ({c.staffNumber})</TableCell>
                    <TableCell>{c.orgUnitName ?? '—'}</TableCell>
                    <TableCell>{label(c.category)}</TableCell>
                    <TableCell>{day(c.openedAt)}</TableCell>
                    <TableCell><Chip size="small" label={label(c.status)} color={CASE_COLOR[c.status]} /></TableCell>
                    <TableCell>{c.outcome ? label(c.outcome) : '—'}{c.appealOutcome === 'OVERTURNED' && ' (overturned)'}</TableCell>
                    <TableCell align="right"><Button size="small" onClick={() => setSelected(c)}>Open</Button></TableCell>
                  </TableRow>
                ))}
                {cases.length === 0 && <TableRow><TableCell colSpan={8}>No cases.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>

          {s && (
            <Paper variant="outlined" sx={{ p: 2 }}>
              <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                <Typography variant="h6">Case #{s.id} — {s.staffName}</Typography>
                <Chip size="small" label={label(s.status)} color={CASE_COLOR[s.status]} />
              </Stack>
              <Typography variant="body2" color="text.secondary">
                {label(s.category)} · incident {s.incidentDate} · opened {day(s.openedAt)} by {s.openedBy ?? '—'} · reply due {s.responseDueDate}
              </Typography>
              <Typography variant="body2" sx={{ mt: 1, whiteSpace: 'pre-wrap' }}><strong>Allegation:</strong> {s.allegation}</Typography>
              <Divider sx={{ my: 1.5 }} />
              <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>
                <strong>Staff reply:</strong> {s.staffResponse ?? (s.responseDueDate < today ? 'No reply by the deadline.' : 'Awaiting reply.')}
              </Typography>
              {s.hearingDate && <Typography variant="body2" sx={{ mt: 1 }}><strong>Hearing:</strong> {s.hearingDate} · panel: {s.panel}</Typography>}
              {s.hearingNotes && <Typography variant="body2" sx={{ mt: 1, whiteSpace: 'pre-wrap' }}><strong>Hearing notes (HR only):</strong> {s.hearingNotes}</Typography>}
              {s.outcome && (
                <Typography variant="body2" sx={{ mt: 1 }}>
                  <strong>Decision:</strong> {label(s.outcome)}{s.outcome === 'SUSPENSION' && ` (${s.suspensionStart} to ${s.suspensionEnd})`} by {s.decidedBy} on {day(s.decidedAt)}
                  {s.outcomeNotes && ` — ${s.outcomeNotes}`}
                </Typography>
              )}
              {s.appealText && <Typography variant="body2" sx={{ mt: 1, whiteSpace: 'pre-wrap' }}><strong>Appeal:</strong> {s.appealText}</Typography>}
              {s.appealOutcome && <Typography variant="body2" sx={{ mt: 1 }}><strong>Appeal outcome:</strong> {label(s.appealOutcome)}{s.appealNotes && ` — ${s.appealNotes}`}</Typography>}
              {s.status === 'CLOSED' && <Typography variant="body2" sx={{ mt: 1 }}><strong>Closed</strong> by {s.closedBy} on {day(s.closedAt)}</Typography>}

              <Stack direction="row" spacing={1} sx={{ mt: 2 }} flexWrap="wrap" useFlexGap>
                {READY(s, today) && (
                  <>
                    <Button size="small" variant="outlined" onClick={() => setDialog({ kind: 'hearing', item: s, hearingDate: s.hearingDate ?? '', panel: s.panel ?? '' })}>
                      {s.hearingDate ? 'Reschedule hearing' : 'Schedule hearing'}
                    </Button>
                    <Button size="small" variant="contained" onClick={() => setDialog({ kind: 'decide', item: s, outcome: 'WRITTEN_WARNING', outcomeNotes: '', hearingNotes: s.hearingNotes ?? '', suspensionStart: '', suspensionEnd: '' })}>
                      Record decision
                    </Button>
                  </>
                )}
                {s.status === 'QUERY_ISSUED' && !READY(s, today) && <Typography variant="body2" color="text.secondary">Waiting for the reply or for {s.responseDueDate} to pass.</Typography>}
                {s.status === 'APPEALED' && (
                  <Button size="small" variant="contained" onClick={() => setDialog({ kind: 'appeal', item: s, outcome: 'UPHELD', notes: '' })}>Decide appeal</Button>
                )}
                {s.status === 'DECIDED' && (
                  <Button size="small" variant="contained" disabled={!s.appealOutcome && !!s.appealDeadline && today <= s.appealDeadline}
                    onClick={async () => {
                      const dismissal = s.outcome === 'DISMISSAL' && s.appealOutcome !== 'OVERTURNED';
                      if (!dismissal || await confirm({ title: 'Close this case?', message: 'The outcome is dismissal, so closing the case starts a termination exit in Exit & Offboarding.', confirmText: 'Close case', tone: 'danger' })) {
                        caseAction(s, 'close', {}, dismissal ? 'Case closed. A termination exit has been started.' : 'Case closed.');
                      }
                    }}>
                    {!s.appealOutcome && s.appealDeadline && today <= s.appealDeadline ? `Close (after ${s.appealDeadline})` : 'Close case'}
                  </Button>
                )}
                {s.outcome === 'SUSPENSION' && s.appealOutcome !== 'OVERTURNED' && (
                  <Button size="small" onClick={() => caseAction(s, 'lift-suspension', {}, 'Suspension lifted.')}>Lift suspension</Button>
                )}
                {['QUERY_ISSUED', 'RESPONDED', 'HEARING_SCHEDULED'].includes(s.status) && (
                  <Button size="small" color="error" onClick={() => {
                    const reason = window.prompt('Withdraw this case? Reason (optional):');
                    if (reason !== null) caseAction(s, 'withdraw', { comment: reason || null }, 'Case withdrawn.');
                  }}>Withdraw case</Button>
                )}
              </Stack>
            </Paper>
          )}
        </Box>
      )}

      {tab === 1 && (
        <Box>
          <TextField select size="small" label="Status" value={grievanceFilter} onChange={(e) => setGrievanceFilter(e.target.value as GrievanceStatus | '')} sx={{ minWidth: 200, mb: 2 }}>
            <MenuItem value="">All</MenuItem>
            {GRIEVANCE_STATUSES.map((st) => <MenuItem key={st} value={st}>{label(st)}</MenuItem>)}
          </TextField>
          <TableContainer component={Paper}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Submitted</TableCell><TableCell>Staff</TableCell><TableCell>Category</TableCell><TableCell>Subject</TableCell>
                  <TableCell>Status</TableCell><TableCell>Assigned</TableCell><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {grievances.map((g) => (
                  <TableRow key={g.id} sx={{ verticalAlign: 'top' }}>
                    <TableCell>{day(g.submittedAt)}</TableCell>
                    <TableCell>{g.staffName} ({g.staffNumber}){g.confidential && <Chip size="small" label="Confidential" variant="outlined" sx={{ ml: 1 }} />}</TableCell>
                    <TableCell>{label(g.category)}</TableCell>
                    <TableCell>
                      <strong>{g.subject}</strong>
                      <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{g.description}</Typography>
                      {g.againstParty && <Typography variant="caption" display="block">Concerning: {g.againstParty}</Typography>}
                      {g.resolution && <Typography variant="caption" display="block">Response: {g.resolution}</Typography>}
                    </TableCell>
                    <TableCell><Chip size="small" label={label(g.status)} color={GRIEVANCE_COLOR[g.status]} /></TableCell>
                    <TableCell>{g.assignedTo ?? '—'}</TableCell>
                    <TableCell align="right">
                      {g.status === 'SUBMITTED' && (
                        <Button size="small" onClick={() => {
                          const who = window.prompt('Who will review this? (leave blank for yourself)');
                          if (who !== null) run(() => httpClient.post(`/api/discipline/grievances/${g.id}/review`, { assignedTo: who || null }), 'Grievance under review.');
                        }}>Review</Button>
                      )}
                      {(g.status === 'SUBMITTED' || g.status === 'UNDER_REVIEW') && (
                        <>
                          <Button size="small" onClick={() => setDialog({ kind: 'grievance', item: g, action: 'resolve', resolution: '' })}>Resolve</Button>
                          <Button size="small" color="error" onClick={() => setDialog({ kind: 'grievance', item: g, action: 'dismiss', resolution: '' })}>Dismiss</Button>
                        </>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
                {grievances.length === 0 && <TableRow><TableCell colSpan={7}>No grievances.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        </Box>
      )}

      <Dialog open={!!dialog} onClose={() => setDialog(null)} fullWidth maxWidth="sm">
        <DialogTitle>
          {dialog?.kind === 'open' && 'Issue a disciplinary query'}
          {dialog?.kind === 'hearing' && `Schedule hearing — case #${dialog.item.id}`}
          {dialog?.kind === 'decide' && `Record decision — case #${dialog.item.id}`}
          {dialog?.kind === 'appeal' && `Decide appeal — case #${dialog.item.id}`}
          {dialog?.kind === 'grievance' && `${dialog.action === 'resolve' ? 'Resolve' : 'Dismiss'} — ${dialog.item.subject}`}
        </DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {dialog?.kind === 'open' && (
              <>
                <TextField select label="Staff member" value={dialog.staffProfileId} onChange={(e) => setDialog({ ...dialog, staffProfileId: e.target.value })}>
                  {staff.map((m) => <MenuItem key={m.id} value={String(m.id)}>{m.firstName} {m.lastName} ({m.staffNumber})</MenuItem>)}
                </TextField>
                <TextField select label="Category" value={dialog.category} onChange={(e) => setDialog({ ...dialog, category: e.target.value })}>
                  {CASE_CATEGORIES.map((c) => <MenuItem key={c} value={c}>{label(c)}</MenuItem>)}
                </TextField>
                <TextField label="Allegation" multiline minRows={4} value={dialog.allegation} onChange={(e) => setDialog({ ...dialog, allegation: e.target.value })} />
                <Stack direction="row" spacing={2}>
                  <TextField fullWidth type="date" label="Incident date" value={dialog.incidentDate} onChange={(e) => setDialog({ ...dialog, incidentDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                  <TextField fullWidth type="date" label="Reply due by" value={dialog.responseDueDate} onChange={(e) => setDialog({ ...dialog, responseDueDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                </Stack>
              </>
            )}
            {dialog?.kind === 'hearing' && (
              <>
                <TextField type="date" label="Hearing date" value={dialog.hearingDate} onChange={(e) => setDialog({ ...dialog, hearingDate: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                <TextField label="Panel members" value={dialog.panel} onChange={(e) => setDialog({ ...dialog, panel: e.target.value })} />
              </>
            )}
            {dialog?.kind === 'decide' && (
              <>
                <TextField select label="Outcome" value={dialog.outcome} onChange={(e) => setDialog({ ...dialog, outcome: e.target.value })}>
                  {OUTCOMES.map((o) => <MenuItem key={o} value={o}>{label(o)}</MenuItem>)}
                </TextField>
                {dialog.outcome === 'SUSPENSION' && (
                  <Stack direction="row" spacing={2}>
                    <TextField fullWidth type="date" label="Suspension starts" value={dialog.suspensionStart} onChange={(e) => setDialog({ ...dialog, suspensionStart: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                    <TextField fullWidth type="date" label="Suspension ends" value={dialog.suspensionEnd} onChange={(e) => setDialog({ ...dialog, suspensionEnd: e.target.value })} slotProps={{ inputLabel: { shrink: true } }} />
                  </Stack>
                )}
                <TextField label="Decision notes (shared with the staff member)" multiline minRows={3} value={dialog.outcomeNotes} onChange={(e) => setDialog({ ...dialog, outcomeNotes: e.target.value })} />
                <TextField label="Hearing notes (HR only)" multiline minRows={3} value={dialog.hearingNotes} onChange={(e) => setDialog({ ...dialog, hearingNotes: e.target.value })} />
                {dialog.outcome === 'NO_CASE' && <Alert severity="info">No case to answer closes the case straight away.</Alert>}
                {dialog.outcome === 'SUSPENSION' && <Alert severity="warning">The staff member is marked as suspended until you lift the suspension or an appeal overturns it.</Alert>}
                {dialog.outcome === 'DISMISSAL' && <Alert severity="warning">When the case is closed after the appeal window, a termination exit starts in Exit & Offboarding.</Alert>}
              </>
            )}
            {dialog?.kind === 'appeal' && (
              <>
                <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{dialog.item.appealText}</Typography>
                <TextField select label="Appeal outcome" value={dialog.outcome} onChange={(e) => setDialog({ ...dialog, outcome: e.target.value })}>
                  <MenuItem value="UPHELD">Decision upheld</MenuItem>
                  <MenuItem value="OVERTURNED">Decision overturned</MenuItem>
                </TextField>
                <TextField label="Notes" multiline minRows={3} value={dialog.notes} onChange={(e) => setDialog({ ...dialog, notes: e.target.value })} />
              </>
            )}
            {dialog?.kind === 'grievance' && (
              <TextField label="Response to the staff member" multiline minRows={4} value={dialog.resolution} onChange={(e) => setDialog({ ...dialog, resolution: e.target.value })} />
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDialog(null)}>Cancel</Button>
          <Button variant="contained" disabled={!dialogValid()} onClick={submitDialog}>Save</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
