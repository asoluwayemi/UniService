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
- Dashboard "Waiting for you" panel (`GET /api/dashboard/actions`), shown above every dashboard. Personal to-dos:
  queries to answer and upcoming hearings, training to rate or starting within 14 days, documents expired or expiring
  within 60 days, own appraisal to complete or comment on, leave handovers to accept. Review queues: leave requests
  and appraisals awaiting the user, plus training requests, query responses, appeals, grievances and exits for users
  with the matching permission. Overdue items come first; one failing module does not hide the rest.
- Email copies of in-app notifications over SMTP, sent after the transaction commits and on a background thread.
  Off by default (`app.mail.enabled=false`); see `application.properties` for the `app.mail.*` settings. Staff who
  turn notifications off get no emails either.
- Redesigned sign-in page: honest product copy instead of decorative portal cards and unverified security claims,
  "username or email" sign-in, field validation, Caps Lock warning, distinct messages for wrong details, an
  unreachable server and rate limiting, password-manager friendly fields, and a link to current vacancies.
- Self-service password reset by email (`/forgot-password`, `/reset-password`; `POST /api/auth/password-reset/request`
  and `/confirm`, `GET /api/auth/password-reset/available`). Offered only when email is configured; otherwise the
  sign-in page points to the HR or ICT help desk. Replies never reveal whether an account exists. Links expire after
  30 minutes, work once, and a new one is sent at most every 2 minutes per account. Only a SHA-256 hash of the token
  is stored (V36, `password_reset_tokens`), the token is removed from the address bar on arrival, a reset signs the
  account out on every device, and the owner is told the password was changed.
- Sign-in protection: an account locks for 15 minutes after 5 wrong passwords in a row (V37 adds
  `users.failed_login_count` and `locked_until`); the owner is notified, and a password reset or re-enabling the
  account lifts the lock. Each client address is also limited to 20 sign-in attempts per 5 minutes and a few reset
  requests per 15 minutes (HTTP 429 with `Retry-After`). Disabled and unknown accounts now get the same "invalid
  credentials" reply as a wrong password instead of a server error. Limits are set with `app.security.*`.
- Profile change requests (`profilechange` package, migration V38). Staff ask HR to change their bank details, legal
  name, date of birth, gender, nationality, NIN or TIN, with a reason; values are checked (account number 6-20 digits,
  NIN 11 digits, plausible birth date) and only one request per kind can be open. HR (STAFF_WRITE plus HR step-up) sees
  the record and the requested values side by side at `/profile-changes` and approves or rejects with a comment;
  approval updates the record and keeps the old values. Nobody can review a change to their own record. Staff are
  notified of the decision, with a fraud warning for bank changes, and HR sees open requests on the dashboard.
  `PATCH /api/staff/me` still lets staff edit phone, address and emergency contact, and set date of birth, gender and
  nationality once; changing those afterwards needs a request.
- Probation & retirement (`tenure` package, migration V39 adds `staff_profiles.probation_end_date`, `confirmed_on`
  and a `tenure_events` history). Retirement dates are worked out as the earlier of age 65 (70 for professors) or 35
  years of service; contract and adjunct staff have none. HR (`/tenure`, STAFF_READ plus step-up) sees probations,
  contract ends and retirements due within a chosen period, soonest and overdue first, with whether an exit case is
  already open. With STAFF_WRITE, HR confirms appointments, extends probation (with a reason) and renews contracts;
  each decision is recorded and the staff member notified, and nobody can decide on their own record. Probation is
  estimated from the hire date for recent hires with none recorded. A daily job (07:00) tells staff 12 months before
  retirement and 90 days before a contract ends, once per date, and sends HR one summary; the dashboard shows the
  counts. Staff see their own dates on My Profile; the HR staff page has an Appointment & Retirement tab. Rules are set
  with `app.tenure.*`; `app.scheduling.enabled=false` turns daily jobs off.
- Staff establishment (`establishment` package, migration V40 adds `establishment_posts` and
  `job_vacancies.establishment_post_id`). HR records how many posts of each rank each unit is approved to have
  (`/establishment`, STAFF_READ plus step-up to view, STAFF_WRITE to change). Active staff whose unit and designation
  match a post fill it (case and spacing ignored). The page shows approved, filled, being recruited and free posts per
  unit and per post, flags posts with more staff than approved, and lists staff in units with an establishment whose
  rank has no approved post. A vacancy can be raised against a post (same unit and category): publishing it, or raising
  its positions while open, is refused unless enough posts are free after active staff and other open vacancies, and
  hiring into a full post is refused. The hire then takes the post's designation. Vacancies without a post work as
  before. The HR dashboard counts posts over establishment. A post used by a vacancy keeps its unit and rank and cannot
  be removed; set its approved number to 0 instead.
- Staff loans & deductions (`loans` package, migration V41 adds `staff_loans`, `loan_repayments`,
  `standing_deductions` and `payslip_lines.reference`). Staff ask for a salary advance or a cooperative, car, housing
  or personal loan at `/my-loans`, see what they can still borrow, and follow each loan's balance and repayments.
  Limits, set with `app.loans.*`: all repayments and standing deductions together may take at most a third of monthly
  basic pay; an advance is at most one month's basic repaid within 3 months, one at a time; other loans at most 12
  months' basic over at most 60 months. Staff need a salary scale for their grade and step, and can have one request
  open at a time. Finance (`/loans`, PAYROLL_MANAGE) approves with the first deduction month and any interest, or
  declines with a reason; nobody decides on their own loan, and the staff member is notified either way. Installments
  are deducted on payslips through the existing payslip contributor hook, and recorded as repayments only when the
  payroll run is finalized (a `PayrollRunFinalizedEvent` in the same transaction), so recalculating a draft changes
  nothing; the last installment is capped at the balance and a repaid loan closes itself. Finance can record direct
  payments such as early payoff, and add or stop fixed monthly deductions (cooperative savings, union dues). The
  dashboard counts loan requests waiting for a decision.
- Disabled accounts are now locked out at once: the JWT filter re-checks that the user is enabled (and not locked or
  expired) on every request, so an access token issued before the account was disabled stops working instead of lasting
  until it expires, and a token whose user was deleted gets a 401 instead of an error. Refreshing a token is refused for a
  disabled account.
- University branding (`branding` package, migration V42). System administrators set the university's name, short name,
  motto, colour, address, HR contact email and website, and upload a logo (PNG, JPEG or WebP up to 512 KB; SVG is refused
  because it can carry script) under Administration › Branding. `GET /api/branding` and the logo are public so the sign-in
  page can use them. The whole app is drawn in the chosen colour; the logo or the university's initials appear on the
  sign-in pages, in the sidebar and as the browser-tab icon; email subjects and bodies use the short name.
- A more consistent, professional interface:
  - A new app shell: a neutral sidebar grouped into folding sections (open/closed is remembered, and the current page's
    section always opens), a white top bar with a breadcrumb, a working "Go to page" search (Ctrl+K), and an account menu
    with profile, account & security and sign out. The decorative search box and date pill are gone. HR portal mode is
    shown by a "HR portal" badge and an Exit button.
  - Every page starts with the same header (title, a line explaining the page, its main actions) and names the browser
    tab, e.g. "Staff loans · UI". Unknown addresses show a "page not found" page instead of silently going to the dashboard.
  - Dashboards greet by time of day with the date and role; the emoji, the "System Administrator Portal" label shown to
    every role, raw permission codes and the rainbow tiles are gone. Portal banners and HR verification screens use the
    university colour instead of fixed gradients.
  - Browser confirm() pop-ups are replaced by an in-app confirmation dialog that says what will happen; full-page spinners
    by skeleton placeholders; plain "nothing here" lines by empty states that say what the list is for.
- Official letters (`letters` package, migration V43, PDFBox 3.0.3). HR keeps letter templates with `{{placeholders}}`
  filled from the staff record (name, staff number, post, department, grade, key dates, purpose); six are seeded:
  introduction, certificate of service, employment confirmation, confirmation of appointment, promotion and appointment.
  HR fills a template for a staff member, edits the wording (a letter cannot be issued while a placeholder is unfilled),
  names the signatory and issues it. Each letter gets a reference number (e.g. UI/HR/2026/00001), a 12-character
  verification code and a frozen copy of its text, and downloads as an A4 PDF on the university letterhead (logo, name,
  motto, address and colour from Branding) with the verification link in the footer. Staff ask for self-service letters
  (introduction, certificate of service, employment confirmation) with a purpose and addressee, can withdraw a waiting
  request, and download their letters from My letters; they are notified when a letter is issued, declined or withdrawn.
  HR can withdraw a letter issued in error with a reason. The public page `/verify/{code}` (`GET /api/letters/verify/{code}`,
  no sign-in) tells anyone holding a letter whether it is genuine, withdrawn or unknown. New `LETTER_MANAGE` permission for
  HR_ADMIN and SYSTEM_ADMIN, behind HR verification; waiting requests appear in the dashboard's "Waiting for you" panel.
- Announcements (`announcements` package, migration V44). HR writes notices (general, circular, event, closure, urgent)
  for all staff, or narrowed to academic or non-academic staff and to chosen units (a unit includes every unit under it).
  An announcement can be saved as a draft, published (everyone it is for is notified), pinned to the top, given an end
  date, edited without notifying again, and withdrawn. It can ask staff to confirm they have read it; those still to
  confirm see it in "Waiting for you". Staff read announcements on the new Announcements page (opening it marks them read)
  and the latest three on their dashboard. HR sees, for each announcement, who among current staff has read and confirmed
  it. New `ANNOUNCEMENT_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR verification.
- Staff ID cards (`idcards` package, migration V45). HR keeps a passport photo per staff member (uploads are checked,
  cropped to 3:4 and saved as JPEG) and issues cards with a number (e.g. UI/ID/2026/00001), an expiry date (suggested:
  five years, or the end of a fixed-term contract) and a verification code. A card downloads as a two-page PDF at bank-card
  size: the front has the logo, name, photo, post, unit, staff number and expiry; the back has return details, a signature
  line and a QR code. Scanning it opens the public page `/card/{code}` (no sign-in), which says whether the card is valid,
  expired, lost, cancelled or replaced and, for a valid card only, shows its photo. Issuing a new card marks the old one
  replaced; HR can mark a card lost or cancelled. Staff see their card on My ID card, ask for a first or replacement card
  (with a new photo if they like), and can report a card lost, which stops it at once. New requests appear in HR's
  "Waiting for you" panel. New `ID_CARD_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR verification.
- Added bulk staff import (`staffimport` package, migration V68). HR downloads a CSV template (staff number, names,
  email, phone, gender, date of birth, staff category, employment type, unit code or name, designation, grade level and
  step, dates of first appointment and hire, employment status, bank details), fills it in and uploads it (up to 5,000
  rows and 5 MB, read one row at a time; comma or semicolon separated, UTF-8 or Windows-1252). Excel workbooks are not
  read: save as CSV first. The preview saves nothing and marks each row new, update, no change or problem, with every
  problem listed against its cell (missing details for a new staff member, unknown unit, duplicate staff number or email
  in the file or in the records, bad or implausible date, grade not on the salary scale, bad choice values). HR then
  imports all-or-nothing or only the valid rows; rows are checked again at that moment. New rows create the staff profile
  and a sign-in account with the STAFF role (user name = staff number) or join an existing account with that email that
  has no profile yet; the password is random and never shown or kept, and once the import is committed each new account
  is emailed the usual set-a-new-password link (when email is set up). Update rows change only the cells filled in.
  Each import is kept as history (who, when, file name, counts) with a downloadable problem report; the uploaded file
  itself is dropped once imported or discarded. New `STAFF_IMPORT` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR
  verification; the page is under HR portal › People.
- Added staff medical records (`medical` package, migration V59), kept apart from the rest of the staff file. The staff
  clinic records fitness-for-duty checks (pre-employment, periodic, return to work) with examiner, outcome (fit, fit with
  restrictions, unfit, review on a date), clinical notes and the next due date; overdue and soon-due checks appear in
  "Waiting for you". Sick notes record the days off, issuing doctor and reason, and can be recorded as approved sick
  leave in the leave module (with a neutral reason; certified sick leave no longer counts against annual leave).
  Health-insurance (NHIS/HMO) enrolment holds the scheme, HMO, membership number, plan, dates and dependants. HR sees
  outcomes, restrictions, sick-leave dates and insurance but never clinical notes, sick-note reasons or the doctor. Every
  time someone opens another person's medical file it is written to the audit log. Staff see their own records on My
  health and ask to add or remove dependants for HR or clinic approval. New `MEDICAL_OFFICER` role and
  `MEDICAL_MANAGE` permission (for MEDICAL_OFFICER and SYSTEM_ADMIN), behind HR verification.
- Long-service awards (`awards` package, migration V58). Years of service count from the date of first appointment, or the
  date of hire when that is not recorded. HR sees everyone serving who completes a milestone in a chosen year (10, 15, 20,
  25, 30 and 35 years by default; HR can change the list) and every service anniversary in the next 90 days. HR records
  one award per person per milestone (date presented, certificate, plaque, cash gift with amount, gift or other, ceremony,
  notes and signatory); recording the same milestone twice is refused. Each award prints as an A4 landscape certificate on
  the university letterhead. The staff member is told when an award is recorded (HR can turn this off). Staff see their
  length of service, next milestone and awards on My service and download their certificates. Milestones reached in the
  past year without an award appear in HR's "Waiting for you" panel. New `AWARD_MANAGE` permission for HR_ADMIN and
  SYSTEM_ADMIN, behind HR verification.
- Committees and boards (`committees` package, migration V57): a register of Senate, Council committees, faculty
  boards, appointments & promotions panels, standing committees and ad-hoc panels, with type, optional parent unit,
  terms of reference, secretary and status (active or dissolved). Members are staff with a role (chair, secretary,
  member, ex-officio), how they joined (elected, appointed, by office) and a term; seats ending within 60 days are listed
  for HR and counted in "Waiting for you". Meetings have a date and time, venue, agenda, minutes (text and an optional
  uploaded file), attendance (present, apologies, absent) and action items with an owner and due date. Members are
  notified when a meeting is scheduled, moved or cancelled; owners see open action items in "Waiting for you" and on
  the new My committees page, and mark them done. Meetings and minutes are only shown to current members, the
  secretary and HR; the secretary runs the committee's meetings without needing HR rights. New `COMMITTEE_MANAGE`
  permission for HR_ADMIN and SYSTEM_ADMIN.
- Staff surveys (`surveys` package, migration V56). HR writes surveys and one-question quick polls with single-choice,
  multiple-choice, rating (1–5), yes/no and free-text questions, each optional or required. A survey goes to all staff,
  academic or non-academic staff, and/or chosen units with their sub-units (the announcement audience rules), and has an
  open and a close date. Publishing notifies the audience; staff answer once on the new Surveys page, and unanswered open
  surveys appear in "Waiting for you". A survey is named or anonymous: an anonymous response is stored with no person,
  time or author, and only a separate record notes that someone has answered. HR sees the response rate and per-question
  counts and percentages as bar charts, free-text answers, a CSV export and, for named surveys only, who has not answered.
  Anonymous results are totals only, with a question's breakdown hidden until at least 5 people have answered it. New
  `SURVEY_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR verification.
- University property (`property` package, migration V55). HR keeps a register of university property (laptops,
  phones, keys, vehicles, tools, furniture and other items) with tag and serial number, category, condition, unit and
  location, purchase date and value, and status (in store, issued, under repair, lost, disposed). HR issues an item in
  store to a staff member (date, condition out, optional expected return date; the staff member is notified) and records
  its return (date, condition in, notes), sending it back to store or for repair, or recording it lost. Every loan is kept,
  so HR sees the full history of each item and of each staff member; items past their return date show as overdue. Staff
  see what they hold, and what they returned, on My property. On exit clearance the "Return of university property and
  equipment" item lists what the leaver still holds and cannot be cleared until every item is returned. New
  `PROPERTY_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR verification.
- Overtime claims (`overtime` package, migration V52). Non-academic staff claim extra hours already worked (within 90
  days) by start and end time (overnight shifts allowed) or hours, with the work done; Saturdays and Sundays count as
  weekend work and staff can mark a public holiday. Claims for one month may not go over the monthly limit HR sets.
  The head of the claimant's unit (found as for leave; payroll staff when no unit above has a head) approves, or rejects
  with a reason, and sees waiting claims in "Waiting for you"; staff can withdraw a claim until it is decided. HR
  (`PAYROLL_MANAGE`, behind HR verification) sets the weekday, weekend and public holiday rates as multiples of the hourly
  basic pay (the monthly basic payroll works out from the grade and step, divided by the standard monthly hours, 176 by
  default) and sees all claims and monthly totals by unit. Approved claims are paid in the next payroll run as
  "Overtime" earnings lines on the payslip and are marked paid, with the run and payslip, when the run is finalized;
  finalizing a run that would pay a claim already paid in another run is refused, so a claim is never paid twice. Staff
  see their claims, status and the payslip each one was paid in on My overtime.
- Added Travel requests (`travel` package, migration V54): staff ask to travel on duty (conference, fieldwork, official
  meeting, training, other) with the destination (local or international), dates, transport, funding source, an
  estimated cost broken into lines in naira (transport, accommodation, allowances/per diem, registration, other) and an
  optional supporting document kept in document storage. The traveller's head of unit (found the way leave finds its
  approver) reviews first, then HR or finance make the final decision; either can approve an amount up to what was asked
  for, or decline with a reason. Nobody decides their own request, and the traveller can withdraw it until a decision is
  made. Trips that overlap the traveller's approved leave are flagged. After returning, the traveller files a trip report
  (summary, actual cost, optional file) within 14 days. Overdue reports show in the traveller's "Waiting for you" panel
  and are listed for HR. Staff use My travel, heads use Travel to approve, and HR/finance get a Travel page with every
  request, filters by status, unit and dates, and totals of approved and actual cost. Requests waiting on a head or on
  HR/finance appear in their "Waiting for you" panel. New `TRAVEL_MANAGE` permission for HR_ADMIN, FINANCE_OFFICER and
  SYSTEM_ADMIN, behind HR verification.
- Added Sabbatical & study fellowship (`sabbatical` package, migration V70): academic staff apply for sabbatical leave
  (host institution, country, dates up to 12 months, work plan, funding) or a study fellowship for a higher degree
  (programme, institution, up to 48 months, funding), with an optional supporting document. A sabbatical needs a confirmed
  appointment and 6 years of service since appointment or since returning from the last sabbatical; a study fellowship
  needs a confirmed appointment and no return of service still owed. The application goes to the head of department,
  then the dean (both found by walking up the org chart, skipping the applicant), then appointments & promotions / HR;
  each step can only be taken by the person it is waiting for, nobody decides their own application, and declining
  needs a reason. On approval the period is recorded as STUDY leave, which no longer uses up annual leave. An approved
  study fellowship carries a bond to return and serve twice its length; HR records the signed bond with the uploaded
  document. While away, staff file progress reports (each semester for study, one within 30 days of the end of a
  sabbatical, with an optional host institution report); reports due soon or overdue show in their "Waiting for you"
  panel, and HR sees overdue reports, unsigned bonds and returns to record in theirs. HR records the resumption date,
  from which the return of service is counted; what is still owed shows on the staff record (Appointment & Retirement
  tab) until served, and a leaver who still owes it gets an "Owes bond" item on exit clearance. Staff use Sabbatical &
  study leave, heads and deans use Sabbaticals to review, and HR gets a Sabbaticals & study fellowships page. New
  `SABBATICAL_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR verification.
- Added a leave calendar (no new tables). A month view shows how many people are away each day and who. Staff see their
  own unit (approved leave, names and dates only, no leave types or reasons) on Leave calendar. Heads of unit, department
  or faculty see every unit they head and all units below it on Team leave calendar; HR (behind HR verification) sees the
  whole university. Heads and HR can filter by unit (sub-units included) and leave type, show pending requests in a
  lighter style, and pick a share (20-75%): days where more than that share of a unit is away are marked as clashes.
  When reviewing a pending request on the Leave page, "Who else is away" lists colleagues in the same unit on leave or
  asking for leave on overlapping dates, and how many of the unit would be away at the busiest point.
- Added staff verification exercises (`verification` package, migration V73). HR opens an exercise with open and close
  dates for all serving staff, chosen units (sub-units included) or a staff category, and picks the documents that must
  be on file. Each staff member confirms or corrects their name, staff number, grade/step, unit, bank account, date of
  birth and date of first appointment, confirms their documents, and submits; corrections become profile change requests
  (new kinds: staff number, grade and step, unit, date of first appointment), so the record only changes when HR approves
  them. Open exercises show in "Waiting for you" until submitted. HR sees progress per unit (verified, awaiting review,
  queried, not yet), queries a submission back with a note or accepts it, exports the results as CSV, and lists staff who
  did not verify by the close date as possible ghost workers. HR can hold their salary pending verification: payroll leaves
  them out of a run and lists who was held and why, and accepting their verification (or HR lifting it with a reason)
  releases the hold. Staff are notified when an exercise opens and 3 days before it closes. New `VERIFICATION_MANAGE`
  permission for HR_ADMIN and SYSTEM_ADMIN.
- Added Staff housing (`housing` package, migration V71). The housing officer keeps a register of university quarters
  (estate/area, block, unit number, type from 1- to 4-bedroom flat, duplex or boys' quarters, eligible grade levels,
  monthly rent in naira, status: vacant, allocated, under repair or condemned). Staff apply on My housing (preferred
  type and area) and join a waiting list ordered by a published points rule: 10 per grade level, 2 per completed year of
  service and 1 per full month on the list, ties going to whoever applied first. Staff see their position and points;
  HR sees each applicant's breakdown. The officer allocates a vacant unit to an applicant whose grade fits it (the
  dialog only offers eligible applicants, in list order, and warns when someone higher is skipped), recording the date
  of occupation and the inventory at handover; a unit has one occupant at a time and a staff member one unit. Vacating
  records the date, condition and any damages charge, and the unit goes back to vacant or under repair. Rent is
  deducted in every payroll run as a "Rent" line for each month the staff member still occupies a unit at month end,
  stops once they vacate, and is recorded when the run is finalized, so a month is never deducted twice. Occupants
  report repairs (category, description, urgency, optional photo); the officer schedules them and marks them done, and
  the occupant is notified each time. On exit clearance a new "Return of university quarters" item shows the unit the
  leaver still occupies and cannot be cleared until they vacate. Housing officers get a Housing page (units, waiting
  list, allocations, maintenance queue, occupancy summary) and see repairs to schedule in "Waiting for you". New
  `HOUSING_MANAGE` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR verification.
- Added Exit interviews (`exitinterviews` package, migration V66). When a resignation, retirement or end of contract is
  approved, the leaver is invited (in the app, by email and in "Waiting for you") to fill in an optional, confidential
  exit questionnaire before their last day: main and other reasons for leaving, ratings from 1 to 5 (job satisfaction,
  relationship with supervisor, pay and benefits, training, facilities), whether they would return or recommend the
  university, and comments. Only the leaver can answer, and it never holds up exit clearance. HR can also record an
  interview held in person (interviewer, date, notes) and sees who has not answered. Individual answers need the new
  `EXIT_INTERVIEW_VIEW` permission (HR_ADMIN and SYSTEM_ADMIN, behind HR verification) and are never shown to the head of
  the leaver's unit or of a unit above it. The trends page shows reasons for leaving by unit, staff category and year,
  average ratings and the response rate, with a CSV export of totals; any group with fewer than 5 responses is hidden.
- Added an HR helpdesk (`helpdesk` package, migration V67). Staff raise a request on My HR requests (payslip/salary,
  records correction, leave, letters & documents, pension/benefits, ID card, other) with a subject, message and optional
  attachment; each gets a reference such as HD-2026-00012. HR (new `HELPDESK_MANAGE` permission for HR_ADMIN and
  SYSTEM_ADMIN, behind HR verification) works a queue on Helpdesk filtered by status, category, assignee and overdue,
  assigns tickets to an HR officer, sets a priority, replies (optionally waiting on the staff member, who is told in-app
  and by email), adds internal notes staff never see, and resolves. Staff reply, and confirm or reopen within 7 days of
  resolution; after that the ticket closes on its own (nightly job). HR cannot handle their own requests. Each category
  has editable service targets in working days (first reply, resolution); overdue tickets are highlighted and counted in
  HR's "Waiting for you" with unassigned and assigned-to-me tickets, while staff see requests waiting on them or awaiting
  confirmation. A report shows tickets by category and month, average first-reply and resolution times, and how often
  the first-reply target was met.
- Added Bulk HR emails & SMS (`bulkmessages` package, migration V69, page Bulk messages): HR writes a subject, message,
  optional SMS text and optional email attachment, with placeholders ({firstName}, {lastName}, {fullName},
  {staffNumber}, {unit}, {designation}) filled in for each person. Recipients are all serving staff, or those matching a
  staff category, chosen units (sub-units included) and a grade-level range, or a hand-picked list. Before sending HR
  sees the recipient count, who has no email address or phone number, who has turned notifications off (they are
  skipped), the SMS segment count (160 characters, 153 per part once split) and one person's copy. After a confirm the
  message goes out in the background in batches, now or at a scheduled time (cancellable until then). Each message keeps
  a delivery log per person and channel (sent, failed with the reason, skipped) with retry of failures. Email uses the
  existing mail settings (the page says when it is off); SMS goes through `SmsSender`: log-only by default, or a generic
  HTTP gateway set with `app.sms.*` and the `SMS_API_KEY` environment variable (see docs/BULK_MESSAGES.md). New
  `BULK_MESSAGE_SEND` permission for HR_ADMIN and SYSTEM_ADMIN, behind HR step-up.
- Added Public holidays & work calendar (`calendar` package, migration V72): HR keeps the year's public holidays,
  university closures and other non-working days, each for the whole university or for chosen units (sub-units
  included), on Public holidays (behind HR verification). One click adds Nigeria's fixed holidays (New Year, Workers' Day,
  Democracy Day, Independence Day, Christmas, Boxing Day) or copies last year's same-date-every-year days; moveable ones
  (Easter, Eid, Maulud) are added by hand when announced. Staff see the days that apply to them on Holidays, on the leave
  calendar and in an "Upcoming holidays" card on their dashboard. The rest of the app now uses the list: leave requests
  record working days (weekdays that are not listed days for the requester's unit) and the annual balance counts those,
  so a week's leave over a public holiday uses 4 days, not 7. Leave used to count calendar days; existing requests keep
  their calendar-day count (copied into the new column by V72) so nobody's balance changes, and only new requests use
  working days. Overtime on a listed public holiday is paid at the holiday rate automatically; the "public holiday"
  tick stays only for a holiday not yet listed. The attendance report no longer counts listed days as working days, so
  nobody is marked absent on them (a closure only for staff in its units). New `CALENDAR_MANAGE` permission for HR_ADMIN
  and SYSTEM_ADMIN.
- Added Teaching load & timetable (`teaching` package, migration V75). The academic planning office (new
  `TEACHING_MANAGE` permission and `ACADEMIC_PLANNING` role, also given to HR_ADMIN and SYSTEM_ADMIN, behind HR
  step-up; page Teaching & timetable) keeps academic sessions and semesters (one current), each department's course
  catalogue (code, title, credit units, level, weekly lecture/tutorial/practical hours, expected class size; add by hand
  or upload a CSV, all-or-nothing with errors by line) and the weekly contact-hour norms by rank (defaults: Graduate
  Assistant 6, Assistant Lecturer 9, Lecturer II/I and Senior Lecturer 12, Reader/Professor 9; heads of a unit get 3
  hours off; flagged as underloaded more than 3 hours below the norm). Each semester the head of department (page
  Teaching load) offers catalogue courses, shares each one's hours between academic staff of the department (shares add
  up to 100%, one coordinator) and places weekly lecture, tutorial and practical slots; the system warns when a lecturer
  or venue is booked twice at the same time. Staff on approved sabbatical or study fellowship, or on approved leave
  covering 14 or more days of the semester, show as unavailable and cannot be given new courses. The load tab shows
  each lecturer's hours against their norm (overloaded/underloaded) with CSV export; deans see a faculty roll-up (page
  Faculty teaching load) and the planning office a university roll-up, both with CSV export. Staff see their courses,
  hours and timetable on My teaching and can download the timetable as an .ics calendar file. This is separate from the
  self-recorded courses on the academic profile (`academic` package), which are unchanged.

- Added Pension & retirement planning (`retirement` package, migration V76, new permission RETIREMENT_MANAGE for HR_ADMIN
  and SYSTEM_ADMIN). The statutory retirement rule now lives in one place, `RetirementRule`, with its settings under
  `app.retirement.*`: age 65 or 35 years of pensionable service (from the date of first appointment), whichever is
  earlier, and age 70 for academic staff on the professorial cadre (designation or cadre containing Professor or Reader,
  not Assistant Professor), by age alone unless `app.retirement.professorial-service-limit=true`. Someone born on
  29 February reaches the age on 28 February in a common year (or 1 March with
  `app.retirement.leap-day-birthday-on-march-first=true`). Probation & retirement (`tenure`) now uses this rule, so
  readers and associate professors on the professorial cadre now show age 70 there too; the old
  `app.tenure.retirement-age`, `professor-retirement-age` and `max-service-years` settings are gone. Staff get My
  retirement & pension: their retirement date, the rule that applies and the time left; their PFA and RSA PIN (still
  kept on the Pension & Benefits record); employee and employer contributions to date from finalised payslips, by year;
  a projection to retirement clearly labelled as an estimate, with an assumed yearly return they can change (default
  `app.retirement.default-annual-return=10`) and the balance on their latest RSA statement if they have it; and a
  pre-retirement checklist (birth certificate, first appointment letter, promotion letters, RSA statement, passport
  photographs, clearance) they tick off or upload to, with uploads saved to their staff documents. HR gets Retirements
  ahead: the next 3, 6, 12 or 24 months, filtered by unit (including sub-units) and category, with CSV export; staff
  past their retirement date who are still serving are flagged there and on the dashboard; one click opens the
  retirement exit case in Offboarding when retirement is within `app.retirement.case-window-months` (12). On the staff
  record, the Appointment & Retirement tab shows HR the date, countdown, pension position and checklist progress, and
  lets them edit the PFA and RSA PIN. A daily job (`app.retirement.notice-cron`, default 07:20) tells the staff member
  and the head of their unit 12, 6 and 3 months before (`app.retirement.notice-months`), each milestone once per
  retirement date; someone added late gets only the nearest milestone. This replaces the tenure job's single 12-month
  retirement notice, and notices it already sent count as the 12-month milestone.
- Added an audit-ready Reports pack (`reports.pack` package, migration V83, permission `REPORTS_PACK` for HR_ADMIN and
  SYSTEM_ADMIN, behind the HR step-up): one-click downloads, as a spreadsheet (CSV for Excel; no Excel library is
  available) or a PDF with a cover page and page numbers, for an "as at" date and a session year. Reports: nominal roll
  grouped by faculty and department with totals; staff strength by unit and category, academic rank, gender and grade
  level; NUC-style academic staff return by department and rank with highest qualification and mode of employment;
  movements during the session (appointments, promotions, transfers, retirements, resignations, deaths, dismissals and
  other exits); leave and training summary. Staff are read 500 at a time; each download is time-limited
  (`uniservice.reports-pack.time-limit-seconds`, default 120) and written to the audit log, refused or not. Page
  "Reports pack" under Reports & audit.
- Added Visitor & guest management (`visitors` package, migration V82, new permission `VISITOR_DESK` for a new
  RECEPTION role plus HR_ADMIN and SYSTEM_ADMIN). Staff register the visitors they expect on My visitors (name, phone,
  organisation, purpose, building and office, date and expected time, optional vehicle plate; one day or a date range
  of up to 90 days for repeat visits); each gets a short visit code such as V-7K3Q and a QR code to share. Reception and
  security use the Visitor desk page (works on a tablet, refreshes itself): today's expected visitors, search by name,
  code or phone, check in (time, ID type shown, badge number given or numbered automatically, optional photo from the
  device camera or an upload) and check out. Walk-ins are registered on the spot with a host chosen from a staff search;
  the host is notified and asked in "Waiting for you" to let them in or turn them away, and the desk can check them in
  only after the host confirms. The host is notified in-app (and by email when it is on) when their visitor arrives.
  The desk prints a 4 x 3 inch PDF visitor badge (name, host, date, building, badge number, QR). Lists show who is on
  site now, visits by day and by building for a date range with CSV export, and visitors still in after
  `app.visitors.closing-time` (18:00) highlighted as overstays (also a "Waiting for you" item for the desk). Security
  keeps a denied-entry list with reasons; a visitor whose name or phone matches is shown with a clear warning and can
  be checked in only when security has cleared it and the desk records who and why. Privacy: a nightly job
  (`app.visitors.retention-cron`, 02:40) deletes visits whose last day is older than `app.visitors.retention-months`
  (12), with their check-in photos; photos are kept in the database, re-encoded, and only the desk and the host can
  see them; visitor names, phone numbers and codes are sent in request bodies, never in URLs.
- Added Performance goals & 360 feedback (`goals` and `feedback360` packages, migration V78). Goals: each year staff
  draft 3-8 goals (title, description, measure of success, weight, due date; weights add up to 100) and submit them to
  their supervisor (the head their appraisal goes to), who agrees them or sends them back with comments. Staff record
  progress (with optional evidence), the supervisor comments, and both record a mid-year check-in. At year end the
  supervisor rates each goal 1-5; the weighted score can be carried into that year's appraisal (new
  `appraisal_forms.goal_score`), and the appraisal form shows the agreed goals read-only. 360 feedback: HR (new
  `FEEDBACK360_MANAGE` for HR_ADMIN and SYSTEM_ADMIN) opens a round with dates, staff and 1-5 questions (defaults:
  teamwork, communication, reliability, leadership, service). Each person nominates 3-8 raters, the supervisor approves
  the list and may add raters, and raters answer from "Waiting for you". Answers are stored with no link to the rater;
  subject and supervisor see averages and comments (shuffled, unnamed) only once 3 raters have answered, with the
  self-rating alongside; HR sees who has answered, not who said what. Reports can be attached to an appraisal.
- Added Staff welfare & cooperative (`cooperative` and `welfare` packages, migration V85). Cooperative: one or more
  societies (registration number, minimum monthly savings, entrance fee, loan multiple, longest loan, flat interest,
  guarantors needed). Staff apply to join with a monthly amount of at least the minimum; once the cooperative officer
  approves, each payroll run deducts "Cooperative savings – <society>" (and "Cooperative entrance fee – <society>" once)
  through a new payslip contributor, never twice in a month, never for leavers, and not for staff on salary hold (payroll
  leaves them out). Deductions are recorded on the member's statement when the run is finalized. Members ask to change
  their monthly amount (effective the first open month after approval) or to withdraw savings (approved, then paid
  outside payroll and recorded with a reference; savings securing a loan stay back). Cooperative loans, kept apart from
  university staff loans but reusing `LoanService.installment`: up to the society's multiple of savings less what is
  owed, guarantors must be other active members and confirm in "Waiting for you", then the officer approves and
  "Cooperative loan #n" is deducted monthly until repaid. My cooperative shows balance, statement with running balance,
  loans with repayment schedule, and requests; the officer page shows members (flagging hand-entered "cooperative"
  standing deductions that would double-deduct), requests, loans, societies and monthly contributions matching what
  payroll deducted, with CSV export. Welfare: staff (or HR for them) raise bereavement, wedding, childbirth, serious
  illness or other requests with a note and optional document; HR sets the standard amount per type; the welfare
  officer approves (a different amount needs a reason), declines with a reason, and records payment; staff are notified
  at each step. New permissions `COOPERATIVE_MANAGE` and `WELFARE_MANAGE` (separate, because a cooperative is a
  staff-run society with its own officers while welfare grants are university money handled by HR), both granted to
  HR_ADMIN and SYSTEM_ADMIN; officer endpoints need the HR step-up.
- Added a staff self-service view for phones (screens under 600px; tablets and desktops are unchanged). The dashboard
  becomes a phone home with big tiles for the latest payslip (with a PDF download), the leave balance with "Apply for
  leave" (which opens the request form via `/leave?apply=1`), the ID card, unread notifications and "Waiting for you",
  then links to My profile, My retirement & pension, My HR requests, My teaching (academic staff), My appraisal, My
  documents, My letters, Travel, Holidays and Announcements; "Show the full dashboard" switches back for the visit. A
  bottom bar (Home, Leave, Payslips, Notifications with the unread count, More for the full menu) replaces reaching for
  the side menu. New Notifications page (`/notifications`) lists every notification. On phones, dialogs other than small
  confirmations fill the screen, the page never scrolls sideways, leave requests show as cards, and the wide tables on
  My letters and the travel cost lines fit. Payslips can be downloaded as PDF (`GET /api/payroll/payslips/{id}/pdf`, the
  same access rules as viewing one), also from My payslips.
- UniService can be installed as an app (PWA): `manifest.webmanifest` (name, the university blue `#1d4ed8` from
  `theme.ts`, 192 and 512 icons plus a maskable one and an Apple touch icon, drawn from the favicon by
  `frontend/scripts/make-icons.mjs`), and a small service worker (`sw.js`) that keeps only the hashed build files under
  `/assets/` and an offline page shown when there is no connection. It never stores API responses or HTML pages, so no
  personal data is kept on the device; new deploys bring new file names, and a file that is gone is passed through as
  the server's 404 so the reload-for-new-version logic keeps working. The server sends `sw.js`, the manifest and the
  offline page with `Cache-Control: no-cache` (always revalidated, so a new service worker is picked up straight away),
  the manifest as `application/manifest+json`, and the icons with a one-day cache. Phones show an "Install app" hint
  where the browser supports installing (on iPhone Safari, how to use Add to Home Screen), which can be dismissed.

- Added Workforce analytics (`analytics` package, migration V79, page under Reports & audit at `/analytics/workforce`).
  New permission ANALYTICS_VIEW for HR_ADMIN, SYSTEM_ADMIN and a new read-only MANAGEMENT role (e.g. Vice-Chancellor,
  Registrar), and PAYROLL_VIEW (FINANCE_OFFICER, SYSTEM_ADMIN, MANAGEMENT) for seeing pay figures without running
  payroll. Filters: unit (with its sub-units), staff category and date range (up to 15 years; default 1 January three
  years ago to today). Shows headcount at the end of each month (from hire dates and the last working day of completed
  separations; people marked separated without a completed separation are left out of the history); joiners, leavers
  and turnover per year (leavers / average of opening and closing headcount) with reasons for leaving; the current mix
  by category, grade level, gender, age band, highest recorded qualification and academic rank (read from the
  designation); retirements in each of the next five years from `RetirementRule`; vacancies against the establishment
  by unit; approved leave days by type; teaching load per department from the teaching roll-up (current semester; there
  are no student numbers in the system, so no staff-to-student ratio); and, only for viewers with PAYROLL_VIEW or
  PAYROLL_MANAGE, finalised payroll cost and paid overtime by unit and month (by the unit staff are in now, rolled up to
  the level below the chosen unit). Gender and age breakdowns per unit show groups of fewer than five as "<5" (plus the
  next smallest group when only one is hidden), and so do the totals when the chosen unit has no sub-units. Every chart
  has a table view and CSV export. Counting happens in PostgreSQL with grouped queries; results are cached for five
  minutes per filter set. Indexes added on staff unit and status, separations, leave, overtime and qualifications.

- Added Vehicle & transport requests (`transport` package, migration V84, new permission TRANSPORT_MANAGE for a new
  TRANSPORT_OFFICER role, HR_ADMIN and SYSTEM_ADMIN; officer pages behind step-up). Staff ask for transport (purpose,
  pick-up, destination, time out and back, passengers) on the new Transport page. The head of their unit approves first
  (found the way travel and leave find theirs; only that head can decide), then the transport officer assigns a vehicle
  and driver. A request linked to the staff member's approved duty-travel request skips the head, who approved the trip
  already. Assignment is refused when the vehicle or the driver is already booked for overlapping times, when the vehicle
  has too few passenger seats, is under repair or out of service or its insurance or road-worthiness runs out before
  the trip ends, or when the driver's licence does; the officer is offered the free vehicles with enough seats (smallest
  first) and the free drivers. The requester and the driver are notified; drivers see My trips and log the odometer out
  and in, the actual times and fuel bought (litres, amount, receipt upload), from which distance, km per litre and fuel
  cost per km are worked out. The officer keeps the fleet (plate, make and model, car/bus/coaster/pick-up/ambulance,
  seats, status, insurance and road-worthiness expiry, optionally linked to the vehicle's entry on the property
  register), drivers (staff records with licence number and expiry) and a maintenance log per vehicle; insurance,
  road-worthiness and licences are flagged 30 days before they expire, and a service when the vehicle is within 500 km
  or 30 days of its interval in km or months. The officer also gets a week board of each vehicle's bookings and reports
  (trips per unit and month, distance and fuel cost per vehicle, maintenance spend, idle vehicles) with CSV export.
  "Waiting for you" shows heads their queue, drivers upcoming trips and unfinished trip logs, and the officer the
  requests to assign and the fleet reminders.
- Added Duty rosters & shifts (`roster` package, migration V98, new permission ROSTER_MANAGE for HR_ADMIN and
  SYSTEM_ADMIN; manager page "Duty rosters" behind step-up). Roster managers define each unit's shift types (name, code,
  start and end time; a shift that ends at or before it starts crosses midnight) and build rosters of up to 31 days as a
  grid of staff by day: add a shift to a cell, fill a person's row, or copy another roster of the unit moved by the gap
  between start dates. Clashes are warnings, not blocks: approved leave on the day, another shift overlapping, or less
  than 11 hours' rest between shifts (`app.roster.min-rest-hours`). Publishing tells each person how many shifts they
  have; later changes to a published roster tell the people affected. Staff see their upcoming shifts on My shifts and
  the last two weeks compared with attendance (on time, late, no clock-in, on leave, left early, and time worked after
  the shift with a "Claim overtime" link that fills the overtime form); managers see the same per roster. Staff can ask
  a colleague in the unit to take a shift, optionally taking one of theirs in exchange; the colleague accepts or
  declines, then the head of the roster's unit (or, with no head, a roster manager) approves with the clashes the swap
  would cause in front of them, and the shifts change hands. "Waiting for you" shows swap requests to answer, the next
  shift within two days, and swaps to approve.
- Fixed night-shift clock-out: with no record for today, clocking out (and My attendance's "Today") uses yesterday's
  record when it is still open and began less than 16 hours ago, so a shift started before midnight can be clocked out
  after it and rostered vs clocked shows the real clock-out. A clock-out forgotten for longer is not closed the next day.
- Duty rosters can borrow staff from other units: the roster grid has a search by name or staff number over serving
  staff outside the roster's unit (up to 20 matches); a borrowed person gets a row marked with their own unit, and stays
  on the roster once they have a shift on it. Clash checks and swaps work for them as for the unit's own staff.
- Added Research grants & publications (`research` package, migration V86, new permission RESEARCH_MANAGE for the new
  RESEARCH_OFFICE role, HR_ADMIN and SYSTEM_ADMIN). Extends the academic package's publications with ordered authors
  (staff co-authors see them on their own list), indexing, PDF, BibTeX/RIS import with preview and duplicate skipping,
  research-office verification and an opt-in profile list. Grants with investigators, naira totals at the recorded rate,
  reporting dates and PI reports in "Waiting for you"; CSV exports; verified output on the promotion review page.
- Added Asset & interest declarations (`declarations` package, migration V94, new permission DECLARATION_REVIEW for the
  new COMPLIANCE_OFFICER role and SYSTEM_ADMIN). Compliance opens a declaration period with a deadline and gift threshold
  for all serving staff or chosen categories. Staff declare land and property, vehicles, shares, bank accounts (type and
  bank only; anything that looks like an account number is refused), liabilities, outside employment and directorships,
  gifts and conflicts of interest, save drafts, confirm and submit. A submitted declaration is read-only; amending makes a
  new version. Opening notice and reminders 14 and 3 days before the deadline (`app.declarations.reminder-days`), the
  open declaration in "Waiting for you", and a compliance view (submitted / late / not submitted, mark reviewed or flag
  for follow-up, CSV export of statuses only). Only the staff member and DECLARATION_REVIEW holders, after the step-up,
  can read a declaration; every view and export is written to the audit log.
- Added Union dues & check-off (`unions` package, migration V92, new permission UNION_MANAGE for HR_ADMIN and
  SYSTEM_ADMIN; officer endpoints need the HR step-up). Unions (seeded ASUU for academic staff, SSANU, NASU and NAAT for
  non-academic staff, each at 1% of basic from 2026-01 as a starting point to confirm) with the staff categories they
  cover, where dues are paid, and dues rates as a percentage of basic or a fixed monthly amount; a new rate starts in a
  month after the last finalized payroll, so earlier months keep their rate and the history stays. Staff join one union
  at a time (checked against their category), from My union or added by HR with a join date, and leave with an exit
  date. Each payroll run deducts "Union dues – CODE" through a new payslip contributor for every month the staff member
  is a member on its last day, never twice in a month and never for leavers; it is recorded when the run is finalized.
  If a hand-entered standing deduction or an active pay component already mentions the union (or "union"), no automatic
  line is added and the member is flagged on the Union dues page. My union shows membership, estimated monthly dues and
  the dues history; the Union dues page has members, the monthly remittance per union (members, amounts, total; a draft
  run shows what it would deduct) with CSV export, and the unions with their rate history.
- Added Health insurance (NHIS/HMO) enrolment, built on the medical module's insurance enrolment (migration V95, new
  permission HEALTH_INSURANCE_MANAGE for HR_ADMIN and SYSTEM_ADMIN; HR endpoints need the HR step-up). HR keeps schemes
  (type, HMO, plan, monthly premium as a fixed amount or a % of basic, the staff share of it, how many spouses, children
  (with an optional age limit) and other dependants are covered, how many months before a change of provider, effective
  dates) and accredited providers (hospitals, clinics and others, linked to the schemes that accredit them). On My health,
  staff who are not enrolled see the open schemes with what they would pay, and enrol themselves with a primary provider
  and their dependants within the scheme's limit; the limit also applies to later dependant requests, counting those
  still waiting. Staff ask HR to change provider once the scheme's waiting period has passed; HR approves or declines
  (with a reason) and the change appears in 'Waiting for you'. HR records the card number of the member and of each
  dependant once issued, can enrol staff (including moving hand-recorded enrolments onto a scheme, keeping their cards)
  and end cover. Payroll deducts "Health insurance – scheme" (the staff share) through a new payslip contributor for
  every month of cover and records the university's share as an employer benefit cost. If the member also has a
  hand-made health deduction (a running standing deduction or active pay component named NHIS, NHIA, HMO or health, or a
  health benefit plan with a staff cost), the scheme line is left out so nobody pays twice, and the member is flagged on
  the overview, the enrolments list and in 'Waiting for you'. Reports: enrolled against not enrolled (with an Enrol
  button), members and dependants per scheme and per provider, and the monthly premium schedule per scheme (members,
  lives, premium, staff and university share) with CSV export.
- Added Casual & contract staff (`engagements` package, migration V96, new permission ENGAGEMENT_MANAGE for HR_ADMIN
  and SYSTEM_ADMIN). Temporary workers stay ordinary staff records; each engagement (casual daily-paid, fixed-term,
  visiting/adjunct or consultant) records the unit, dates, pay basis (daily, monthly or per session), amount, funding
  source and cost centre, and copies the employment type and contract dates onto the staff record. Days or sessions are
  entered per month (casual days fall back to attendance) and give a monthly pay schedule with CSV export; monthly
  contracts are pro rata in part months. Payroll pays only from salary scales, so engagements are not fed into payroll
  runs: the schedule is what is paid, and anyone also on a payroll grade is flagged. Reminders 60/30/7 days before the end
  go to the unit head and HR (notification and "Waiting for you"); heads advise, HR renews (a new engagement linked to the
  old) or lets it expire. An engagement that ends without renewal disables the person's login as separation does, and a
  later engagement restores it. Reports: running engagements by unit and type, those ending in 90 days, monthly cost by
  unit and funding source. Settings under `app.engagements.*`.
- Onboarding checklists (`onboarding` package, migration V93, new permission ONBOARDING_MANAGE for HR_ADMIN and
  SYSTEM_ADMIN). HR keeps onboarding templates, matched by staff category and employment type, made of tasks each done
  by HR, a named unit (ICT, Bursary, Works...: its head and the staff posted there), the new hire's department head
  (going up the unit tree when the unit has no head) or the new hire, due a number of days from the resumption date,
  plus a welcome message and a welcome pack of uploaded documents and links. Hiring a candidate now makes the checklist
  from the best matching template (replacing the fixed list in recruitment); HR can also start one by hand for an
  existing profile, add tasks to it or cancel it. Owners tick tasks off with a note on the new Onboarding tasks page;
  overdue tasks are flagged. The new hire sees their checklist, progress and welcome pack on My onboarding, and HR sees
  progress across all new hires on the Onboarding page. "Waiting for you" lists the new hire's and each owner's open
  tasks, and for HR the open HR tasks and all overdue ones. Existing onboarding tasks are kept, grouped into one
  checklist per staff member, and the old list becomes the editable "Standard onboarding" template.
- Added Grievance & whistleblowing ("Speak up": `speakup` package, migration V97, new restricted permission
  SPEAKUP_HANDLE for the new GRIEVANCE_OFFICER role and SYSTEM_ADMIN, not HR_ADMIN). Kept apart from discipline records.
  Staff raise a named grievance (seen only by them and the assigned handler) or a whistleblowing report, which can be
  fully anonymous: no account or created_by is stored, the date is kept without the time, the audit log skips
  `/api/speak-up/anonymous`, and the reporter gets a reference plus a one-time access code (only its SHA-256 hash is
  stored) to follow the case and exchange messages. Handlers need step-up; new cases show only reference and category
  until assigned, only the assigned handler can open a case, every opening is written to the audit log, and nobody can
  be given a case they raised or are named in. Status flow received → under review → investigating → resolved or
  dismissed (with a written outcome), internal notes never shown to the reporter. "Waiting for you" shows handlers new
  cases to assign and their cases with unanswered reporter messages.
- Added Succession planning (`succession` package, migration V99, new permission SUCCESSION_MANAGE for HR_ADMIN and
  SYSTEM_ADMIN; page and API behind step-up). HR marks key posts (Registrar, Bursar, Deans, HODs, unit heads), optionally
  tied to the unit they lead and the post on the establishment, with their criticality and incumbent, and nominates
  successors with their readiness (ready now, in 1–2 years, in 3+ years) and development actions (training linked to a
  training programme, acting appointments, mentoring, secondments; overdue ones are flagged). Talent pools such as
  "Future HODs" hold staff being prepared for leadership. The risk view lists active key posts that are vacant, whose
  incumbent retires within 24 months by the retirement rule, or that have no successor ready now, worst first. A
  successor's summary reads their appraisals, training, promotion applications, nominations and pools from the existing
  records without copying them.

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
