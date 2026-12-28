import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyHealthPage } from '../medical/MyHealthPage';
import type { MedicalFile } from '../medical/types';
import { HealthInsurancePage } from './HealthInsurancePage';
import {
  coverText, premiumText,
  type EnrolmentView, type HealthProvider, type HealthScheme, type MyInsurance, type ProviderChange, type SchemeOption, type Summary,
} from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
});

function serve(routes: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) =>
    url in routes ? Promise.resolve({ data: routes[url] }) : Promise.reject(new Error(`unexpected GET ${url}`)),
  );
}

const option: SchemeOption = {
  id: 30, name: 'NHIS formal sector', schemeType: 'NHIS', hmoName: null, plan: null, description: null,
  premiumBasis: 'PERCENT_OF_BASIC', premiumValue: 5, employeeSharePercent: 35, monthlyPremium: 10000, employeeShare: 3500,
  maxSpouses: 1, maxChildren: 4, maxChildAge: 18, maxOtherDependants: 0, providerChangeMonths: 12,
  providers: [{ id: 1, name: 'UCH staff clinic', providerType: 'CLINIC', address: null, city: 'Ibadan' }],
};

const emptyFile: MedicalFile = {
  staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: null, clinicalAccess: true,
  fitnessChecks: [], sickNotes: [], insurance: null, dependantRequests: [],
};

const enrolment: EnrolmentView = {
  id: 100, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', unitName: 'Physics', schemeId: 30,
  schemeName: 'NHIS formal sector', schemeType: 'NHIS', hmoName: null, plan: null, providerId: 1,
  providerName: 'UCH staff clinic', providerSince: '2026-12-20', membershipNumber: null, startDate: '2026-12-20',
  endDate: null, active: true, selfEnrolled: true, awaitingCards: true,
  dependants: [{ id: 61, fullName: 'Kid Obi', relationship: 'CHILD', dateOfBirth: '2020-01-01', cardNumber: null }],
  monthlyPremium: 10000, employeeShare: 3500, employerShare: 6500, manualDeductions: ['Standing deduction: NHIS'],
};

describe('types', () => {
  it('describes premium and cover in words', () => {
    expect(premiumText('PERCENT_OF_BASIC', 5)).toBe('5% of basic pay');
    expect(coverText(option)).toBe('Member + spouse + 4 children (to age 18)');
    expect(coverText({ maxSpouses: 0, maxChildren: 0, maxChildAge: null, maxOtherDependants: 0 })).toBe('Member only');
  });
});

describe('My health: health insurance', () => {
  it('lets a member who is not enrolled enrol with a provider and dependants', async () => {
    const mine: MyInsurance = { enrolment: null, schemes: [option], providerRequests: [], providers: [], canRequestProviderChange: false, providerChangeFrom: null };
    serve({ '/api/medical/mine': emptyFile, '/api/health-insurance/mine': mine });
    mockedPost.mockResolvedValue({ data: enrolment });
    render(<MemoryRouter><MyHealthPage /></MemoryRouter>);

    expect(await screen.findByText(/you pay 35%/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Enrol' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.click(within(dialog).getByLabelText(/Primary provider/));
    await userEvent.click(await screen.findByRole('option', { name: /UCH staff clinic/ }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add a dependant' }));
    await userEvent.type(within(dialog).getByLabelText(/Dependant 1 full name/), 'Kid Obi');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Enrol' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/health-insurance/mine/enrol', {
      schemeId: 30, providerId: 1, dependants: [{ fullName: 'Kid Obi', relationship: 'CHILD', dateOfBirth: null }],
    });
    expect(await screen.findByText(/You are enrolled/)).toBeInTheDocument();
  }, 30000);

  it('shows the cover, what the member pays and when they may change provider', async () => {
    const file: MedicalFile = {
      ...emptyFile,
      insurance: {
        id: 100, scheme: 'NHIS', hmoName: null, membershipNumber: null, plan: null, startDate: '2026-12-20', endDate: null,
        dependants: [{ id: 61, fullName: 'Kid Obi', relationship: 'CHILD', dateOfBirth: null, cardNumber: null }],
        healthSchemeId: 30, healthSchemeName: 'NHIS formal sector', providerName: 'UCH staff clinic',
      },
    };
    const mine: MyInsurance = {
      enrolment, schemes: [], providerRequests: [], providers: option.providers, canRequestProviderChange: false,
      providerChangeFrom: '2027-12-20',
    };
    serve({ '/api/medical/mine': file, '/api/health-insurance/mine': mine });
    render(<MemoryRouter><MyHealthPage /></MemoryRouter>);

    expect(await screen.findByText('UCH staff clinic')).toBeInTheDocument();
    expect(screen.getAllByText('Not issued yet')).toHaveLength(2);
    expect(await screen.findByText(/you pay ₦3,500.00 through payroll/)).toBeInTheDocument();
    expect(screen.getByText(/change your provider from 20 Dec 2027/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Change provider' })).not.toBeInTheDocument();
  }, 30000);
});

describe('HealthInsurancePage', () => {
  const summary: Summary = {
    staffOnPayroll: 2, enrolled: 1, notEnrolled: 1, awaitingCards: 1, pendingProviderChanges: 1, deductionConflicts: 1,
    byScheme: [{ id: 30, name: 'NHIS formal sector', members: 1, dependants: 1 }],
    byProvider: [{ id: 1, name: 'UCH staff clinic', members: 1, dependants: 1 }],
  };
  const scheme: HealthScheme = {
    id: 30, name: 'NHIS formal sector', schemeType: 'NHIS', hmoName: null, plan: null, description: null,
    premiumBasis: 'PERCENT_OF_BASIC', premiumValue: 5, employeeSharePercent: 35, maxSpouses: 1, maxChildren: 4,
    maxChildAge: 18, maxOtherDependants: 0, providerChangeMonths: 12, effectiveFrom: '2026-01-01', effectiveTo: null,
    active: true, openForEnrolment: true, providerIds: [1], members: 1,
  };
  const provider: HealthProvider = {
    id: 1, name: 'UCH staff clinic', providerType: 'CLINIC', address: null, city: 'Ibadan', phone: null,
    accreditationCode: 'NHIA/1', active: true, schemeIds: [30], members: 1,
  };
  const change: ProviderChange = {
    id: 500, enrolmentId: 100, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', schemeName: 'NHIS formal sector',
    fromProviderName: 'UCH staff clinic', toProviderId: 2, toProviderName: 'Jericho Specialist Hospital', reason: 'Closer to home',
    status: 'PENDING', decisionComment: null, createdAt: '2026-12-19T10:00:00Z', decidedAt: null,
  };

  function serveAll() {
    serve({
      '/api/health-insurance/reports/summary': summary,
      '/api/health-insurance/enrolments': [enrolment],
      '/api/health-insurance/provider-changes': [change],
      '/api/health-insurance/schemes': [scheme],
      '/api/health-insurance/providers': [provider],
      '/api/health-insurance/reports/not-enrolled': [{ staffProfileId: 20, staffName: 'Bayo Ade', staffNumber: 'UI/2', unitName: null }],
      '/api/health-insurance/reports/conflicts': [{
        enrolmentId: 100, staffProfileId: 10, staffName: 'Ada Obi', staffNumber: 'UI/1', schemeName: 'NHIS formal sector',
        manualDeductions: ['Standing deduction: NHIS'],
      }],
    });
  }

  it('shows the overview with members not enrolled and manual-deduction clashes', async () => {
    serveAll();
    render(<MemoryRouter><HealthInsurancePage /></MemoryRouter>);

    expect(await screen.findByText('Bayo Ade')).toBeInTheDocument();
    expect(screen.getByText(/also have a health deduction set up by hand/)).toBeInTheDocument();
    expect(screen.getByText(/Standing deduction: NHIS/)).toBeInTheDocument();
  }, 30000);

  it('records card numbers for the member and each dependant', async () => {
    serveAll();
    (httpClient.put as Mock).mockResolvedValue({ data: enrolment });
    render(<MemoryRouter><HealthInsurancePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: /Enrolments/ }));
    expect(screen.getByText('Awaiting cards')).toBeInTheDocument();
    expect(screen.getByText('Manual deduction too')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Record cards' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('Ada Obi (member)'), 'NHIS-1');
    await userEvent.type(within(dialog).getByLabelText('Kid Obi (Child)'), 'NHIS-1-A');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(httpClient.put).toHaveBeenCalledWith('/api/health-insurance/enrolments/100/cards', {
      membershipNumber: 'NHIS-1', dependants: [{ id: 61, cardNumber: 'NHIS-1-A' }],
    });
    expect(await screen.findByText('Card numbers saved.')).toBeInTheDocument();
  }, 30000);

  it('declines a provider change only with a reason', async () => {
    serveAll();
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><HealthInsurancePage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('tab', { name: /Provider changes/ }));
    expect(screen.getByText(/to Jericho Specialist Hospital/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Decline' }));
    const dialog = screen.getByRole('dialog');
    const confirm = within(dialog).getByRole('button', { name: 'Decline' });
    expect(confirm).toBeDisabled();
    await userEvent.type(within(dialog).getByLabelText(/Reason/), 'Not accredited for your grade');
    await userEvent.click(confirm);

    expect(mockedPost).toHaveBeenCalledWith('/api/health-insurance/provider-changes/500/decline', { comment: 'Not accredited for your grade' });
  }, 30000);
});
