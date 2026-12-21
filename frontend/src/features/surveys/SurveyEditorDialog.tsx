import { useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Card, Dialog, DialogActions, DialogContent, DialogTitle, Divider, FormControlLabel,
  IconButton, MenuItem, Stack, Switch, TextField, ToggleButton, ToggleButtonGroup, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import ArrowUpIcon from '@mui/icons-material/ArrowUpward';
import ArrowDownIcon from '@mui/icons-material/ArrowDownward';
import { httpClient } from '../../app/httpClient';
import {
  QUESTION_TYPE, errorMessage, hasOptions, type ManagedSurvey, type QuestionDraft, type QuestionType, type StaffCategory,
  type SurveyKind, type SurveyRequest, type UnitOption,
} from './types';

interface Props {
  survey: ManagedSurvey | null;
  units: UnitOption[];
  onClose: () => void;
  onSaved: (saved: ManagedSurvey, published: boolean) => void;
}

const today = () => new Date().toISOString().slice(0, 10);
const inDays = (days: number) => new Date(Date.now() + days * 86_400_000).toISOString().slice(0, 10);
const blankQuestion = (type: QuestionType = 'SINGLE_CHOICE'): QuestionDraft => ({
  type,
  prompt: '',
  required: true,
  options: hasOptions(type) ? ['', ''] : [],
});

/** Writes or edits a draft survey or quick poll: questions, audience, dates and whether answers are anonymous. */
export function SurveyEditorDialog({ survey, units, onClose, onSaved }: Props) {
  const [form, setForm] = useState<SurveyRequest>(() => ({
    title: survey?.title ?? '',
    description: survey?.description ?? '',
    kind: survey?.kind ?? 'SURVEY',
    audienceCategory: survey?.audienceCategory ?? null,
    unitIds: survey?.units.map((u) => u.id) ?? [],
    anonymous: survey?.anonymous ?? true,
    opensOn: survey?.opensOn ?? today(),
    closesOn: survey?.closesOn ?? inDays(14),
    questions: survey?.questions.map((q) => ({
      type: q.type,
      prompt: q.prompt,
      required: q.required,
      options: hasOptions(q.type) ? [...q.options] : [],
    })) ?? [blankQuestion()],
    publish: false,
  }));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const chosenUnits = units.filter((u) => form.unitIds.includes(u.id));
  const problem = findProblem(form);

  function setQuestion(index: number, patch: Partial<QuestionDraft>) {
    setForm((f) => ({ ...f, questions: f.questions.map((q, i) => (i === index ? { ...q, ...patch } : q)) }));
  }

  function changeType(index: number, type: QuestionType) {
    const current = form.questions[index];
    setQuestion(index, {
      type,
      options: hasOptions(type) ? (current.options.length >= 2 ? current.options : ['', '']) : [],
    });
  }

  function move(index: number, by: number) {
    setForm((f) => {
      const next = [...f.questions];
      const [q] = next.splice(index, 1);
      next.splice(index + by, 0, q);
      return { ...f, questions: next };
    });
  }

  function setKind(kind: SurveyKind | null) {
    if (!kind) return;
    setForm((f) => ({ ...f, kind, questions: kind === 'POLL' ? f.questions.slice(0, 1) : f.questions }));
  }

  async function save(publish: boolean) {
    setSaving(true);
    setError(null);
    try {
      const payload: SurveyRequest = {
        ...form,
        questions: form.questions.map((q) => ({
          ...q,
          options: hasOptions(q.type) ? q.options.map((o) => o.trim()).filter(Boolean) : [],
        })),
        publish,
      };
      const res = survey
        ? await httpClient.put<ManagedSurvey>(`/api/surveys/${survey.id}`, payload)
        : await httpClient.post<ManagedSurvey>('/api/surveys', payload);
      onSaved(res.data, publish);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the survey.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{survey ? 'Edit draft' : 'New survey or poll'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <ToggleButtonGroup exclusive size="small" value={form.kind} onChange={(_, v) => setKind(v)} aria-label="Kind">
            <ToggleButton value="SURVEY">Survey</ToggleButton>
            <ToggleButton value="POLL">Quick poll (one question)</ToggleButton>
          </ToggleButtonGroup>
          <TextField
            label="Title"
            value={form.title}
            onChange={(e) => setForm({ ...form, title: e.target.value })}
            required
            fullWidth
            slotProps={{ htmlInput: { maxLength: 200 } }}
          />
          <TextField
            label="Introduction"
            value={form.description}
            onChange={(e) => setForm({ ...form, description: e.target.value })}
            multiline
            minRows={2}
            fullWidth
            helperText="Optional. Tell staff what the survey is for."
            slotProps={{ htmlInput: { maxLength: 4000 } }}
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField
              select
              label="Staff"
              value={form.audienceCategory ?? ''}
              onChange={(e) => setForm({ ...form, audienceCategory: (e.target.value || null) as StaffCategory | null })}
              slotProps={{ select: { displayEmpty: true }, inputLabel: { shrink: true } }}
              sx={{ minWidth: 200 }}
            >
              <MenuItem value="">All staff</MenuItem>
              <MenuItem value="ACADEMIC">Academic staff only</MenuItem>
              <MenuItem value="NON_ACADEMIC">Non-academic staff only</MenuItem>
            </TextField>
            <Autocomplete
              multiple
              fullWidth
              options={units}
              value={chosenUnits}
              getOptionLabel={(u) => u.name}
              isOptionEqualToValue={(a, b) => a.id === b.id}
              onChange={(_, value) => setForm({ ...form, unitIds: value.map((u) => u.id) })}
              renderInput={(params) => (
                <TextField
                  {...params}
                  label="Units"
                  placeholder={chosenUnits.length ? '' : 'Whole university'}
                  helperText="Leave empty for the whole university. A unit includes every unit under it."
                />
              )}
            />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
            <TextField
              type="date"
              label="Opens"
              value={form.opensOn}
              onChange={(e) => setForm({ ...form, opensOn: e.target.value })}
              slotProps={{ inputLabel: { shrink: true } }}
              required
            />
            <TextField
              type="date"
              label="Closes"
              value={form.closesOn}
              onChange={(e) => setForm({ ...form, closesOn: e.target.value })}
              slotProps={{ inputLabel: { shrink: true } }}
              required
            />
            <FormControlLabel
              control={<Switch checked={form.anonymous} onChange={(e) => setForm({ ...form, anonymous: e.target.checked })} />}
              label="Anonymous answers"
            />
          </Stack>
          <Alert severity="info">
            {form.anonymous
              ? 'Answers are stored without names. You will see totals only, and a question’s breakdown stays hidden until at least 5 people have answered it.'
              : 'Answers are stored with each person’s name, and you can see who has not answered yet.'}
          </Alert>
          <Divider />
          <Typography variant="subtitle1" fontWeight={600}>
            Questions
          </Typography>
          {form.questions.map((q, index) => (
            <Card key={index} variant="outlined" sx={{ p: 2 }}>
              <Stack spacing={1.5}>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'flex-start' }}>
                  <TextField
                    label={`Question ${index + 1}`}
                    value={q.prompt}
                    onChange={(e) => setQuestion(index, { prompt: e.target.value })}
                    required
                    fullWidth
                    slotProps={{ htmlInput: { maxLength: 500 } }}
                  />
                  <TextField
                    select
                    label="Answer type"
                    value={q.type}
                    onChange={(e) => changeType(index, e.target.value as QuestionType)}
                    sx={{ minWidth: 170 }}
                  >
                    {(Object.keys(QUESTION_TYPE) as QuestionType[]).map((t) => (
                      <MenuItem key={t} value={t}>
                        {QUESTION_TYPE[t]}
                      </MenuItem>
                    ))}
                  </TextField>
                </Stack>
                {hasOptions(q.type) && (
                  <Stack spacing={1} sx={{ pl: { sm: 2 } }}>
                    {q.options.map((o, oi) => (
                      <Stack key={oi} direction="row" spacing={1} alignItems="center">
                        <TextField
                          size="small"
                          label={`Choice ${oi + 1}`}
                          value={o}
                          onChange={(e) =>
                            setQuestion(index, { options: q.options.map((x, xi) => (xi === oi ? e.target.value : x)) })
                          }
                          fullWidth
                          slotProps={{ htmlInput: { maxLength: 300 } }}
                        />
                        <Tooltip title="Remove choice">
                          <span>
                            <IconButton
                              size="small"
                              aria-label={`Remove choice ${oi + 1}`}
                              disabled={q.options.length <= 2}
                              onClick={() => setQuestion(index, { options: q.options.filter((_, xi) => xi !== oi) })}
                            >
                              <DeleteIcon fontSize="small" />
                            </IconButton>
                          </span>
                        </Tooltip>
                      </Stack>
                    ))}
                    <Box>
                      <Button
                        size="small"
                        startIcon={<AddIcon />}
                        disabled={q.options.length >= 20}
                        onClick={() => setQuestion(index, { options: [...q.options, ''] })}
                      >
                        Add choice
                      </Button>
                    </Box>
                  </Stack>
                )}
                <Stack direction="row" alignItems="center">
                  <FormControlLabel
                    control={
                      <Switch
                        size="small"
                        checked={q.required}
                        onChange={(e) => setQuestion(index, { required: e.target.checked })}
                      />
                    }
                    label="Required"
                  />
                  <Box sx={{ flexGrow: 1 }} />
                  <IconButton size="small" aria-label="Move up" disabled={index === 0} onClick={() => move(index, -1)}>
                    <ArrowUpIcon fontSize="small" />
                  </IconButton>
                  <IconButton
                    size="small"
                    aria-label="Move down"
                    disabled={index === form.questions.length - 1}
                    onClick={() => move(index, 1)}
                  >
                    <ArrowDownIcon fontSize="small" />
                  </IconButton>
                  <IconButton
                    size="small"
                    aria-label={`Remove question ${index + 1}`}
                    disabled={form.questions.length <= 1}
                    onClick={() => setForm({ ...form, questions: form.questions.filter((_, i) => i !== index) })}
                  >
                    <DeleteIcon fontSize="small" />
                  </IconButton>
                </Stack>
              </Stack>
            </Card>
          ))}
          {form.kind === 'SURVEY' && (
            <Box>
              <Button
                startIcon={<AddIcon />}
                disabled={form.questions.length >= 50}
                onClick={() => setForm({ ...form, questions: [...form.questions, blankQuestion()] })}
              >
                Add question
              </Button>
            </Box>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        {problem && (
          <Typography variant="caption" color="text.secondary" sx={{ mr: 'auto', ml: 2 }}>
            {problem}
          </Typography>
        )}
        <Button onClick={onClose} disabled={saving}>
          Cancel
        </Button>
        <Button onClick={() => save(false)} disabled={saving || !!problem}>
          Save draft
        </Button>
        <Button variant="contained" onClick={() => save(true)} disabled={saving || !!problem}>
          Publish now
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/** The first thing stopping the survey from being saved, or null when it is ready. */
function findProblem(form: SurveyRequest): string | null {
  if (!form.title.trim()) return 'Give the survey a title';
  if (!form.opensOn || !form.closesOn) return 'Choose the open and close dates';
  if (form.closesOn < form.opensOn) return 'The close date must be on or after the open date';
  if (form.questions.length === 0) return 'Add a question';
  for (const [i, q] of form.questions.entries()) {
    if (!q.prompt.trim()) return `Write question ${i + 1}`;
    if (hasOptions(q.type) && q.options.filter((o) => o.trim()).length < 2) {
      return `Give question ${i + 1} at least two choices`;
    }
  }
  return null;
}
