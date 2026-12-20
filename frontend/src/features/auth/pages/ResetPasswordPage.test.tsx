import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { ResetPasswordPage } from './ResetPasswordPage';
import { httpClient } from '../../../app/httpClient';

vi.mock('../../../app/httpClient', () => ({
  httpClient: { post: vi.fn() },
}));

const mockedPost = httpClient.post as Mock;

function CurrentUrl() {
  const location = useLocation();
  return <div data-testid="url">{location.pathname + location.search}</div>;
}

function renderPage(url: string) {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/reset-password" element={<><ResetPasswordPage /><CurrentUrl /></>} />
        <Route path="/login" element={<div>Sign-in page</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('ResetPasswordPage', () => {
  beforeEach(() => mockedPost.mockReset());

  it('saves the new password with the token from the link, then removes the token from the address', async () => {
    mockedPost.mockResolvedValueOnce({ data: { message: 'Your password has been changed.' } });
    renderPage('/reset-password?token=abc123');

    expect(screen.getByTestId('url')).toHaveTextContent(/^\/reset-password$/);
    await userEvent.type(screen.getByLabelText(/^new password/i), 'long enough phrase');
    await userEvent.type(screen.getByLabelText(/confirm new password/i), 'long enough phrase');
    await userEvent.click(screen.getByRole('button', { name: /save new password/i }));

    expect(mockedPost).toHaveBeenCalledWith('/api/auth/password-reset/confirm', { token: 'abc123', newPassword: 'long enough phrase' });
    expect(await screen.findByText('Your password has been changed.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /go to sign in/i }));
    expect(screen.getByText('Sign-in page')).toBeInTheDocument();
  });

  it('checks length and that both entries match before sending', async () => {
    renderPage('/reset-password?token=abc123');

    await userEvent.type(screen.getByLabelText(/^new password/i), 'short');
    await userEvent.click(screen.getByRole('button', { name: /save new password/i }));
    expect(screen.getByText('Use at least 8 characters.')).toBeInTheDocument();

    await userEvent.type(screen.getByLabelText(/^new password/i), ' but longer now');
    await userEvent.type(screen.getByLabelText(/confirm new password/i), 'something else');
    await userEvent.click(screen.getByRole('button', { name: /save new password/i }));
    expect(screen.getByText('The two passwords do not match.')).toBeInTheDocument();
    expect(mockedPost).not.toHaveBeenCalled();
  });

  it('shows the server message for an expired link', async () => {
    mockedPost.mockRejectedValueOnce({ response: { status: 400, data: { message: 'This reset link is invalid or has expired. Ask for a new one.' } } });
    renderPage('/reset-password?token=old');

    await userEvent.type(screen.getByLabelText(/^new password/i), 'long enough phrase');
    await userEvent.type(screen.getByLabelText(/confirm new password/i), 'long enough phrase');
    await userEvent.click(screen.getByRole('button', { name: /save new password/i }));

    expect(await screen.findByText(/invalid or has expired/i)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /ask for a new link/i })).toHaveAttribute('href', '/forgot-password');
  });

  it('explains what to do when opened without a link', () => {
    renderPage('/reset-password');

    expect(screen.getByText(/needs the link from your reset email/i)).toBeInTheDocument();
  });
});
