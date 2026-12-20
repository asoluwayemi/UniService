import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeAll, beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyServicePage } from './MyServicePage';
import { LongServicePage } from './LongServicePage';
import type { Award, DueMilestone, MyService, StaffOption } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

beforeAll(() => {
  URL.createObjectURL = vi.fn(() => 'blob:pdf');
  URL.revokeObjectURL = vi.fn();
  HTMLAnchorElement.prototype.click = vi.fn();
});

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

const award: Award = {
  id: 70, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1234', designation: 'Senior Lecturer',
  unitName: 'Physics', milestoneYears: 25, serviceStartDate: '2001-03-01', milestoneDate: '2026-03-01',
  datePresented: '2026-12-18', awardType: 'CASH_GIFT', description: null, cashAmount: 150000,
  ceremonyName: '2026 Long Service Ceremony', notes: null, signatoryName: 'Prof. K. Ola', signatoryTitle: 'Vice-Chancellor',
  recordedBy: 'Hauwa Bello',
};

describe('MyServicePage', () => {
  it('shows the length of service, the next milestone and downloads a certificate', async () => {
    const data: MyService = {
      serviceStartDate: '2001-03-01', startDateSource: 'FIRST_APPOINTMENT', years: 25, months: 9,
      nextMilestoneYears: 30, nextMilestoneDate: '2031-03-01', awards: [award],
    };
    mockedGet.mockImplementation((url: string) =>
      url === '/api/long-service/mine' ? Promise.resolve({ data }) : Promise.resolve({ data: new Blob() }),
    );
    render(<MemoryRouter><MyServicePage /></MemoryRouter>);

    expect(await screen.findByText('25 years, 9 months')).toBeInTheDocument();
    expect(screen.getByText(/date of first appointment/)).toBeInTheDocument();
    expect(screen.getByText('30 years')).toBeInTheDocument();
    expect(screen.getByText(/Cash gift ₦150,000/)).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Download 25-year certificate' }));
    expect(mockedGet).toHaveBeenCalledWith('/api/long-service/mine/awards/70/certificate', { responseType: 'blob' });
  });

  it('explains when no start date is recorded', async () => {
    mockedGet.mockResolvedValue({
      data: { serviceStartDate: null, startDateSource: null, years: null, months: null, nextMilestoneYears: null,
        nextMilestoneDate: null, awards: [] } satisfies MyService,
    });
    render(<MemoryRouter><MyServicePage /></MemoryRouter>);
    expect(await screen.findByText(/HR has not recorded when your service started/)).toBeInTheDocument();
    expect(screen.getByText('No awards yet')).toBeInTheDocument();
  });
});

describe('LongServicePage', () => {
  const year = new Date().getFullYear();
  const due: DueMilestone[] = [
    { staffProfileId: 11, staffName: 'Bola Ade', staffNumber: 'UI/2000', designation: null, unitName: 'Library',
      serviceStartDate: `${year - 10}-02-10`, milestoneYears: 10, milestoneDate: `${year}-02-10`, reached: true, awardId: null },
    { staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1234', designation: null, unitName: 'Physics',
      serviceStartDate: `${year - 25}-03-01`, milestoneYears: 25, milestoneDate: `${year}-03-01`, reached: true, awardId: 70 },
  ];
  const staff: StaffOption[] = [
    { id: 11, staffName: 'Bola Ade', staffNumber: 'UI/2000', unitName: 'Library', serviceStartDate: `${year - 10}-02-10`,
      yearsOfService: 10, awardedMilestones: [] },
  ];

  function serve() {
    mockedGet.mockImplementation((url: string) => {
      const data: Record<string, unknown> = {
        '/api/long-service/due': due,
        '/api/long-service/upcoming': [],
        '/api/long-service/awards': [award],
        '/api/long-service/milestones': { years: [10, 15, 20, 25, 30, 35] },
        '/api/long-service/staff': staff,
      };
      return Promise.resolve({ data: data[url] });
    });
  }

  it('records an award for a milestone due this year, suggesting the last signatory', async () => {
    serve();
    mockedPost.mockResolvedValue({ data: { ...award, id: 71, staffProfileId: 11, staffName: 'Bola Ade', milestoneYears: 10 } });
    render(<MemoryRouter><LongServicePage /></MemoryRouter>);

    const bolaRow = (await screen.findByText('Bola Ade')).closest('tr')!;
    expect(within(screen.getByText('Ada Obi').closest('tr')!).getByText(/Presented/)).toBeInTheDocument();
    await userEvent.click(within(bolaRow).getByRole('button', { name: 'Record award' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Signed by')).toHaveValue('Prof. K. Ola');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Record award' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/long-service/awards', expect.objectContaining({
      staffProfileId: 11, milestoneYears: 10, awardType: 'CERTIFICATE', signatoryName: 'Prof. K. Ola',
      signatoryTitle: 'Vice-Chancellor', cashAmount: null, notifyStaff: true,
    }));
    expect(await screen.findByText("Recorded Bola Ade's 10-year award.")).toBeInTheDocument();
  }, 20000);

  it('needs an amount for a cash gift and shows the server error for a duplicate', async () => {
    serve();
    mockedPost.mockRejectedValue({ response: { data: { message: 'Bola Ade already has an award for 10 years of service' } } });
    render(<MemoryRouter><LongServicePage /></MemoryRouter>);

    const bolaRow = (await screen.findByText('Bola Ade')).closest('tr')!;
    await userEvent.click(within(bolaRow).getByRole('button', { name: 'Record award' }));
    const dialog = await screen.findByRole('dialog');

    await userEvent.click(within(dialog).getByLabelText('Award'));
    await userEvent.click(await screen.findByRole('option', { name: 'Cash gift' }));
    const submit = within(dialog).getByRole('button', { name: 'Record award' });
    expect(submit).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText('Amount (₦)'), '50000');
    await userEvent.click(submit);

    expect(mockedPost.mock.calls[0][1]).toMatchObject({ awardType: 'CASH_GIFT', cashAmount: 50000 });
    expect(await within(dialog).findByText(/already has an award for 10 years/)).toBeInTheDocument();
  }, 20000);

  it('lets HR change the milestones', async () => {
    serve();
    mockedPut.mockResolvedValue({ data: { years: [5, 10, 40] } });
    render(<MemoryRouter><LongServicePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: 'Settings' }));
    const field = screen.getByLabelText('Milestones (years)');
    await userEvent.clear(field);
    await userEvent.type(field, '40, 10, 5');
    await userEvent.click(screen.getByRole('button', { name: 'Save milestones' }));

    expect(mockedPut).toHaveBeenCalledWith('/api/long-service/milestones', { years: [40, 10, 5] });
    expect(await screen.findByText('Milestones saved.')).toBeInTheDocument();
  });
});
