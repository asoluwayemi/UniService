import { usePageTitle } from '../../app/BrandingContext';
import { useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { Alert, Box, Button, Card, CardContent, Stack, TextField, Typography } from '@mui/material';
import LockIcon from '@mui/icons-material/LockOutlined';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';

export function HrStepUpPage() {
  usePageTitle('Verify your identity');
  const navigate = useNavigate();
  const location = useLocation();
  const { refreshUser } = useAuth();
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  async function handleVerify() {
    const codeToVerify = code;
    setError(null);
    setSubmitting(true);
    try {
      await httpClient.post('/api/hr/step-up/verify', { code: codeToVerify });
      await refreshUser();
      const from = (location.state as { from?: Location })?.from;
      navigate(from ? `${from.pathname}${from.search ?? ''}` : '/hr', { replace: true });
    } catch (err: unknown) {
      const message =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ??
        'Invalid code. Please try again.';
      setError(message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <Box sx={{ display: 'flex', justifyContent: 'center', py: 4 }}>
      <Card sx={{ maxWidth: 440, width: '100%' }}>
        <CardContent sx={{ p: 4 }}>
          <Stack spacing={3}>
            <Stack direction="row" spacing={2} alignItems="center">
              <Box
                sx={{
                  width: 44,
                  height: 44,
                  borderRadius: '12px',
                  bgcolor: 'primary.main',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <LockIcon sx={{ color: '#fff', fontSize: 24 }} />
              </Box>
              <Box>
                <Typography variant="h5" component="h1">Verify it’s you</Typography>
                <Typography variant="caption" color="text.secondary">The HR portal shows sensitive records, so it asks for a code each time.</Typography>
              </Box>
            </Stack>

            <Typography color="text.secondary" variant="body2">
              Enter the 6-digit verification code from your authenticator app.
            </Typography>

            {error && <Alert severity="error">{error}</Alert>}

            <TextField
              label="6-digit code"
              value={code}
              onChange={(e) => setCode(e.target.value)}
              inputProps={{ maxLength: 6, inputMode: 'numeric' }}
              autoFocus
              fullWidth
              sx={{ '& .MuiOutlinedInput-root': { borderRadius: '12px' } }}
            />

            <Button
              variant="contained"
              size="large"
              disabled={submitting || code.length !== 6}
              onClick={() => handleVerify()}
              sx={{ py: 1.4, borderRadius: '12px' }}
            >
              {submitting ? 'Verifying…' : 'Verify'}
            </Button>
          </Stack>
        </CardContent>
      </Card>
    </Box>
  );
}
