import { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  List,
  ListItem,
  ListItemText,
  Stack,
  Typography,
} from '@mui/material';
import ReviewsIcon from '@mui/icons-material/ReviewsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { AnswerDialog, AttachDialog, NomineeEditor, ReportDialog } from './FeedbackDialogs';
import {
  MAX_NOMINEES,
  MIN_NOMINEES,
  RELATIONSHIP_LABEL,
  STATUS_LABEL,
  errorMessage,
  formatDate,
  type Colleague,
  type NomineeInput,
  type Participant,
  type RatingRequest,
} from './types';

/** Feedback requests to answer, and the signed-in person's own 360 rounds: nominating raters and reading reports. */
export function MyFeedbackPage() {
  const [requests, setRequests] = useState<RatingRequest[] | null>(null);
  const [mine, setMine] = useState<Participant[] | null>(null);
  const [colleagues, setColleagues] = useState<Colleague[]>([]);
  const [answering, setAnswering] = useState<RatingRequest | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<RatingRequest[]>('/api/feedback360/requests').then((r) => setRequests(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your feedback requests.')));
    httpClient.get<Participant[]>('/api/feedback360/mine').then((r) => setMine(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your 360 feedback.')));
  }, []);

  useEffect(() => {
    load();
    httpClient.get<Colleague[]>('/api/staff/colleagues').then((r) => setColleagues(r.data)).catch(() => undefined);
  }, [load]);

  const replace = (p: Participant) => setMine((ps) => (ps ?? []).map((x) => (x.id === p.id ? p : x)));

  return (
    <Box>
      <PageHeader title="360 feedback" subtitle="Give anonymous feedback to colleagues, and see what colleagues say about your work" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {(requests === null || mine === null) && !error && <LoadingState />}

      {requests && requests.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <CardContent>
            <Typography variant="h6" gutterBottom>Waiting for your answers</Typography>
            <List dense disablePadding>
              {requests.map((r) => (
                <ListItem key={r.raterId} disableGutters secondaryAction={
                  <Button variant="contained" size="small" onClick={() => setAnswering(r)}>{r.self ? 'Rate yourself' : 'Answer'}</Button>
                }>
                  <ListItemText
                    primary={r.self ? `Your self-rating · ${r.roundTitle}` : `${r.subjectName} (${RELATIONSHIP_LABEL[r.relationship].toLowerCase()})`}
                    secondary={`${r.roundTitle} · closes ${formatDate(r.closesOn)}`} />
                </ListItem>
              ))}
            </List>
          </CardContent>
        </Card>
      )}

      {mine && mine.length === 0 && requests && requests.length === 0 && (
        <EmptyState icon={<ReviewsIcon />} title="Nothing here yet" description="When HR includes you in a 360 feedback round, or a colleague asks for your feedback, it appears here." />
      )}
      <Stack spacing={2}>
        {mine?.map((p) => (
          <MyRound key={p.id} participant={p} colleagues={colleagues} onChange={replace} onNotice={setNotice} onError={setError} />
        ))}
      </Stack>

      {answering && (
        <AnswerDialog request={answering} onClose={() => setAnswering(null)}
          onDone={() => { setAnswering(null); setNotice('Thank you, your answers have been sent.'); load(); }} />
      )}
    </Box>
  );
}

function MyRound({ participant: p, colleagues, onChange, onNotice, onError }: {
  participant: Participant; colleagues: Colleague[]; onChange: (p: Participant) => void;
  onNotice: (m: string) => void; onError: (m: string) => void;
}) {
  const [nominees, setNominees] = useState<NomineeInput[]>(p.raters.map((r) => ({ userId: r.userId, relationship: r.relationship })));
  const [busy, setBusy] = useState(false);
  const [reportOpen, setReportOpen] = useState(false);
  const [attaching, setAttaching] = useState(false);
  const editable = p.status === 'NOMINATING' && p.roundStatus === 'OPEN';
  const countOk = nominees.length >= MIN_NOMINEES && nominees.length <= MAX_NOMINEES;

  async function save(submit: boolean) {
    setBusy(true);
    try {
      let r = await httpClient.put<Participant>(`/api/feedback360/mine/${p.id}/nominations`, { raters: nominees });
      if (submit) r = await httpClient.post<Participant>(`/api/feedback360/mine/${p.id}/submit`);
      onChange(r.data);
      onNotice(submit ? 'Your raters have been sent to your supervisor for approval.' : 'Your list has been saved.');
    } catch (e) {
      onError(errorMessage(e, 'Could not save your raters.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
          <Box>
            <Typography variant="h6">{p.roundTitle}</Typography>
            <Typography variant="body2" color="text.secondary">
              {formatDate(p.opensOn)} to {formatDate(p.closesOn)}{p.supervisorName ? ` · supervisor ${p.supervisorName}` : ''}
            </Typography>
          </Box>
          <Chip label={p.roundStatus === 'CLOSED' ? 'Closed' : STATUS_LABEL[p.status]} />
        </Stack>
        {p.status === 'NOMINATING' && p.supervisorComment && (
          <Alert severity="warning" sx={{ mb: 2 }}>Your supervisor sent the list back: {p.supervisorComment}</Alert>
        )}
        {editable ? (
          <Stack spacing={2}>
            <Typography variant="body2">
              Choose {MIN_NOMINEES} to {MAX_NOMINEES} colleagues who know your work: peers, juniors or others. Your supervisor approves the list.
            </Typography>
            <NomineeEditor value={nominees} onChange={setNominees} colleagues={colleagues} />
            <Stack direction="row" spacing={1}>
              <Button variant="outlined" disabled={busy} onClick={() => save(false)}>Save list</Button>
              <Button variant="contained" disabled={busy || !countOk} onClick={() => save(true)}>Send to supervisor</Button>
            </Stack>
          </Stack>
        ) : (
          <Stack spacing={1}>
            <Typography variant="body2">
              Raters: {p.raters.map((r) => `${r.name} (${RELATIONSHIP_LABEL[r.relationship].toLowerCase()})`).join(', ') || 'none'}
            </Typography>
            <Stack direction="row" spacing={1}>
              {p.status === 'APPROVED' && <Button variant="contained" onClick={() => setReportOpen(true)}>View report</Button>}
              {p.status === 'APPROVED' && (
                <Button variant="outlined" onClick={() => setAttaching(true)}>
                  {p.appraisalFormId ? 'Attached to appraisal · change' : 'Attach to appraisal'}
                </Button>
              )}
            </Stack>
          </Stack>
        )}
      </CardContent>
      {reportOpen && <ReportDialog url={`/api/feedback360/participants/${p.id}/report`} title={`Your 360 feedback · ${p.roundTitle}`} onClose={() => setReportOpen(false)} />}
      {attaching && (
        <AttachDialog participant={p} onClose={() => setAttaching(false)}
          onDone={(x) => { setAttaching(false); onChange(x); onNotice('The report is attached to your appraisal.'); }} />
      )}
    </Card>
  );
}
