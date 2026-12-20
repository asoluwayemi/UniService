import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { BrandingProvider, type Branding } from '../../app/BrandingContext';
import { BrandingSettingsPage } from './BrandingSettingsPage';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), put: vi.fn(), post: vi.fn(), delete: vi.fn(), defaults: { baseURL: 'http://api.test' } },
}));

const mockedGet = httpClient.get as Mock;
const mockedPut = httpClient.put as Mock;

const saved: Branding = {
  name: 'UniService', shortName: 'UniService', tagline: 'University Staff Management', primaryColor: '#1d4ed8',
  address: null, contactEmail: null, website: null, logoUrl: null,
};

function renderPage() {
  return render(
    <BrandingProvider>
      <MemoryRouter>
        <BrandingSettingsPage />
      </MemoryRouter>
    </BrandingProvider>,
  );
}

describe('BrandingSettingsPage', () => {
  beforeEach(() => {
    window.localStorage.clear();
    mockedGet.mockReset();
    mockedPut.mockReset();
    mockedGet.mockResolvedValue({ data: saved });
  });

  it('saves the university name and colour, and the browser tab follows the new short name', async () => {
    mockedPut.mockImplementation(async (_url: string, body: Branding) => ({ data: { ...saved, ...body, tagline: null } }));
    renderPage();

    const name = await screen.findByLabelText(/University name/);
    await userEvent.clear(name);
    await userEvent.type(name, 'University of Ibadan');
    const short = screen.getByLabelText(/Short name/);
    await userEvent.clear(short);
    await userEvent.type(short, 'UI');
    await userEvent.click(screen.getByRole('button', { name: 'Use colour #0f766e' }));
    await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(mockedPut).toHaveBeenCalledWith('/api/branding', expect.objectContaining({
      name: 'University of Ibadan', shortName: 'UI', primaryColor: '#0f766e',
    }));
    expect(await screen.findByText(/Branding saved/)).toBeInTheDocument();
    expect(document.title).toBe('Branding · UI');
    expect(JSON.parse(window.localStorage.getItem('uniservice.branding')!).shortName).toBe('UI');
  }, 20000);

  it('will not save a colour that is not a hex code', async () => {
    renderPage();
    const hex = await screen.findByLabelText(/Hex code/);
    await userEvent.clear(hex);
    await userEvent.type(hex, 'blue');
    expect(screen.getByText('Use a code like #1d4ed8')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();
  }, 20000);
});
