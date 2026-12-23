import { Component, Suspense, type ErrorInfo, type ReactNode } from 'react';
import { Box, Button, CircularProgress, Stack, Typography } from '@mui/material';
import { LoadingState } from './PageStates';

type Props = { children: ReactNode; fullPage?: boolean; resetKey?: string };
type State = { failed: boolean };

/** Shows a loader while a page's code downloads, and a way out if it cannot be loaded. */
export class PageLoadBoundary extends Component<Props, State> {
  state: State = { failed: false };

  static getDerivedStateFromError(): State {
    return { failed: true };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('Page failed to load', error, info.componentStack);
  }

  componentDidUpdate(prev: Props) {
    // Moving to another page gives that page a fresh try.
    if (this.state.failed && prev.resetKey !== this.props.resetKey) this.setState({ failed: false });
  }

  render() {
    const { fullPage, children } = this.props;
    if (this.state.failed) {
      return (
        <Stack role="alert" alignItems="center" justifyContent="center" spacing={2}
          sx={{ minHeight: fullPage ? '100vh' : 320, textAlign: 'center', px: 3 }}>
          <Typography variant="h6">This page couldn't be loaded</Typography>
          <Typography color="text.secondary" sx={{ maxWidth: 420 }}>
            Check your internet connection, then reload. If UniService was just updated, reloading gets the new version.
          </Typography>
          <Button variant="contained" onClick={() => window.location.reload()}>Reload</Button>
        </Stack>
      );
    }
    const fallback = fullPage ? (
      <Box role="status" aria-label="Loading" sx={{ minHeight: '100vh', display: 'grid', placeItems: 'center' }}>
        <CircularProgress />
      </Box>
    ) : (
      <LoadingState />
    );
    return <Suspense fallback={fallback}>{children}</Suspense>;
  }
}
