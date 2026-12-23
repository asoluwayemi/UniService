import { render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { lazyPage } from '../app/lazyPage';
import { PageLoadBoundary } from './PageLoadBoundary';

describe('PageLoadBoundary with lazyPage', () => {
  afterEach(() => {
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it('shows the page once its code has loaded', async () => {
    const Hello = lazyPage(() => Promise.resolve({ HelloPage: () => <p>Hello page</p> }), 'HelloPage');
    render(<PageLoadBoundary><Hello /></PageLoadBoundary>);
    expect(await screen.findByText('Hello page')).toBeInTheDocument();
  });

  it('offers a reload instead of looping when the code cannot be fetched again', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    // A reload was already tried moments ago, so this failure must not reload again.
    sessionStorage.setItem('uniservice:chunk-reload-at', String(Date.now()));
    const Broken = lazyPage(
      () => Promise.reject(new TypeError('Failed to fetch dynamically imported module')) as Promise<{ BrokenPage: () => null }>,
      'BrokenPage',
    );
    render(<PageLoadBoundary><Broken /></PageLoadBoundary>);
    expect(await screen.findByText("This page couldn't be loaded")).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reload' })).toBeInTheDocument();
  });
});
