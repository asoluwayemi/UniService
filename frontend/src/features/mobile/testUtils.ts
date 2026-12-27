import { vi } from 'vitest';

/** Pretends the screen is phone-sized (or not): only "max-width" queries match on a phone. */
export function mockScreen(phone: boolean) {
  window.matchMedia = vi.fn().mockImplementation((query: string) => ({
    matches: phone && query.includes('max-width'),
    media: query,
    onchange: null,
    addListener: vi.fn(),
    removeListener: vi.fn(),
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    dispatchEvent: vi.fn(),
  })) as unknown as typeof window.matchMedia;
}

export function authValue(roles: string[] = ['ACADEMIC_STAFF']) {
  return {
    user: {
      id: 7, username: 'ada', email: 'ada@example.test', firstName: 'Ada', lastName: 'Obi', roles,
      permissions: [], totpEnabled: false, hrStepUpExpiresAt: null,
    },
    isLoading: false,
    login: vi.fn(),
    logout: vi.fn(),
    hasRole: (r: string) => roles.includes(r),
    hasPermission: () => false,
    refreshUser: vi.fn(),
  };
}
