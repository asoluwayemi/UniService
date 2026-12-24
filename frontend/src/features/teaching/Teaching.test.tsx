import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi, type Mock } from 'vitest';
import { httpClient } from '../../app/httpClient';
import { MyTeachingPage } from './MyTeachingPage';
import { TeachingDepartmentPage } from './TeachingDepartmentPage';
import { TeachingManagePage } from './TeachingManagePage';
import { TeachingRollUpPage } from './TeachingRollUpPage';
import type { Course, DepartmentLoad, LecturerLoad, MyTeaching, Offering, RollUp, Semester, Session, Slot } from './types';

vi.mock('../../app/httpClient', () => ({
  httpClient: { get: vi.fn(), post: vi.fn(), put: vi.fn(), delete: vi.fn() },
}));

const mockedGet = httpClient.get as Mock;
const mockedPost = httpClient.post as Mock;
const mockedPut = httpClient.put as Mock;

const semester: Semester = {
  id: 7, sessionId: 1, sessionName: '2026/2027', name: 'First Semester', label: '2026/2027 First Semester',
  startDate: '2026-10-05', endDate: '2027-02-12', current: true,
};

const phy101: Course = {
  id: 50, departmentId: 101, departmentName: 'Physics', code: 'PHY101', title: 'General Physics I', creditUnits: 3, level: 100,
  lectureHours: 2, tutorialHours: 1, practicalHours: 1, weeklyHours: 4, expectedClassSize: 250, active: true,
};
const phy201: Course = { ...phy101, id: 51, code: 'PHY201', title: 'Waves', weeklyHours: 3, lectureHours: 3, tutorialHours: 0, practicalHours: 0 };

function lecturer(over: Partial<LecturerLoad>): LecturerLoad {
  return {
    staffProfileId: 10, name: 'Ada Obi', staffNumber: 'UI/10', rank: 'LECTURER_I', rankLabel: 'Lecturer I', head: false, norm: 12,
    hours: 4, status: 'UNDER', courses: ['PHY101'], available: true, absences: [], ...over,
  };
}

const slot: Slot = {
  id: 601, offeringId: 900, courseCode: 'PHY101', courseTitle: 'General Physics I', kind: 'LECTURE', dayOfWeek: 'WEDNESDAY',
  startTime: '10:00:00', endTime: '12:00:00', venue: 'LT 1', lecturers: ['Ada Obi'],
};

const offering: Offering = {
  id: 900, semesterId: 7, course: phy101, lecturers: [{ staffProfileId: 10, name: 'Ada Obi', sharePercent: 100, hours: 4 }],
  coordinatorId: 10, coordinatorName: 'Ada Obi', slots: [slot], scheduledHours: 2,
};

const load: DepartmentLoad = {
  departmentId: 101, departmentName: 'Physics', facultyName: 'Faculty of Science', semester,
  lecturers: [
    lecturer({}),
    lecturer({ staffProfileId: 11, name: 'Tunde Ola', staffNumber: 'UI/11', hours: 0, status: 'UNAVAILABLE', courses: [], available: false,
      absences: [{ kind: 'Sabbatical', startDate: '2026-09-01', endDate: '2027-08-31' }] }),
    lecturer({ staffProfileId: 12, name: 'Bola Ade', staffNumber: 'UI/12', hours: 0, status: 'UNDER', courses: [] }),
  ],
  offerings: 1, unassignedOfferings: 0, totalHours: 4, totalNorm: 24, overloaded: 0, underloaded: 2,
};

function routes(map: Record<string, unknown>) {
  mockedGet.mockImplementation((url: string) => {
    const key = Object.keys(map).find((k) => url.startsWith(k));
    if (!key) return Promise.reject(new Error(`unexpected GET ${url}`));
    return Promise.resolve({ data: map[key] });
  });
}

beforeEach(() => {
  mockedGet.mockReset();
  mockedPost.mockReset();
  mockedPut.mockReset();
});

describe('MyTeachingPage', () => {
  it('shows the lecturer’s courses, hours against the norm and exports the timetable as .ics', async () => {
    const mine: MyTeaching = {
      semester, hours: 4, norm: 12, status: 'UNDER', rankLabel: 'Lecturer I', timetable: [slot], clashes: [],
      courses: [{ offeringId: 900, code: 'PHY101', title: 'General Physics I', departmentName: 'Physics', sharePercent: 100, hours: 4,
        coordinator: true, coordinatorName: 'Ada Obi', coLecturers: [] }],
    };
    routes({ '/api/teaching/semesters': [semester], '/api/teaching/mine/timetable.ics': new Blob(['BEGIN:VCALENDAR']), '/api/teaching/mine': mine });
    URL.createObjectURL = vi.fn(() => 'blob:x');
    URL.revokeObjectURL = vi.fn();
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    render(<MemoryRouter><MyTeachingPage /></MemoryRouter>);

    expect(await screen.findByText('PHY101 General Physics I')).toBeInTheDocument();
    expect(screen.getByText('Coordinator')).toBeInTheDocument();
    expect(screen.getByText('Underloaded')).toBeInTheDocument();
    expect(screen.getByText('LT 1')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/teaching/mine?semesterId=7');

    await userEvent.click(screen.getByRole('button', { name: 'Add to calendar (.ics)' }));
    expect(mockedGet).toHaveBeenCalledWith('/api/teaching/mine/timetable.ics?semesterId=7', { responseType: 'blob' });
    expect(click).toHaveBeenCalled();
    click.mockRestore();
  }, 30000);

  it('says so when no semester is set', async () => {
    routes({ '/api/teaching/semesters': [], '/api/teaching/mine': { semester: null, courses: [], hours: 0, norm: 12, status: 'UNDER', rankLabel: 'Lecturer I', timetable: [], clashes: [] } });
    render(<MemoryRouter><MyTeachingPage /></MemoryRouter>);
    expect(await screen.findByText('No semester is set yet')).toBeInTheDocument();
  });
});

describe('TeachingDepartmentPage', () => {
  function department() {
    routes({
      '/api/teaching/scope': { departments: [{ id: 101, name: 'Physics', facultyName: 'Faculty of Science' }], faculties: [], planner: false },
      '/api/teaching/semesters': [semester],
      '/api/teaching/departments/101/offerings': [offering],
      '/api/teaching/departments/101/load': load,
      '/api/teaching/departments/101/timetable': { slots: [slot], clashes: [] },
      '/api/teaching/departments/101/courses': [phy101, phy201],
    });
  }

  it('offers a course shared between two lecturers with a coordinator, and away staff cannot be picked', async () => {
    department();
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><TeachingDepartmentPage /></MemoryRouter>);

    expect(await screen.findByText('PHY101 General Physics I')).toBeInTheDocument();
    expect(screen.getByText('2 underloaded')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Offer a course' }));
    const dialog = screen.getByRole('dialog');

    fireEvent.mouseDown(within(dialog).getByLabelText('Course'));
    await userEvent.click(await screen.findByRole('option', { name: /PHY201 Waves/ }));

    fireEvent.mouseDown(within(dialog).getByLabelText('Lecturer 1'));
    expect(screen.getByRole('option', { name: /Tunde Ola .*unavailable \(sabbatical\)/ })).toHaveAttribute('aria-disabled', 'true');
    await userEvent.click(screen.getByRole('option', { name: /Ada Obi/ }));
    fireEvent.change(within(dialog).getByLabelText('Share %'), { target: { value: '60' } });

    await userEvent.click(within(dialog).getByRole('button', { name: 'Add a lecturer' }));
    fireEvent.mouseDown(within(dialog).getByLabelText('Lecturer 2'));
    await userEvent.click(await screen.findByRole('option', { name: /Bola Ade/ }));
    const save = within(dialog).getByRole('button', { name: 'Offer course' });
    expect(save).toBeDisabled(); // two lecturers and no coordinator yet
    await userEvent.click(within(dialog).getByLabelText('Coordinator 2'));
    await userEvent.click(save);

    expect(mockedPost).toHaveBeenCalledWith('/api/teaching/departments/101/offerings?semesterId=7', {
      courseId: 51,
      lecturers: [{ staffProfileId: 10, sharePercent: 60 }, { staffProfileId: 12, sharePercent: 40 }],
      coordinatorId: 12,
    });
  }, 30000);

  it('places a class and shows the clash the server reports', async () => {
    department();
    mockedPost.mockResolvedValue({ data: { offering, clashes: [{ kind: 'VENUE', subject: 'LT 1', first: slot, second: { ...slot, id: 602, courseCode: 'PHY201' },
      message: 'LT 1 is booked for PHY101 and PHY201 at the same time on Wednesday' }] } });
    render(<MemoryRouter><TeachingDepartmentPage /></MemoryRouter>);

    await userEvent.click(await screen.findByRole('button', { name: 'Place class' }));
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/Venue/), { target: { value: 'LT 1' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Place class' }));

    expect(mockedPost).toHaveBeenCalledWith('/api/teaching/offerings/900/slots',
      { kind: 'LECTURE', dayOfWeek: 'MONDAY', startTime: '08:00', endTime: '10:00', venue: 'LT 1' });
    expect(await screen.findByText('Class placed for PHY101, but it clashes.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('tab', { name: 'Timetable' }));
    expect(screen.getByText(/LT 1 is booked for PHY101 and PHY201/)).toBeInTheDocument();
  }, 30000);

  it('shows each lecturer’s load and who is away', async () => {
    department();
    render(<MemoryRouter><TeachingDepartmentPage /></MemoryRouter>);
    await screen.findByText('PHY101 General Physics I');
    await userEvent.click(screen.getByRole('tab', { name: 'Load' }));
    expect(screen.getByText('Tunde Ola')).toBeInTheDocument();
    expect(screen.getByText('Unavailable')).toBeInTheDocument();
    expect(screen.getByText(/Sabbatical: 1 Sept 2026|Sabbatical: 1 Sep 2026/)).toBeInTheDocument();
  });

  it('tells someone who heads no department', async () => {
    routes({ '/api/teaching/scope': { departments: [], faculties: [], planner: false }, '/api/teaching/semesters': [semester] });
    render(<MemoryRouter><TeachingDepartmentPage /></MemoryRouter>);
    expect(await screen.findByText('You do not head a department')).toBeInTheDocument();
  });
});

describe('TeachingRollUpPage', () => {
  it('shows the dean each department with totals', async () => {
    const rollup: RollUp = {
      semester,
      rows: [
        { departmentId: 102, departmentName: 'Chemistry', facultyId: 100, facultyName: 'Faculty of Science', staff: 5, unavailable: 1, offerings: 6,
          unassignedOfferings: 2, totalHours: 40, totalNorm: 48, overloaded: 1, underloaded: 0 },
        { departmentId: 101, departmentName: 'Physics', facultyId: 100, facultyName: 'Faculty of Science', staff: 3, unavailable: 0, offerings: 2,
          unassignedOfferings: 0, totalHours: 10.5, totalNorm: 30, overloaded: 0, underloaded: 2 },
      ],
    };
    routes({
      '/api/teaching/scope': { departments: [], faculties: [{ id: 100, name: 'Faculty of Science', facultyName: null }], planner: false },
      '/api/teaching/semesters': [semester],
      '/api/teaching/rollup': rollup,
    });
    render(<MemoryRouter><TeachingRollUpPage /></MemoryRouter>);

    expect(await screen.findByText('Chemistry')).toBeInTheDocument();
    expect(screen.getByText('Physics')).toBeInTheDocument();
    expect(screen.getByText('50.5 / 78')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith('/api/teaching/rollup?semesterId=7');
  });
});

describe('TeachingManagePage', () => {
  const session: Session = { id: 1, name: '2026/2027', startDate: '2026-10-01', endDate: '2027-07-31',
    semesters: [semester, { ...semester, id: 8, name: 'Second Semester', label: '2026/2027 Second Semester', current: false, startDate: '2027-03-01', endDate: '2027-07-16' }] };

  function manage() {
    routes({
      '/api/teaching/sessions': [session],
      '/api/teaching/norms': [
        { key: 'PROFESSOR', label: 'Professor', hours: 9, defaultHours: 9 },
        { key: 'HEAD_REDUCTION', label: 'Reduction for heads of department or unit', hours: 3, defaultHours: 3 },
      ],
      '/api/teaching/scope': { departments: [{ id: 101, name: 'Physics', facultyName: 'Faculty of Science' }], faculties: [], planner: true },
      '/api/teaching/departments/101/courses': [phy101],
    });
  }

  it('creates a session and makes a semester current', async () => {
    manage();
    mockedPost.mockResolvedValue({ data: {} });
    render(<MemoryRouter><TeachingManagePage /></MemoryRouter>);

    expect(await screen.findByText('Second Semester')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Make current' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/teaching/semesters/8/current');

    await userEvent.click(screen.getByRole('button', { name: 'New session' }));
    const dialog = screen.getByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText(/Session/), { target: { value: '2027/2028' } });
    fireEvent.change(within(dialog).getByLabelText('Starts'), { target: { value: '2027-10-01' } });
    fireEvent.change(within(dialog).getByLabelText('Ends'), { target: { value: '2028-07-31' } });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(mockedPost).toHaveBeenCalledWith('/api/teaching/sessions', { name: '2027/2028', startDate: '2027-10-01', endDate: '2028-07-31' });
  }, 30000);

  it('saves changed norms', async () => {
    manage();
    mockedPut.mockResolvedValue({ data: [] });
    render(<MemoryRouter><TeachingManagePage /></MemoryRouter>);
    await userEvent.click(await screen.findByRole('tab', { name: 'Load norms' }));
    fireEvent.change(await screen.findByLabelText('Reduction for heads of department or unit hours'), { target: { value: '4' } });
    await userEvent.click(screen.getByRole('button', { name: 'Save norms' }));
    expect(mockedPut).toHaveBeenCalledWith('/api/teaching/norms', { hours: { HEAD_REDUCTION: 4 } });
  });

  it('uploads a catalogue CSV and lists the rows to fix when nothing was saved', async () => {
    manage();
    mockedPost.mockResolvedValue({ data: { created: 0, updated: 0, errors: [{ line: 3, message: 'The title is missing' }] } });
    render(<MemoryRouter><TeachingManagePage /></MemoryRouter>);
    await userEvent.click(await screen.findByRole('tab', { name: 'Course catalogues' }));
    expect(await screen.findByText('General Physics I')).toBeInTheDocument();

    const file = new File(['code,title\nPHY102,\n'], 'catalogue.csv', { type: 'text/csv' });
    await userEvent.upload(screen.getByLabelText('Catalogue CSV file'), file);

    await waitFor(() => expect(mockedPost).toHaveBeenCalled());
    const [url, form] = mockedPost.mock.calls[0];
    expect(url).toBe('/api/teaching/departments/101/courses/import');
    expect((form as FormData).get('file')).toBe(file);
    expect(await screen.findByText('Line 3: The title is missing')).toBeInTheDocument();
  }, 30000);
});
