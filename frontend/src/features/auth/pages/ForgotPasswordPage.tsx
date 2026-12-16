import { useEffect, useState, type FormEvent } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Alert, Box, Button, CircularProgress, InputAdornment, Link, Stack, TextField, Typography } from '@mui/material';
import PersonOutlineIcon from '@mui/icons-material/PersonOutline';
import { httpClient } from '../../../app/httpClient';
import { AuthCard, authButtonSx, authFieldSx, errorMessageOf } from '../AuthCard';

export function ForgotPasswordPage() {
  const [available, setAvailable] = useState<boolean | null>(null);
  const [identifier, setIdentifier] = useState('');
  const [touched, setTouched] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [sent, setSent] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient
      .get<{ available: boolean }>('/api/auth/password-reset/available')
      .then((r) => setAvailable(r.data.available))
      .catch(() => setAvailable(false));
  }, []);

  const missing = touched && identifier.trim() === '';

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setTouched(true);
    setError(null);
    if (identifier.trim() === '') return;
    setSubmitting(true);
    try {
      const res = await httpClient.post<{ message: string }>('/api/auth/password-reset/request', { identifier: identifier.trim() });
      setSent(res.data.message);
    } catch (e) {
      setError(errorMessageOf(e, 'Something went wrong on our side. Please try again in a moment.'));
    } finally {
      setSubmitting(false);
    }
  }

  const backToSignIn = (
    <Typography variant="body2" sx={{ textAlign: 'center', mt: 3 }}>
      <Link component={RouterLink} to="/login" sx={{ fontWeight: 600 }}>Back to sign in</Link>
    </Typography>
  );

  if (available === null) {
    return (
      <AuthCard title="Reset your password">
        <Box sx={{ display: 'flex', justifyContent: 'center', py: 3 }}><CircularProgress size={28} /></Box>
      </AuthCard>
    );
  }

  if (!available) {
    return (
      <AuthCard title="Reset your password">
        <Alert severity="info" sx={{ borderRadius: '12px' }}>
          Password reset by email is not set up yet. Contact the HR or ICT help desk and they will reset it for you.
        </Alert>
        {backToSignIn}
      </AuthCard>
    );
  }

  if (sent) {
    return (
      <AuthCard title="Check your email">
        <Alert severity="success" sx={{ borderRadius: '12px' }}>{sent}</Alert>
        <Typography variant="body2" sx={{ color: '#64748b', mt: 2 }}>
          The link works once and expires after 30 minutes. No email after a few minutes? Check that you used the
          username or email address on your account, or contact the HR or ICT help desk.
        </Typography>
        {backToSignIn}
      </AuthCard>
    );
  }

  return (
    <AuthCard title="Reset your password" subtitle="Enter your username or email address and we will email you a link to choose a new password.">
      <Box component="form" onSubmit={handleSubmit} noValidate>
        <Stack spacing={2.5}>
          {error && <Alert severity="error" sx={{ borderRadius: '12px' }}>{error}</Alert>}
          <TextField
            label="Username or email"
            name="username"
            autoComplete="username"
            value={identifier}
            onChange={(e) => setIdentifier(e.target.value)}
            required
            autoFocus
            fullWidth
            error={missing}
            helperText={missing ? 'Enter your username or email address.' : undefined}
            slotProps={{ input: { startAdornment: <InputAdornment position="start"><PersonOutlineIcon sx={{ color: '#94a3b8' }} /></InputAdornment> } }}
            sx={authFieldSx}
          />
          <Button type="submit" variant="contained" size="large" fullWidth disabled={submitting} sx={authButtonSx}>
            {submitting ? <><CircularProgress size={20} sx={{ color: '#fff', mr: 1.5 }} />Sending…</> : 'Email me a reset link'}
          </Button>
        </Stack>
      </Box>
      {backToSignIn}
    </AuthCard>
  );
}
