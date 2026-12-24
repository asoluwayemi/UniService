import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Chip, Stack, Typography } from '@mui/material';
import VerifiedUserIcon from '@mui/icons-material/VerifiedUserOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { VerificationFormDialog } from './VerificationFormDialog';
import { STATUS_COLOR, STATUS_LABEL, errorMessage, formatDate, type MyExercise } from './types';

/** Open staff verification exercises for the signed-in person. */
export function VerificationPage() {
  const [items, setItems] = useState<MyExercise[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [verifying, setVerifying] = useState<number | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<MyExercise[]>('/api/verification/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load verification exercises.')));
  }, []);

  useEffect(load, [load]);

  function submitted(m: MyExercise) {
    setVerifying(null);
    setNotice(`Thank you. Your verification for "${m.title}" has been sent to HR.`);
    load();
  }

  const held = items?.some((m) => m.salaryHeld);

  return (
    <Box>
      <PageHeader title="Staff verification" subtitle="Confirm that HR holds the right details for you" />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      {held && (
        <Alert severity="warning" sx={{ mb: 2 }}>
          Your salary is on hold pending verification. Complete the verification below, or contact HR.
        </Alert>
      )}
      {items === null && !error && <LoadingState variant="cards" rows={1} />}
      {items?.length === 0 && (
        <Card>
          <EmptyState
            icon={<VerifiedUserIcon />}
            title="No verification exercise open"
            description="When HR opens a staff verification exercise for you, it will appear here."
          />
        </Card>
      )}
      <Stack spacing={2}>
        {items?.map((m) => {
          const canSubmit = m.status === 'NOT_STARTED' || m.status === 'QUERIED';
          return (
            <Card key={m.id} variant="outlined" sx={canSubmit ? { borderColor: 'primary.main' } : undefined}>
              <CardContent>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1, flexWrap: 'wrap', rowGap: 1 }}>
                  <Chip size="small" label={STATUS_LABEL[m.status]} color={STATUS_COLOR[m.status]} />
                  <Typography variant="caption" color="text.secondary">
                    {m.pastClose ? `Closed on ${formatDate(m.closesOn)}: late submissions accepted` : `Due by ${formatDate(m.closesOn)}`}
                  </Typography>
                </Stack>
                <Typography variant="h6" component="h2" gutterBottom>{m.title}</Typography>
                {m.instructions && (
                  <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap', mb: 2 }}>{m.instructions}</Typography>
                )}
                {m.status === 'QUERIED' && m.queryNote && (
                  <Alert severity="warning" sx={{ mb: 2 }}>HR queried your submission: {m.queryNote}</Alert>
                )}
                {m.status === 'SUBMITTED' && (
                  <Typography variant="body2" color="text.secondary">
                    Submitted on {formatDate(m.submittedAt)}. HR will review it.
                  </Typography>
                )}
                {m.status === 'ACCEPTED' && (
                  <Typography variant="body2" color="success.main">Verified on {formatDate(m.acceptedAt)}.</Typography>
                )}
                {canSubmit && (
                  <Button variant="contained" onClick={() => setVerifying(m.id)}>
                    {m.status === 'QUERIED' ? 'Check and resubmit' : 'Verify my details'}
                  </Button>
                )}
              </CardContent>
            </Card>
          );
        })}
      </Stack>
      {verifying !== null && (
        <VerificationFormDialog exerciseId={verifying} onClose={() => setVerifying(null)} onSubmitted={submitted} />
      )}
    </Box>
  );
}
