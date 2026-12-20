import { Box, Typography } from '@mui/material';
import PersonIcon from '@mui/icons-material/PersonOutline';

/** A passport-shaped (3:4) frame showing a photo, or a placeholder when there is none. */
export function PhotoBox({ src, width = 96, label = 'Photo' }: { src: string | null; width?: number; label?: string }) {
  return (
    <Box
      sx={{
        width,
        height: Math.round((width * 4) / 3),
        borderRadius: 1,
        border: 1,
        borderColor: 'divider',
        overflow: 'hidden',
        bgcolor: 'action.hover',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
      }}
    >
      {src ? (
        <Box component="img" src={src} alt={label} sx={{ width: '100%', height: '100%', objectFit: 'cover' }} />
      ) : (
        <Box sx={{ textAlign: 'center', color: 'text.secondary' }}>
          <PersonIcon />
          <Typography variant="caption" display="block">
            No photo
          </Typography>
        </Box>
      )}
    </Box>
  );
}
