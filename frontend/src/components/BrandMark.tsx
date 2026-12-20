import { Box, Typography } from '@mui/material';
import { initialsOf, useBranding } from '../app/BrandingContext';

interface BrandMarkProps {
  size?: number;
  /** Draw the initials tile on a dark background (sidebar) rather than a light one. */
  onDark?: boolean;
}

/** The university's logo, or its initials in the brand colour when no logo has been uploaded. */
export function BrandMark({ size = 36, onDark = false }: BrandMarkProps) {
  const { branding, logoSrc } = useBranding();
  if (logoSrc) {
    return (
      <Box
        component="img"
        src={logoSrc}
        alt={`${branding.name} logo`}
        sx={{
          width: size,
          height: size,
          objectFit: 'contain',
          borderRadius: 1.5,
          bgcolor: onDark ? '#ffffff' : 'transparent',
          p: onDark ? 0.4 : 0,
          flexShrink: 0,
        }}
      />
    );
  }
  const initials = initialsOf(branding.shortName || branding.name);
  return (
    <Box
      aria-hidden
      sx={{
        width: size,
        height: size,
        borderRadius: 1.5,
        bgcolor: 'primary.main',
        color: 'primary.contrastText',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
      }}
    >
      <Typography component="span" sx={{ fontWeight: 700, fontSize: size * (initials.length > 1 ? 0.38 : 0.5), lineHeight: 1 }}>
        {initials}
      </Typography>
    </Box>
  );
}
