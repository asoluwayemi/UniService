import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { ForgotPasswordPage } from './ForgotPasswordPage';
import { httpClient } from '../../../app/httpClient';

vi.mock('../../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

function renderPage() {
  return render(<MemoryRouter initialEntries={['/forgot-password']}><ForgotPasswordPage /></MemoryRouter>);
}

describe('ForgotPasswordPage', () => {
  beforeEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
  });

  it('sends the request and shows the same reply whatever the account', async () => {
    mockedGet.mockResolvedValue({ data: { available: true } });
    mockedPost.mockResolvedValueOnce({ data: { message: 'If that account exists, a reset link is on its way.' } });
    renderPage();

    await userEvent.type(await screen.findByLabelText(/username or email/i), ' jdoe ');
    await userEvent.click(screen.getByRole('button', { name: /email me a reset link/i }));

    expect(mockedPost).toHaveBeenCalledWith('/api/auth/password-reset/request', { identifier: 'jdoe' });
    expect(await screen.findByText(/a reset link is on its way/i)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Check your email' })).toBeInTheDocument();
  });

  it('asks for the username before sending', async () => {
    mockedGet.mockResolvedValue({ data: { available: true } });
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: /email me a reset link/i }));

    expect(screen.getByText('Enter your username or email address.')).toBeInTheDocument();
    expect(mockedPost).not.toHaveBeenCalled();
  });

  it('sends people to the help desk when email is not set up', async () => {
    mockedGet.mockResolvedValue({ data: { available: false } });
    renderPage();

    expect(await screen.findByText(/not set up yet/i)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /email me a reset link/i })).not.toBeInTheDocument();
  });
});
