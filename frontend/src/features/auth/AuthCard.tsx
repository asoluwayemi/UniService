import type { ReactNode } from 'react';
import { Box, Stack, Typography } from '@mui/material';
import SchoolIcon from '@mui/icons-material/School';

export const BRAND_GRADIENT = 'linear-gradient(135deg, #6366f1 0%, #d946ef 100%)';

export const authFieldSx = { '& .MuiOutlinedInput-root': { borderRadius: '12px' } };

export const authButtonSx = {
  py: 1.5, borderRadius: '12px', fontWeight: 700, fontSize: '1rem', textTransform: 'none',
  background: 'linear-gradient(135deg, #4f46e5 0%, #7c3aed 100%)',
  boxShadow: '0 10px 24px rgba(79, 70, 229, 0.30)',
  '&:hover': { background: 'linear-gradient(135deg, #4338ca 0%, #6d28d9 100%)' },
  '&.Mui-disabled': { color: '#ffffff', opacity: 0.8 },
} as const;

export function BrandMark({ size }: { size: number }) {
  return (
    <Box
      sx={{
        width: size, height: size, borderRadius: '12px', background: BRAND_GRADIENT, display: 'grid', placeItems: 'center',
        boxShadow: '0 8px 24px rgba(99, 102, 241, 0.35)', flex: '0 0 auto',
      }}
    >
      <SchoolIcon sx={{ color: '#fff', fontSize: size * 0.58 }} />
    </Box>
  );
}

/** Centred card used by the signed-out account pages (forgot and reset password). */
export function AuthCard({ title, subtitle, children }: { title: string; subtitle?: string; children: ReactNode }) {
  return (
    <Box
      component="main"
      sx={{
        minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', p: { xs: 2, sm: 4 },
        background:
          'radial-gradient(circle at 15% 15%, rgba(99,102,241,0.10) 0%, transparent 40%), ' +
          'radial-gradient(circle at 85% 85%, rgba(217,70,239,0.08) 0%, transparent 40%), #f8fafc',
      }}
    >
      <Box
        sx={{
          width: '100%', maxWidth: 440, bgcolor: '#ffffff', borderRadius: '20px', p: { xs: 3, sm: 5 },
          border: '1px solid #e2e8f0', boxShadow: '0 24px 60px rgba(15, 23, 42, 0.08)',
        }}
      >
        <Stack direction="row" alignItems="center" spacing={1.5} sx={{ mb: 4 }}>
          <BrandMark size={38} />
          <Typography variant="h6" sx={{ fontWeight: 800, color: '#0f172a' }}>UniService</Typography>
        </Stack>
        <Typography component="h1" sx={{ fontSize: '1.7rem', fontWeight: 800, color: '#0f172a', letterSpacing: -0.5 }}>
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
