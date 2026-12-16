import { useEffect, useState, type FormEvent } from 'react';
import { Link as RouterLink, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert, Box, Button, CircularProgress, IconButton, InputAdornment, Link, Stack, TextField, Typography } from '@mui/material';
import Visibility from '@mui/icons-material/Visibility';
import VisibilityOff from '@mui/icons-material/VisibilityOff';
import { httpClient } from '../../../app/httpClient';
import { AuthCard, authButtonSx, authFieldSx, errorMessageOf } from '../AuthCard';

const MIN_LENGTH = 8;

/** Reads the token once, then removes it from the address bar so it does not linger in history or get shared. */
function useResetToken(): string | null {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const [token] = useState(() => params.get('token'));
  useEffect(() => {
    if (params.has('token')) navigate('/reset-password', { replace: true });
  }, []);
  return token;
}

export function ResetPasswordPage() {
  const navigate = useNavigate();
  const token = useResetToken();
  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [show, setShow] = useState(false);
  const [touched, setTouched] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);

  const tooShort = touched && password.length < MIN_LENGTH;
  const mismatch = touched && !tooShort && confirm !== password;

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setTouched(true);
    setError(null);
    if (password.length < MIN_LENGTH || confirm !== password) return;
    setSubmitting(true);
    try {
      const res = await httpClient.post<{ message: string }>('/api/auth/password-reset/confirm', { token, newPassword: password });
      setDone(res.data.message);
    } catch (e) {
      setError(errorMessageOf(e, 'Something went wrong on our side. Please try again in a moment.'));
    } finally {
      setSubmitting(false);
    }
  }

  const askAgain = (
    <Typography variant="body2" sx={{ textAlign: 'center', mt: 3 }}>
      <Link component={RouterLink} to="/forgot-password" sx={{ fontWeight: 600 }}>Ask for a new link</Link>
      {' · '}
      <Link component={RouterLink} to="/login" sx={{ fontWeight: 600 }}>Back to sign in</Link>
    </Typography>
  );

  if (!token) {
    return (
      <AuthCard title="Choose a new password">
        <Alert severity="warning" sx={{ borderRadius: '12px' }}>
          This page needs the link from your reset email. Open the link from the email again, or ask for a new one.
        </Alert>
        {askAgain}
      </AuthCard>
    );
  }

  if (done) {
    return (
      <AuthCard title="Password changed">
        <Alert severity="success" sx={{ borderRadius: '12px' }}>{done}</Alert>
        <Typography variant="body2" sx={{ color: '#64748b', mt: 2, mb: 3 }}>
          For your safety, any device that was signed in with your old password has been signed out.
        </Typography>
        <Button variant="contained" size="large" fullWidth sx={authButtonSx} onClick={() => navigate('/login', { replace: true })}>
          Go to sign in
        </Button>
      </AuthCard>
    );
  }

  const visibility = (
    <InputAdornment position="end">
      <IconButton aria-label={show ? 'Hide passwords' : 'Show passwords'} onClick={() => setShow((v) => !v)} edge="end">
        {show ? <VisibilityOff /> : <Visibility />}
      </IconButton>
    </InputAdornment>
  );

  return (
    <AuthCard title="Choose a new password" subtitle={`Use at least ${MIN_LENGTH} characters. A short phrase is easier to remember and harder to guess.`}>
      <Box component="form" onSubmit={handleSubmit} noValidate>
        <Stack spacing={2.5}>
          {error && <Alert severity="error" sx={{ borderRadius: '12px' }}>{error}</Alert>}
          <TextField
            label="New password"
            name="new-password"
            autoComplete="new-password"
            type={show ? 'text' : 'password'}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
            autoFocus
            fullWidth
            error={tooShort}
            helperText={tooShort ? `Use at least ${MIN_LENGTH} characters.` : undefined}
            slotProps={{ input: { endAdornment: visibility } }}
            sx={authFieldSx}
          />
          <TextField
            label="Confirm new password"
            name="confirm-password"
            autoComplete="new-password"
            type={show ? 'text' : 'password'}
            value={confirm}
            onChange={(e) => setConfirm(e.target.value)}
            required
            fullWidth
            error={mismatch}
            helperText={mismatch ? 'The two passwords do not match.' : undefined}
            sx={authFieldSx}
          />
          <Button type="submit" variant="contained" size="large" fullWidth disabled={submitting} sx={authButtonSx}>
            {submitting ? <><CircularProgress size={20} sx={{ color: '#fff', mr: 1.5 }} />Saving…</> : 'Save new password'}
          </Button>
        </Stack>
      </Box>
      {askAgain}
    </AuthCard>
  );
}
