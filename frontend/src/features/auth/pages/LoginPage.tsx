import { useEffect, useState, type FormEvent, type KeyboardEvent, type ReactNode } from 'react';
import { Link as RouterLink, useLocation, useNavigate } from 'react-router-dom';
import {
  Alert, Box, Button, CircularProgress, Divider, IconButton, InputAdornment, Link, Stack, TextField, Typography,
} from '@mui/material';
import EventAvailableIcon from '@mui/icons-material/EventAvailable';
import BadgeOutlinedIcon from '@mui/icons-material/BadgeOutlined';
import InsightsIcon from '@mui/icons-material/Insights';
import LockOutlinedIcon from '@mui/icons-material/LockOutlined';
import PersonOutlineIcon from '@mui/icons-material/PersonOutline';
import Visibility from '@mui/icons-material/Visibility';
import VisibilityOff from '@mui/icons-material/VisibilityOff';
import ArrowForwardIcon from '@mui/icons-material/ArrowForward';
import KeyboardCapslockIcon from '@mui/icons-material/KeyboardCapslock';

import { useAuth } from '../../../app/AuthContext';
import { httpClient } from '../../../app/httpClient';
import { BRAND_GRADIENT, BrandMark, authFieldSx as fieldSx } from '../AuthCard';

/** What people can do once signed in: informational only, nothing here is clickable. */
const HIGHLIGHTS: { icon: ReactNode; title: string; text: string }[] = [
  {
    icon: <EventAvailableIcon />,
    title: 'Your work life in one place',
    text: 'Apply for leave, download payslips, track training and keep your documents up to date.',
  },
  {
    icon: <BadgeOutlinedIcon />,
    title: 'HR processes, start to finish',
    text: 'Recruitment, appraisals, promotions, discipline, pensions and exits, with every step on record.',
  },
  {
    icon: <InsightsIcon />,
    title: 'Clear view for leaders',
    text: 'Heads of units, deans and management see their staff, approvals and reports at a glance.',
  },
];

/** Turns a failed login into a message the person can act on, without saying whether the account exists. */
function loginErrorMessage(e: unknown): string {
  const response = (e as { response?: { status?: number; data?: { message?: string } } }).response;
  if (!response) return 'We could not reach the server. Check your connection and try again.';
  if (response.status === 401 || response.status === 403 || response.status === 400) {
    return 'That username or password is not right. Check them and try again.';
  }
  if (response.status === 429) {
    // The server says how long to wait (account lockout or too many tries from this device).
    return response.data?.message ?? 'Too many attempts. Wait a few minutes, then try again.';
  }
  return 'Something went wrong on our side. Please try again in a moment.';
}

export function LoginPage() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [capsLock, setCapsLock] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [touched, setTouched] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [resetAvailable, setResetAvailable] = useState(false);

  useEffect(() => {
    httpClient
      .get<{ available: boolean }>('/api/auth/password-reset/available')
      .then((r) => setResetAvailable(r.data.available))
      .catch(() => setResetAvailable(false));
  }, []);

  const from = (location.state as { from?: { pathname?: string } } | null)?.from?.pathname ?? '/dashboard';
  const usernameMissing = touched && username.trim() === '';
  const passwordMissing = touched && password === '';

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setTouched(true);
    setError(null);
    if (username.trim() === '' || password === '') return;
    setSubmitting(true);
    try {
      await login(username.trim(), password);
      navigate(from, { replace: true });
    } catch (e) {
      setError(loginErrorMessage(e));
    } finally {
      setSubmitting(false);
    }
  }

  function trackCapsLock(event: KeyboardEvent) {
    setCapsLock(event.getModifierState?.('CapsLock') ?? false);
  }

  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', bgcolor: '#f8fafc' }}>
      {/* Brand panel (desktop only) */}
      <Box
        sx={{
          flex: '1 1 55%',
          display: { xs: 'none', md: 'flex' },
          flexDirection: 'column',
          p: { md: 6, lg: 8 },
          color: '#ffffff',
          background:
            'radial-gradient(circle at 12% 18%, rgba(99,102,241,0.30) 0%, transparent 42%), ' +
            'radial-gradient(circle at 88% 85%, rgba(217,70,239,0.22) 0%, transparent 45%), #0b1020',
        }}
      >
        <Stack direction="row" alignItems="center" spacing={1.5}>
          <BrandMark size={44} />
          <Box>
            <Typography variant="h6" sx={{ fontWeight: 800, letterSpacing: -0.4, lineHeight: 1.1 }}>UniService</Typography>
            <Typography variant="caption" sx={{ color: '#94a3b8', letterSpacing: 0.6 }}>UNIVERSITY STAFF MANAGEMENT</Typography>
          </Box>
        </Stack>

        <Box sx={{ my: 'auto', py: 6, maxWidth: 560 }}>
          <Typography
            component="h2"
            sx={{ fontSize: { md: '2.4rem', lg: '2.9rem' }, fontWeight: 800, letterSpacing: -1, lineHeight: 1.15, mb: 2 }}
          >
            Everything about working at the university,{' '}
            <Box component="span" sx={{ background: BRAND_GRADIENT, WebkitBackgroundClip: 'text', WebkitTextFillColor: 'transparent' }}>
              in one place.
            </Box>
          </Typography>
          <Typography sx={{ color: '#a5b0c2', fontSize: '1.05rem', lineHeight: 1.65, mb: 5 }}>
            One account for staff self-service, HR and management.
          </Typography>

          <Stack spacing={3}>
            {HIGHLIGHTS.map((h) => (
              <Stack key={h.title} direction="row" spacing={2} alignItems="flex-start">
                <Box
                  sx={{
                    flex: '0 0 auto', width: 42, height: 42, borderRadius: '12px', display: 'grid', placeItems: 'center',
                    bgcolor: 'rgba(255,255,255,0.07)', border: '1px solid rgba(255,255,255,0.12)', color: '#c7d2fe',
                  }}
                >
                  {h.icon}
                </Box>
                <Box>
                  <Typography sx={{ fontWeight: 700, mb: 0.3 }}>{h.title}</Typography>
                  <Typography variant="body2" sx={{ color: '#94a3b8', lineHeight: 1.6 }}>{h.text}</Typography>
                </Box>
              </Stack>
            ))}
          </Stack>
        </Box>

        <Typography variant="caption" sx={{ color: '#64748b' }}>
          © {new Date().getFullYear()} UniService
        </Typography>
      </Box>

      {/* Sign-in panel */}
      <Box
        component="main"
        sx={{
          flex: { xs: '1 1 100%', md: '1 1 45%' },
          display: 'flex', alignItems: 'center', justifyContent: 'center',
          p: { xs: 2, sm: 4 },
        }}
      >
        <Box
          sx={{
            width: '100%', maxWidth: 440, bgcolor: '#ffffff', borderRadius: '20px',
            p: { xs: 3, sm: 5 }, border: '1px solid #e2e8f0', boxShadow: '0 24px 60px rgba(15, 23, 42, 0.08)',
          }}
        >
          <Stack direction="row" alignItems="center" spacing={1.5} sx={{ mb: 4, display: { xs: 'flex', md: 'none' } }}>
            <BrandMark size={38} />
            <Typography variant="h6" sx={{ fontWeight: 800, color: '#0f172a' }}>UniService</Typography>
          </Stack>

          <Typography component="h1" sx={{ fontSize: '1.85rem', fontWeight: 800, color: '#0f172a', letterSpacing: -0.5 }}>
            Welcome back
          </Typography>
          <Typography sx={{ color: '#64748b', mt: 0.75, mb: 4 }}>
            Sign in with your university username or email address.
          </Typography>

          <Box component="form" onSubmit={handleSubmit} noValidate>
            <Stack spacing={2.5}>
              {error && <Alert severity="error" sx={{ borderRadius: '12px' }}>{error}</Alert>}

              <TextField
                label="Username or email"
                name="username"
                autoComplete="username"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                required
                autoFocus
                fullWidth
                error={usernameMissing}
                helperText={usernameMissing ? 'Enter your username or email address.' : undefined}
                slotProps={{
                  input: {
                    startAdornment: (
                      <InputAdornment position="start"><PersonOutlineIcon sx={{ color: '#94a3b8' }} /></InputAdornment>
                    ),
                  },
                }}
                sx={fieldSx}
              />

              <TextField
                label="Password"
                name="password"
                autoComplete="current-password"
                type={showPassword ? 'text' : 'password'}
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                onKeyDown={trackCapsLock}
                onKeyUp={trackCapsLock}
                onBlur={() => setCapsLock(false)}
                required
                fullWidth
                error={passwordMissing}
                helperText={
                  passwordMissing ? 'Enter your password.'
                    : capsLock ? <Box component="span" sx={{ display: 'inline-flex', alignItems: 'center', gap: 0.5, color: '#b45309' }}><KeyboardCapslockIcon sx={{ fontSize: 16 }} />Caps Lock is on</Box>
                      : undefined
                }
                slotProps={{
                  input: {
                    startAdornment: (
                      <InputAdornment position="start"><LockOutlinedIcon sx={{ color: '#94a3b8' }} /></InputAdornment>
                    ),
                    endAdornment: (
                      <InputAdornment position="end">
                        <IconButton
                          aria-label={showPassword ? 'Hide password' : 'Show password'}
                          onClick={() => setShowPassword((v) => !v)}
                          edge="end"
                        >
                          {showPassword ? <VisibilityOff /> : <Visibility />}
                        </IconButton>
                      </InputAdornment>
                    ),
                  },
                }}
                sx={fieldSx}
              />

              <Button
                type="submit"
                variant="contained"
                size="large"
                disabled={submitting}
                fullWidth
                endIcon={submitting ? undefined : <ArrowForwardIcon />}
                sx={{
                  py: 1.5, borderRadius: '12px', fontWeight: 700, fontSize: '1rem', textTransform: 'none',
                  background: 'linear-gradient(135deg, #4f46e5 0%, #7c3aed 100%)',
                  boxShadow: '0 10px 24px rgba(79, 70, 229, 0.30)',
                  '&:hover': { background: 'linear-gradient(135deg, #4338ca 0%, #6d28d9 100%)' },
                  '&.Mui-disabled': { color: '#ffffff', opacity: 0.8 },
                }}
              >
                {submitting ? <><CircularProgress size={20} sx={{ color: '#fff', mr: 1.5 }} />Signing in…</> : 'Sign in'}
              </Button>
            </Stack>
          </Box>

          {resetAvailable ? (
            <Typography variant="body2" sx={{ mt: 3, textAlign: 'center' }}>
              <Link component={RouterLink} to="/forgot-password" sx={{ fontWeight: 600 }}>Forgot your password?</Link>
            </Typography>
          ) : (
            <Typography variant="body2" sx={{ color: '#64748b', mt: 3, textAlign: 'center' }}>
              Forgot your password or locked out? Contact the HR or ICT help desk to reset it.
            </Typography>
          )}

          <Divider sx={{ my: 3 }} />

          <Typography variant="body2" sx={{ color: '#475569', textAlign: 'center' }}>
            Looking for a job at the university?{' '}
            <Link component={RouterLink} to="/careers" sx={{ fontWeight: 600 }}>See current vacancies</Link>
          </Typography>
        </Box>
      </Box>
    </Box>
  );
}

