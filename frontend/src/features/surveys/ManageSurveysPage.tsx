import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, IconButton, Stack, Table, TableBody, TableCell, TableHead, TableRow, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import PollIcon from '@mui/icons-material/PollOutlined';
import EditIcon from '@mui/icons-material/EditOutlined';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import LockIcon from '@mui/icons-material/LockOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { SurveyEditorDialog } from './SurveyEditorDialog';
import { SurveyResultsDialog } from './SurveyResultsDialog';
import { errorMessage, formatDate, type ManagedSurvey, type Results, type UnitOption } from './types';

function statusChip(s: ManagedSurvey): { label: string; color: 'default' | 'success' | 'warning' | 'info' } {
  if (s.status === 'DRAFT') return { label: 'Draft', color: 'warning' };
  if (s.ended) return { label: 'Closed', color: 'default' };
  if (s.open) return { label: 'Open', color: 'success' };
  return { label: 'Scheduled', color: 'info' };
}

/** HR writes surveys and quick polls, publishes them to all staff or chosen units, and reads the results. */
export function ManageSurveysPage() {
  const confirm = useConfirm();
  const [list, setList] = useState<ManagedSurvey[] | null>(null);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<{ survey: ManagedSurvey | null } | null>(null);
  const [results, setResults] = useState<Results | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<ManagedSurvey[]>('/api/surveys')
      .then((r) => setList(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load surveys.')));
  }, []);

  useEffect(() => {
    load();
    httpClient.get<UnitOption[]>('/api/surveys/units').then((r) => setUnits(r.data)).catch(() => {});
  }, [load]);

  async function act(s: ManagedSurvey, action: 'publish' | 'close' | 'delete') {
    const options = {
      publish: {
        title: 'Publish this survey?',
        message: `Everyone it is for (${s.audienceLabel.toLowerCase()}) will be notified. Questions cannot be changed afterwards.`,
        confirmText: 'Publish',
        tone: 'primary' as const,
      },
      close: {
        title: 'Close this survey now?',
        message: 'Staff will no longer be able to answer. The results are kept.',
        confirmText: 'Close survey',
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
      if (action === 'delete') await httpClient.delete(`/api/surveys/${s.id}`);
      else await httpClient.post(`/api/surveys/${s.id}/${action}`);
      setNotice(action === 'publish' ? `Published "${s.title}".` : action === 'close' ? `Closed "${s.title}".` : 'Draft deleted.');
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not update the survey.'));
    }
  }

  async function openResults(s: ManagedSurvey) {
    setError(null);
    try {
      const res = await httpClient.get<Results>(`/api/surveys/${s.id}/results`);
      setResults(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not load the results.'));
    }
  }

  function saved(s: ManagedSurvey, published: boolean) {
    setEditing(null);
    setNotice(published ? `Published "${s.title}". Staff have been notified.` : `Saved "${s.title}".`);
    load();
  }

  return (
    <Box>
      <PageHeader
        title="Surveys"
        subtitle="Ask staff for their views with surveys and quick polls"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing({ survey: null })}>
            New survey
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      {list === null && !error && <LoadingState />}
      {list?.length === 0 && (
        <Card>
          <EmptyState
            icon={<PollIcon />}
            title="No surveys yet"
            description="Create a survey or a one-question poll to hear from staff."
          />
        </Card>
      )}
      {list && list.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Survey</TableCell>
                  <TableCell>For</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell>Answers</TableCell>
                  <TableCell align="right">Actions</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {list.map((s) => {
                  const chip = statusChip(s);
                  return (
                    <TableRow key={s.id} hover>
                      <TableCell>
                        <Typography variant="body2" fontWeight={600}>
                          {s.title}
                        </Typography>
                        <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 0.5 }}>
                          <Chip size="small" variant="outlined" label={s.kind === 'POLL' ? 'Poll' : 'Survey'} />
                          {s.anonymous && <Chip size="small" icon={<LockIcon />} label="Anonymous" />}
                          <Typography variant="caption" color="text.secondary">
                            {formatDate(s.opensOn)} to {formatDate(s.closesOn)}
                          </Typography>
                        </Stack>
                      </TableCell>
                      <TableCell>
                        <Typography variant="body2">{s.audienceLabel}</Typography>
                      </TableCell>
                      <TableCell>
                        <Chip size="small" label={chip.label} color={chip.color} />
                      </TableCell>
                      <TableCell>
                        {s.status === 'DRAFT' ? (
                          '—'
                        ) : (
                          <Button size="small" onClick={() => openResults(s)}>
                            {s.responseCount} · results
                          </Button>
                        )}
                      </TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        {s.status === 'DRAFT' && (
                          <>
                            <Tooltip title="Edit">
                              <IconButton size="small" aria-label="Edit" onClick={() => setEditing({ survey: s })}>
                                <EditIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                            <Button size="small" onClick={() => act(s, 'publish')}>
                              Publish
                            </Button>
                            <Tooltip title="Delete draft">
                              <IconButton size="small" aria-label="Delete draft" onClick={() => act(s, 'delete')}>
                                <DeleteIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          </>
                        )}
                        {s.status === 'PUBLISHED' && !s.ended && (
                          <Button size="small" color="error" onClick={() => act(s, 'close')}>
                            Close
                          </Button>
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

      {editing && (
        <SurveyEditorDialog survey={editing.survey} units={units} onClose={() => setEditing(null)} onSaved={saved} />
      )}
      {results && <SurveyResultsDialog results={results} onClose={() => setResults(null)} />}
    </Box>
  );
}
