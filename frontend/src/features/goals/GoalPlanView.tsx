import { useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  LinearProgress,
  Rating,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { downloadEvidence, errorMessage, formatDate, type Goal, type GoalPlan } from './types';

interface Props {
  plan: GoalPlan;
  /** Shown inside the appraisal form: no buttons. */
  readOnly?: boolean;
  onChange?: (plan: GoalPlan) => void;
}

/** An agreed (or submitted) goal plan: each goal with its progress and history, the mid-year check-in and the score. */
export function GoalPlanView({ plan, readOnly = false, onChange }: Props) {
  const [progressFor, setProgressFor] = useState<Goal | null>(null);
  const [commentFor, setCommentFor] = useState<Goal | null>(null);
  const [error, setError] = useState<string | null>(null);
  const agreed = plan.status === 'AGREED';
  const canAct = !readOnly && agreed;

  return (
    <Stack spacing={2}>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {plan.goals.map((g, i) => (
        <Card key={g.id} variant="outlined">
          <CardContent>
            <Stack direction={{ xs: 'column', sm: 'row' }} justifyContent="space-between" spacing={1}>
              <Box>
                <Typography variant="subtitle1" fontWeight={600}>{i + 1}. {g.title}</Typography>
                {g.description && <Typography variant="body2" color="text.secondary">{g.description}</Typography>}
                <Typography variant="body2" sx={{ mt: 0.5 }}>Measure of success: {g.measure}</Typography>
              </Box>
              <Stack direction="row" spacing={1} alignItems="flex-start" flexShrink={0}>
                <Chip size="small" label={`${g.weight}%`} />
                <Chip size="small" variant="outlined" label={`Due ${formatDate(g.dueDate)}`} />
              </Stack>
            </Stack>
            <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 1.5 }}>
              <LinearProgress variant="determinate" value={g.progressPercent} sx={{ flex: 1, height: 8, borderRadius: 4 }}
                aria-label={`Progress on ${g.title}`} />
              <Typography variant="body2" sx={{ minWidth: 40 }}>{g.progressPercent}%</Typography>
            </Stack>
            {g.supervisorRating !== null && (
              <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 1 }}>
                <Typography variant="body2" color="text.secondary">Supervisor's rating</Typography>
                <Rating value={g.supervisorRating} readOnly size="small" />
              </Stack>
            )}
            {g.updates.length > 0 && (
              <Stack spacing={0.5} sx={{ mt: 1.5 }}>
                {g.updates.map((u) => (
                  <Typography key={u.id} variant="body2" color={u.bySupervisor ? 'primary' : 'text.primary'}>
                    <strong>{u.bySupervisor ? `${u.authorName} (supervisor)` : u.authorName}</strong>
                    {' · '}{formatDate(u.createdAt)}{u.percent !== null ? ` · ${u.percent}%` : ''}: {u.note}
                    {u.document && (
                      <>
                        {' '}
                        <Button size="small" sx={{ p: 0, minWidth: 0, textTransform: "none" }} onClick={() => downloadEvidence(plan.id, u)}>{u.document.fileName}</Button>
                      </>
                    )}
                  </Typography>
                ))}
              </Stack>
            )}
            {canAct && (
              <Stack direction="row" spacing={1} sx={{ mt: 1.5 }}>
                {plan.viewerIsOwner && <Button size="small" variant="outlined" onClick={() => setProgressFor(g)}>Record progress</Button>}
                {plan.viewerIsSupervisor && <Button size="small" variant="outlined" onClick={() => setCommentFor(g)}>Comment</Button>}
              </Stack>
            )}
          </CardContent>
        </Card>
      ))}

      {agreed && <MidYear plan={plan} readOnly={readOnly} onChange={onChange} onError={setError} />}
      {agreed && plan.viewerIsSupervisor && !readOnly && <ScorePanel plan={plan} onChange={onChange} onError={setError} />}
      {plan.finalScore !== null && (readOnly || !plan.viewerIsSupervisor) && (
        <Typography>Goal score: <strong>{Number(plan.finalScore).toFixed(2)}</strong> out of 5</Typography>
      )}

      {progressFor && (
        <ProgressDialog plan={plan} goal={progressFor} onClose={() => setProgressFor(null)}
          onDone={(p) => { setProgressFor(null); onChange?.(p); }} />
      )}
      {commentFor && (
        <NoteDialog title={`Comment on "${commentFor.title}"`} label="Comment" url={`/api/goals/${plan.id}/goals/${commentFor.id}/comment`}
          onClose={() => setCommentFor(null)} onDone={(p) => { setCommentFor(null); onChange?.(p); }} />
      )}
    </Stack>
  );
}

function MidYear({ plan, readOnly, onChange, onError }: { plan: GoalPlan; readOnly: boolean; onChange?: (p: GoalPlan) => void; onError: (m: string) => void }) {
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const mineMissing = !readOnly && ((plan.viewerIsOwner && !plan.midYearStaffNote) || (plan.viewerIsSupervisor && !plan.midYearSupervisorNote));

  async function save() {
    setBusy(true);
    try {
      const r = await httpClient.post<GoalPlan>(`/api/goals/${plan.id}/mid-year`, { note });
      setNote('');
      onChange?.(r.data);
    } catch (e) {
      onError(errorMessage(e, 'Could not save the check-in.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card variant="outlined">
      <CardContent>
        <Typography variant="subtitle1" fontWeight={600} gutterBottom>Mid-year check-in</Typography>
        <Typography variant="body2">
          <strong>Staff member:</strong> {plan.midYearStaffNote ?? 'Not recorded yet'}
          {plan.midYearStaffAt && ` (${formatDate(plan.midYearStaffAt)})`}
        </Typography>
        <Typography variant="body2">
          <strong>Supervisor:</strong> {plan.midYearSupervisorNote ?? 'Not recorded yet'}
          {plan.midYearSupervisorAt && ` (${formatDate(plan.midYearSupervisorAt)})`}
        </Typography>
        {mineMissing && (
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} sx={{ mt: 1.5 }}>
            <TextField size="small" fullWidth label="Your check-in note" value={note} onChange={(e) => setNote(e.target.value)} />
            <Button variant="contained" disabled={busy || !note.trim()} onClick={save}>Record check-in</Button>
          </Stack>
        )}
      </CardContent>
    </Card>
  );
}

function ScorePanel({ plan, onChange, onError }: { plan: GoalPlan; onChange?: (p: GoalPlan) => void; onError: (m: string) => void }) {
  const [ratings, setRatings] = useState<Record<number, number | null>>(
    Object.fromEntries(plan.goals.map((g) => [g.id, g.supervisorRating])),
  );
  const [busy, setBusy] = useState(false);
  const complete = plan.goals.every((g) => ratings[g.id]);

  async function run(fn: () => Promise<GoalPlan>, fallback: string) {
    setBusy(true);
    try {
      onChange?.(await fn());
    } catch (e) {
      onError(errorMessage(e, fallback));
    } finally {
      setBusy(false);
    }
  }

  const score = () => run(async () => (await httpClient.post<GoalPlan>(`/api/goals/${plan.id}/score`, {
    ratings: plan.goals.map((g) => ({ goalId: g.id, rating: ratings[g.id] })),
  })).data, 'Could not save the ratings.');
  const carry = () => run(async () => (await httpClient.post<GoalPlan>(`/api/goals/${plan.id}/carry-to-appraisal`)).data,
    'Could not carry the score into the appraisal.');

  return (
    <Card variant="outlined">
      <CardContent>
        <Typography variant="subtitle1" fontWeight={600} gutterBottom>Year-end rating</Typography>
        <Stack spacing={1}>
          {plan.goals.map((g) => (
            <Stack key={g.id} direction="row" justifyContent="space-between" alignItems="center">
              <Typography variant="body2">{g.title} ({g.weight}%)</Typography>
              <Rating name={`rating-${g.id}`} value={ratings[g.id] ?? null}
                onChange={(_, v) => setRatings((r) => ({ ...r, [g.id]: v }))} />
            </Stack>
          ))}
        </Stack>
        {plan.finalScore !== null && (
          <Typography sx={{ mt: 1 }}>
            Goal score: <strong>{Number(plan.finalScore).toFixed(2)}</strong> out of 5
            {plan.carriedToAppraisalAt && ` · carried into the appraisal on ${formatDate(plan.carriedToAppraisalAt)}`}
          </Typography>
        )}
        <Stack direction="row" spacing={1} sx={{ mt: 1.5 }}>
          <Button variant="contained" disabled={busy || !complete} onClick={score}>Save ratings</Button>
          <Button variant="outlined" disabled={busy || plan.finalScore === null} onClick={carry}>Carry into appraisal</Button>
        </Stack>
      </CardContent>
    </Card>
  );
}

function ProgressDialog({ plan, goal, onClose, onDone }: { plan: GoalPlan; goal: Goal; onClose: () => void; onDone: (p: GoalPlan) => void }) {
  const [percent, setPercent] = useState(String(goal.progressPercent));
  const [note, setNote] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const pct = Number(percent);
  const valid = note.trim() !== '' && percent !== '' && pct >= 0 && pct <= 100;

  async function save() {
    setBusy(true);
    try {
      const form = new FormData();
      form.append('percent', String(pct));
      form.append('note', note);
      if (file) form.append('file', file);
      const r = await httpClient.post<GoalPlan>(`/api/goals/mine/${plan.id}/goals/${goal.id}/progress`, form);
      onDone(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the progress.'));
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Progress on "{goal.title}"</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Percent complete" type="number" value={percent} onChange={(e) => setPercent(e.target.value)}
            slotProps={{ htmlInput: { min: 0, max: 100 } }} />
          <TextField label="What has been done" value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={2} />
          <Button component="label" variant="outlined" sx={{ alignSelf: 'flex-start' }}>
            {file ? file.name : 'Attach evidence (optional)'}
            <input hidden type="file" aria-label="Evidence" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          </Button>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!valid || busy} onClick={save}>Save progress</Button>
      </DialogActions>
    </Dialog>
  );
}

export function NoteDialog({ title, label, url, body, onClose, onDone }: {
  title: string; label: string; url: string; body?: (note: string) => unknown; onClose: () => void; onDone: (p: GoalPlan) => void;
}) {
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function save() {
    setBusy(true);
    try {
      const r = await httpClient.post<GoalPlan>(url, body ? body(note) : { note });
      onDone(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save.'));
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <TextField label={label} value={note} onChange={(e) => setNote(e.target.value)} multiline minRows={3} fullWidth sx={{ mt: 1 }} />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!note.trim() || busy} onClick={save}>Send</Button>
      </DialogActions>
    </Dialog>
  );
}
