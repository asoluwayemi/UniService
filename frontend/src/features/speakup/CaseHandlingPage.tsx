import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardActionArea, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle,
  MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { MessageThread } from './MessageThread';
import {
  CATEGORY, KIND, NEXT, STATUS, errorMessage, formatDate,
  type CaseSummary, type HandlerQueue, type HandlerView, type PersonView, type SpeakUpStatus,
} from './types';

export const HANDLE = 'SPEAKUP_HANDLE';

export function RequireSpeakUpHandler({ children }: { children: ReactNode }) {
  const { hasPermission } = useAuth();
  if (!hasPermission(HANDLE)) return <Navigate to="/dashboard" replace />;
  return <>{children}</>;
}

/**
 * Grievance officers' workspace. New cases show only their reference and category until someone takes them; only the
 * assigned handler can open a case, and every opening is written to the audit log.
 */
export function CaseHandlingPage() {
  const [queue, setQueue] = useState<HandlerQueue | null>(null);
  const [selected, setSelected] = useState<HandlerView | null>(null);
  const [assigning, setAssigning] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<HandlerQueue>('/api/speak-up/cases')
      .then((r) => setQueue(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load cases.')));
  }, []);
  useEffect(load, [load]);

  async function open(id: number) {
    setError(null);
    try {
      const r = await httpClient.get<HandlerView>(`/api/speak-up/cases/${id}`);
      setSelected(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not open the case.'));
    }
  }

  /** Runs a case action and shows the updated case. */
  async function act(path: string, body: unknown, done?: string): Promise<boolean> {
    if (!selected) return false;
    setError(null);
    try {
      const r = await httpClient.post<HandlerView>(`/api/speak-up/cases/${selected.id}/${path}`, body);
      setSelected(r.data);
      if (done) setNotice(done);
      load();
      return true;
    } catch (e) {
      setError(errorMessage(e, 'Could not save.'));
      return false;
    }
  }

  return (
    <Box>
      <PageHeader
        title="Grievance & whistleblowing cases"
        subtitle="Confidential. Opening a case is recorded in the audit log. You are never given a case that names you."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {selected ? (
        <CaseDetail
          c={selected}
          onBack={() => setSelected(null)}
          onAct={act}
          onPassOn={() => setAssigning(selected.id)}
        />
      ) : queue === null ? <LoadingState /> : (
        <Stack spacing={3}>
          <Section title="Your cases" empty="No cases are assigned to you.">
            {queue.mine.map((c) => <SummaryCard key={c.id} c={c} onClick={() => open(c.id)} />)}
          </Section>
          <Section title="New cases to assign" empty="No new cases.">
            {queue.unassigned.map((c) => (
              <SummaryCard key={c.id} c={c} action={<Button size="small" onClick={() => setAssigning(c.id)}>Assign</Button>} />
            ))}
          </Section>
        </Stack>
      )}
      <AssignDialog
        caseId={assigning}
        onClose={() => setAssigning(null)}
        onAssigned={(view) => {
          setAssigning(null);
          setNotice('Case assigned.');
          setSelected(view);
          load();
        }}
      />
    </Box>
  );
}

function Section({ title, empty, children }: { title: string; empty: string; children: ReactNode[] }) {
  return (
    <Box>
      <Typography variant="h6" component="h2" sx={{ mb: 1 }}>{title}</Typography>
      {children.length === 0 ? <EmptyState bare title={empty} /> : <Stack spacing={1}>{children}</Stack>}
    </Box>
  );
}

function SummaryCard({ c, onClick, action }: { c: CaseSummary; onClick?: () => void; action?: ReactNode }) {
  const body = (
    <CardContent sx={{ py: 1.5 }}>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
        <Box sx={{ flex: 1 }}>
          <Typography fontWeight={600}>{c.subject ?? c.reference}</Typography>
          <Typography variant="body2" color="text.secondary">
            {c.reference} · {KIND[c.kind]}{c.anonymous ? ' (anonymous)' : ''} · {CATEGORY[c.category]} · {formatDate(c.submittedAt)}
          </Typography>
        </Box>
        {c.awaitingHandler && c.subject && <Chip size="small" color="warning" label="Waiting for you" />}
        <Chip size="small" color={STATUS[c.status].color} label={STATUS[c.status].label} />
        {action}
      </Stack>
    </CardContent>
  );
  return <Card variant="outlined">{onClick ? <CardActionArea onClick={onClick}>{body}</CardActionArea> : body}</Card>;
}

function CaseDetail({ c, onBack, onAct, onPassOn }: {
  c: HandlerView;
  onBack: () => void;
  onAct: (path: string, body: unknown, done?: string) => Promise<boolean>;
  onPassOn: () => void;
}) {
  const [note, setNote] = useState('');
  const [closing, setClosing] = useState<SpeakUpStatus | null>(null);
  const closed = c.status === 'RESOLVED' || c.status === 'DISMISSED';

  return (
    <Stack spacing={2}>
      <Box><Button onClick={onBack}>← All cases</Button></Box>
      <Card>
        <CardContent>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }} sx={{ mb: 1 }}>
            <Typography variant="h6" component="h2" sx={{ flex: 1 }}>{c.subject}</Typography>
            <Chip size="small" label={KIND[c.kind]} />
            <Chip size="small" color={STATUS[c.status].color} label={STATUS[c.status].label} />
          </Stack>
          <Typography variant="body2" color="text.secondary">
            {c.reference} · {CATEGORY[c.category]} · received {formatDate(c.submittedAt)} ·{' '}
            {c.anonymous ? 'Anonymous reporter' : `Raised by ${c.reporterName}`}
          </Typography>
          <Typography sx={{ whiteSpace: 'pre-wrap', my: 2 }}>{c.description}</Typography>
          {c.namedPeople.length > 0 && (
            <Typography variant="body2">Named: {c.namedPeople.map((p) => p.name).join(', ')}</Typography>
          )}
          {c.otherPeople && <Typography variant="body2">Others involved: {c.otherPeople}</Typography>}
          {c.outcome && <Alert severity="info" sx={{ mt: 2 }}><strong>Outcome:</strong> {c.outcome}</Alert>}
          {!closed && (
            <Stack direction="row" spacing={1} sx={{ mt: 2 }} flexWrap="wrap" useFlexGap>
              {NEXT[c.status].map((s) => (
                <Button key={s} variant={s === 'DISMISSED' ? 'outlined' : 'contained'} color={s === 'DISMISSED' ? 'error' : 'primary'}
                  onClick={() => (s === 'RESOLVED' || s === 'DISMISSED')
                    ? setClosing(s)
                    : onAct('status', { status: s }, `Case is now ${STATUS[s].label.toLowerCase()}.`)}>
                  {s === 'UNDER_REVIEW' ? 'Start review' : s === 'INVESTIGATING' ? 'Start investigation' : s === 'RESOLVED' ? 'Resolve' : 'Dismiss'}
                </Button>
              ))}
              <Button onClick={onPassOn}>Pass to another officer</Button>
            </Stack>
          )}
        </CardContent>
      </Card>
      <Card>
        <CardContent>
          <Typography variant="h6" component="h2" sx={{ mb: 1 }}>Messages with the reporter</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            The reporter sees your messages as from "Case handler", without your name.
          </Typography>
          <MessageThread messages={c.messages} disabled={closed} onSend={(body) => onAct('messages', { body }, 'Message sent.')} />
        </CardContent>
      </Card>
      <Card>
        <CardContent>
          <Typography variant="h6" component="h2" sx={{ mb: 1 }}>Internal notes</Typography>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>Never shown to the reporter.</Typography>
          <Stack spacing={1}>
            {c.notes.map((n) => (
              <Box key={n.id} sx={{ p: 1.5, border: 1, borderColor: 'divider', borderRadius: 1 }}>
                <Typography variant="caption" color="text.secondary">{n.author} · {formatDate(n.writtenAt)}</Typography>
                <Typography sx={{ whiteSpace: 'pre-wrap' }}>{n.body}</Typography>
              </Box>
            ))}
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
              <TextField label="Add a note" value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2}
                fullWidth inputProps={{ maxLength: 4000 }} />
              <Button variant="outlined" disabled={!note.trim()}
                onClick={async () => { if (await onAct('notes', { body: note.trim() })) setNote(''); }}>
                Save note
              </Button>
            </Stack>
          </Stack>
        </CardContent>
      </Card>
      <CloseDialog
        status={closing}
        onClose={() => setClosing(null)}
        onConfirm={async (outcome) => {
          if (closing && await onAct('status', { status: closing, outcome }, `Case ${STATUS[closing].label.toLowerCase()}.`)) setClosing(null);
        }}
      />
    </Stack>
  );
}

function CloseDialog({ status, onClose, onConfirm }: {
  status: SpeakUpStatus | null; onClose: () => void; onConfirm: (outcome: string) => void;
}) {
  const [outcome, setOutcome] = useState('');
  useEffect(() => { if (status) setOutcome(''); }, [status]);
  return (
    <Dialog open={status !== null} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{status === 'DISMISSED' ? 'Dismiss the case' : 'Resolve the case'}</DialogTitle>
      <DialogContent>
        <TextField label="Outcome" value={outcome} onChange={(e) => setOutcome(e.target.value)} multiline minRows={4}
          fullWidth sx={{ mt: 1 }} inputProps={{ maxLength: 4000 }} helperText="The reporter will see this." />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!outcome.trim()} onClick={() => onConfirm(outcome.trim())}>
          {status === 'DISMISSED' ? 'Dismiss' : 'Resolve'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

function AssignDialog({ caseId, onClose, onAssigned }: {
  caseId: number | null; onClose: () => void; onAssigned: (view: HandlerView | null) => void;
}) {
  const [options, setOptions] = useState<PersonView[] | null>(null);
  const [handler, setHandler] = useState<number | ''>('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (caseId === null) return;
    setOptions(null);
    setHandler('');
    setError(null);
    httpClient.get<PersonView[]>(`/api/speak-up/cases/${caseId}/handler-options`)
      .then((r) => setOptions(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load grievance officers.')));
  }, [caseId]);

  async function assign() {
    try {
      const r = await httpClient.post<HandlerView | ''>(`/api/speak-up/cases/${caseId}/assign`, { handlerUserId: handler });
      onAssigned(r.data || null);
    } catch (e) {
      setError(errorMessage(e, 'Could not assign the case.'));
    }
  }

  return (
    <Dialog open={caseId !== null} onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Assign a handler</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          People named in the case and the person who raised it are left out.
        </Typography>
        <TextField select fullWidth label="Grievance officer" value={handler}
          onChange={(e) => setHandler(Number(e.target.value))} disabled={!options}>
          {(options ?? []).map((o) => <MenuItem key={o.userId} value={o.userId}>{o.name}</MenuItem>)}
        </TextField>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={handler === ''} onClick={assign}>Assign</Button>
      </DialogActions>
    </Dialog>
  );
}
