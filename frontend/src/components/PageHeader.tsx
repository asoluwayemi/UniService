import type { ReactNode } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import { Box, Button, Stack, Typography } from '@mui/material';
import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { usePageTitle } from '../app/BrandingContext';

interface PageHeaderProps {
  title: string;
  subtitle?: ReactNode;
  /** Buttons shown on the right of the title. */
  actions?: ReactNode;
  /** A link back to the list this page was opened from. */
  back?: { to: string; label: string };
  /** Overrides the browser tab title when it should differ from the heading. */
  documentTitle?: string;
  /** Space below the header; pass 0 inside a Stack that already spaces its children. */
  mb?: number;
}

/** The heading every page starts with: title, a line of explanation and the page's main actions. */
export function PageHeader({ title, subtitle, actions, back, documentTitle, mb = 3 }: PageHeaderProps) {
  usePageTitle(documentTitle ?? title);
  return (
    <Box sx={{ mb }}>
      {back && (
        <Button
          component={RouterLink}
          to={back.to}
          startIcon={<ArrowBackIcon fontSize="small" />}
          sx={{ mb: 1, ml: -1, color: 'text.secondary', fontWeight: 500 }}
        >
          {back.label}
        </Button>
      )}
      <Stack
        direction={{ xs: 'column', sm: 'row' }}
        spacing={2}
        alignItems={{ xs: 'flex-start', sm: 'flex-start' }}
        justifyContent="space-between"
      >
        <Box sx={{ minWidth: 0 }}>
          <Typography variant="h4" component="h1" sx={{ fontWeight: 700 }}>
            {title}
          </Typography>
          {subtitle && (
            <Typography variant="body1" color="text.secondary" component="div" sx={{ mt: 0.5, maxWidth: 820 }}>
              {subtitle}
            </Typography>
          )}
        </Box>
        {actions && (
          <Stack direction="row" spacing={1} sx={{ flexShrink: 0, flexWrap: 'wrap', rowGap: 1 }}>
            {actions}
          </Stack>
        )}
      </Stack>
    </Box>
  );
}
