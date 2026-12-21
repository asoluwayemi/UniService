import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Chip, Stack, Typography } from '@mui/material';
import PollIcon from '@mui/icons-material/PollOutlined';
import LockIcon from '@mui/icons-material/LockOutlined';
import CheckCircleIcon from '@mui/icons-material/CheckCircleOutline';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { SurveyResponseDialog } from './SurveyResponseDialog';
import { errorMessage, formatDate, type MySurvey } from './types';

/** Open surveys and polls for the signed-in person. */
export function SurveysPage() {
  const [items, setItems] = useState<MySurvey[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [answering, setAnswering] = useState<number | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<MySurvey[]>('/api/surveys/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load surveys.')));
  }, []);

  useEffect(load, [load]);

  function answered(s: MySurvey) {
    setAnswering(null);
    setNotice(`Thank you. Your answers to "${s.title}" have been sent.`);
    load();
  }

  const waiting = items?.filter((s) => !s.responded).length ?? 0;

  return (
    <Box>
      <PageHeader title="Surveys" subtitle="Tell the university what you think" />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      {items === null && !error && <LoadingState variant="cards" rows={2} />}
      {items?.length === 0 && (
        <Card>
          <EmptyState icon={<PollIcon />} title="No open surveys" description="Surveys and polls sent to you will appear here." />
        </Card>
      )}
      {waiting > 0 && (
        <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
          {waiting === 1 ? 'One survey is' : `${waiting} surveys are`} waiting for your answers.
        </Typography>
      )}
      <Stack spacing={2}>
        {items?.map((s) => (
          <Card key={s.id} variant="outlined" sx={s.responded ? undefined : { borderColor: 'primary.main' }}>
            <CardContent>
              <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1, flexWrap: 'wrap', rowGap: 1 }}>
                <Chip size="small" label={s.kind === 'POLL' ? 'Quick poll' : 'Survey'} color="primary" variant="outlined" />
                {s.anonymous ? (
                  <Chip size="small" icon={<LockIcon />} label="Anonymous" />
                ) : (
                  <Chip size="small" label="Named" variant="outlined" />
                )}
                <Typography variant="caption" color="text.secondary">
                  {s.questionCount === 1 ? '1 question' : `${s.questionCount} questions`} · open until {formatDate(s.closesOn)}
                </Typography>
              </Stack>
              <Typography variant="h6" component="h2" gutterBottom>
                {s.title}
              </Typography>
              {s.description && (
                <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap', mb: 2 }}>
                  {s.description}
                </Typography>
              )}
              {s.responded ? (
                <Chip
                  icon={<CheckCircleIcon />}
                  color="success"
                  variant="outlined"
                  label={`You answered on ${formatDate(s.respondedAt)}`}
                />
              ) : (
                <Button variant="contained" onClick={() => setAnswering(s.id)}>
                  Answer now
                </Button>
              )}
            </CardContent>
          </Card>
        ))}
      </Stack>
      {answering !== null && (
        <SurveyResponseDialog surveyId={answering} onClose={() => setAnswering(null)} onAnswered={answered} />
      )}
    </Box>
  );
}
