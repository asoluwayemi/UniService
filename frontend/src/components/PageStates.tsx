import type { ReactNode } from 'react';
import { Box, Card, CardContent, Skeleton, Stack, Typography } from '@mui/material';
import InboxOutlinedIcon from '@mui/icons-material/InboxOutlined';

/** Placeholder shown while a page's data loads, shaped like the content that is coming. */
export function LoadingState({ variant = 'table', rows = 5 }: { variant?: 'table' | 'cards' | 'detail'; rows?: number }) {
  if (variant === 'cards') {
    return (
      <Box role="status" aria-label="Loading" sx={{ display: 'grid', gap: 2, gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr', lg: 'repeat(3, 1fr)' } }}>
        {Array.from({ length: Math.max(3, Math.min(rows, 6)) }).map((_, i) => (
          <Card key={i}>
            <CardContent>
              <Skeleton width="40%" />
              <Skeleton variant="text" sx={{ fontSize: '1.6rem' }} width="60%" />
              <Skeleton width="80%" />
            </CardContent>
          </Card>
        ))}
      </Box>
    );
  }
  if (variant === 'detail') {
    return (
      <Card role="status" aria-label="Loading">
        <CardContent>
          <Stack direction="row" spacing={2} alignItems="center" sx={{ mb: 2 }}>
            <Skeleton variant="circular" width={56} height={56} />
            <Box sx={{ flexGrow: 1 }}>
              <Skeleton width="30%" sx={{ fontSize: '1.2rem' }} />
              <Skeleton width="45%" />
            </Box>
          </Stack>
          {Array.from({ length: rows }).map((_, i) => (
            <Skeleton key={i} width={`${70 + ((i * 13) % 30)}%`} />
          ))}
        </CardContent>
      </Card>
    );
  }
  return (
    <Card role="status" aria-label="Loading">
      <Box sx={{ px: 2, py: 1.5, borderBottom: 1, borderColor: 'divider' }}>
        <Skeleton width="25%" />
      </Box>
      {Array.from({ length: rows }).map((_, i) => (
        <Stack key={i} direction="row" spacing={2} sx={{ px: 2, py: 1.25, borderBottom: i < rows - 1 ? 1 : 0, borderColor: 'divider' }}>
          <Skeleton width="28%" />
          <Skeleton width="22%" />
          <Skeleton width="18%" />
          <Skeleton width="12%" />
        </Stack>
      ))}
    </Card>
  );
}

interface EmptyStateProps {
  title: string;
  description?: ReactNode;
  icon?: ReactNode;
  action?: ReactNode;
  /** Render without its own card, for use inside an existing card or table. */
  bare?: boolean;
}

/** What a list shows when it has nothing in it: what the list is for and, where it helps, what to do next. */
export function EmptyState({ title, description, icon, action, bare = false }: EmptyStateProps) {
  const body = (
    <Stack alignItems="center" spacing={1} sx={{ py: 5, px: 2, textAlign: 'center' }}>
      <Box sx={{ color: 'text.disabled', '& svg': { fontSize: 40 } }}>{icon ?? <InboxOutlinedIcon />}</Box>
      <Typography variant="subtitle1" component="p">
        {title}
      </Typography>
      {description && (
        <Typography variant="body2" color="text.secondary" component="div" sx={{ maxWidth: 440 }}>
          {description}
        </Typography>
      )}
      {action && <Box sx={{ pt: 1 }}>{action}</Box>}
    </Stack>
  );
  return bare ? body : <Card>{body}</Card>;
}
