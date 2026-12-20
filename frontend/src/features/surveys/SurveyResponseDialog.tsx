import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControl, FormControlLabel,
  FormGroup, FormLabel, Radio, RadioGroup, Stack, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import LockIcon from '@mui/icons-material/LockOutlined';
import { httpClient } from '../../app/httpClient';
import { LoadingState } from '../../components/PageStates';
import {
  errorMessage, formatDate, isAnswered, type AnswerDraft, type MySurvey, type QuestionView, type SurveyForm,
} from './types';

interface Props {
  surveyId: number;
  onClose: () => void;
  onAnswered: (survey: MySurvey) => void;
}

/** Shows a survey's questions and sends the person's answers. */
export function SurveyResponseDialog({ surveyId, onClose, onAnswered }: Props) {
  const [form, setForm] = useState<SurveyForm | null>(null);
  const [answers, setAnswers] = useState<Record<number, AnswerDraft>>({});
  const [error, setError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  useEffect(() => {
    httpClient
      .get<SurveyForm>(`/api/surveys/mine/${surveyId}`)
      .then((r) => setForm(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not open the survey.')));
  }, [surveyId]);

  const draft = (q: QuestionView): AnswerDraft => answers[q.id] ?? { questionId: q.id, choices: [], rating: null, text: '' };
  const change = (q: QuestionView, patch: Partial<AnswerDraft>) =>
    setAnswers((prev) => ({ ...prev, [q.id]: { ...draft(q), ...patch } }));

  const missing = form?.questions.filter((q) => q.required && !isAnswered(q, answers[q.id])) ?? [];

  async function send() {
    if (!form) return;
    setSending(true);
    setError(null);
    try {
      const payload = {
        answers: form.questions
          .filter((q) => isAnswered(q, answers[q.id]))
          .map((q) => {
            const a = answers[q.id];
            return { questionId: q.id, choices: a.choices, rating: a.rating, text: a.text };
          }),
      };
      const res = await httpClient.post<MySurvey>(`/api/surveys/mine/${form.id}/respond`, payload);
      onAnswered(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not send your answers.'));
    } finally {
      setSending(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{form?.title ?? 'Survey'}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {!form && !error && <LoadingState variant="detail" />}
        {form && (
          <Stack spacing={3}>
            {form.description && (
              <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>
                {form.description}
              </Typography>
            )}
            <Alert severity={form.anonymous ? 'info' : 'warning'} icon={form.anonymous ? <LockIcon /> : undefined}>
              {form.anonymous
                ? 'This survey is anonymous. HR sees only totals; your name is never stored with your answers.'
                : 'This survey is not anonymous. HR will see your name with your answers.'}{' '}
              You can answer once. Open until {formatDate(form.closesOn)}.
            </Alert>
            {form.questions.map((q, index) => (
              <QuestionInput key={q.id} number={index + 1} question={q} answer={draft(q)} onChange={(p) => change(q, p)} />
            ))}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        {form && missing.length > 0 && (
          <Typography variant="caption" color="text.secondary" sx={{ mr: 'auto', ml: 2 }}>
            {missing.length === 1 ? 'One required question' : `${missing.length} required questions`} still to answer
          </Typography>
        )}
        <Button onClick={onClose} disabled={sending}>
          Cancel
        </Button>
        <Button variant="contained" onClick={send} disabled={!form || sending || missing.length > 0}>
          Send answers
        </Button>
      </DialogActions>
    </Dialog>
  );
}

function QuestionInput({ number, question: q, answer, onChange }: {
  number: number;
  question: QuestionView;
  answer: AnswerDraft;
  onChange: (patch: Partial<AnswerDraft>) => void;
}) {
  const label = (
    <>
      {number}. {q.prompt}
      {q.required ? ' *' : ''}
    </>
  );
  const labelId = `survey-q-${q.id}`;
  return (
    <FormControl component="fieldset" fullWidth>
      <FormLabel id={labelId} component="legend" sx={{ color: 'text.primary', fontWeight: 600, mb: 1 }}>
        {label}
      </FormLabel>
      {(q.type === 'SINGLE_CHOICE' || q.type === 'YES_NO') && (
        <RadioGroup
          aria-labelledby={labelId}
          row={q.type === 'YES_NO'}
          value={answer.choices.length ? String(answer.choices[0]) : ''}
          onChange={(e) => onChange({ choices: [Number(e.target.value)] })}
        >
          {q.options.map((o, i) => (
            <FormControlLabel key={i} value={String(i)} control={<Radio />} label={o} />
          ))}
        </RadioGroup>
      )}
      {q.type === 'MULTIPLE_CHOICE' && (
        <FormGroup aria-labelledby={labelId}>
          {q.options.map((o, i) => (
            <FormControlLabel
              key={i}
              label={o}
              control={
                <Checkbox
                  checked={answer.choices.includes(i)}
                  onChange={(e) =>
                    onChange({
                      choices: e.target.checked
                        ? [...answer.choices, i].sort((a, b) => a - b)
                        : answer.choices.filter((c) => c !== i),
                    })
                  }
                />
              }
            />
          ))}
        </FormGroup>
      )}
      {q.type === 'RATING' && (
        <Box>
          <ToggleButtonGroup
            exclusive
            aria-labelledby={labelId}
            value={answer.rating}
            onChange={(_, value: number | null) => onChange({ rating: value })}
          >
            {[1, 2, 3, 4, 5].map((n) => (
              <ToggleButton key={n} value={n} aria-label={`Rating ${n}`} sx={{ minWidth: 48 }}>
                {n}
              </ToggleButton>
            ))}
          </ToggleButtonGroup>
          <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 0.5 }}>
            1 is poor, 5 is excellent
          </Typography>
        </Box>
      )}
      {q.type === 'TEXT' && (
        <TextField
          multiline
          minRows={3}
          fullWidth
          value={answer.text}
          onChange={(e) => onChange({ text: e.target.value })}
          slotProps={{ htmlInput: { maxLength: 4000, 'aria-labelledby': labelId } }}
        />
      )}
    </FormControl>
  );
}
