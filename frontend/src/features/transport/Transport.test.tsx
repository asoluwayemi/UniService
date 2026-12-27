import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyTransportPage } from './MyTransportPage';
import { MyTripsPage } from './MyTripsPage';
import { TransportApprovalsPage } from './TransportApprovalsPage';
import { TransportBoard } from './TransportBoard';
import { TransportManagePage } from './TransportManagePage';
import { TransportReports } from './TransportReports';
import type { Board, Me, Report, Suggestions, TransportRequest } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

function request(over: Partial<TransportRequest> = {}): TransportRequest {
  return {
    id: 70, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', travelRequestId: null,
    travelDestination: null, purpose: 'Field trip', pickup: 'Main gate', destination: 'Ibadan',
    departAt: '2027-01-11T08:00:00', returnAt: '2027-01-11T18:00:00', passengers: 6, status: 'PENDING_HEAD',
    headApproverName: 'Bayo Ade', headDecidedBy: null, headDecidedAt: null, headComment: null, officerDecidedBy: null,
    officerDecidedAt: null, officerComment: null, vehicleId: null, vehiclePlate: null, vehicleLabel: null, driverId: null,
    driverName: null, withdrawnAt: null, odometerOut: null, odometerIn: null, distanceKm: null, actualDepartAt: null,
    actualReturnAt: null, tripNotes: null, loggedBy: null, fuel: [], fuelLitres: 0, fuelAmount: 0,
    createdAt: '2026-12-20T09:00:00Z',
    ...over,
  };
}

/** Answers GETs by URL so pages that load several things at once get the right data. */
function routes(map: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) => {
    if (url in map) return Promise.resolve({ data: map[url] });
    return Promise.reject(new Error(`unexpected GET ${url}`));
  });
}

describe('MyTransportPage', () => {
  it('fills the request from an approved trip and sends it with the travel link', async () => {
    const me: Me = { driver: false, toReview: 0, travel: [{ id: 55, destination: 'Abuja', departureDate: '2027-01-10', returnDate: '2027-01-12' }] };
    routes({ '/api/transport/mine': [], '/api/transport/me': me });
    mockedPost.mockResolvedValue({ data: request({ status: 'PENDING_OFFICER', headApproverName: null, travelRequestId: 55 }) });
    render(<MemoryRouter><MyTransportPage /></MemoryRouter>);

    expect(await screen.findByText('No transport requests yet')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'New transport request' }));
    const dialog = screen.getByRole('dialog');
    const send = within(dialog).getByRole('button', { name: 'Send request' });
    expect(send).toBeDisabled();

    await userEvent.click(within(dialog).getByLabelText(/For an approved travel request/));
    await userEvent.click(await screen.findByRole('option', { name: /Abuja/ }));
    expect(within(dialog).getByText(/goes straight to the transport officer/)).toBeInTheDocument();
    expect(within(dialog).getByLabelText(/Destination/)).toHaveValue('Abuja');
    fireEvent.change(within(dialog).getByLabelText(/Pick-up point/), { target: { value: 'Senate building' } });
    fireEvent.change(within(dialog).getByLabelText(/Number of passengers/), { target: { value: '3' } });
    await userEvent.click(send);

    expect(mockedPost).toHaveBeenCalledWith('/api/transport/mine', expect.objectContaining({
      pickup: 'Senate building', destination: 'Abuja', departAt: '2027-01-10T08:00', returnAt: '2027-01-12T17:00',
      passengers: 3, travelRequestId: 55,
    }));
    expect(await screen.findByText('Request sent to the transport officer.')).toBeInTheDocument();
  }, 30000);

  it('shows the vehicle and driver once booked and links drivers to their trips', async () => {
    routes({
      '/api/transport/mine': [request({ status: 'ASSIGNED', vehicleLabel: 'ABC 123 XY · Toyota Hiace', driverName: 'Musa Driver' })],
      '/api/transport/me': { driver: true, toReview: 2, travel: [] },
    });
    render(<MemoryRouter><MyTransportPage /></MemoryRouter>);

    expect(await screen.findByText('ABC 123 XY · Toyota Hiace · Musa Driver')).toBeInTheDocument();
    expect(screen.getByText('Booked')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'My trips' })).toHaveAttribute('href', '/my-trips');
    expect(screen.getByRole('link', { name: 'To approve (2)' })).toHaveAttribute('href', '/transport/approvals');
  });
});

describe('TransportApprovalsPage', () => {
  it('approves, and refuses only with a reason', async () => {
    routes({ '/api/transport/queue': [request(), request({ id: 71, staffName: 'Bola Ige' })] });
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><TransportApprovalsPage /></MemoryRouter>);

    expect(await screen.findByText('Ada Obi')).toBeInTheDocument();
    await userEvent.click(screen.getAllByRole('button', { name: 'Approve' })[0]);
    expect(mockedPost).toHaveBeenCalledWith('/api/transport/queue/70/decide', { approve: true, comment: null });
    expect(await screen.findByText(/It now goes to the transport officer/)).toBeInTheDocument();

    await userEvent.click(screen.getAllByRole('button', { name: 'Refuse' })[1]);
    const dialog = screen.getByRole('dialog');
    const refuse = within(dialog).getByRole('button', { name: 'Refuse request' });
    expect(refuse).toBeDisabled();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: 'Use the shuttle' } });
    await userEvent.click(refuse);
    expect(mockedPost).toHaveBeenLastCalledWith('/api/transport/queue/71/decide', { approve: false, comment: 'Use the shuttle' });
  }, 30000);
});

describe('TransportManagePage', () => {
  it('offers free vehicles and drivers, books one and shows a clash the server reports', async () => {
    const suggestions: Suggestions = {
      vehicles: [
        { id: 31, plateNumber: 'KJA 9 AA', label: 'KJA 9 AA · Toyota Sienna', type: 'CAR', seats: 7, status: 'AVAILABLE' },
        { id: 30, plateNumber: 'ABC 123 XY', label: 'ABC 123 XY · Toyota Hiace', type: 'BUS', seats: 14, status: 'AVAILABLE' },
      ],
      drivers: [{ id: 40, name: 'Musa Driver', licenceExpiry: '2028-01-01' }],
    };
    routes({
      '/api/transport/manage/alerts': [{ kind: 'INSURANCE', subject: 'ABC 123 XY', message: 'Insurance expires on 2027-01-05', dueDate: '2027-01-05', overdue: false }],
      '/api/transport/manage/options': { staff: [], property: [] },
      '/api/transport/manage/requests': [request({ status: 'PENDING_OFFICER' })],
      '/api/transport/manage/requests/70/suggestions': suggestions,
    });
    mockedPost.mockRejectedValueOnce({ response: { data: { message: 'KJA 9 AA is already booked from 11 Jan 2027 07:00 to 11 Jan 2027 12:00 (request #71)' } } });
    render(<MemoryRouter><TransportManagePage /></MemoryRouter>);

    expect(await screen.findByText('ABC 123 XY: Insurance expires on 2027-01-05')).toBeInTheDocument();
    await userEvent.click(await screen.findByRole('button', { name: 'Assign' }));
    const dialog = screen.getByRole('dialog');
    expect(await within(dialog).findByText(/KJA 9 AA · Toyota Sienna · Car, 7 seats/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Book' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/transport/manage/requests/70/assign', { vehicleId: 31, driverId: 40, comment: null });
    expect(await within(dialog).findByText(/already booked/)).toBeInTheDocument();

    mockedPost.mockResolvedValueOnce({ data: request({ status: 'ASSIGNED', vehicleLabel: 'ABC 123 XY · Toyota Hiace', driverName: 'Musa Driver' }) });
    await userEvent.click(within(dialog).getByLabelText(/Vehicle/));
    await userEvent.click(await screen.findByRole('option', { name: /ABC 123 XY/ }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Book' }));
    expect(mockedPost).toHaveBeenLastCalledWith('/api/transport/manage/requests/70/assign', { vehicleId: 30, driverId: 40, comment: null });
    expect(await screen.findByText(/Booked ABC 123 XY · Toyota Hiace with Musa Driver/)).toBeInTheDocument();
  }, 30000);

  it('warns when no vehicle has enough free seats', async () => {
    routes({
      '/api/transport/manage/alerts': [],
      '/api/transport/manage/options': { staff: [], property: [] },
      '/api/transport/manage/requests': [request({ status: 'PENDING_OFFICER', passengers: 40 })],
      '/api/transport/manage/requests/70/suggestions': { vehicles: [], drivers: [] },
    });
    render(<MemoryRouter><TransportManagePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Assign' }));
    expect(await screen.findByText('No vehicle with 40 or more seats is free for the whole trip.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Book' })).toBeDisabled();
  }, 30000);
});

describe('MyTripsPage', () => {
  it('lets the driver finish a trip, showing the distance as they type', async () => {
    routes({ '/api/transport/trips': [request({ status: 'IN_PROGRESS', odometerOut: 45000, vehicleLabel: 'ABC 123 XY · Toyota Hiace', actualDepartAt: '2027-01-11T08:05:00' })] });
    mockedPost.mockResolvedValue({ data: request({ status: 'COMPLETED', distanceKm: 252 }) });
    render(<MemoryRouter><MyTripsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Finish trip' }));
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/Odometer in/), { target: { value: '45252' } });
    expect(within(dialog).getByText(/252 km driven/)).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText(/Actual time back/), { target: { value: '2027-01-11T17:40' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/transport/trips/70/finish', { odometerIn: 45252, actualReturnAt: '2027-01-11T17:40', notes: null });
    expect(await screen.findByText('Trip completed: 252 km.')).toBeInTheDocument();
  }, 30000);

  it('sends fuel with its receipt as a file', async () => {
    routes({ '/api/transport/trips': [request({ status: 'IN_PROGRESS', odometerOut: 45000 })] });
    mockedPost.mockResolvedValue({ data: request({ status: 'IN_PROGRESS' }) });
    render(<MemoryRouter><MyTripsPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Add fuel' }));
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/Litres/), { target: { value: '40' } });
    fireEvent.change(within(dialog).getByLabelText(/Amount/), { target: { value: '34000' } });
    const file = new File(['img'], 'receipt.jpg', { type: 'image/jpeg' });
    await userEvent.upload(within(dialog).getByLabelText('Receipt'), file);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/transport/trips/70/fuel');
    expect((form as FormData).get('litres')).toBe('40');
    expect((form as FormData).get('amount')).toBe('34000');
    expect((form as FormData).get('file')).toBe(file);
  }, 30000);
});

describe('TransportBoard and reports', () => {
  it('puts each booking under the days it covers', async () => {
    const board: Board = {
      weekStart: '2027-01-11', weekEnd: '2027-01-17', waiting: 2,
      rows: [{
        vehicle: { id: 30, plateNumber: 'ABC 123 XY', label: 'ABC 123 XY · Toyota Hiace', type: 'BUS', seats: 14, status: 'AVAILABLE' },
        bookings: [{ requestId: 70, departAt: '2027-01-12T08:00:00', returnAt: '2027-01-13T18:00:00', status: 'ASSIGNED', destination: 'Abuja', staffName: 'Ada Obi', driverName: 'Musa Driver' }],
      }],
    };
    routes({ '/api/transport/manage/board': board });
    render(<TransportBoard />);

    expect(await screen.findByText('ABC 123 XY')).toBeInTheDocument();
    expect(screen.getAllByText('Abuja')).toHaveLength(2);
    expect(screen.getByText('2 waiting to be assigned')).toBeInTheDocument();
  });

  it('shows fuel use per vehicle and exports CSV', async () => {
    const report: Report = {
      from: '2026-11-01', to: '2026-12-31', units: [{ unitName: 'Physics', month: '2026-12', trips: 4 }],
      vehicles: [{ vehicleId: 30, plateNumber: 'ABC 123 XY', label: 'ABC 123 XY · Toyota Hiace', trips: 3, distanceKm: 400, litres: 40, fuelCost: 34000, kmPerLitre: 10, costPerKm: 85, maintenanceCost: 85000 }],
      idle: [{ id: 31, plateNumber: 'KJA 9 AA', label: 'KJA 9 AA · Toyota Sienna', type: 'CAR', seats: 7, status: 'AVAILABLE' }],
    };
    mockedGet.mockImplementation((url: string) => url === '/api/transport/manage/reports'
      ? Promise.resolve({ data: report })
      : Promise.resolve({ data: new Blob(['csv']) }));
    URL.createObjectURL = vi.fn(() => 'blob:x');
    URL.revokeObjectURL = vi.fn();
    render(<TransportReports />);

    expect(await screen.findByText('400 km')).toBeInTheDocument();
    expect(screen.getByText('₦85.00')).toBeInTheDocument();
    expect(screen.getByText('KJA 9 AA (Car)')).toBeInTheDocument();
    await userEvent.click(screen.getAllByRole('button', { name: 'Export CSV' })[0]);
    expect(mockedGet).toHaveBeenCalledWith('/api/transport/manage/reports.csv', expect.objectContaining({
      responseType: 'blob', params: { kind: 'vehicles', from: '2026-11-01', to: '2026-12-31' },
    }));
  }, 30000);
});
