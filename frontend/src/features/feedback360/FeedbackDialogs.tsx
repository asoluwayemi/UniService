import { useEffect, useState } from 'react';
import {
  Alert,
  Autocomplete,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  IconButton,
  MenuItem,
  Rating,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { httpClient } from '../../app/httpClient';
import { FeedbackReportView } from './FeedbackReportView';
import {
  RELATIONSHIP_LABEL,
  colleagueName,
  errorMessage,
  type Colleague,
  type NomineeInput,
  type Participant,
  type RaterRelationship,
  type RatingRequest,
  type Report,
} from './types';

const RELATIONSHIPS: RaterRelationship[] = ['PEER', 'JUNIOR', 'OTHER'];

/** Picks colleagues and how each works with the subject. */
export function NomineeEditor({ value, onChange, exclude = [], colleagues }: {
  value: NomineeInput[]; onChange: (v: NomineeInput[]) => void; exclude?: number[]; colleagues: Colleague[];
}) {
  const [pick, setPick] = useState<Colleague | null>(null);
  const taken = new Set([...exclude, ...value.map((n) => n.userId)]);
  const byUser = new Map(colleagues.map((c) => [c.userId, c]));

  return (
    <Stack spacing={1}>
      {value.map((n, i) => (
        <Stack key={n.userId} direction="row" spacing={1} alignItems="center">
          <Typography sx={{ flex: 1 }}>{byUser.get(n.userId) ? colleagueName(byUser.get(n.userId)!) : `User ${n.userId}`}</Typography>
          <TextField select size="small" label="Relationship" value={n.relationship} sx={{ minWidth: 140 }}
            onChange={(e) => onChange(value.map((x, j) => (j === i ? { ...x, relationship: e.target.value as RaterRelationship } : x)))}>
            {RELATIONSHIPS.map((r) => <MenuItem key={r} value={r}>{RELATIONSHIP_LABEL[r]}</MenuItem>)}
          </TextField>
          <IconButton aria-label={`Remove ${byUser.get(n.userId) ? colleagueName(byUser.get(n.userId)!) : n.userId}`}
            onClick={() => onChange(value.filter((_, j) => j !== i))}>
            <DeleteIcon />
          </IconButton>
        </Stack>
      ))}
      <Autocomplete
        options={colleagues.filter((c) => !taken.has(c.userId))}
        getOptionLabel={(c) => `${colleagueName(c)} (${c.staffNumber})`}
        value={pick}
        onChange={(_, c) => {
          if (c) onChange([...value, { userId: c.userId, relationship: 'PEER' }]);
          setPick(null);
        }}
        renderInput={(params) => <TextField {...params} size="small" label="Add a colleague" />}
      />
    </Stack>
  );
}

/** Answers one feedback request: a 1-5 rating and an optional comment per question. */
export function AnswerDialog({ request, onClose, onDone }: { request: RatingRequest; onClose: () => void; onDone: () => void }) {
  const [scores, setScores] = useState<Record<number, number | null>>({});
  const [comments, setComments] = useState<Record<number, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const complete = request.questions.every((q) => scores[q.id]);

  async function send() {
    setBusy(true);
    try {
      await httpClient.post(`/api/feedback360/requests/${request.raterId}/answer`, {
        answers: request.questions.map((q) => ({ questionId: q.id, score: scores[q.id], comment: comments[q.id] || null })),
      });
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not send your answers.'));
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{request.self ? 'Rate yourself' : `Feedback for ${request.subjectName}`}</DialogTitle>
      <DialogContent>
        <Stack spacing={2.5} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Alert severity="info">
            {request.self
              ? 'Your self-rating is shown next to your colleagues\' feedback.'
              : `Your answers are anonymous. ${request.subjectName} and their supervisor only see averages and comments once at least 3 people have answered, and nobody sees who said what.`}
          </Alert>
          {request.questions.map((q) => (
            <Stack key={q.id} spacing={0.5}>
              <Typography>{q.text}</Typography>
              <Rating name={`q-${q.id}`} value={scores[q.id] ?? null} onChange={(_, v) => setScores((s) => ({ ...s, [q.id]: v }))} />
              <TextField size="small" label="Comment (optional)" value={comments[q.id] ?? ''}
                onChange={(e) => setComments((c) => ({ ...c, [q.id]: e.target.value }))} />
            </Stack>
          ))}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!complete || busy} onClick={send}>Send answers</Button>
      </DialogActions>
    </Dialog>
  );
}

/** Loads and shows one participant's report. */
export function ReportDialog({ url, title, onClose }: { url: string; title: string; onClose: () => void }) {
  const [report, setReport] = useState<Report | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<Report>(url).then((r) => setReport(r.data)).catch((e) => setError(errorMessage(e, 'Could not load the report.')));
  }, [url]);

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{title}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error">{error}</Alert>}
        {report && <FeedbackReportView report={report} />}
      </DialogContent>
      <DialogActions><Button onClick={onClose}>Close</Button></DialogActions>
    </Dialog>
  );
}

/** Attaches a participant's report to their appraisal for a chosen year. */
export function AttachDialog({ participant, onClose, onDone }: { participant: Participant; onClose: () => void; onDone: (p: Participant) => void }) {
  const [years, setYears] = useState<number[]>([]);
  const [year, setYear] = useState<number | ''>('');
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<{ year: number }[]>('/api/appraisal-cycles')
      .then((r) => {
        const ys = r.data.map((c) => c.year);
        setYears(ys);
        if (ys.length > 0) setYear(ys[0]!);
      })
      .catch(() => setError('Could not load the appraisal years.'));
  }, []);

  async function attach() {
    try {
      const r = await httpClient.post<Participant>(`/api/feedback360/participants/${participant.id}/attach`, { year });
      onDone(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not attach the report.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Attach to appraisal</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <TextField select fullWidth label="Appraisal year" value={year} onChange={(e) => setYear(Number(e.target.value))} sx={{ mt: 1 }}>
          {years.map((y) => <MenuItem key={y} value={y}>{y}</MenuItem>)}
        </TextField>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={year === ''} onClick={attach}>Attach</Button>
      </DialogActions>
    </Dialog>
  );
}
