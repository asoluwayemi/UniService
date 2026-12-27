import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Chip, Stack, TextField, Typography } from '@mui/material';
import ReviewsIcon from '@mui/icons-material/ReviewsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { AttachDialog, NomineeEditor, ReportDialog } from './FeedbackDialogs';
import {
  RELATIONSHIP_LABEL,
  STATUS_LABEL,
  errorMessage,
  formatDate,
  type Colleague,
  type NomineeInput,
  type Participant,
} from './types';

/** The supervisor's queue: approve each staff member's raters (adding any), then read their reports. */
export function FeedbackApprovalsPage() {
  const [items, setItems] = useState<Participant[] | null>(null);
  const [colleagues, setColleagues] = useState<Colleague[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<Participant[]>('/api/feedback360/approvals').then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the rater lists.')));
  }, []);

  useEffect(() => {
    load();
    httpClient.get<Colleague[]>('/api/staff/colleagues').then((r) => setColleagues(r.data)).catch(() => undefined);
  }, [load]);

  const replace = (p: Participant) => setItems((ps) => (ps ?? []).map((x) => (x.id === p.id ? p : x)));

  return (
    <Box>
      <PageHeader title="360 feedback for my staff" subtitle="Approve who gives your staff feedback, and read their reports" />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState />}
      {items && items.length === 0 && (
        <EmptyState icon={<ReviewsIcon />} title="Nothing to approve" description="Rater lists your staff send you will appear here." />
      )}
      <Stack spacing={2}>
        {items?.map((p) => (
          <ApprovalCard key={p.id} participant={p} colleagues={colleagues}
            onChange={(x, msg) => { replace(x); setNotice(msg); }} onError={setError} />
        ))}
      </Stack>
    </Box>
  );
}

function ApprovalCard({ participant: p, colleagues, onChange, onError }: {
  participant: Participant; colleagues: Colleague[]; onChange: (p: Participant, message: string) => void; onError: (m: string) => void;
}) {
  const [extra, setExtra] = useState<NomineeInput[]>([]);
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [reportOpen, setReportOpen] = useState(false);
  const [attaching, setAttaching] = useState(false);

  async function decide(approve: boolean) {
    setBusy(true);
    try {
      const r = await httpClient.post<Participant>(`/api/feedback360/approvals/${p.id}`, {
        approve, comment: comment || null, addRaters: approve ? extra : [],
      });
      onChange(r.data, approve ? `${p.subjectName}'s raters are approved and have been asked for feedback.` : 'The list was sent back.');
    } catch (e) {
      onError(errorMessage(e, 'Could not save your decision.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
          <Box>
            <Typography variant="h6">{p.subjectName}</Typography>
            <Typography variant="body2" color="text.secondary">{p.roundTitle} · closes {formatDate(p.closesOn)}</Typography>
          </Box>
          <Chip label={STATUS_LABEL[p.status]} color={p.status === 'APPROVED' ? 'success' : 'warning'} />
        </Stack>
        <Typography variant="body2" sx={{ mb: 1 }}>
          Raters: {p.raters.map((r) => `${r.name} (${RELATIONSHIP_LABEL[r.relationship].toLowerCase()}${r.addedBySupervisor ? ', added by you' : ''})`).join(', ')}
        </Typography>
        {p.status === 'AWAITING_APPROVAL' ? (
          <Stack spacing={2}>
            <Typography variant="subtitle2">Add raters (optional)</Typography>
            <NomineeEditor value={extra} onChange={setExtra} colleagues={colleagues} exclude={p.raters.map((r) => r.userId)} />
            <TextField size="small" label="Comment (needed to send the list back)" value={comment} onChange={(e) => setComment(e.target.value)} />
            <Stack direction="row" spacing={1}>
              <Button variant="contained" disabled={busy} onClick={() => decide(true)}>Approve list</Button>
              <Button variant="outlined" color="warning" disabled={busy || !comment.trim()} onClick={() => decide(false)}>Send back</Button>
            </Stack>
          </Stack>
        ) : (
          <Stack direction="row" spacing={1}>
            <Button variant="contained" onClick={() => setReportOpen(true)}>View report</Button>
            <Button variant="outlined" onClick={() => setAttaching(true)}>{p.appraisalFormId ? 'Attached to appraisal · change' : 'Attach to appraisal'}</Button>
          </Stack>
        )}
      </CardContent>
      {reportOpen && <ReportDialog url={`/api/feedback360/participants/${p.id}/report`} title={`360 feedback · ${p.subjectName}`} onClose={() => setReportOpen(false)} />}
      {attaching && (
        <AttachDialog participant={p} onClose={() => setAttaching(false)}
          onDone={(x) => { setAttaching(false); onChange(x, 'The report is attached to the appraisal.'); }} />
      )}
    </Card>
  );
}
