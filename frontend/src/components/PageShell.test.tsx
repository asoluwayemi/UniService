import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { ConfirmProvider, useConfirm } from './ConfirmDialog';
import { PageHeader } from './PageHeader';
import { EmptyState } from './PageStates';
import { initialsOf } from '../app/BrandingContext';

function AskButton({ onAnswer }: { onAnswer: (ok: boolean) => void }) {
  const confirm = useConfirm();
  return (
    <button onClick={async () => onAnswer(await confirm({ title: 'Remove this document?', message: 'It leaves the staff file.', confirmText: 'Remove', tone: 'danger' }))}>
      Ask
    </button>
  );
}

describe('ConfirmDialog', () => {
  it('resolves true when the action is confirmed and false when cancelled', async () => {
    const answers: boolean[] = [];
    render(
      <ConfirmProvider>
        <AskButton onAnswer={(ok) => answers.push(ok)} />
      </ConfirmProvider>,
    );

    await userEvent.click(screen.getByRole('button', { name: 'Ask' }));
    expect(await screen.findByRole('dialog', { name: 'Remove this document?' })).toBeInTheDocument();
    expect(screen.getByText('It leaves the staff file.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Remove' }));

    await userEvent.click(await screen.findByRole('button', { name: 'Ask' }));
    await userEvent.click(await screen.findByRole('button', { name: 'Cancel' }));

    await screen.findByRole('button', { name: 'Ask' });
    expect(answers).toEqual([true, false]);
  });
});

describe('PageHeader', () => {
  it('shows the title as the page heading and names the browser tab after it', () => {
    render(
      <MemoryRouter>
        <PageHeader title="Staff loans" subtitle="Repayments come off each payslip." actions={<button>New loan</button>} back={{ to: '/loans', label: 'All loans' }} />
      </MemoryRouter>,
    );
    expect(screen.getByRole('heading', { level: 1, name: 'Staff loans' })).toBeInTheDocument();
    expect(screen.getByText('Repayments come off each payslip.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'New loan' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'All loans' })).toHaveAttribute('href', '/loans');
    expect(document.title).toBe('Staff loans · UniService');
  });
});

describe('EmptyState', () => {
  it('explains the empty list and offers the next step', () => {
    render(<EmptyState title="No payslips yet." description="They appear once payroll is finalized." action={<button>Refresh</button>} />);
    expect(screen.getByText('No payslips yet.')).toBeInTheDocument();
    expect(screen.getByText('They appear once payroll is finalized.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Refresh' })).toBeInTheDocument();
  });
});

describe('initialsOf', () => {
  it('takes the first letters of the main words of the name', () => {
    expect(initialsOf('University of Ibadan')).toBe('UI');
    expect(initialsOf('UniService')).toBe('U');
    expect(initialsOf('UI')).toBe('UI');
    expect(initialsOf('OAU')).toBe('OAU');
    expect(initialsOf('The Federal University of Technology, Akure')).toBe('FU');
  });
});
