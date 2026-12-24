import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Divider, Stack, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import InsightsIcon from '@mui/icons-material/InsightsOutlined';
import LockIcon from '@mui/icons-material/LockOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { AnswerSummary } from './MyExitInterviewPage';
import {
  categoryLabel, errorMessage, formatDate, typeLabel,
  type ExitInterviewStatus, type InterviewDetail, type InterviewSummary,
} from './types';

type Filter = 'ALL' | ExitInterviewStatus;

/** HR: everyone invited to an exit interview, who has not answered, and each person's confidential answers. */
export function ExitInterviewsPage() {
  const [filter, setFilter] = useState<Filter>('INVITED');
  const [items, setItems] = useState<InterviewSummary[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [openId, setOpenId] = useState<number | null>(null);

  const load = useCallback(() => {
    setItems(null);
    httpClient
      .get<InterviewSummary[]>('/api/exit-interviews', { params: filter === 'ALL' ? {} : { status: filter } })
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load exit interviews.')));
  }, [filter]);

  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader
        title="Exit interviews"
        subtitle="Leavers are invited when a resignation, retirement or end of contract is approved. Answering is optional."
        actions={
          <Button component={RouterLink} to="/exit-interviews/trends" startIcon={<InsightsIcon />} variant="outlined">
            Trends
          </Button>
        }
      />
      <Alert severity="info" icon={<LockIcon />} sx={{ mb: 2 }}>
        Answers are confidential: do not share them with the leaver&apos;s head of unit. Heads of the leaver&apos;s unit
        cannot open them here even with HR access.
      </Alert>
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      <ToggleButtonGroup
        exclusive
        size="small"
        value={filter}
        onChange={(_, v: Filter | null) => v && setFilter(v)}
        sx={{ mb: 2 }}
        aria-label="Show"
      >
        <ToggleButton value="INVITED">Not answered</ToggleButton>
        <ToggleButton value="COMPLETED">Answered</ToggleButton>
        <ToggleButton value="ALL">All</ToggleButton>
      </ToggleButtonGroup>
      {items === null && !error && <LoadingState />}
      {items !== null && items.length === 0 && (
        <EmptyState
          title={filter === 'INVITED' ? 'Everyone invited has answered' : 'No exit interviews yet'}
          description="Invitations appear here when an exit is approved."
        />
      )}
      {items !== null && items.length > 0 && (
        <Card>
          <TableContainer>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell>
                  <TableCell>Unit</TableCell>
                  <TableCell>Exit</TableCell>
                  <TableCell>Last day</TableCell>
                  <TableCell>Questionnaire</TableCell>
                  <TableCell>In person</TableCell>
                  <TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((i) => (
                  <TableRow key={i.id} hover>
                    <TableCell>
                      {i.staffName}
                      <Typography variant="caption" color="text.secondary" display="block">
                        {i.staffNumber}{i.staffCategory ? ` · ${categoryLabel(i.staffCategory)}` : ''}
                      </Typography>
                    </TableCell>
                    <TableCell>{i.unitName ?? '—'}</TableCell>
                    <TableCell>{typeLabel(i.separationType)}</TableCell>
                    <TableCell>{formatDate(i.lastWorkingDay)}</TableCell>
                    <TableCell>
                      {i.status === 'COMPLETED' ? (
                        <Chip size="small" color="success" label={`Answered ${formatDate(i.submittedAt)}`} />
                      ) : (
                        <Chip size="small" label={i.open ? 'Not answered yet' : 'Closed, not answered'} />
                      )}
                    </TableCell>
                    <TableCell>{i.heldInPerson ? 'Recorded' : '—'}</TableCell>
                    <TableCell align="right">
                      <Button size="small" onClick={() => setOpenId(i.id)}>Open</Button>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
        </Card>
      )}
      {openId !== null && (
        <InterviewDialog id={openId} onClose={() => setOpenId(null)} onSaved={load} />
      )}
    </Box>
  );
}

function InterviewDialog({ id, onClose, onSaved }: { id: number; onClose: () => void; onSaved: () => void }) {
  const [detail, setDetail] = useState<InterviewDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [form, setForm] = useState({ interviewer: '', interviewDate: '', notes: '' });
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    httpClient
      .get<InterviewDetail>(`/api/exit-interviews/${id}`)
      .then((r) => {
        setDetail(r.data);
        setForm({
          interviewer: r.data.interviewer ?? '',
          interviewDate: r.data.interviewDate ?? '',
          notes: r.data.interviewNotes ?? '',
        });
      })
      .catch((e) => setError(errorMessage(e, 'Could not open this exit interview.')));
  }, [id]);

  async function save() {
    setSaving(true);
    setError(null);
    try {
      const r = await httpClient.put<InterviewDetail>(`/api/exit-interviews/${id}/in-person`, {
        interviewer: form.interviewer,
        interviewDate: form.interviewDate,
        notes: form.notes.trim() || null,
      });
      setDetail(r.data);
      onSaved();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the interview.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{detail ? `Exit interview: ${detail.summary.staffName}` : 'Exit interview'}</DialogTitle>
      <DialogContent dividers>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {!detail && !error && <LoadingState variant="detail" />}
        {detail && (
          <Stack spacing={2}>
            <Typography variant="body2" color="text.secondary">
              {typeLabel(detail.summary.separationType)} · last day {formatDate(detail.summary.lastWorkingDay)}
              {detail.summary.unitName ? ` · ${detail.summary.unitName}` : ''}
            </Typography>
            <Box>
              <Typography variant="subtitle1" component="h3" sx={{ mb: 1 }}>Questionnaire</Typography>
              {detail.answers ? <AnswerSummary answers={detail.answers} /> : (
                <Typography color="text.secondary">Not answered.</Typography>
              )}
            </Box>
            <Divider />
            <Box>
              <Typography variant="subtitle1" component="h3" sx={{ mb: 1 }}>Interview held in person</Typography>
              {detail.interviewRecordedBy && (
                <Typography variant="caption" color="text.secondary" display="block" sx={{ mb: 1 }}>
                  Recorded by {detail.interviewRecordedBy} on {formatDate(detail.interviewRecordedAt)}
                </Typography>
              )}
              <Stack spacing={2}>
                <TextField
                  label="Interviewer"
                  value={form.interviewer}
                  onChange={(e) => setForm({ ...form, interviewer: e.target.value })}
                  inputProps={{ maxLength: 200 }}
                />
                <TextField
                  label="Date"
                  type="date"
                  value={form.interviewDate}
                  onChange={(e) => setForm({ ...form, interviewDate: e.target.value })}
                  InputLabelProps={{ shrink: true }}
                />
                <TextField
                  label="Notes"
                  multiline
                  minRows={3}
                  value={form.notes}
                  onChange={(e) => setForm({ ...form, notes: e.target.value })}
                  inputProps={{ maxLength: 4000 }}
                />
              </Stack>
            </Box>
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        {detail && (
          <Button
            variant="contained"
            onClick={save}
            disabled={saving || !form.interviewer.trim() || !form.interviewDate}
          >
            Save interview
          </Button>
        )}
      </DialogActions>
    </Dialog>
  );
}
