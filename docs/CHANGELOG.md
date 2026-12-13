# Changelog

## Sprint 5
- Added Exit & Offboarding (`separation` package, migration V32): staff submit resignation or retirement notices (and can
  withdraw them before review); HR approves or rejects, or records any exit type directly (termination, contract end,
  deceased). Approval creates a 7-item exit clearance checklist across departments. Completing an exit requires every item
  cleared, records the final settlement and exit interview, marks the staff profile SEPARATED (removing them from payroll
  and attendance) and by default disables the login and revokes refresh tokens. New `SEPARATION_MANAGE` permission for
  HR_ADMIN and SYSTEM_ADMIN.
- Added Training & Development (`training` package, migration V33): HR runs workshops, courses, seminars, conferences
  and certifications with dates, hours, capacity and cost. Staff request a place on upcoming programmes (and can withdraw
  before the start); HR approves or rejects, or nominates staff directly, within capacity. Once a programme starts HR
  records attendance (with an optional certificate number) or no-shows, and completes it when every request is decided
  and every attendee marked. Attendees rate the programme; each staff member has a training history with total hours.
  New `TRAINING_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN.
- Added Discipline & Grievances (`discipline` package, migration V34). Disciplinary cases: HR issues a query with a reply
  deadline, the staff member replies in writing, HR may schedule a panel hearing, then records the outcome (no case,
  warnings, suspension, demotion, dismissal). Staff may appeal within 14 days; HR upholds or overturns. A suspension marks
  the staff member SUSPENDED until lifted or overturned; a dismissal that stands starts a termination exit in offboarding
  when the case is closed. Hearing notes are visible to HR only. Grievances: staff raise them (optionally confidential, so
  HR alerts do not name them) and can withdraw; HR reviews, then resolves or dismisses with a written response. New
  `DISCIPLINE_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN.
- Added Pensions & Benefits (`benefits` package, migration V35). Contributory pension: configurable staff and employer
  rates (seeded at the statutory 8% and 10% of basic plus allowances), each staff member's PFA and RSA PIN (validated as
  PEN plus 12 digits; staff can enter their own) or an exemption. Payroll now deducts the staff share as a payslip line and
  records the employer share on the payslip, via a new `PayslipContributor` hook so payroll does not depend on benefits.
  Benefit plans (health and life insurance, housing, transport) with staff and employer monthly costs; enrolled staff have
  the staff share deducted for every month they are covered. A monthly pension remittance report groups contributions by
  PFA. A gratuity calculator (months of basic per completed year of service, after a minimum number of years) helps with
  final settlements. Staff see their pension details, contributions to date, benefits and gratuity estimate. New
  `BENEFITS_MANAGE` permission for HR_ADMIN, FINANCE_OFFICER and SYSTEM_ADMIN.
- The HR staff profile now has tabs alongside the overview: Training (attended programmes, hours, certificates),
  Conduct (disciplinary cases and outcomes; grievances stay out, as they may be confidential), Pension & Benefits (PFA
  and RSA PIN, contributions to date, gratuity estimate, plan cover; new `GET /api/benefits/staff/{id}`) and Documents
  (with download). Each tab shows only for users with the matching permission.
- Disabled accounts are now locked out at once: the JWT filter re-checks that the user is enabled (and not locked or
  expired) on every request, so an access token issued before the account was disabled stops working instead of lasting
  until it expires, and a token whose user was deleted gets a 401 instead of an error. Refreshing a token is refused for a
  disabled account.

## Sprint 4
- Added Reports, Audit Log and Document Management (migration V31): an HR summary (headcount breakdowns, hires per month,
  contracts ending soon) behind `REPORT_READ`; an audit log of every state-changing API call (actor, path, result, no request
  bodies) behind `AUDIT_READ` for AUDITOR and SYSTEM_ADMIN; and per-staff document files with expiry tracking behind
  `DOCUMENT_MANAGE`, downloadable by the owner or HR through an authenticated endpoint.
- Added the Attendance & Timekeeping module (`attendance` package, migration V30): clock in/out (late flag against a
  configurable start time, `app.attendance.work-start`, in `app.attendance.zone`), HR manual corrections, and a monthly
  report for non-academic staff that counts present, late, approved-leave and absent weekdays. New `ATTENDANCE_MANAGE`
  permission for HR_ADMIN and SYSTEM_ADMIN.
- Added the Payroll module (`payroll` package, migration V29): salary scales by grade level and step,
  configurable allowances and deductions (fixed or percent of basic), monthly payroll runs (draft, recalculable,
  then finalized), and payslips. New `PAYROLL_MANAGE` permission for FINANCE_OFFICER and SYSTEM_ADMIN; staff see
  only their own finalized payslips.
- Added the Recruitment & Onboarding module (`recruitment` package, migration V28): vacancies, a public
  careers page and apply endpoint, application pipeline (shortlist, interview, offer, hire), hire-to-staff
  conversion (creates the user and staff profile), and onboarding checklists. New `RECRUITMENT_MANAGE`
  permission for HR_ADMIN and SYSTEM_ADMIN.

## Sprint 3
- Added the Staff Profile & Records module (`staff` package): staff profiles, academic
  qualifications, employment history, bank details, contract status
- Realigned RBAC to the university's 7-role model: SUPER_ADMIN/HR_DIRECTOR/REGISTRAR/LECTURER
  renamed to SYSTEM_ADMIN/HR_ADMIN/HOD_DEAN/ACADEMIC_STAFF, plus new FINANCE_OFFICER,
  NON_ACADEMIC_STAFF, and AUDITOR roles with permissions re-mapped to match each role's
  real-world responsibility

## Sprint 1.2
- Added AuthService interface
- Added JWT properties class
- Added SecurityConfig placeholder
- Added frontend auth service
