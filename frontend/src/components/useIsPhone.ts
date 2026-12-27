import { useMediaQuery } from '@mui/material';
import { useTheme } from '@mui/material/styles';

/** True on phone-sized screens (narrower than the theme's `sm` breakpoint, 600px). */
export function useIsPhone(): boolean {
  const theme = useTheme();
  // noSsr: decide on the first render, so a phone never briefly draws (and loads) the desktop view.
  return useMediaQuery(theme.breakpoints.down('sm'), { noSsr: true });
}
