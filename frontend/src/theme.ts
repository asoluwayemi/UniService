import { alpha, createTheme, darken } from '@mui/material/styles';

export const DEFAULT_PRIMARY = '#1d4ed8';

/** Neutral greys used across the app shell, so pages look the same whatever the university's colour is. */
export const shell = {
  sidebar: '#0f172a',
  sidebarRaised: '#1e293b',
  sidebarText: '#cbd5e1',
  sidebarMuted: '#64748b',
  border: '#e4e7ec',
  borderStrong: '#d0d5dd',
  canvas: '#f6f7f9',
};

const ink = { strong: '#101828', body: '#344054', muted: '#667085' };

const fontFamily = ['"Inter Variable"', 'Inter', '-apple-system', 'BlinkMacSystemFont', '"Segoe UI"', 'Roboto', 'Arial', 'sans-serif'].join(',');

/** Soft, readable status colours: a light tint with dark text instead of a solid block. */
const SOFT_CHIP_COLOURS = ['primary', 'secondary', 'success', 'warning', 'error', 'info'] as const;

/** The app theme, drawn in the university's own colour (set by an administrator under Settings › Branding). */
export function createAppTheme(primary: string = DEFAULT_PRIMARY) {
  const focusRing = `0 0 0 3px ${alpha(primary, 0.18)}`;
  const base = createTheme({
    palette: {
      primary: { main: primary, contrastText: '#ffffff' },
      secondary: { main: '#475467', contrastText: '#ffffff' },
      success: { main: '#079455', light: '#47cd89', dark: '#067647' },
      warning: { main: '#dc6803', light: '#fdb022', dark: '#b54708' },
      error: { main: '#d92d20', light: '#f97066', dark: '#b42318' },
      info: { main: '#0086c9', light: '#36bffa', dark: '#026aa2' },
      background: { default: shell.canvas, paper: '#ffffff' },
      divider: shell.border,
      text: { primary: ink.strong, secondary: ink.muted },
      action: { hover: alpha('#101828', 0.04), selected: alpha(primary, 0.08) },
    },
    shape: { borderRadius: 10 },
    typography: {
      fontFamily,
      fontSize: 14,
      h1: { fontSize: '2.25rem', fontWeight: 700, letterSpacing: '-0.025em', lineHeight: 1.2 },
      h2: { fontSize: '1.875rem', fontWeight: 700, letterSpacing: '-0.025em', lineHeight: 1.25 },
      h3: { fontSize: '1.5rem', fontWeight: 650, letterSpacing: '-0.02em', lineHeight: 1.3 },
      h4: { fontSize: '1.375rem', fontWeight: 650, letterSpacing: '-0.02em', lineHeight: 1.3 },
      h5: { fontSize: '1.0625rem', fontWeight: 650, letterSpacing: '-0.01em', lineHeight: 1.4 },
      h6: { fontSize: '0.9375rem', fontWeight: 600, letterSpacing: '-0.005em', lineHeight: 1.45 },
      subtitle1: { fontSize: '0.875rem', fontWeight: 600, lineHeight: 1.5 },
      subtitle2: { fontSize: '0.8125rem', fontWeight: 600, lineHeight: 1.5 },
      body1: { fontSize: '0.875rem', lineHeight: 1.55 },
      body2: { fontSize: '0.8125rem', lineHeight: 1.5 },
      button: { fontSize: '0.8125rem', fontWeight: 600, textTransform: 'none', letterSpacing: 0 },
      caption: { fontSize: '0.75rem', lineHeight: 1.45 },
      overline: { fontSize: '0.6875rem', fontWeight: 600, letterSpacing: '0.08em', lineHeight: 1.6 },
    },
  });

  return createTheme(base, {
    components: {
      MuiCssBaseline: {
        styleOverrides: {
          body: {
            color: ink.strong,
            WebkitFontSmoothing: 'antialiased',
            MozOsxFontSmoothing: 'grayscale',
            // Phones: never scroll the whole page sideways; wide tables scroll inside their own container.
            [base.breakpoints.down('sm')]: { overflowX: 'hidden' },
          },
          '::selection': { backgroundColor: alpha(primary, 0.18) },
          '*': { scrollbarWidth: 'thin', scrollbarColor: `${shell.borderStrong} transparent` },
        },
      },
      MuiPaper: {
        styleOverrides: {
          root: { backgroundImage: 'none' },
          elevation1: { boxShadow: '0 1px 2px rgba(16, 24, 40, 0.05)', border: `1px solid ${shell.border}` },
          elevation8: { boxShadow: '0 12px 16px -4px rgba(16, 24, 40, 0.08), 0 4px 6px -2px rgba(16, 24, 40, 0.03)', border: `1px solid ${shell.border}` },
        },
      },
      MuiCard: {
        defaultProps: { elevation: 0 },
        styleOverrides: {
          root: { border: `1px solid ${shell.border}`, borderRadius: 12, boxShadow: '0 1px 2px rgba(16, 24, 40, 0.04)' },
        },
      },
      MuiCardContent: { styleOverrides: { root: { padding: 20, '&:last-child': { paddingBottom: 20 } } } },
      MuiCardHeader: {
        styleOverrides: {
          root: { padding: '16px 20px' },
          title: { fontSize: '0.9375rem', fontWeight: 600 },
          subheader: { fontSize: '0.8125rem' },
        },
      },
      MuiButton: {
        defaultProps: { size: 'small', disableElevation: true },
        styleOverrides: {
          root: { borderRadius: 8, fontWeight: 600, whiteSpace: 'nowrap', '&.Mui-focusVisible': { boxShadow: focusRing } },
          sizeSmall: { padding: '6px 12px', minHeight: 34 },
          sizeMedium: { padding: '8px 16px', minHeight: 38 },
          sizeLarge: { padding: '10px 20px', minHeight: 44, fontSize: '0.875rem' },
          containedPrimary: { '&:hover': { backgroundColor: darken(primary, 0.12) } },
          outlined: {
            borderColor: shell.borderStrong,
            backgroundColor: '#fff',
            boxShadow: '0 1px 2px rgba(16, 24, 40, 0.05)',
            '&:hover': { borderColor: shell.borderStrong, backgroundColor: '#f9fafb' },
          },
          outlinedPrimary: { color: ink.body },
          outlinedInherit: { color: ink.body },
          text: { '&:hover': { backgroundColor: alpha(primary, 0.06) } },
        },
      },
      MuiIconButton: {
        defaultProps: { size: 'small' },
        styleOverrides: { root: { borderRadius: 8, '&.Mui-focusVisible': { boxShadow: focusRing } } },
      },
      MuiTextField: { defaultProps: { size: 'small' } },
      MuiFormControl: { defaultProps: { size: 'small' } },
      MuiSelect: { defaultProps: { size: 'small' } },
      MuiInputBase: { styleOverrides: { input: { fontSize: '0.875rem' } } },
      MuiOutlinedInput: {
        styleOverrides: {
          root: {
            borderRadius: 8,
            backgroundColor: '#fff',
            '& .MuiOutlinedInput-notchedOutline': { borderColor: shell.borderStrong },
            '&:hover:not(.Mui-disabled):not(.Mui-error) .MuiOutlinedInput-notchedOutline': { borderColor: '#98a2b3' },
            '&.Mui-focused': { boxShadow: focusRing },
            '&.Mui-focused .MuiOutlinedInput-notchedOutline': { borderWidth: 1, borderColor: primary },
            '&.Mui-disabled': { backgroundColor: '#f9fafb' },
          },
        },
      },
      MuiInputLabel: { styleOverrides: { root: { fontSize: '0.875rem', color: ink.muted } } },
      MuiFormHelperText: { styleOverrides: { root: { marginLeft: 2, fontSize: '0.75rem' } } },
      MuiAppBar: { styleOverrides: { root: { boxShadow: 'none' } } },
      MuiChip: {
        defaultProps: { size: 'small' },
        styleOverrides: {
          root: ({ ownerState }: { ownerState: { color?: string; variant?: string } }) => {
            const colour = ownerState.color ?? 'default';
            const soft = ownerState.variant !== 'outlined' && (SOFT_CHIP_COLOURS as readonly string[]).includes(colour);
            const p = soft ? base.palette[colour as (typeof SOFT_CHIP_COLOURS)[number]] : null;
            return {
              fontWeight: 600,
              borderRadius: 6,
              ...(p && {
                backgroundColor: alpha(p.main, 0.1),
                color: p.dark,
                '& .MuiChip-icon': { color: p.main },
                '&.MuiChip-clickable:hover': { backgroundColor: alpha(p.main, 0.16) },
              }),
            };
          },
          sizeSmall: { height: 24 },
          labelSmall: { paddingLeft: 8, paddingRight: 8, fontSize: '0.75rem' },
          filled: { '&.MuiChip-colorDefault': { backgroundColor: '#f2f4f7', color: ink.body } },
          outlined: { borderColor: shell.borderStrong },
        },
      },
      MuiTabs: {
        styleOverrides: {
          root: { minHeight: 44, borderBottom: `1px solid ${shell.border}` },
          indicator: { height: 2, borderRadius: 2 },
        },
      },
      MuiTab: {
        styleOverrides: {
          root: {
            textTransform: 'none',
            fontWeight: 600,
            fontSize: '0.8125rem',
            minHeight: 44,
            minWidth: 0,
            padding: '10px 4px',
            marginRight: 20,
            color: ink.muted,
            '&.Mui-selected': { color: primary },
          },
        },
      },
      MuiTable: { defaultProps: { size: 'small' } },
      MuiTableContainer: { styleOverrides: { root: { borderRadius: 'inherit' } } },
      MuiTableCell: {
        styleOverrides: {
          root: { fontSize: '0.8125rem', padding: '11px 16px', borderColor: shell.border, fontVariantNumeric: 'tabular-nums' },
          head: {
            fontSize: '0.75rem',
            fontWeight: 600,
            color: ink.muted,
            letterSpacing: '0.01em',
            backgroundColor: '#f9fafb',
            whiteSpace: 'nowrap',
          },
          sizeSmall: { padding: '10px 16px' },
        },
      },
      MuiTableRow: {
        styleOverrides: {
          root: {
            '&:last-child td': { borderBottom: 0 },
            '&.MuiTableRow-hover:hover': { backgroundColor: '#f9fafb' },
          },
        },
      },
      MuiTablePagination: { styleOverrides: { root: { borderTop: `1px solid ${shell.border}` } } },
      MuiDialog: {
        styleOverrides: {
          paper: {
            borderRadius: 14,
            boxShadow: '0 24px 48px -12px rgba(16, 24, 40, 0.18)',
            // Phones: forms and detail dialogs fill the screen; small confirmations (maxWidth "xs") stay a card.
            [base.breakpoints.down('sm')]: {
              '&:not(.MuiDialog-paperWidthXs)': { margin: 0, width: '100%', maxWidth: '100%', height: '100%', maxHeight: '100%', borderRadius: 0 },
            },
          },
        },
      },
      MuiDialogTitle: { styleOverrides: { root: { fontWeight: 650, fontSize: '1.0625rem', padding: '20px 24px 8px' } } },
      MuiDialogContent: { styleOverrides: { root: { padding: '8px 24px 16px' } } },
      MuiDialogActions: {
        styleOverrides: { root: { padding: '12px 24px 20px', gap: 8, '& > :not(style) ~ :not(style)': { marginLeft: 0 } } },
      },
      MuiAlert: {
        styleOverrides: {
          root: { borderRadius: 10, fontSize: '0.8125rem', alignItems: 'flex-start' },
          standardInfo: { border: `1px solid ${alpha('#0086c9', 0.2)}` },
          standardSuccess: { border: `1px solid ${alpha('#079455', 0.2)}` },
          standardWarning: { border: `1px solid ${alpha('#dc6803', 0.22)}` },
          standardError: { border: `1px solid ${alpha('#d92d20', 0.2)}` },
        },
      },
      MuiListItemText: {
        styleOverrides: { primary: { fontSize: '0.875rem' }, secondary: { fontSize: '0.8125rem' } },
      },
      MuiMenuItem: {
        styleOverrides: { root: { fontSize: '0.875rem', minHeight: 'auto', borderRadius: 6, margin: '0 6px', padding: '8px 10px' } },
      },
      MuiMenu: { styleOverrides: { list: { padding: '6px 0' } } },
      MuiAutocomplete: { styleOverrides: { listbox: { padding: 6, '& .MuiAutocomplete-option': { borderRadius: 6 } } } },
      MuiTooltip: {
        defaultProps: { arrow: true },
        styleOverrides: { tooltip: { fontSize: '0.75rem', backgroundColor: ink.strong, padding: '6px 10px' }, arrow: { color: ink.strong } },
      },
      MuiLinearProgress: { styleOverrides: { root: { borderRadius: 4, height: 6, backgroundColor: '#eaecf0' }, bar: { borderRadius: 4 } } },
      MuiSkeleton: { styleOverrides: { root: { backgroundColor: '#eef0f3' } } },
      MuiDivider: { styleOverrides: { root: { borderColor: shell.border } } },
      MuiLink: { defaultProps: { underline: 'hover' }, styleOverrides: { root: { fontWeight: 500 } } },
      MuiBreadcrumbs: { styleOverrides: { separator: { color: '#98a2b3' } } },
      MuiAvatar: { styleOverrides: { root: { fontWeight: 600 } } },
      MuiSwitch: {
        styleOverrides: {
          switchBase: { '&.Mui-checked + .MuiSwitch-track': { opacity: 1 } },
          track: { backgroundColor: '#d0d5dd', opacity: 1 },
        },
      },
    },
  });
}

export const theme = createAppTheme();
