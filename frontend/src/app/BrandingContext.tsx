import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { CssBaseline, ThemeProvider } from '@mui/material';
import { httpClient } from './httpClient';
import { createAppTheme, DEFAULT_PRIMARY } from '../theme';

/** The university's name, logo and colour, as set by an administrator under Settings › Branding. */
export interface Branding {
  name: string;
  shortName: string;
  tagline: string | null;
  primaryColor: string;
  address: string | null;
  contactEmail: string | null;
  website: string | null;
  /** Path of the uploaded logo on the API, or null when none has been uploaded. */
  logoUrl: string | null;
}

export const DEFAULT_BRANDING: Branding = {
  name: 'UniService',
  shortName: 'UniService',
  tagline: 'University Staff Management',
  primaryColor: DEFAULT_PRIMARY,
  address: null,
  contactEmail: null,
  website: null,
  logoUrl: null,
};

const STORAGE_KEY = 'uniservice.branding';

interface BrandingContextValue {
  branding: Branding;
  /** Full URL of the logo image, ready for an <img src>, or null. */
  logoSrc: string | null;
  setBranding: (b: Branding) => void;
}

const BrandingContext = createContext<BrandingContextValue>({
  branding: DEFAULT_BRANDING,
  logoSrc: null,
  setBranding: () => {},
});

export function apiAssetUrl(path: string | null): string | null {
  if (!path) return null;
  const base = (httpClient.defaults.baseURL ?? '').replace(/\/+$/, '');
  return `${base}${path}`;
}

function readCached(): Branding {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (raw) return { ...DEFAULT_BRANDING, ...JSON.parse(raw) };
  } catch {
    // a broken cache only costs a flash of the default colours
  }
  return DEFAULT_BRANDING;
}

export function initialsOf(name: string): string {
  const trimmed = name.trim();
  // A short name like "UI" or "OAU" is already the initials.
  if (/^[\p{L}\p{N}]{1,4}$/u.test(trimmed) && trimmed === trimmed.toUpperCase()) return trimmed;
  const words = name.replace(/[^\p{L}\p{N}\s]/gu, ' ').split(/\s+/).filter(Boolean);
  const skip = new Set(['of', 'the', 'and', 'for', 'at', 'in']);
  const main = words.filter((w) => !skip.has(w.toLowerCase()));
  const picked = (main.length > 0 ? main : words).slice(0, 2).map((w) => w[0]!.toUpperCase());
  return picked.join('') || 'U';
}

/** A small square icon in the brand colour with the university's initials, used when no logo is uploaded. */
function initialsFavicon(b: Branding): string {
  const text = initialsOf(b.shortName || b.name);
  const size = text.length > 1 ? 28 : 36;
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64">` +
    `<rect width="64" height="64" rx="14" fill="${b.primaryColor}"/>` +
    `<text x="32" y="33" dominant-baseline="central" text-anchor="middle" font-family="Inter,Segoe UI,Arial,sans-serif" ` +
    `font-size="${size}" font-weight="700" fill="#ffffff">${text}</text></svg>`;
  return `data:image/svg+xml,${encodeURIComponent(svg)}`;
}

function applyFavicon(href: string) {
  let link = document.querySelector<HTMLLinkElement>('link[rel="icon"]');
  if (!link) {
    link = document.createElement('link');
    link.rel = 'icon';
    document.head.appendChild(link);
  }
  link.href = href;
}

export function BrandingProvider({ children }: { children: ReactNode }) {
  const [branding, setBrandingState] = useState<Branding>(readCached);

  const setBranding = useCallback((b: Branding) => {
    setBrandingState(b);
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(b));
    } catch {
      // private mode: the branding is simply fetched again next time
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    httpClient
      .get<Branding>('/api/branding')
      .then((res) => {
        if (!cancelled && res.data && typeof res.data === 'object') setBranding({ ...DEFAULT_BRANDING, ...res.data });
      })
      .catch(() => {
        // keep the cached or default branding if the API cannot be reached
      });
    return () => {
      cancelled = true;
    };
  }, [setBranding]);

  const logoSrc = apiAssetUrl(branding.logoUrl);

  useEffect(() => {
    applyFavicon(logoSrc ?? initialsFavicon(branding));
    if (!document.title || document.title === 'UniService') document.title = branding.shortName || branding.name;
  }, [branding, logoSrc]);

  const theme = useMemo(() => createAppTheme(branding.primaryColor), [branding.primaryColor]);
  const value = useMemo(() => ({ branding, logoSrc, setBranding }), [branding, logoSrc, setBranding]);

  return (
    <BrandingContext.Provider value={value}>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        {children}
      </ThemeProvider>
    </BrandingContext.Provider>
  );
}

export function useBranding(): BrandingContextValue {
  return useContext(BrandingContext);
}

/** Sets the browser tab title to "<page> · <university short name>". */
export function usePageTitle(title: string | null | undefined) {
  const { branding } = useBranding();
  const suffix = branding.shortName || branding.name;
  useEffect(() => {
    document.title = title ? `${title} · ${suffix}` : suffix;
  }, [title, suffix]);
}
