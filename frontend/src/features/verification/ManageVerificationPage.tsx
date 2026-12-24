import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, TextField, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import VerifiedUserIcon from '@mui/icons-material/VerifiedUserOutlined';
import EditIcon from '@mui/icons-material/EditOutlined';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { ExerciseEditorDialog } from './ExerciseEditorDialog';
import { ProgressDialog } from './ProgressDialog';
import { errorMessage, formatDate, type ActiveHold, type ManagedExercise, type UnitOption } from './types';

function statusChip(e: ManagedExercise): { label: string; color: 'default' | 'success' | 'warning' | 'info' | 'error' } {
  if (e.status === 'DRAFT') return { label: 'Draft', color: 'warning' };
  if (e.status === 'CLOSED') return { label: 'Closed', color: 'default' };
  if (!e.live) return { label: 'Scheduled', color: 'info' };
  if (e.pastClose) return { label: 'Past close date', color: 'error' };
  return { label: 'Open', color: 'success' };
}

/** HR runs staff verification exercises, reviews submissions, and holds the salary of staff who do not verify. */
export function ManageVerificationPage() {
  const confirm = useConfirm();
  const [list, setList] = useState<ManagedExercise[] | null>(null);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [heldList, setHeldList] = useState<ActiveHold[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<{ exercise: ManagedExercise | null } | null>(null);
  const [viewing, setViewing] = useState<number | null>(null);
  const [lifting, setLifting] = useState<ActiveHold | null>(null);
  const [liftNote, setLiftNote] = useState('');

  const load = useCallback(() => {
    httpClient
      .get<ManagedExercise[]>('/api/verification/exercises')
      .then((r) => setList(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load verification exercises.')));
    httpClient.get<ActiveHold[]>('/api/verification/holds').then((r) => setHeldList(r.data)).catch(() => {});
  }, []);

  useEffect(() => {
    load();
    httpClient.get<UnitOption[]>('/api/verification/units').then((r) => setUnits(r.data)).catch(() => {});
  }, [load]);

  async function act(e: ManagedExercise, action: 'open' | 'close' | 'delete') {
    const options = {
      open: {
        title: 'Open this exercise?',
        message: `Everyone it is for (${e.audienceLabel.toLowerCase()}) will be asked to verify their details. It can no longer be edited.`,
        confirmText: 'Open exercise',
        tone: 'primary' as const,
      },
      close: {
        title: 'Close this exercise?',
        message: 'Staff will no longer be able to submit, even late. Results and salary holds are kept.',
        confirmText: 'Close exercise',
        tone: 'danger' as const,
      },
      delete: {
        title: 'Delete this draft?',
        message: 'The draft will be removed. This cannot be undone.',
        confirmText: 'Delete draft',
        tone: 'danger' as const,
      },
    }[action];
    if (!(await confirm(options))) return;
    setError(null);
    try {
      if (action === 'delete') await httpClient.delete(`/api/verification/exercises/${e.id}`);
      else await httpClient.post(`/api/verification/exercises/${e.id}/${action}`);
      setNotice(action === 'open' ? `Opened "${e.title}".` : action === 'close' ? `Closed "${e.title}".` : 'Draft deleted.');
      load();
    } catch (err) {
      setError(errorMessage(err, 'Could not update the exercise.'));
    }
  }

  async function lift() {
    if (!lifting) return;
    setError(null);
    try {
      await httpClient.post(`/api/verification/holds/${lifting.id}/lift`, { note: liftNote.trim() });
      setNotice(`Lifted the salary hold on ${lifting.staffName}.`);
      setLifting(null);
      setLiftNote('');
      load();
    } catch (err) {
      setError(errorMessage(err, 'Could not lift the hold.'));
    }
  }

  function saved(e: ManagedExercise, opened: boolean) {
    setEditing(null);
    setNotice(opened ? `Opened "${e.title}". Staff will be notified.` : `Saved "${e.title}".`);
    load();
  }

  return (
    <Box>
      <PageHeader
        title="Staff verification"
        subtitle="Confirm every staff member's details and find possible ghost workers"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing({ exercise: null })}>
            New exercise
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {list === null && !error && <LoadingState />}
      {list?.length === 0 && (
        <Card>
          <EmptyState
            icon={<VerifiedUserIcon />}
            title="No verification exercises yet"
            description="Open an exercise to have staff confirm their details and documents."
          />
        </Card>
      )}
      {list && list.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Exercise</TableCell>
                  <TableCell>For</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell>Progress</TableCell>
                  <TableCell align="right">Actions</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {list.map((e) => {
                  const chip = statusChip(e);
                  return (
                    <TableRow key={e.id} hover>
                      <TableCell>
                        <Typography variant="body2" fontWeight={600}>{e.title}</Typography>
                        <Typography variant="caption" color="text.secondary">
                          {formatDate(e.opensOn)} to {formatDate(e.closesOn)}
                        </Typography>
                      </TableCell>
                      <TableCell><Typography variant="body2">{e.audienceLabel}</Typography></TableCell>
                      <TableCell><Chip size="small" label={chip.label} color={chip.color} /></TableCell>
                      <TableCell>
                        {e.status === 'DRAFT' ? (
                          <Typography variant="body2" color="text.secondary">{e.counts.audience} staff</Typography>
                        ) : (
                          <Button size="small" onClick={() => setViewing(e.id)}>
                            {e.counts.verified} of {e.counts.audience} verified
                          </Button>
                        )}
                      </TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        {e.status === 'DRAFT' && (
                          <>
                            <Tooltip title="Edit">
                              <IconButton size="small" aria-label="Edit" onClick={() => setEditing({ exercise: e })}>
                                <EditIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                            <Button size="small" onClick={() => act(e, 'open')}>Open</Button>
                            <Tooltip title="Delete draft">
                              <IconButton size="small" aria-label="Delete draft" onClick={() => act(e, 'delete')}>
                                <DeleteIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          </>
                        )}
                        {e.status === 'OPEN' && (
                          <Button size="small" color="error" onClick={() => act(e, 'close')}>Close</Button>
                        )}
                      </TableCell>
                    </TableRow>
                  );
                })}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}

      <Card>
        <CardContent>
          <Typography variant="h6" component="h2" gutterBottom>Salaries on hold</Typography>
          {heldList.length === 0 ? (
            <Typography variant="body2" color="text.secondary">No salary is on hold pending verification.</Typography>
          ) : (
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell><TableCell>Reason</TableCell><TableCell>Since</TableCell><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {heldList.map((h) => (
                  <TableRow key={h.id}>
                    <TableCell>
                      <Typography variant="body2" fontWeight={600}>{h.staffName}</Typography>
                      <Typography variant="caption" color="text.secondary">{h.staffNumber}{h.unitName ? ` · ${h.unitName}` : ''}</Typography>
                    </TableCell>
                    <TableCell><Typography variant="body2">{h.reason}</Typography></TableCell>
                    <TableCell>{formatDate(h.placedAt)} by {h.placedBy}</TableCell>
                    <TableCell align="right"><Button size="small" onClick={() => setLifting(h)}>Lift</Button></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
          <Stack sx={{ mt: 1 }}>
            <Typography variant="caption" color="text.secondary">
              A hold is lifted automatically when you accept the staff member's verification.
            </Typography>
          </Stack>
        </CardContent>
      </Card>

      {editing && (
        <ExerciseEditorDialog exercise={editing.exercise} units={units} onClose={() => setEditing(null)} onSaved={saved} />
      )}
      {viewing !== null && <ProgressDialog exerciseId={viewing} onClose={() => setViewing(null)} onChanged={load} />}
      {lifting && (
        <Dialog open onClose={() => setLifting(null)} fullWidth maxWidth="sm">
          <DialogTitle>Lift the hold on {lifting.staffName}?</DialogTitle>
          <DialogContent>
            <TextField
              autoFocus
              label="Why is the hold lifted?"
              value={liftNote}
              onChange={(e) => setLiftNote(e.target.value)}
              fullWidth
              multiline
              minRows={2}
              sx={{ mt: 1 }}
              slotProps={{ htmlInput: { maxLength: 500 } }}
            />
          </DialogContent>
          <DialogActions>
            <Button onClick={() => setLifting(null)}>Cancel</Button>
            <Button variant="contained" disabled={!liftNote.trim()} onClick={lift}>Lift hold</Button>
          </DialogActions>
        </Dialog>
      )}
    </Box>
  );
}
