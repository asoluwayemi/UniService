import { useEffect, useState, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { Alert, Box, Button, Stack, TextField, Typography } from '@mui/material';
import VerifiedIcon from '@mui/icons-material/VerifiedOutlined';
import GppBadIcon from '@mui/icons-material/GppBadOutlined';
import { httpClient } from '../../app/httpClient';
import { usePageTitle } from '../../app/BrandingContext';
import { AuthCard, authButtonSx, authFieldSx } from '../auth/AuthCard';
import { formatDate, type Verification } from './types';

/** Public page: anyone holding a letter can check that the university issued it and that it still stands. */
export function VerifyLetterPage() {
  usePageTitle('Verify a letter');
  const { code } = useParams<{ code?: string }>();
  const navigate = useNavigate();
  const [input, setInput] = useState(code ?? '');
  const [result, setResult] = useState<Verification | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    setInput(code ?? '');
    setResult(null);
    setError(null);
    if (!code) return;
    setLoading(true);
    httpClient.get<Verification>(`/api/letters/verify/${encodeURIComponent(code)}`)
      .then((r) => setResult(r.data))
      .catch(() => setError('We could not check the code just now. Please try again.'))
      .finally(() => setLoading(false));
  }, [code]);

  function submit(e: FormEvent) {
    e.preventDefault();
    const clean = input.toUpperCase().replace(/[^A-Z0-9]/g, '');
    if (clean) navigate(`/verify/${clean}`);
  }

  return (
    <AuthCard title="Verify a letter" subtitle="Enter the code printed at the bottom of the letter to check that the university issued it.">
      <Box component="form" onSubmit={submit}>
        <Stack spacing={2}>
          <TextField
            label="Verification code" value={input} onChange={(e) => setInput(e.target.value)} sx={authFieldSx}
            inputProps={{ style: { fontFamily: 'monospace', letterSpacing: 2, textTransform: 'uppercase' }, maxLength: 20 }}
          />
          <Button type="submit" variant="contained" disabled={loading || !input.trim()} sx={authButtonSx}>Check letter</Button>
        </Stack>
      </Box>
      {error && <Alert severity="error" sx={{ mt: 3 }}>{error}</Alert>}
      {result && result.status === 'VALID' && (
        <Alert icon={<VerifiedIcon />} severity="success" sx={{ mt: 3 }}>
          <Typography sx={{ fontWeight: 700 }}>Genuine letter</Typography>
          <Typography variant="body2">
            {result.heading?.toLowerCase().replace(/^./, (c) => c.toUpperCase())} for {result.staffName}, issued by {result.institution} on {formatDate(result.issuedAt)}.
          </Typography>
          <Typography variant="body2" sx={{ mt: 0.5, fontFamily: 'monospace' }}>Ref: {result.referenceNo}</Typography>
          <Typography variant="body2" sx={{ mt: 1 }}>Check that the name and reference match the letter in front of you.</Typography>
        </Alert>
      )}
      {result && result.status === 'REVOKED' && (
        <Alert icon={<GppBadIcon />} severity="error" sx={{ mt: 3 }}>
          <Typography sx={{ fontWeight: 700 }}>This letter has been withdrawn</Typography>
          <Typography variant="body2">
            {result.referenceNo} for {result.staffName} was withdrawn by {result.institution} on {formatDate(result.revokedAt)} and should not be relied on.
          </Typography>
        </Alert>
      )}
      {result && result.status === 'NOT_FOUND' && (
        <Alert icon={<GppBadIcon />} severity="warning" sx={{ mt: 3 }}>
          <Typography sx={{ fontWeight: 700 }}>No letter has this code</Typography>
          <Typography variant="body2">Check the code and try again. If it still is not found, the letter was not issued by {result.institution}.</Typography>
        </Alert>
      )}
    </AuthCard>
  );
}
