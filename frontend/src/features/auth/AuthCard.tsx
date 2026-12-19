import type { ReactNode } from 'react';
import { Box, Stack, Typography } from '@mui/material';
import { useBranding } from '../../app/BrandingContext';
import { BrandMark as AppBrandMark } from '../../components/BrandMark';
import { shell } from '../../theme';

export const authFieldSx = { '& .MuiOutlinedInput-root': { borderRadius: '10px' } };

export const authButtonSx = {
  py: 1.4, borderRadius: '10px', fontWeight: 600, fontSize: '0.95rem', textTransform: 'none',
  bgcolor: 'primary.main',
  '&:hover': { bgcolor: 'primary.dark' },
  '&.Mui-disabled': { color: '#ffffff', bgcolor: 'primary.main', opacity: 0.75 },
} as const;

export function BrandMark({ size }: { size: number }) {
  return <AppBrandMark size={size} />;
}

/** The university's mark and name, as shown at the top of the signed-out pages. */
export function BrandLockup({ size = 38 }: { size?: number }) {
  const { branding } = useBranding();
  return (
    <Stack direction="row" alignItems="center" spacing={1.5}>
      <AppBrandMark size={size} />
      <Box sx={{ minWidth: 0 }}>
        <Typography variant="h6" sx={{ fontWeight: 700, color: '#0f172a', lineHeight: 1.2 }}>{branding.name}</Typography>
        {branding.tagline && (
          <Typography variant="body2" color="text.secondary" noWrap>{branding.tagline}</Typography>
        )}
      </Box>
    </Stack>
  );
}

/** Centred card used by the signed-out account pages (forgot and reset password). */
export function AuthCard({ title, subtitle, children }: { title: string; subtitle?: string; children: ReactNode }) {
  return (
    <Box
      component="main"
      sx={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', p: { xs: 2, sm: 4 }, bgcolor: shell.canvas }}
    >
      <Box
        sx={{
          width: '100%', maxWidth: 440, bgcolor: '#ffffff', borderRadius: '16px', p: { xs: 3, sm: 5 },
          border: `1px solid ${shell.border}`, boxShadow: '0 12px 40px rgba(15, 23, 42, 0.06)',
        }}
      >
        <Box sx={{ mb: 4 }}>
          <BrandLockup />
        </Box>
        <Typography component="h1" sx={{ fontSize: '1.6rem', fontWeight: 700, color: '#0f172a', letterSpacing: -0.4 }}>
          {title}
        </Typography>
        {subtitle && <Typography sx={{ color: '#64748b', mt: 0.75, mb: 3.5 }}>{subtitle}</Typography>}
        {!subtitle && <Box sx={{ mb: 3 }} />}
        {children}
      </Box>
    </Box>
  );
}

export function errorMessageOf(e: unknown, fallback: string): string {
  const response = (e as { response?: { data?: { message?: string; errors?: Record<string, string> } } }).response;
  if (!response) return 'We could not reach the server. Check your connection and try again.';
  const firstFieldError = response.data?.errors && Object.values(response.data.errors)[0];
  return firstFieldError || response.data?.message || fallback;
}
