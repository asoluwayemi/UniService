import { EmptyState } from '../../components/PageStates';
import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle,
  FormControlLabel, MenuItem, Stack, Tab, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import {
  CASE_COLOR, GRIEVANCE_CATEGORIES, GRIEVANCE_COLOR, day, errorMessage, label, type DisciplinaryCase, type Grievance,
} from './types';

const EMPTY_GRIEVANCE = { category: 'WORKLOAD', subject: '', description: '', againstParty: '', confidential: false };

export function MyCasesPage() {
  const confirm = useConfirm();
  const [tab, setTab] = useState(0);
  const [cases, setCases] = useState<DisciplinaryCase[]>([]);
  const [grievances, setGrievances] = useState<Grievance[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [statement, setStatement] = useState<{ item: DisciplinaryCase; kind: 'respond' | 'appeal'; text: string } | null>(null);
  const [grievanceForm, setGrievanceForm] = useState<typeof EMPTY_GRIEVANCE | null>(null);

  const load = useCallback(() => {
    httpClient.get<DisciplinaryCase[]>('/api/discipline/cases/mine').then((r) => setCases(r.data))
      .catch(() => setError('Could not load your cases.'));
    httpClient.get<Grievance[]>('/api/discipline/grievances/mine').then((r) => setGrievances(r.data))
      .catch(() => setError('Could not load your grievances.'));
  }, []);

  useEffect(load, [load]);

  async function run(request: () => Promise<unknown>, success: string): Promise<boolean> {
    setError(null);
    try {
      await request();
      setInfo(success);
      load();
      return true;
    } catch (e) {
      setError(errorMessage(e, 'Something went wrong.'));
      return false;
    }
  }

  async function submitStatement() {
    if (!statement) return;
    const ok = await run(() => httpClient.post(`/api/discipline/cases/mine/${statement.item.id}/${statement.kind}`, { text: statement.text }),
      statement.kind === 'respond' ? 'Your reply has been sent to HR.' : 'Your appeal has been sent to HR.');
    if (ok) setStatement(null);
  }

  async function submitGrievance() {
    if (!grievanceForm) return;
    const ok = await run(() => httpClient.post('/api/discipline/grievances/mine', {
      ...grievanceForm, againstParty: grievanceForm.againstParty || null,
    }), 'Your grievance has been submitted.');
    if (ok) setGrievanceForm(null);
  }

  return (
    <Box>
      <PageHeader title="Conduct & grievances" subtitle="Queries issued to you, cases you are part of and grievances you have raised." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Tabs value={tab} onChange={(_, v: number) => setTab(v)} sx={{ mb: 2 }}>
        <Tab label={`My grievances (${grievances.length})`} />
        <Tab label={`Disciplinary matters (${cases.length})`} />
      </Tabs>

      {tab === 0 && (
        <Box>
          <Button variant="outlined" sx={{ mb: 2 }} onClick={() => setGrievanceForm({ ...EMPTY_GRIEVANCE })}>Raise a grievance</Button>
          <Stack spacing={2}>
            {grievances.map((g) => (
              <Card key={g.id} variant="outlined">
                <CardContent>
                  <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                    <Typography variant="subtitle1" sx={{ fontWeight: 600 }}>{g.subject}</Typography>
                    <Chip size="small" label={label(g.category)} />
                    <Chip size="small" label={label(g.status)} color={GRIEVANCE_COLOR[g.status]} />
                    {g.confidential && <Chip size="small" label="Confidential" variant="outlined" />}
                  </Stack>
                  <Typography variant="body2" color="text.secondary">Submitted {day(g.submittedAt)}{g.againstParty ? ` · concerning ${g.againstParty}` : ''}</Typography>
                  <Typography variant="body2" sx={{ mt: 1, whiteSpace: 'pre-wrap' }}>{g.description}</Typography>
                  {g.resolution && <Alert severity={g.status === 'RESOLVED' ? 'success' : 'info'} sx={{ mt: 1 }}>HR response: {g.resolution}</Alert>}
                  {(g.status === 'SUBMITTED' || g.status === 'UNDER_REVIEW') && (
                    <Button size="small" sx={{ mt: 1 }} onClick={async () => {
                      if (await confirm({ title: 'Withdraw this grievance?', message: 'HR will stop looking into it. You can raise a new one later.', confirmText: 'Withdraw', tone: 'danger' })) run(() => httpClient.post(`/api/discipline/grievances/mine/${g.id}/withdraw`), 'Grievance withdrawn.');
                    }}>Withdraw</Button>
                  )}
                </CardContent>
              </Card>
            ))}
            {grievances.length === 0 && <EmptyState title="You have not raised any grievances." />}
          </Stack>
        </Box>
      )}

      {tab === 1 && (
        <Stack spacing={2}>
          {cases.map((c) => (
            <Card key={c.id} variant="outlined">
              <CardContent>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                  <Typography variant="subtitle1" sx={{ fontWeight: 600 }}>Case #{c.id} — {label(c.category)}</Typography>
                  <Chip size="small" label={label(c.status)} color={CASE_COLOR[c.status]} />
                </Stack>
                <Typography variant="body2" color="text.secondary">Incident {c.incidentDate} · query issued {day(c.openedAt)}</Typography>
                <Typography variant="body2" sx={{ mt: 1, whiteSpace: 'pre-wrap' }}>{c.allegation}</Typography>
                {c.staffResponse && <Typography variant="body2" sx={{ mt: 1 }}><strong>Your reply:</strong> {c.staffResponse}</Typography>}
                {c.hearingDate && <Typography variant="body2" sx={{ mt: 1 }}><strong>Hearing:</strong> {c.hearingDate} · {c.panel}</Typography>}
                {c.outcome && (
                  <Alert severity={c.outcome === 'NO_CASE' ? 'success' : 'warning'} sx={{ mt: 1 }}>
                    Decision: {label(c.outcome)}
                    {c.outcome === 'SUSPENSION' && ` from ${c.suspensionStart} to ${c.suspensionEnd}`}
                    {c.outcomeNotes && ` — ${c.outcomeNotes}`}
                    {c.appealOutcome && ` · Appeal ${c.appealOutcome === 'OVERTURNED' ? 'successful, decision overturned' : 'not successful'}`}
                    {c.appealNotes && ` (${c.appealNotes})`}
                  </Alert>
                )}
                {c.status === 'QUERY_ISSUED' && (
                  <Box sx={{ mt: 1 }}>
                    <Typography variant="body2" color="warning.main">Please reply in writing by {c.responseDueDate}.</Typography>
                    <Button size="small" variant="contained" sx={{ mt: 1 }} onClick={() => setStatement({ item: c, kind: 'respond', text: '' })}>Reply to query</Button>
                  </Box>
                )}
                {c.status === 'APPEALED' && <Typography variant="body2" sx={{ mt: 1 }}>Your appeal is being considered.</Typography>}
                {c.canAppeal && (
                  <Button size="small" sx={{ mt: 1 }} onClick={() => setStatement({ item: c, kind: 'appeal', text: '' })}>
                    Appeal (until {c.appealDeadline})
                  </Button>
                )}
              </CardContent>
            </Card>
          ))}
          {cases.length === 0 && <EmptyState title="You have no disciplinary matters." />}
        </Stack>
      )}

      <Dialog open={!!statement} onClose={() => setStatement(null)} fullWidth maxWidth="sm">
        <DialogTitle>{statement?.kind === 'respond' ? 'Reply to query' : 'Appeal the decision'} — case #{statement?.item.id}</DialogTitle>
        <DialogContent>
          <TextField fullWidth multiline minRows={6} sx={{ mt: 1 }} value={statement?.text ?? ''}
            label={statement?.kind === 'respond' ? 'Your written reply' : 'Grounds for your appeal'}
            onChange={(e) => statement && setStatement({ ...statement, text: e.target.value })} />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setStatement(null)}>Cancel</Button>
          <Button variant="contained" disabled={!statement?.text.trim()} onClick={submitStatement}>Send</Button>
        </DialogActions>
      </Dialog>

      <Dialog open={!!grievanceForm} onClose={() => setGrievanceForm(null)} fullWidth maxWidth="sm">
        <DialogTitle>Raise a grievance</DialogTitle>
        <DialogContent>
          {grievanceForm && (
            <Stack spacing={2} sx={{ mt: 1 }}>
              <TextField select label="Category" value={grievanceForm.category} onChange={(e) => setGrievanceForm({ ...grievanceForm, category: e.target.value })}>
                {GRIEVANCE_CATEGORIES.map((c) => <MenuItem key={c} value={c}>{label(c)}</MenuItem>)}
              </TextField>
              <TextField label="Subject" value={grievanceForm.subject} onChange={(e) => setGrievanceForm({ ...grievanceForm, subject: e.target.value })} />
              <TextField label="What happened?" multiline minRows={5} value={grievanceForm.description} onChange={(e) => setGrievanceForm({ ...grievanceForm, description: e.target.value })} />
              <TextField label="Person or unit concerned (optional)" value={grievanceForm.againstParty} onChange={(e) => setGrievanceForm({ ...grievanceForm, againstParty: e.target.value })} />
              <FormControlLabel control={<Checkbox checked={grievanceForm.confidential} onChange={(e) => setGrievanceForm({ ...grievanceForm, confidential: e.target.checked })} />}
                label="Confidential: HR alerts will not name me" />
            </Stack>
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setGrievanceForm(null)}>Cancel</Button>
          <Button variant="contained" disabled={!grievanceForm?.subject.trim() || !grievanceForm?.description.trim()} onClick={submitGrievance}>Submit</Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
