import { useEffect, useState, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { Alert, Box, Button, Stack, TextField, Typography } from '@mui/material';
import VerifiedIcon from '@mui/icons-material/VerifiedOutlined';
import GppBadIcon from '@mui/icons-material/GppBadOutlined';
import { httpClient } from '../../app/httpClient';
import { usePageTitle } from '../../app/BrandingContext';
import { AuthCard, authButtonSx, authFieldSx } from '../auth/AuthCard';
import { PhotoBox } from './PhotoBox';
import { formatDate, useApiImage, type CardVerification } from './types';

const STOPPED: Record<string, string> = {
  LOST: 'This card has been reported lost',
  CANCELLED: 'This card has been cancelled',
  REPLACED: 'This card has been replaced by a newer one',
  EXPIRED: 'This card has expired',
};

/** Public page opened by scanning an ID card's QR code: says whether the card is valid and shows its photo. */
export function VerifyCardPage() {
  usePageTitle('Check an ID card');
  const { code } = useParams<{ code?: string }>();
  const navigate = useNavigate();
  const [input, setInput] = useState(code ?? '');
  const [result, setResult] = useState<CardVerification | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const photo = useApiImage(result?.hasPhoto && code ? `/api/id-cards/verify/${encodeURIComponent(code)}/photo` : null);

  useEffect(() => {
    setInput(code ?? '');
    setResult(null);
    setError(null);
    if (!code) return;
    setLoading(true);
    httpClient
      .get<CardVerification>(`/api/id-cards/verify/${encodeURIComponent(code)}`)
      .then((r) => setResult(r.data))
      .catch(() => setError('We could not check the card just now. Please try again.'))
      .finally(() => setLoading(false));
  }, [code]);

  function submit(e: FormEvent) {
    e.preventDefault();
    const clean = input.toUpperCase().replace(/[^A-Z0-9]/g, '');
    if (clean) navigate(`/card/${clean}`);
  }

  return (
    <AuthCard
      title="Check an ID card"
      subtitle="Scan the QR code on the back of a staff ID card, or enter the code printed under it."
    >
      <Box component="form" onSubmit={submit}>
        <Stack spacing={2}>
          <TextField
            label="Card code"
            value={input}
            onChange={(e) => setInput(e.target.value)}
            sx={authFieldSx}
            slotProps={{ htmlInput: { style: { fontFamily: 'monospace', letterSpacing: 2, textTransform: 'uppercase' }, maxLength: 20 } }}
          />
          <Button type="submit" variant="contained" disabled={loading || !input.trim()} sx={authButtonSx}>
            Check card
          </Button>
        </Stack>
      </Box>
      {error && <Alert severity="error" sx={{ mt: 3 }}>{error}</Alert>}
      {result?.status === 'VALID' && (
        <Alert icon={<VerifiedIcon />} severity="success" sx={{ mt: 3 }}>
          <Typography sx={{ fontWeight: 700 }}>Valid staff ID card</Typography>
          <Stack direction="row" spacing={2} sx={{ mt: 1 }}>
            <PhotoBox src={photo} width={84} label={`Photo of ${result.staffName}`} />
            <Box>
              <Typography variant="body2" sx={{ fontWeight: 600 }}>{result.staffName}</Typography>
              <Typography variant="body2">{result.staffNumber}</Typography>
              {result.designation && <Typography variant="body2">{result.designation}</Typography>}
              {result.unitName && <Typography variant="body2">{result.unitName}</Typography>}
              <Typography variant="body2" sx={{ mt: 0.5 }}>
                {result.institution} · valid until {formatDate(result.expiresOn)}
              </Typography>
            </Box>
          </Stack>
          <Typography variant="body2" sx={{ mt: 1 }}>
            Check that the photo and name match the card and the person holding it.
          </Typography>
        </Alert>
      )}
      {result && STOPPED[result.status] && (
        <Alert icon={<GppBadIcon />} severity="error" sx={{ mt: 3 }}>
          <Typography sx={{ fontWeight: 700 }}>{STOPPED[result.status]}</Typography>
          <Typography variant="body2">
            Card {result.cardNumber} ({result.staffName}) is not valid and should not be accepted as proof of employment at{' '}
            {result.institution}.
          </Typography>
        </Alert>
      )}
      {result?.status === 'NOT_FOUND' && (
        <Alert icon={<GppBadIcon />} severity="warning" sx={{ mt: 3 }}>
          <Typography sx={{ fontWeight: 700 }}>No card has this code</Typography>
          <Typography variant="body2">
            Check the code and try again. If it still is not found, the card was not issued by {result.institution}.
          </Typography>
        </Alert>
      )}
    </AuthCard>
  );
}
