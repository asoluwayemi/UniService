import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { LoginPage } from './LoginPage';
import { useAuth } from '../../../app/AuthContext';
import { httpClient } from '../../../app/httpClient';

vi.mock('../../../app/AuthContext', () => ({
  useAuth: vi.fn(),
}));

vi.mock('../../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;

const mockedUseAuth = vi.mocked(useAuth);

describe('LoginPage', () => {
  const login = vi.fn();

  beforeEach(() => {
    login.mockReset();
    mockedGet.mockReset();
    mockedGet.mockResolvedValue({ data: { available: false } });
    mockedUseAuth.mockReturnValue({
      user: null,
      isLoading: false,
      login,
      logout: vi.fn(),
      hasRole: vi.fn(),
      hasPermission: vi.fn(),
      refreshUser: vi.fn(),
    });
  });

  function renderPage() {
    return render(
      <MemoryRouter initialEntries={['/login']}>
        <LoginPage />
      </MemoryRouter>,
    );
  }

  it('renders the login form', () => {
    renderPage();
    expect(screen.getByLabelText(/username or email/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/^password/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /sign in/i })).toBeInTheDocument();
  });

  it('calls login with the entered credentials on submit', async () => {
    login.mockResolvedValueOnce(undefined);
    renderPage();

    await userEvent.type(screen.getByLabelText(/username or email/i), 'jdoe');
    await userEvent.type(screen.getByLabelText(/^password/i), 'password123');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => expect(login).toHaveBeenCalledWith('jdoe', 'password123'));
  });

  it('shows an error message when login fails', async () => {
    login.mockRejectedValueOnce({ response: { status: 401 } });
    renderPage();

    await userEvent.type(screen.getByLabelText(/username or email/i), 'jdoe');
    await userEvent.type(screen.getByLabelText(/^password/i), 'wrong');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText(/username or password is not right/i)).toBeInTheDocument();
  });

  it('asks for missing fields instead of calling login', async () => {
    renderPage();

    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(screen.getByText('Enter your username or email address.')).toBeInTheDocument();
    expect(screen.getByText('Enter your password.')).toBeInTheDocument();
    expect(login).not.toHaveBeenCalled();
  });

  it('says the server could not be reached when there is no response', async () => {
    login.mockRejectedValueOnce(new Error('Network Error'));
    renderPage();

    await userEvent.type(screen.getByLabelText(/username or email/i), 'jdoe');
    await userEvent.type(screen.getByLabelText(/^password/i), 'secret-value');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText(/could not reach the server/i)).toBeInTheDocument();
  });

  it('can show the password and links to the vacancies page', async () => {
    renderPage();

    await userEvent.click(screen.getByRole('button', { name: 'Show password' }));

    expect(screen.getByLabelText(/^password/i)).toHaveAttribute('type', 'text');
    expect(screen.getByRole('link', { name: /see current vacancies/i })).toHaveAttribute('href', '/careers');
  });

  it('points to the help desk when reset by email is not set up, and to the reset page when it is', async () => {
    const { unmount } = renderPage();
    expect(await screen.findByText(/contact the hr or ict help desk/i)).toBeInTheDocument();
    unmount();

    mockedGet.mockResolvedValue({ data: { available: true } });
    renderPage();
    expect(await screen.findByRole('link', { name: /forgot your password/i })).toHaveAttribute('href', '/forgot-password');
  });

  it('shows the lockout message from the server, including how long to wait', async () => {
    login.mockRejectedValueOnce({ response: { status: 429, data: { message: 'Too many failed sign-in attempts. Try again in 15 minutes, or reset your password.' } } });
    renderPage();

    await userEvent.type(screen.getByLabelText(/username or email/i), 'jdoe');
    await userEvent.type(screen.getByLabelText(/^password/i), 'wrong');
    await userEvent.click(screen.getByRole('button', { name: /sign in/i }));

    expect(await screen.findByText(/try again in 15 minutes/i)).toBeInTheDocument();
  });
});
