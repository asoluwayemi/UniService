import { Alert, Button, Stack } from '@mui/material';
import InstallMobileIcon from '@mui/icons-material/InstallMobile';
import { useInstallPrompt } from '../../app/pwa';

/** Offers to add UniService to the home screen, where the browser can (shown on the phone home only). */
export function InstallAppHint() {
  const { mode, install, dismiss } = useInstallPrompt();
  if (!mode) return null;
  return (
    <Alert severity="info" icon={<InstallMobileIcon fontSize="inherit" />} onClose={mode === 'ios' ? dismiss : undefined}>
      {mode === 'prompt' ? (
        <>
          Install UniService on your phone to open it straight from your home screen.
          <Stack direction="row" spacing={1} sx={{ mt: 1 }}>
            <Button variant="contained" size="small" onClick={() => void install()}>Install app</Button>
            <Button size="small" color="inherit" onClick={dismiss}>Not now</Button>
          </Stack>
        </>
      ) : (
        'Add UniService to your home screen: tap Share, then “Add to Home Screen”.'
      )}
    </Alert>
  );
}
