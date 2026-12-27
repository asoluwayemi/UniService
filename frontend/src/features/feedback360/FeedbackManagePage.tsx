import { useCallback, useEffect, useState } from 'react';
import {
  Alert,
  Autocomplete,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  IconButton,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  TextField,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import ReviewsIcon from '@mui/icons-material/ReviewsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { ReportDialog } from './FeedbackDialogs';
import {
  STATUS_LABEL,
  colleagueName,
  errorMessage,
  formatDate,
  type Colleague,
  type ParticipantProgress,
  type Round,
  type RoundDetail,
} from './types';

/** HR: open 360 feedback rounds and follow who has answered. Nobody, HR included, can see who said what. */
export function FeedbackManagePage() {
  const [rounds, setRounds] = useState<Round[] | null>(null);
  const [detail, setDetail] = useState<RoundDetail | null>(null);
  const [creating, setCreating] = useState(false);
  const [report, setReport] = useState<ParticipantProgress | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const confirm = useConfirm();

  const load = useCallback(() => {
    httpClient.get<Round[]>('/api/feedback360/manage/rounds').then((r) => setRounds(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the feedback rounds.')));
  }, []);

  useEffect(load, [load]);

  async function open(id: number) {
    try {
      setDetail((await httpClient.get<RoundDetail>(`/api/feedback360/manage/rounds/${id}`)).data);
    } catch (e) {
      setError(errorMessage(e, 'Could not load the round.'));
    }
  }

  async function close(round: Round) {
    const ok = await confirm({ title: 'Close this round?', message: `Raters will no longer be able to answer "${round.title}".`, confirmText: 'Close round' });
    if (!ok) return;
    try {
      setDetail((await httpClient.post<RoundDetail>(`/api/feedback360/manage/rounds/${round.id}/close`)).data);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not close the round.'));
    }
  }

  return (
    <Box>
      <PageHeader
        title="360 feedback"
        subtitle="Open feedback rounds and follow progress. Answers are anonymous: you can see who has answered, not who said what."
        actions={<Button variant="contained" startIcon={<AddIcon />} onClick={() => setCreating(true)}>New round</Button>}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {rounds === null && !error && <LoadingState />}
      {rounds && rounds.length === 0 && (
        <EmptyState icon={<ReviewsIcon />} title="No feedback rounds yet" description="Open a round to collect 360 feedback for chosen staff." />
      )}
      {rounds && rounds.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Round</TableCell>
                  <TableCell>Dates</TableCell>
                  <TableCell>Staff included</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {rounds.map((r) => (
                  <TableRow key={r.id} hover selected={detail?.round.id === r.id}>
                    <TableCell>{r.title}</TableCell>
                    <TableCell>{formatDate(r.opensOn)} to {formatDate(r.closesOn)}</TableCell>
                    <TableCell>{r.participants}</TableCell>
                    <TableCell><Chip size="small" label={r.status === 'OPEN' ? 'Open' : 'Closed'} color={r.status === 'OPEN' ? 'success' : 'default'} /></TableCell>
                    <TableCell align="right"><Button size="small" onClick={() => open(r.id)}>Open</Button></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}

      {detail && (
        <Card>
          <CardContent>
            <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }}>
              <Typography variant="h6">{detail.round.title}</Typography>
              {detail.round.status === 'OPEN' && <Button color="warning" onClick={() => close(detail.round)}>Close round</Button>}
            </Stack>
            <Box sx={{ overflowX: 'auto' }}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Staff member</TableCell>
                    <TableCell>Supervisor</TableCell>
                    <TableCell>Stage</TableCell>
                    <TableCell>Answered</TableCell>
                    <TableCell>Raters</TableCell>
                    <TableCell />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {detail.participants.map((p) => (
                    <TableRow key={p.participantId}>
                      <TableCell>{p.subjectName}</TableCell>
                      <TableCell>{p.supervisorName ?? '—'}</TableCell>
                      <TableCell>{STATUS_LABEL[p.status]}</TableCell>
                      <TableCell>{p.answered} of {p.invited}{p.selfAnswered ? ' + self' : ''}</TableCell>
                      <TableCell>
                        <Stack direction="row" spacing={0.5} flexWrap="wrap" useFlexGap>
                          {p.raters.map((r) => (
                            <Chip key={r.name} size="small" label={r.name} color={r.answered ? 'success' : 'default'}
                              variant={r.answered ? 'filled' : 'outlined'} title={r.answered ? 'Has answered' : 'Not answered yet'} />
                          ))}
                        </Stack>
                      </TableCell>
                      <TableCell align="right"><Button size="small" onClick={() => setReport(p)}>Report</Button></TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Box>
          </CardContent>
        </Card>
      )}

      {creating && (
        <NewRoundDialog onClose={() => setCreating(false)}
          onDone={(d) => { setCreating(false); setDetail(d); setNotice('The round is open. Included staff have been asked to nominate raters.'); load(); }} />
      )}
      {report && (
        <ReportDialog url={`/api/feedback360/manage/participants/${report.participantId}/report`}
          title={`360 feedback · ${report.subjectName}`} onClose={() => setReport(null)} />
      )}
    </Box>
  );
}

function NewRoundDialog({ onClose, onDone }: { onClose: () => void; onDone: (d: RoundDetail) => void }) {
  const today = new Date().toISOString().slice(0, 10);
  const [title, setTitle] = useState('');
  const [opensOn, setOpensOn] = useState(today);
  const [closesOn, setClosesOn] = useState('');
  const [staff, setStaff] = useState<Colleague[]>([]);
  const [colleagues, setColleagues] = useState<Colleague[]>([]);
  const [questions, setQuestions] = useState<string[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    httpClient.get<Colleague[]>('/api/staff/colleagues').then((r) => setColleagues(r.data)).catch(() => undefined);
    httpClient.get<string[]>('/api/feedback360/manage/default-questions').then((r) => setQuestions(r.data)).catch(() => undefined);
  }, []);

  const valid = title.trim() && opensOn && closesOn && staff.length > 0 && questions.some((q) => q.trim());

  async function create() {
    setBusy(true);
    try {
      const r = await httpClient.post<RoundDetail>('/api/feedback360/manage/rounds', {
        title, opensOn, closesOn, staffProfileIds: staff.map((s) => s.id), questions: questions.filter((q) => q.trim()),
      });
      onDone(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not open the round.'));
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>New 360 feedback round</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Title" value={title} onChange={(e) => setTitle(e.target.value)} required />
          <Stack direction="row" spacing={2}>
            <TextField label="Opens on" type="date" value={opensOn} onChange={(e) => setOpensOn(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Closes on" type="date" value={closesOn} onChange={(e) => setClosesOn(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <Autocomplete multiple options={colleagues} value={staff} onChange={(_, v) => setStaff(v)}
            getOptionLabel={(c) => `${colleagueName(c)} (${c.staffNumber})`} isOptionEqualToValue={(a, b) => a.id === b.id}
            renderInput={(params) => <TextField {...params} label="Staff to include" />} />
          <Typography variant="subtitle2">Questions (each rated 1 to 5, with an optional comment)</Typography>
          {questions.map((q, i) => (
            <Stack key={i} direction="row" spacing={1} alignItems="center">
              <TextField size="small" fullWidth value={q} label={`Question ${i + 1}`}
                onChange={(e) => setQuestions((qs) => qs.map((x, j) => (j === i ? e.target.value : x)))} />
              <IconButton aria-label={`Remove question ${i + 1}`} onClick={() => setQuestions((qs) => qs.filter((_, j) => j !== i))}><DeleteIcon /></IconButton>
            </Stack>
          ))}
          <Button startIcon={<AddIcon />} sx={{ alignSelf: 'flex-start' }} disabled={questions.length >= 10}
            onClick={() => setQuestions((qs) => [...qs, ''])}>Add question</Button>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!valid || busy} onClick={create}>Open round</Button>
      </DialogActions>
    </Dialog>
  );
}
