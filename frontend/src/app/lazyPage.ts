import { lazy, type ComponentType, type LazyExoticComponent } from 'react';

// After a deploy the old page files are gone, so a browser still running the previous version
// fails to fetch them. Reloading once picks up the new version; the timestamp stops a reload
// loop when the files are really unreachable (offline, server down).
const RELOAD_KEY = 'uniservice:chunk-reload-at';
const RELOAD_WINDOW_MS = 30_000;

export function reloadOnceForNewVersion(): boolean {
  try {
    const last = Number(sessionStorage.getItem(RELOAD_KEY) ?? 0);
    if (Date.now() - last < RELOAD_WINDOW_MS) return false;
    sessionStorage.setItem(RELOAD_KEY, String(Date.now()));
  } catch {
    return false;
  }
  window.location.reload();
  return true;
}

/** A page whose code is downloaded the first time it is opened. */
// eslint-disable-next-line @typescript-eslint/no-explicit-any
export function lazyPage<M extends Record<K, ComponentType<any>>, K extends keyof M & string>(
  load: () => Promise<M>,
  name: K,
): LazyExoticComponent<M[K]> {
  return lazy(() =>
    load().then(
      (module) => ({ default: module[name] }),
      (error: unknown) => {
        // Keep the loading state up while the page reloads; otherwise let the error boundary show it.
        if (reloadOnceForNewVersion()) return new Promise<never>(() => {});
        throw error;
      },
    ),
  );
}
