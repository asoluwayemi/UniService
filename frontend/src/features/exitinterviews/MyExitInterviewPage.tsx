import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, FormControl, FormControlLabel, FormGroup, FormLabel, Radio,
  RadioGroup, Stack, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import LockIcon from '@mui/icons-material/LockOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  RATINGS, REASONS, errorMessage, formatDate, reasonLabel, typeLabel, yesNo,
  type Answers, type ExitReason, type MyExitInterview, type RatingKey,
} from './types';

interface FormState {
  mainReason: ExitReason | '';
  otherReasons: ExitReason[];
  ratings: Record<RatingKey, number | null>;
  wouldReturn: boolean | null;
  wouldRecommend: boolean | null;
  comments: string;
}

const EMPTY: FormState = {
  mainReason: '',
  otherReasons: [],
  ratings: { ratingJobSatisfaction: null, ratingSupervisor: null, ratingPay: null, ratingTraining: null, ratingFacilities: null },
  wouldReturn: null,
  wouldRecommend: null,
  comments: '',
};

/** The leaver's confidential exit questionnaire. */
export function MyExitInterviewPage() {
  const [items, setItems] = useState<MyExitInterview[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<MyExitInterview[]>('/api/exit-interviews/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your exit questionnaire.')));
  }, []);

  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader
        title="Exit questionnaire"
        subtitle="Tell us why you are leaving and how we can improve. It is optional and does not affect your exit clearance."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState variant="cards" rows={1} />}
      {items !== null && items.length === 0 && (
        <EmptyState
          title="No exit questionnaire"
          description="When your resignation, retirement or end of contract is approved, you will be invited to fill one in here."
        />
      )}
      <Stack spacing={2}>
        {items?.map((item) =>
          item.open ? (
            <QuestionnaireCard
              key={item.id}
              item={item}
              onSent={() => {
                setNotice('Thank you. Your exit questionnaire has been sent to HR in confidence.');
                load();
              }}
            />
          ) : (
            <SentCard key={item.id} item={item} />
          ),
        )}
      </Stack>
    </Box>
  );
}

function ConfidentialNote() {
  return (
    <Alert severity="info" icon={<LockIcon />} sx={{ mb: 2 }}>
      Your answers are confidential. Only authorised HR staff can read them; your head of unit never sees them, and
      reports show totals only.
    </Alert>
  );
}

function QuestionnaireCard({ item, onSent }: { item: MyExitInterview; onSent: () => void }) {
  const [form, setForm] = useState<FormState>(EMPTY);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function toggleOther(r: ExitReason) {
    setForm((f) => ({
      ...f,
      otherReasons: f.otherReasons.includes(r) ? f.otherReasons.filter((x) => x !== r) : [...f.otherReasons, r],
    }));
  }

  async function send() {
    if (!form.mainReason) return;
    setSending(true);
    setError(null);
    try {
      await httpClient.post(`/api/exit-interviews/mine/${item.id}`, {
        mainReason: form.mainReason,
        otherReasons: form.otherReasons.filter((r) => r !== form.mainReason),
        ...form.ratings,
        wouldReturn: form.wouldReturn,
        wouldRecommend: form.wouldRecommend,
        comments: form.comments.trim() || null,
      });
      onSent();
    } catch (e) {
      setError(errorMessage(e, 'Could not send your answers.'));
    } finally {
      setSending(false);
    }
  }

  return (
    <Card>
      <CardContent>
        <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
          <Typography variant="h6" component="h2">{typeLabel(item.separationType)}</Typography>
          <Chip size="small" label={`Please answer by ${formatDate(item.lastWorkingDay)}`} />
        </Stack>
        <ConfidentialNote />
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}

        <FormControl sx={{ mb: 2 }}>
          <FormLabel id="main-reason">What is the main reason you are leaving?</FormLabel>
          <RadioGroup
            aria-labelledby="main-reason"
            row
            value={form.mainReason}
            onChange={(e) => setForm({ ...form, mainReason: e.target.value as ExitReason })}
          >
            {REASONS.map((r) => <FormControlLabel key={r.value} value={r.value} control={<Radio />} label={r.label} />)}
          </RadioGroup>
        </FormControl>

        <FormControl component="fieldset" sx={{ mb: 2, display: 'block' }}>
          <FormLabel component="legend">Any other reasons? (optional)</FormLabel>
          <FormGroup row>
            {REASONS.filter((r) => r.value !== form.mainReason).map((r) => (
              <FormControlLabel
                key={r.value}
                control={<Checkbox checked={form.otherReasons.includes(r.value)} onChange={() => toggleOther(r.value)} />}
                label={r.label}
              />
            ))}
          </FormGroup>
        </FormControl>

        <Typography variant="subtitle2" sx={{ mb: 1 }}>How would you rate… (1 is poor, 5 is very good)</Typography>
        <Stack spacing={1.5} sx={{ mb: 2 }}>
          {RATINGS.map((r) => (
            <Stack key={r.key} direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
              <Typography sx={{ minWidth: 240 }} id={`rating-${r.key}`}>{r.label}</Typography>
              <ToggleButtonGroup
                exclusive
                size="small"
                aria-labelledby={`rating-${r.key}`}
                value={form.ratings[r.key]}
                onChange={(_, v: number | null) => setForm({ ...form, ratings: { ...form.ratings, [r.key]: v } })}
              >
                {[1, 2, 3, 4, 5].map((n) => (
                  <ToggleButton key={n} value={n} aria-label={`${r.label} ${n}`} sx={{ minWidth: 44 }}>{n}</ToggleButton>
                ))}
              </ToggleButtonGroup>
            </Stack>
          ))}
        </Stack>

        <YesNoQuestion
          id="would-return"
          label="Would you consider working here again?"
          value={form.wouldReturn}
          onChange={(v) => setForm({ ...form, wouldReturn: v })}
        />
        <YesNoQuestion
          id="would-recommend"
          label="Would you recommend the university as a place to work?"
          value={form.wouldRecommend}
          onChange={(v) => setForm({ ...form, wouldRecommend: v })}
        />

        <TextField
          label="Anything else you would like to tell us? (optional)"
          multiline
          minRows={3}
          fullWidth
          value={form.comments}
          onChange={(e) => setForm({ ...form, comments: e.target.value })}
          inputProps={{ maxLength: 4000 }}
          sx={{ mb: 2 }}
        />
        <Stack direction="row" spacing={2} alignItems="center">
          <Button variant="contained" onClick={send} disabled={!form.mainReason || sending}>
            Send answers
          </Button>
          {!form.mainReason && (
            <Typography variant="body2" color="text.secondary">Choose a main reason to send your answers</Typography>
          )}
        </Stack>
      </CardContent>
    </Card>
  );
}

function YesNoQuestion({ id, label, value, onChange }: {
  id: string; label: string; value: boolean | null; onChange: (v: boolean) => void;
}) {
  return (
    <FormControl sx={{ mb: 2, display: 'block' }}>
      <FormLabel id={id}>{label}</FormLabel>
      <RadioGroup
        aria-labelledby={id}
        row
        value={value === null ? '' : String(value)}
        onChange={(e) => onChange(e.target.value === 'true')}
      >
        <FormControlLabel value="true" control={<Radio />} label="Yes" />
        <FormControlLabel value="false" control={<Radio />} label="No" />
      </RadioGroup>
    </FormControl>
  );
}

function SentCard({ item }: { item: MyExitInterview }) {
  return (
    <Card>
      <CardContent>
        <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
          <Typography variant="h6" component="h2">{typeLabel(item.separationType)}</Typography>
          <Chip
            size="small"
            color={item.status === 'COMPLETED' ? 'success' : 'default'}
            label={item.status === 'COMPLETED' ? `Sent ${formatDate(item.submittedAt)}` : 'Closed without answers'}
          />
        </Stack>
        {item.answers ? <AnswerSummary answers={item.answers} /> : (
          <Typography color="text.secondary">This questionnaire closed when your exit was completed.</Typography>
        )}
      </CardContent>
    </Card>
  );
}

/** A read-only view of the answers, shared with the HR detail dialog. */
export function AnswerSummary({ answers }: { answers: Answers }) {
  return (
    <Stack spacing={0.75}>
      <Typography><strong>Main reason:</strong> {reasonLabel(answers.mainReason)}</Typography>
      <Typography>
        <strong>Other reasons:</strong>{' '}
        {answers.otherReasons.length ? answers.otherReasons.map(reasonLabel).join(', ') : 'None'}
      </Typography>
      {RATINGS.map((r) => (
        <Typography key={r.key}>
          <strong>{r.label}:</strong> {answers[r.key] == null ? 'Not rated' : `${answers[r.key]} of 5`}
        </Typography>
      ))}
      <Typography><strong>Would work here again:</strong> {yesNo(answers.wouldReturn)}</Typography>
      <Typography><strong>Would recommend the university:</strong> {yesNo(answers.wouldRecommend)}</Typography>
      {answers.comments && (
        <Typography sx={{ whiteSpace: 'pre-wrap' }}><strong>Comments:</strong> {answers.comments}</Typography>
      )}
    </Stack>
  );
}
