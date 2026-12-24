import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Stack, Tab, Table, TableBody,
  TableCell, TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import { httpClient } from '../../app/httpClient';
import { LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  DOCUMENT_LABEL, STATUS_COLOR, STATUS_LABEL, downloadResultsCsv, errorMessage, formatDate, type HoldResultLike,
  type Progress, type SubmissionRow,
} from './types';

interface Props {
  exerciseId: number;
  onClose: () => void;
  onChanged: () => void;
}

/** Progress per unit, the submissions to review, and staff who have not verified ("possible ghost workers"). */
export function ProgressDialog({ exerciseId, onClose, onChanged }: Props) {
  const confirm = useConfirm();
  const [progress, setProgress] = useState<Progress | null>(null);
  const [tab, setTab] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [querying, setQuerying] = useState<SubmissionRow | null>(null);
  const [queryNote, setQueryNote] = useState('');
  const [selected, setSelected] = useState<number[]>([]);

  const load = useCallback(() => {
    httpClient
      .get<Progress>(`/api/verification/exercises/${exerciseId}/progress`)
      .then((r) => setProgress(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the progress.')));
  }, [exerciseId]);

  useEffect(load, [load]);

  async function run(action: () => Promise<unknown>, done: string) {
    setError(null);
    try {
      await action();
      setNotice(done);
      load();
      onChanged();
      return true;
    } catch (e) {
      setError(errorMessage(e, 'Could not save the change.'));
      return false;
    }
  }

  async function accept(r: SubmissionRow) {
    await run(() => httpClient.post(`/api/verification/submissions/${r.submissionId}/accept`, {}), `${r.staffName} is verified.`);
  }

  async function sendQuery() {
    if (!querying) return;
    const ok = await run(
      () => httpClient.post(`/api/verification/submissions/${querying.submissionId}/query`, { note: queryNote.trim() }),
      `Sent the query back to ${querying.staffName}.`,
    );
    if (ok) {
      setQuerying(null);
      setQueryNote('');
    }
  }

  async function holdSalaries() {
    const ok = await confirm({
      title: `Hold the salary of ${selected.length === 1 ? 'this staff member' : `${selected.length} staff`}?`,
      message: 'Payroll will leave them out of the next run until they are verified or you lift the hold. They will be told.',
      confirmText: 'Hold salary',
      tone: 'danger',
    });
    if (!ok) return;
    setError(null);
    try {
      const res = await httpClient.post<HoldResultLike>(`/api/verification/exercises/${exerciseId}/hold-salary`, {
        staffProfileIds: selected,
      });
      setNotice(`Salary held for ${res.data.held}.` + (res.data.alreadyHeld ? ` ${res.data.alreadyHeld} already on hold.` : ''));
      setSelected([]);
      load();
      onChanged();
    } catch (e) {
      setError(errorMessage(e, 'Could not hold the salaries.'));
    }
  }

  const exercise = progress?.exercise;
  const toReview = progress?.rows.filter((r) => r.status !== 'NOT_STARTED') ?? [];
  const unverified = progress?.rows.filter((r) => r.status === 'NOT_STARTED' || r.status === 'QUERIED') ?? [];
  const holdable = unverified.filter((r) => !r.salaryHeld);

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="lg">
      <DialogTitle>{exercise?.title ?? 'Verification progress'}</DialogTitle>
      <DialogContent dividers>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
        {!progress && !error && <LoadingState />}
        {progress && exercise && (
          <>
            <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: 'wrap', rowGap: 1 }}>
              <Chip label={`${exercise.counts.audience} staff`} variant="outlined" />
              <Chip color="success" label={`${exercise.counts.verified} verified`} />
              <Chip color="info" label={`${exercise.counts.awaitingReview} awaiting review`} />
              <Chip color="warning" label={`${exercise.counts.queried} queried`} />
              <Chip label={`${exercise.counts.notYet} not yet`} />
            </Stack>
            <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }}>
              <Tab label="By unit" />
              <Tab label={`Submissions (${toReview.length})`} />
              <Tab label={`Not verified (${unverified.length})`} />
            </Tabs>

            {tab === 0 && (
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Unit</TableCell><TableCell align="right">Staff</TableCell><TableCell align="right">Verified</TableCell>
                    <TableCell align="right">Awaiting review</TableCell><TableCell align="right">Queried</TableCell>
                    <TableCell align="right">Not yet</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {progress.units.map((u) => (
                    <TableRow key={u.unitName}>
                      <TableCell>{u.unitName}</TableCell>
                      <TableCell align="right">{u.counts.audience}</TableCell>
                      <TableCell align="right">{u.counts.verified}</TableCell>
                      <TableCell align="right">{u.counts.awaitingReview}</TableCell>
                      <TableCell align="right">{u.counts.queried}</TableCell>
                      <TableCell align="right">{u.counts.notYet}</TableCell>
                    </TableRow>
                  ))}
                  {progress.units.length === 0 && <TableRow><TableCell colSpan={6}>Nobody is in this exercise.</TableCell></TableRow>}
                </TableBody>
              </Table>
            )}

            {tab === 1 && (
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Staff</TableCell><TableCell>Status</TableCell><TableCell>Corrections and documents</TableCell>
                    <TableCell align="right">Actions</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {toReview.map((r) => (
                    <TableRow key={r.staffProfileId}>
                      <TableCell>
                        <Typography variant="body2" fontWeight={600}>{r.staffName}</Typography>
                        <Typography variant="caption" color="text.secondary">
                          {r.staffNumber}{r.unitName ? ` · ${r.unitName}` : ''} · submitted {formatDate(r.submittedAt)}
                        </Typography>
                      </TableCell>
                      <TableCell><Chip size="small" label={STATUS_LABEL[r.status]} color={STATUS_COLOR[r.status]} /></TableCell>
                      <TableCell>
                        {r.corrections.length === 0 && <Typography variant="body2">All details confirmed</Typography>}
                        {r.corrections.map((c) => <Typography key={c} variant="body2">{c}</Typography>)}
                        {r.changeRequestIds.length > 0 && (
                          <Typography variant="caption" color="text.secondary">
                            Review under Profile changes (request {r.changeRequestIds.map((id) => `#${id}`).join(', ')})
                          </Typography>
                        )}
                        {r.missingDocuments.length > 0 && (
                          <Typography variant="body2" color="warning.main">
                            Missing: {r.missingDocuments.map((d) => DOCUMENT_LABEL[d]).join(', ')}
                          </Typography>
                        )}
                        {r.staffNote && <Typography variant="body2" color="text.secondary">“{r.staffNote}”</Typography>}
                        {r.status === 'QUERIED' && r.queryNote && (
                          <Typography variant="body2" color="text.secondary">Query: {r.queryNote}</Typography>
                        )}
                      </TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        {r.status === 'SUBMITTED' && (
                          <>
                            <Button size="small" onClick={() => accept(r)}>Accept</Button>
                            <Button size="small" color="warning" onClick={() => setQuerying(r)}>Query</Button>
                          </>
                        )}
                      </TableCell>
                    </TableRow>
                  ))}
                  {toReview.length === 0 && <TableRow><TableCell colSpan={4}>No submissions yet.</TableCell></TableRow>}
                </TableBody>
              </Table>
            )}

            {tab === 2 && (
              <Box>
                <Alert severity={exercise.pastClose ? 'warning' : 'info'} sx={{ mb: 2 }}>
                  {exercise.pastClose
                    ? `These staff did not verify by ${formatDate(exercise.closesOn)} and may be ghost workers. You can hold their salary pending verification.`
                    : `Staff who have not verified yet. After ${formatDate(exercise.closesOn)} you can hold their salary.`}
                </Alert>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      {exercise.pastClose && <TableCell padding="checkbox" />}
                      <TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Status</TableCell><TableCell>Salary</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {unverified.map((r) => (
                      <TableRow key={r.staffProfileId}>
                        {exercise.pastClose && (
                          <TableCell padding="checkbox">
                            <Checkbox
                              disabled={r.salaryHeld}
                              checked={selected.includes(r.staffProfileId)}
                              onChange={(e) => setSelected(e.target.checked
                                ? [...selected, r.staffProfileId]
                                : selected.filter((id) => id !== r.staffProfileId))}
                              slotProps={{ input: { 'aria-label': `Select ${r.staffName}` } }}
                            />
                          </TableCell>
                        )}
                        <TableCell>{r.staffName} <Typography component="span" variant="caption" color="text.secondary">{r.staffNumber}</Typography></TableCell>
                        <TableCell>{r.unitName ?? '—'}</TableCell>
                        <TableCell><Chip size="small" label={STATUS_LABEL[r.status]} color={STATUS_COLOR[r.status]} /></TableCell>
                        <TableCell>{r.salaryHeld ? <Chip size="small" color="error" label="On hold" /> : 'Paid'}</TableCell>
                      </TableRow>
                    ))}
                    {unverified.length === 0 && <TableRow><TableCell colSpan={5}>Everyone has verified.</TableCell></TableRow>}
                  </TableBody>
                </Table>
                {exercise.pastClose && holdable.length > 0 && (
                  <Stack direction="row" spacing={1} sx={{ mt: 2 }}>
                    <Button size="small" onClick={() => setSelected(holdable.map((r) => r.staffProfileId))}>Select all</Button>
                    <Button variant="contained" color="error" disabled={selected.length === 0} onClick={holdSalaries}>
                      Hold salary pending verification
                    </Button>
                  </Stack>
                )}
              </Box>
            )}
          </>
        )}
      </DialogContent>
      <DialogActions>
        {exercise && (
          <Button startIcon={<DownloadIcon />} onClick={() => downloadResultsCsv(exercise).catch(() => setError('Could not download the results.'))}>
            Export CSV
          </Button>
        )}
        <Button onClick={onClose}>Close</Button>
      </DialogActions>

      {querying && (
        <Dialog open onClose={() => setQuerying(null)} fullWidth maxWidth="sm">
          <DialogTitle>Query {querying.staffName}'s submission</DialogTitle>
          <DialogContent>
            <TextField
              autoFocus
              label="What needs putting right?"
              value={queryNote}
              onChange={(e) => setQueryNote(e.target.value)}
              multiline
              minRows={3}
              fullWidth
              sx={{ mt: 1 }}
              slotProps={{ htmlInput: { maxLength: 1000 } }}
            />
          </DialogContent>
          <DialogActions>
            <Button onClick={() => setQuerying(null)}>Cancel</Button>
            <Button variant="contained" disabled={!queryNote.trim()} onClick={sendQuery}>Send query</Button>
          </DialogActions>
        </Dialog>
      )}
    </Dialog>
  );
}
