import { alpha, createTheme } from '@mui/material/styles';

export const DEFAULT_PRIMARY = '#1d4ed8';

/** Neutral greys used across the app shell, so pages look the same whatever the university's colour is. */
export const shell = {
  sidebar: '#0f172a',
  sidebarRaised: '#1e293b',
  sidebarText: '#cbd5e1',
  sidebarMuted: '#64748b',
  border: '#e2e8f0',
  canvas: '#f8fafc',
};

/** The app theme, drawn in the university's own colour (set by an administrator under Settings › Branding). */
export function createAppTheme(primary: string = DEFAULT_PRIMARY) {
  return createTheme({
    palette: {
      primary: { main: primary, contrastText: '#ffffff' },
      secondary: { main: '#475569', contrastText: '#ffffff' },
      success: { main: '#059669', light: '#34d399', dark: '#047857' },
      warning: { main: '#d97706', light: '#fbbf24', dark: '#b45309' },
      error: { main: '#dc2626', light: '#f87171', dark: '#b91c1c' },
      info: { main: '#0284c7', light: '#38bdf8', dark: '#0369a1' },
      background: { default: shell.canvas, paper: '#ffffff' },
      divider: shell.border,
      text: { primary: '#0f172a', secondary: '#64748b' },
    },
    shape: { borderRadius: 10 },
    typography: {
      fontFamily: ['Inter', '-apple-system', 'BlinkMacSystemFont', '"Segoe UI"', 'Roboto', 'Arial', 'sans-serif'].join(','),
      fontSize: 13,
      h1: { fontSize: '2.25rem', fontWeight: 700, letterSpacing: '-0.02em' },
      h2: { fontSize: '1.875rem', fontWeight: 700, letterSpacing: '-0.02em' },
      h3: { fontSize: '1.5rem', fontWeight: 700, letterSpacing: '-0.01em' },
      h4: { fontSize: '1.25rem', fontWeight: 700, letterSpacing: '-0.01em' },
      h5: { fontSize: '1.05rem', fontWeight: 700 },
      h6: { fontSize: '0.95rem', fontWeight: 600 },
      subtitle1: { fontSize: '0.875rem', fontWeight: 600 },
      subtitle2: { fontSize: '0.8rem', fontWeight: 600 },
      body1: { fontSize: '0.85rem' },
      body2: { fontSize: '0.78rem' },
      button: { fontSize: '0.8rem' },
      caption: { fontSize: '0.7rem' },
      overline: { fontSize: '0.65rem', fontWeight: 600, letterSpacing: '0.08em' },
    },
    components: {
      MuiPaper: {
        styleOverrides: {
          root: { backgroundImage: 'none' },
          elevation1: { boxShadow: '0 1px 2px rgba(15, 23, 42, 0.06)', border: `1px solid ${shell.border}` },
        },
      },
      MuiButton: {
        defaultProps: { size: 'small', disableElevation: true },
        styleOverrides: { root: { textTransform: 'none', fontWeight: 600, borderRadius: 8 } },
      },
      MuiIconButton: { defaultProps: { size: 'small' } },
      MuiTextField: { defaultProps: { size: 'small' } },
      MuiFormControl: { defaultProps: { size: 'small' } },
      MuiSelect: { defaultProps: { size: 'small' } },
      MuiAppBar: { styleOverrides: { root: { boxShadow: 'none' } } },
      MuiCard: {
        defaultProps: { elevation: 0 },
        styleOverrides: { root: { border: `1px solid ${shell.border}`, borderRadius: 12 } },
      },
      MuiChip: {
        defaultProps: { size: 'small' },
        styleOverrides: { root: { fontWeight: 600, borderRadius: 6 } },
      },
      MuiTab: { styleOverrides: { root: { textTransform: 'none', fontWeight: 600, minHeight: 44 } } },
      MuiTabs: { styleOverrides: { root: { minHeight: 44 } } },
      MuiTable: { defaultProps: { size: 'small' } },
      MuiTableCell: {
        styleOverrides: {
          root: { fontSize: '0.8rem', padding: '8px 12px', borderColor: shell.border },
          head: {
            fontSize: '0.7rem',
            fontWeight: 600,
            color: '#475569',
            textTransform: 'uppercase',
            letterSpacing: '0.04em',
            backgroundColor: shell.canvas,
          },
        },
      },
      MuiTableRow: {
        styleOverrides: { root: { '&.MuiTableRow-hover:hover': { backgroundColor: alpha(primary, 0.04) } } },
      },
      MuiDialogTitle: { styleOverrides: { root: { fontWeight: 700, fontSize: '1.05rem' } } },
      MuiListItemText: {
        styleOverrides: { primary: { fontSize: '0.85rem' }, secondary: { fontSize: '0.75rem' } },
      },
      MuiInputBase: { styleOverrides: { input: { fontSize: '0.85rem' } } },
      MuiMenuItem: { styleOverrides: { root: { fontSize: '0.85rem', minHeight: 'auto' } } },
      MuiTooltip: { styleOverrides: { tooltip: { fontSize: '0.7rem' } } },
    },
  });
}

export const theme = createAppTheme();
