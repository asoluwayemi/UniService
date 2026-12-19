import { createContext, useCallback, useContext, useRef, useState, type ReactNode } from 'react';
import { Button, Dialog, DialogActions, DialogContent, DialogContentText, DialogTitle } from '@mui/material';

export interface ConfirmOptions {
  title: string;
  message?: ReactNode;
  confirmText?: string;
  cancelText?: string;
  /** "danger" draws the confirm button in red, for actions that remove, end or cannot be undone. */
  tone?: 'primary' | 'danger';
}

type Confirm = (options: ConfirmOptions) => Promise<boolean>;

const ConfirmContext = createContext<Confirm | null>(null);

/** Hosts one confirmation dialog for the whole app; pages ask through {@link useConfirm}. */
export function ConfirmProvider({ children }: { children: ReactNode }) {
  const [options, setOptions] = useState<ConfirmOptions | null>(null);
  const resolver = useRef<((ok: boolean) => void) | null>(null);

  const confirm = useCallback<Confirm>((o) => {
    resolver.current?.(false);
    setOptions(o);
    return new Promise<boolean>((resolve) => {
      resolver.current = resolve;
    });
  }, []);

  const close = (ok: boolean) => {
    resolver.current?.(ok);
    resolver.current = null;
    setOptions(null);
  };

  return (
    <ConfirmContext.Provider value={confirm}>
      {children}
      <Dialog open={options !== null} onClose={() => close(false)} maxWidth="xs" fullWidth aria-labelledby="confirm-title">
        {options && (
          <>
            <DialogTitle id="confirm-title">{options.title}</DialogTitle>
            {options.message && (
              <DialogContent>
                <DialogContentText component="div">{options.message}</DialogContentText>
              </DialogContent>
            )}
            <DialogActions sx={{ px: 3, pb: 2 }}>
              <Button onClick={() => close(false)} color="inherit">
                {options.cancelText ?? 'Cancel'}
              </Button>
              <Button
                onClick={() => close(true)}
                variant="contained"
                color={options.tone === 'danger' ? 'error' : 'primary'}
                autoFocus
              >
                {options.confirmText ?? 'Confirm'}
              </Button>
            </DialogActions>
          </>
        )}
      </Dialog>
    </ConfirmContext.Provider>
  );
}

/**
 * Asks the user to confirm an action: `if (await confirm({ title: 'Withdraw this request?' })) …`.
 * Outside a ConfirmProvider (for example in a unit test) it falls back to the browser's own confirm box.
 */
export function useConfirm(): Confirm {
  const ctx = useContext(ConfirmContext);
  return (
    ctx ??
    ((o: ConfirmOptions) =>
      Promise.resolve(window.confirm(typeof o.message === 'string' ? `${o.title}\n\n${o.message}` : o.title)))
  );
}
