import { useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Alert, Button } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { formatDate, type MyExitInterview } from './types';

/** On the leaver's exit page: a nudge to answer the exit questionnaire while it is open. */
export function ExitInterviewPrompt() {
  const [open, setOpen] = useState<MyExitInterview | null>(null);

  useEffect(() => {
    httpClient
      .get<MyExitInterview[]>('/api/exit-interviews/mine')
      .then((r) => setOpen(r.data.find((i) => i.open) ?? null))
      .catch(() => setOpen(null));
  }, []);

  if (!open) return null;
  return (
    <Alert
      severity="info"
      sx={{ mb: 2 }}
      action={<Button component={RouterLink} to="/my-exit-interview" color="inherit" size="small">Answer now</Button>}
    >
      Please fill in the short, confidential exit questionnaire before {formatDate(open.lastWorkingDay)}. It is
      optional and does not affect your clearance.
    </Alert>
  );
}
