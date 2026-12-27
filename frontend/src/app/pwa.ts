import { useEffect, useState } from 'react';

/** Chrome's install event; not in the DOM typings. */
export interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

const DISMISSED_KEY = 'uniservice:install-hint-dismissed';

let deferred: BeforeInstallPromptEvent | null = null;
const listeners = new Set<() => void>();
const notify = () => listeners.forEach((l) => l());

/**
 * Registers the service worker (production builds only: the dev server has no /sw.js and must not be cached)
 * and keeps the browser's install offer so the app can show its own "Install app" hint.
 */
export function setUpInstallableApp() {
  if (typeof window === 'undefined') return;
  window.addEventListener('beforeinstallprompt', (event) => {
    event.preventDefault(); // show our own hint instead of the browser's mini bar
    deferred = event as BeforeInstallPromptEvent;
    notify();
  });
  window.addEventListener('appinstalled', () => {
    deferred = null;
    notify();
  });
  if (import.meta.env.PROD && 'serviceWorker' in navigator) {
    window.addEventListener('load', () => {
      navigator.serviceWorker.register('/sw.js').catch(() => undefined); // the app works without it
    });
  }
}

/** For tests: pretend the browser offered to install the app. */
export function __setInstallPromptForTest(event: BeforeInstallPromptEvent | null) {
  deferred = event;
  notify();
}

function isStandalone(): boolean {
  return (
    (typeof window.matchMedia === 'function' && window.matchMedia('(display-mode: standalone)').matches) ||
    (navigator as Navigator & { standalone?: boolean }).standalone === true
  );
}

function isIosSafari(): boolean {
  const ua = navigator.userAgent;
  return /iPhone|iPad|iPod/.test(ua) && /Safari/.test(ua) && !/CriOS|FxiOS|EdgiOS/.test(ua);
}

function readDismissed(): boolean {
  try {
    return window.localStorage.getItem(DISMISSED_KEY) === '1';
  } catch {
    return false;
  }
}

/**
 * What the "Install app" hint can offer: `prompt` where the browser supports installing (Chrome, Edge, Samsung
 * Internet), `ios` on iPhone Safari (which only installs through Share › Add to Home Screen), or nothing when the app
 * is already installed, the person said no, or the browser cannot install apps.
 */
export function useInstallPrompt() {
  const [, setTick] = useState(0);
  const [dismissed, setDismissed] = useState(readDismissed);

  useEffect(() => {
    const listener = () => setTick((t) => t + 1);
    listeners.add(listener);
    return () => {
      listeners.delete(listener);
    };
  }, []);

  const standalone = isStandalone();
  const mode: 'prompt' | 'ios' | null =
    dismissed || standalone ? null : deferred ? 'prompt' : isIosSafari() ? 'ios' : null;

  async function install() {
    const event = deferred;
    if (!event) return;
    await event.prompt();
    const choice = await event.userChoice.catch(() => ({ outcome: 'dismissed' as const }));
    deferred = null;
    if (choice.outcome === 'dismissed') dismiss();
    notify();
  }

  function dismiss() {
    try {
      window.localStorage.setItem(DISMISSED_KEY, '1');
    } catch {
      // private mode: the hint simply comes back next time
    }
    setDismissed(true);
  }

  return { mode, install, dismiss };
}
