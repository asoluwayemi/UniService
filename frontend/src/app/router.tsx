import { Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { lazyPage } from './lazyPage';
import { PageLoadBoundary } from '../components/PageLoadBoundary';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { DashboardLayout } from '../features/dashboard/DashboardLayout';
import { ProtectedRoute } from '../components/ProtectedRoute';
import { RequireHrStepUp } from '../components/RequireHrStepUp';

const ProfileChangesPage = lazyPage(() => import('../features/profilechange/ProfileChangesPage'), 'ProfileChangesPage');
const TenurePage = lazyPage(() => import('../features/tenure/TenurePage'), 'TenurePage');
const EstablishmentPage = lazyPage(() => import('../features/establishment/EstablishmentPage'), 'EstablishmentPage');
const ForgotPasswordPage = lazyPage(() => import('../features/auth/pages/ForgotPasswordPage'), 'ForgotPasswordPage');
const ResetPasswordPage = lazyPage(() => import('../features/auth/pages/ResetPasswordPage'), 'ResetPasswordPage');
const DashboardHome = lazyPage(() => import('../features/dashboard/DashboardHome'), 'DashboardHome');
const ChangePasswordPage = lazyPage(() => import('../features/account/ChangePasswordPage'), 'ChangePasswordPage');
const UsersPage = lazyPage(() => import('../features/admin/UsersPage'), 'UsersPage');
const OrgUnitsPage = lazyPage(() => import('../features/organization/OrgUnitsPage'), 'OrgUnitsPage');
const MyRequestsPage = lazyPage(() => import('../features/organization/MyRequestsPage'), 'MyRequestsPage');
const ApprovalsPage = lazyPage(() => import('../features/organization/ApprovalsPage'), 'ApprovalsPage');
const StaffDirectoryPage = lazyPage(() => import('../features/staff/StaffDirectoryPage'), 'StaffDirectoryPage');
const StaffProfileDetailPage = lazyPage(() => import('../features/staff/StaffProfileDetailPage'), 'StaffProfileDetailPage');
const MyProfilePage = lazyPage(() => import('../features/staff/MyProfilePage'), 'MyProfilePage');
const AppraisalCyclesPage = lazyPage(() => import('../features/appraisal/AppraisalCyclesPage'), 'AppraisalCyclesPage');
const MyAppraisalPage = lazyPage(() => import('../features/appraisal/MyAppraisalPage'), 'MyAppraisalPage');
const PendingAppraisalActionsPage = lazyPage(() => import('../features/appraisal/PendingAppraisalActionsPage'), 'PendingAppraisalActionsPage');
const AppraisalDetailPage = lazyPage(() => import('../features/appraisal/AppraisalDetailPage'), 'AppraisalDetailPage');
const TotpEnrollPage = lazyPage(() => import('../features/hr/TotpEnrollPage'), 'TotpEnrollPage');
const HrStepUpPage = lazyPage(() => import('../features/hr/HrStepUpPage'), 'HrStepUpPage');
const HrPortalHome = lazyPage(() => import('../features/hr/HrPortalHome'), 'HrPortalHome');
const LeaveRequestsPage = lazyPage(() => import('../features/leave/LeaveRequestsPage'), 'LeaveRequestsPage');
const LeaveCalendarPage = lazyPage(() => import('../features/leave/LeaveCalendarPage'), 'LeaveCalendarPage');
const CareerProgressionPage = lazyPage(() => import('../features/promotion/CareerProgressionPage'), 'CareerProgressionPage');
const PromotionReviewPage = lazyPage(() => import('../features/promotion/PromotionReviewPage'), 'PromotionReviewPage');
const PromotionApplicationDetailPage = lazyPage(() => import('../features/promotion/PromotionApplicationDetailPage'), 'PromotionApplicationDetailPage');
const DeveloperPage = lazyPage(() => import('../features/devops/DeveloperPage'), 'DeveloperPage');
const RecruitmentPage = lazyPage(() => import('../features/recruitment/RecruitmentPage'), 'RecruitmentPage');
const CareersPage = lazyPage(() => import('../features/recruitment/CareersPage'), 'CareersPage');
const MyOnboardingPage = lazyPage(() => import('../features/onboarding/MyOnboardingPage'), 'MyOnboardingPage');
const OnboardingTasksPage = lazyPage(() => import('../features/onboarding/OnboardingTasksPage'), 'OnboardingTasksPage');
const OnboardingPage = lazyPage(() => import('../features/onboarding/OnboardingPage'), 'OnboardingPage');
const PayrollPage = lazyPage(() => import('../features/payroll/PayrollPage'), 'PayrollPage');
const MyPayslipsPage = lazyPage(() => import('../features/payroll/MyPayslipsPage'), 'MyPayslipsPage');
const MyLoansPage = lazyPage(() => import('../features/loans/MyLoansPage'), 'MyLoansPage');
const LoansPage = lazyPage(() => import('../features/loans/LoansPage'), 'LoansPage');
const MyOvertimePage = lazyPage(() => import('../features/overtime/MyOvertimePage'), 'MyOvertimePage');
const OvertimeApprovalsPage = lazyPage(() => import('../features/overtime/OvertimeApprovalsPage'), 'OvertimeApprovalsPage');
const OvertimePage = lazyPage(() => import('../features/overtime/OvertimePage'), 'OvertimePage');
const MyLettersPage = lazyPage(() => import('../features/letters/MyLettersPage'), 'MyLettersPage');
const LettersPage = lazyPage(() => import('../features/letters/LettersPage'), 'LettersPage');
const VerifyLetterPage = lazyPage(() => import('../features/letters/VerifyLetterPage'), 'VerifyLetterPage');
const AnnouncementsPage = lazyPage(() => import('../features/announcements/AnnouncementsPage'), 'AnnouncementsPage');
const ManageAnnouncementsPage = lazyPage(() => import('../features/announcements/ManageAnnouncementsPage'), 'ManageAnnouncementsPage');
const BulkMessagesPage = lazyPage(() => import('../features/bulkmessages/BulkMessagesPage'), 'BulkMessagesPage');
const SurveysPage = lazyPage(() => import('../features/surveys/SurveysPage'), 'SurveysPage');
const ManageSurveysPage = lazyPage(() => import('../features/surveys/ManageSurveysPage'), 'ManageSurveysPage');
const MyIdCardPage = lazyPage(() => import('../features/idcards/MyIdCardPage'), 'MyIdCardPage');
const IdCardsPage = lazyPage(() => import('../features/idcards/IdCardsPage'), 'IdCardsPage');
const VerifyCardPage = lazyPage(() => import('../features/idcards/VerifyCardPage'), 'VerifyCardPage');
const MyHealthPage = lazyPage(() => import('../features/medical/MyHealthPage'), 'MyHealthPage');
const MedicalRecordsPage = lazyPage(() => import('../features/medical/MedicalRecordsPage'), 'MedicalRecordsPage');
const RequireMedicalAccess = lazyPage(() => import('../features/medical/MedicalRecordsPage'), 'RequireMedicalAccess');
const MyServicePage = lazyPage(() => import('../features/longservice/MyServicePage'), 'MyServicePage');
const HolidaysPage = lazyPage(() => import('../features/holidays/HolidaysPage'), 'HolidaysPage');
const ManageHolidaysPage = lazyPage(() => import('../features/holidays/ManageHolidaysPage'), 'ManageHolidaysPage');
const LongServicePage = lazyPage(() => import('../features/longservice/LongServicePage'), 'LongServicePage');
const CommitteesPage = lazyPage(() => import('../features/committees/CommitteesPage'), 'CommitteesPage');
const CommitteeDetailPage = lazyPage(() => import('../features/committees/CommitteeDetailPage'), 'CommitteeDetailPage');
const MyCommitteesPage = lazyPage(() => import('../features/committees/MyCommitteesPage'), 'MyCommitteesPage');
const MyPropertyPage = lazyPage(() => import('../features/property/MyPropertyPage'), 'MyPropertyPage');
const PropertyPage = lazyPage(() => import('../features/property/PropertyPage'), 'PropertyPage');
const MyHousingPage = lazyPage(() => import('../features/housing/MyHousingPage'), 'MyHousingPage');
const HousingPage = lazyPage(() => import('../features/housing/HousingPage'), 'HousingPage');
const MyCooperativePage = lazyPage(() => import('../features/cooperative/MyCooperativePage'), 'MyCooperativePage');
const CooperativePage = lazyPage(() => import('../features/cooperative/CooperativePage'), 'CooperativePage');
const MyUnionPage = lazyPage(() => import('../features/unions/MyUnionPage'), 'MyUnionPage');
const UnionsPage = lazyPage(() => import('../features/unions/UnionsPage'), 'UnionsPage');
const HealthInsurancePage = lazyPage(() => import('../features/healthinsurance/HealthInsurancePage'), 'HealthInsurancePage');
const MyWelfarePage = lazyPage(() => import('../features/welfare/MyWelfarePage'), 'MyWelfarePage');
const WelfarePage = lazyPage(() => import('../features/welfare/WelfarePage'), 'WelfarePage');
const MyTravelPage = lazyPage(() => import('../features/travel/MyTravelPage'), 'MyTravelPage');
const TravelApprovalsPage = lazyPage(() => import('../features/travel/TravelApprovalsPage'), 'TravelApprovalsPage');
const TravelManagePage = lazyPage(() => import('../features/travel/TravelManagePage'), 'TravelManagePage');
const VerificationPage = lazyPage(() => import('../features/verification/VerificationPage'), 'VerificationPage');
const ManageVerificationPage = lazyPage(() => import('../features/verification/ManageVerificationPage'), 'ManageVerificationPage');
const MyDeclarationsPage = lazyPage(() => import('../features/declarations/MyDeclarationsPage'), 'MyDeclarationsPage');
const ManageDeclarationsPage = lazyPage(() => import('../features/declarations/ManageDeclarationsPage'), 'ManageDeclarationsPage');
const MySabbaticalPage = lazyPage(() => import('../features/sabbatical/MySabbaticalPage'), 'MySabbaticalPage');
const SabbaticalApprovalsPage = lazyPage(() => import('../features/sabbatical/SabbaticalApprovalsPage'), 'SabbaticalApprovalsPage');
const SabbaticalManagePage = lazyPage(() => import('../features/sabbatical/SabbaticalManagePage'), 'SabbaticalManagePage');
const MyRetirementPage = lazyPage(() => import('../features/retirement/MyRetirementPage'), 'MyRetirementPage');
const RetirementsPage = lazyPage(() => import('../features/retirement/RetirementsPage'), 'RetirementsPage');
const MyTeachingPage = lazyPage(() => import('../features/teaching/MyTeachingPage'), 'MyTeachingPage');
const TeachingDepartmentPage = lazyPage(() => import('../features/teaching/TeachingDepartmentPage'), 'TeachingDepartmentPage');
const TeachingRollUpPage = lazyPage(() => import('../features/teaching/TeachingRollUpPage'), 'TeachingRollUpPage');
const TeachingManagePage = lazyPage(() => import('../features/teaching/TeachingManagePage'), 'TeachingManagePage');
const MyTransportPage = lazyPage(() => import('../features/transport/MyTransportPage'), 'MyTransportPage');
const TransportApprovalsPage = lazyPage(() => import('../features/transport/TransportApprovalsPage'), 'TransportApprovalsPage');
const MyTripsPage = lazyPage(() => import('../features/transport/MyTripsPage'), 'MyTripsPage');
const TransportManagePage = lazyPage(() => import('../features/transport/TransportManagePage'), 'TransportManagePage');
const MyShiftsPage = lazyPage(() => import('../features/rosters/MyShiftsPage'), 'MyShiftsPage');
const SwapApprovalsPage = lazyPage(() => import('../features/rosters/SwapApprovalsPage'), 'SwapApprovalsPage');
const RosterManagePage = lazyPage(() => import('../features/rosters/RosterManagePage'), 'RosterManagePage');
const SuccessionPage = lazyPage(() => import('../features/succession/SuccessionPage'), 'SuccessionPage');
const MyVisitorsPage = lazyPage(() => import('../features/visitors/MyVisitorsPage'), 'MyVisitorsPage');
const VisitorDeskPage = lazyPage(() => import('../features/visitors/VisitorDeskPage'), 'VisitorDeskPage');
const SpeakUpPage = lazyPage(() => import('../features/speakup/SpeakUpPage'), 'SpeakUpPage');
const CaseHandlingPage = lazyPage(() => import('../features/speakup/CaseHandlingPage'), 'CaseHandlingPage');
const RequireSpeakUpHandler = lazyPage(() => import('../features/speakup/CaseHandlingPage'), 'RequireSpeakUpHandler');
const MyGoalsPage = lazyPage(() => import('../features/goals/MyGoalsPage'), 'MyGoalsPage');
const TeamGoalsPage = lazyPage(() => import('../features/goals/TeamGoalsPage'), 'TeamGoalsPage');
const MyFeedbackPage = lazyPage(() => import('../features/feedback360/MyFeedbackPage'), 'MyFeedbackPage');
const FeedbackApprovalsPage = lazyPage(() => import('../features/feedback360/FeedbackApprovalsPage'), 'FeedbackApprovalsPage');
const FeedbackManagePage = lazyPage(() => import('../features/feedback360/FeedbackManagePage'), 'FeedbackManagePage');
const MyResearchPage = lazyPage(() => import('../features/research/MyResearchPage'), 'MyResearchPage');
const ResearchManagePage = lazyPage(() => import('../features/research/ResearchManagePage'), 'ResearchManagePage');
const EngagementsManagePage = lazyPage(() => import('../features/engagements/EngagementsManagePage'), 'EngagementsManagePage');
const UnitEngagementsPage = lazyPage(() => import('../features/engagements/UnitEngagementsPage'), 'UnitEngagementsPage');
const StaffImportPage = lazyPage(() => import('../features/staffimport/StaffImportPage'), 'StaffImportPage');
const MyHrRequestsPage = lazyPage(() => import('../features/helpdesk/MyHrRequestsPage'), 'MyHrRequestsPage');
const MyNotificationsPage = lazyPage(() => import('../features/mobile/MyNotificationsPage'), 'MyNotificationsPage');
const HelpdeskPage = lazyPage(() => import('../features/helpdesk/HelpdeskPage'), 'HelpdeskPage');
const MyAttendancePage = lazyPage(() => import('../features/attendance/MyAttendancePage'), 'MyAttendancePage');
const AttendanceReportPage = lazyPage(() => import('../features/attendance/AttendanceReportPage'), 'AttendanceReportPage');
const ReportsPage = lazyPage(() => import('../features/reports/ReportsPage'), 'ReportsPage');
const WorkforceAnalyticsPage = lazyPage(() => import('../features/analytics/WorkforceAnalyticsPage'), 'WorkforceAnalyticsPage');
const AuditLogPage = lazyPage(() => import('../features/audit/AuditLogPage'), 'AuditLogPage');
const ReportsPackPage = lazyPage(() => import('../features/reportspack/ReportsPackPage'), 'ReportsPackPage');
const MyDocumentsPage = lazyPage(() => import('../features/documents/MyDocumentsPage'), 'MyDocumentsPage');
const StaffDocumentsPage = lazyPage(() => import('../features/documents/StaffDocumentsPage'), 'StaffDocumentsPage');
const MyExitPage = lazyPage(() => import('../features/separation/MyExitPage'), 'MyExitPage');
const OffboardingPage = lazyPage(() => import('../features/separation/OffboardingPage'), 'OffboardingPage');
const MyExitInterviewPage = lazyPage(() => import('../features/exitinterviews/MyExitInterviewPage'), 'MyExitInterviewPage');
const ExitInterviewsPage = lazyPage(() => import('../features/exitinterviews/ExitInterviewsPage'), 'ExitInterviewsPage');
const ExitTrendsPage = lazyPage(() => import('../features/exitinterviews/ExitTrendsPage'), 'ExitTrendsPage');
const MyTrainingPage = lazyPage(() => import('../features/training/MyTrainingPage'), 'MyTrainingPage');
const TrainingPage = lazyPage(() => import('../features/training/TrainingPage'), 'TrainingPage');
const MyCasesPage = lazyPage(() => import('../features/discipline/MyCasesPage'), 'MyCasesPage');
const DisciplinePage = lazyPage(() => import('../features/discipline/DisciplinePage'), 'DisciplinePage');
const MyBenefitsPage = lazyPage(() => import('../features/benefits/MyBenefitsPage'), 'MyBenefitsPage');
const BenefitsPage = lazyPage(() => import('../features/benefits/BenefitsPage'), 'BenefitsPage');

const DeanPortalPage = lazyPage(() => import('../features/leadership/DeanPortalPage'), 'DeanPortalPage');
const HodPortalPage = lazyPage(() => import('../features/leadership/HodPortalPage'), 'HodPortalPage');
const HouPortalPage = lazyPage(() => import('../features/leadership/HouPortalPage'), 'HouPortalPage');
const AcademicPortalPage = lazyPage(() => import('../features/academic/AcademicPortalPage'), 'AcademicPortalPage');

const BrandingSettingsPage = lazyPage(() => import('../features/settings/BrandingSettingsPage'), 'BrandingSettingsPage');
const NotFoundPage = lazyPage(() => import('../features/dashboard/NotFoundPage'), 'NotFoundPage');

export function AppRouter() {
  const { pathname } = useLocation();
  return (
    <PageLoadBoundary fullPage resetKey={pathname}>
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route path="/careers" element={<CareersPage />} />
      <Route path="/verify" element={<VerifyLetterPage />} />
      <Route path="/verify/:code" element={<VerifyLetterPage />} />
      <Route path="/card" element={<VerifyCardPage />} />
      <Route path="/card/:code" element={<VerifyCardPage />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />

      <Route
        element={
          <ProtectedRoute>
            <DashboardLayout />
          </ProtectedRoute>
        }
      >
        <Route path="/" element={<Navigate to="/dashboard" replace />} />
        <Route path="/dashboard" element={<DashboardHome />} />
        <Route path="/account/password" element={<ChangePasswordPage />} />
        <Route path="/staff/me" element={<MyProfilePage />} />
        <Route path="/academic-portal" element={<AcademicPortalPage />} />
        <Route path="/leave" element={<LeaveRequestsPage />} />
        <Route path="/leave/calendar" element={<LeaveCalendarPage mode="unit" />} />
        <Route path="/leave/calendar/team" element={<LeaveCalendarPage mode="team" />} />
        <Route
          path="/leave/calendar/university"
          element={
            <ProtectedRoute requiredPermission="STAFF_READ">
              <RequireHrStepUp>
                <LeaveCalendarPage mode="hr" />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route path="/my-onboarding" element={<MyOnboardingPage />} />
        <Route path="/onboarding-tasks" element={<OnboardingTasksPage />} />
        <Route path="/my-payslips" element={<MyPayslipsPage />} />
        <Route path="/my-loans" element={<MyLoansPage />} />
        <Route path="/my-overtime" element={<MyOvertimePage />} />
        <Route path="/overtime/approvals" element={<OvertimeApprovalsPage />} />
        <Route path="/my-letters" element={<MyLettersPage />} />
        <Route path="/my-id-card" element={<MyIdCardPage />} />
        <Route path="/my-health" element={<MyHealthPage />} />
        <Route path="/my-declarations" element={<MyDeclarationsPage />} />
        <Route path="/my-service" element={<MyServicePage />} />
        <Route path="/holidays" element={<HolidaysPage />} />
        <Route path="/my-committees" element={<MyCommitteesPage />} />
        <Route path="/committees/:id" element={<CommitteeDetailPage />} />
        <Route path="/my-property" element={<MyPropertyPage />} />
        <Route path="/my-housing" element={<MyHousingPage />} />
        <Route path="/my-cooperative" element={<MyCooperativePage />} />
        <Route path="/my-union" element={<MyUnionPage />} />
        <Route path="/my-welfare" element={<MyWelfarePage />} />
        <Route path="/my-travel" element={<MyTravelPage />} />
        <Route path="/travel/approvals" element={<TravelApprovalsPage />} />
        <Route path="/my-sabbatical" element={<MySabbaticalPage />} />
        <Route path="/sabbatical/approvals" element={<SabbaticalApprovalsPage />} />
        <Route path="/my-retirement" element={<MyRetirementPage />} />
        <Route path="/my-teaching" element={<MyTeachingPage />} />
        <Route path="/teaching/department" element={<TeachingDepartmentPage />} />
        <Route path="/teaching/faculty" element={<TeachingRollUpPage />} />
        <Route path="/my-transport" element={<MyTransportPage />} />
        <Route path="/transport/approvals" element={<TransportApprovalsPage />} />
        <Route path="/my-trips" element={<MyTripsPage />} />
        <Route path="/my-shifts" element={<MyShiftsPage />} />
        <Route path="/rosters/swaps" element={<SwapApprovalsPage />} />
        <Route path="/my-goals" element={<MyGoalsPage />} />
        <Route path="/goals/team" element={<TeamGoalsPage />} />
        <Route path="/my-feedback" element={<MyFeedbackPage />} />
        <Route path="/feedback-360/approvals" element={<FeedbackApprovalsPage />} />
        <Route path="/my-research" element={<MyResearchPage />} />
        <Route path="/my-unit-engagements" element={<UnitEngagementsPage />} />
        <Route path="/my-hr-requests" element={<MyHrRequestsPage />} />
        <Route path="/notifications" element={<MyNotificationsPage />} />
        <Route path="/my-visitors" element={<MyVisitorsPage />} />
        <Route path="/speak-up" element={<SpeakUpPage />} />
        <Route
          path="/speak-up/cases"
          element={
            <ProtectedRoute>
              <RequireSpeakUpHandler>
                <RequireHrStepUp>
                  <CaseHandlingPage />
                </RequireHrStepUp>
              </RequireSpeakUpHandler>
            </ProtectedRoute>
          }
        />
        <Route
          path="/visitor-desk"
          element={
            <ProtectedRoute requiredPermission="VISITOR_DESK">
              <VisitorDeskPage />
            </ProtectedRoute>
          }
        />
        <Route path="/announcements" element={<AnnouncementsPage />} />
        <Route path="/surveys" element={<SurveysPage />} />
        <Route path="/verification" element={<VerificationPage />} />
        <Route path="/attendance" element={<MyAttendancePage />} />
        <Route path="/my-documents" element={<MyDocumentsPage />} />
        <Route path="/my-exit" element={<MyExitPage />} />
        <Route path="/my-exit-interview" element={<MyExitInterviewPage />} />
        <Route path="/my-training" element={<MyTrainingPage />} />
        <Route path="/my-cases" element={<MyCasesPage />} />
        <Route path="/my-benefits" element={<MyBenefitsPage />} />
        <Route
          path="/benefits"
          element={
            <ProtectedRoute requiredPermission="BENEFITS_MANAGE">
              <BenefitsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/discipline"
          element={
            <ProtectedRoute requiredPermission="DISCIPLINE_MANAGE">
              <RequireHrStepUp>
                <DisciplinePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/training"
          element={
            <ProtectedRoute requiredPermission="TRAINING_MANAGE">
              <RequireHrStepUp>
                <TrainingPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/offboarding"
          element={
            <ProtectedRoute requiredPermission="SEPARATION_MANAGE">
              <RequireHrStepUp>
                <OffboardingPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/exit-interviews"
          element={
            <ProtectedRoute requiredPermission="EXIT_INTERVIEW_VIEW">
              <RequireHrStepUp>
                <ExitInterviewsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/exit-interviews/trends"
          element={
            <ProtectedRoute requiredPermission="EXIT_INTERVIEW_VIEW">
              <RequireHrStepUp>
                <ExitTrendsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/reports"
          element={
            <ProtectedRoute requiredPermission="REPORT_READ">
              <ReportsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/analytics/workforce"
          element={
            <ProtectedRoute requiredPermission="ANALYTICS_VIEW">
              <WorkforceAnalyticsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/reports-pack"
          element={
            <ProtectedRoute requiredPermission="REPORTS_PACK">
              <RequireHrStepUp>
                <ReportsPackPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/audit"
          element={
            <ProtectedRoute requiredPermission="AUDIT_READ">
              <AuditLogPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/establishment"
          element={
            <ProtectedRoute requiredPermission="STAFF_READ">
              <RequireHrStepUp>
                <EstablishmentPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/tenure"
          element={
            <ProtectedRoute requiredPermission="STAFF_READ">
              <RequireHrStepUp>
                <TenurePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/profile-changes"
          element={
            <ProtectedRoute requiredPermission="STAFF_WRITE">
              <RequireHrStepUp>
                <ProfileChangesPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/staff-documents"
          element={
            <ProtectedRoute requiredPermission="DOCUMENT_MANAGE">
              <RequireHrStepUp>
                <StaffDocumentsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/attendance/report"
          element={
            <ProtectedRoute requiredPermission="ATTENDANCE_MANAGE">
              <RequireHrStepUp>
                <AttendanceReportPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/letters"
          element={
            <ProtectedRoute requiredPermission="LETTER_MANAGE">
              <RequireHrStepUp>
                <LettersPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/announcements/manage"
          element={
            <ProtectedRoute requiredPermission="ANNOUNCEMENT_MANAGE">
              <RequireHrStepUp>
                <ManageAnnouncementsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/bulk-messages"
          element={
            <ProtectedRoute requiredPermission="BULK_MESSAGE_SEND">
              <RequireHrStepUp>
                <BulkMessagesPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/medical"
          element={
            <ProtectedRoute>
              <RequireMedicalAccess>
                <RequireHrStepUp>
                  <MedicalRecordsPage />
                </RequireHrStepUp>
              </RequireMedicalAccess>
            </ProtectedRoute>
          }
        />
        <Route
          path="/surveys/manage"
          element={
            <ProtectedRoute requiredPermission="SURVEY_MANAGE">
              <RequireHrStepUp>
                <ManageSurveysPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/id-cards"
          element={
            <ProtectedRoute requiredPermission="ID_CARD_MANAGE">
              <RequireHrStepUp>
                <IdCardsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/holidays/manage"
          element={
            <ProtectedRoute requiredPermission="CALENDAR_MANAGE">
              <RequireHrStepUp>
                <ManageHolidaysPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/long-service"
          element={
            <ProtectedRoute requiredPermission="AWARD_MANAGE">
              <RequireHrStepUp>
                <LongServicePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/committees"
          element={
            <ProtectedRoute requiredPermission="COMMITTEE_MANAGE">
              <RequireHrStepUp>
                <CommitteesPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/property"
          element={
            <ProtectedRoute requiredPermission="PROPERTY_MANAGE">
              <RequireHrStepUp>
                <PropertyPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/verification/manage"
          element={
            <ProtectedRoute requiredPermission="VERIFICATION_MANAGE">
              <RequireHrStepUp>
                <ManageVerificationPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/declarations/manage"
          element={
            <ProtectedRoute requiredPermission="DECLARATION_REVIEW">
              <RequireHrStepUp>
                <ManageDeclarationsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/housing"
          element={
            <ProtectedRoute requiredPermission="HOUSING_MANAGE">
              <RequireHrStepUp>
                <HousingPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/cooperative"
          element={
            <ProtectedRoute requiredPermission="COOPERATIVE_MANAGE">
              <RequireHrStepUp>
                <CooperativePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/health-insurance"
          element={
            <ProtectedRoute requiredPermission="HEALTH_INSURANCE_MANAGE">
              <RequireHrStepUp>
                <HealthInsurancePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/unions"
          element={
            <ProtectedRoute requiredPermission="UNION_MANAGE">
              <RequireHrStepUp>
                <UnionsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/welfare"
          element={
            <ProtectedRoute requiredPermission="WELFARE_MANAGE">
              <RequireHrStepUp>
                <WelfarePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/travel/manage"
          element={
            <ProtectedRoute requiredPermission="TRAVEL_MANAGE">
              <RequireHrStepUp>
                <TravelManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/sabbatical/manage"
          element={
            <ProtectedRoute requiredPermission="SABBATICAL_MANAGE">
              <RequireHrStepUp>
                <SabbaticalManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/retirements"
          element={
            <ProtectedRoute requiredPermission="RETIREMENT_MANAGE">
              <RequireHrStepUp>
                <RetirementsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/teaching/manage"
          element={
            <ProtectedRoute requiredPermission="TEACHING_MANAGE">
              <RequireHrStepUp>
                <TeachingManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/transport/manage"
          element={
            <ProtectedRoute requiredPermission="TRANSPORT_MANAGE">
              <RequireHrStepUp>
                <TransportManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/rosters/manage"
          element={
            <ProtectedRoute requiredPermission="ROSTER_MANAGE">
              <RequireHrStepUp>
                <RosterManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/succession"
          element={
            <ProtectedRoute requiredPermission="SUCCESSION_MANAGE">
              <RequireHrStepUp>
                <SuccessionPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/feedback-360/manage"
          element={
            <ProtectedRoute requiredPermission="FEEDBACK360_MANAGE">
              <RequireHrStepUp>
                <FeedbackManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/research/manage"
          element={
            <ProtectedRoute requiredPermission="RESEARCH_MANAGE">
              <RequireHrStepUp>
                <ResearchManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/engagements/manage"
          element={
            <ProtectedRoute requiredPermission="ENGAGEMENT_MANAGE">
              <RequireHrStepUp>
                <EngagementsManagePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/staff-import"
          element={
            <ProtectedRoute requiredPermission="STAFF_IMPORT">
              <RequireHrStepUp>
                <StaffImportPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/helpdesk"
          element={
            <ProtectedRoute requiredPermission="HELPDESK_MANAGE">
              <RequireHrStepUp>
                <HelpdeskPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/loans"
          element={
            <ProtectedRoute requiredPermission="PAYROLL_MANAGE">
              <LoansPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/overtime"
          element={
            <ProtectedRoute requiredPermission="PAYROLL_MANAGE">
              <RequireHrStepUp>
                <OvertimePage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/payroll"
          element={
            <ProtectedRoute requiredPermission="PAYROLL_MANAGE">
              <PayrollPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/recruitment"
          element={
            <ProtectedRoute requiredPermission="RECRUITMENT_MANAGE">
              <RequireHrStepUp>
                <RecruitmentPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/onboarding"
          element={
            <ProtectedRoute requiredPermission="ONBOARDING_MANAGE">
              <RequireHrStepUp>
                <OnboardingPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route path="/career" element={<CareerProgressionPage />} />
        <Route path="/promotions/:id" element={<PromotionApplicationDetailPage />} />
        <Route
          path="/promotions/review"
          element={
            <ProtectedRoute requiredPermission="PROMOTION_MANAGE">
              <PromotionReviewPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/developer"
          element={
            <ProtectedRoute requiredPermission="DEPLOYMENT_TRIGGER">
              <DeveloperPage />
            </ProtectedRoute>
          }
        />

        {/* Academic Leadership Portals */}
        <Route path="/dean" element={<DeanPortalPage />} />
        <Route path="/hod" element={<HodPortalPage />} />
        <Route path="/hou" element={<HouPortalPage />} />

        <Route
          path="/staff"
          element={
            <ProtectedRoute requiredPermission="STAFF_READ">
              <RequireHrStepUp>
                <StaffDirectoryPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/staff/:id"
          element={
            <ProtectedRoute requiredPermission="STAFF_READ">
              <RequireHrStepUp>
                <StaffProfileDetailPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/admin/users"
          element={
            <ProtectedRoute requiredPermission="HR_USER_MANAGE">
              <UsersPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/organization"
          element={
            <ProtectedRoute requiredPermission="ORG_READ">
              <RequireHrStepUp>
                <OrgUnitsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/organization/my-requests"
          element={
            <ProtectedRoute requiredPermission="ORG_WRITE">
              <RequireHrStepUp>
                <MyRequestsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/organization/approvals"
          element={
            <ProtectedRoute requiredRole="SYSTEM_ADMIN">
              <RequireHrStepUp>
                <ApprovalsPage />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route path="/my-appraisal" element={<MyAppraisalPage />} />
        <Route path="/appraisals/pending" element={<PendingAppraisalActionsPage />} />
        <Route path="/appraisals/:id" element={<AppraisalDetailPage />} />
        <Route
          path="/appraisal-cycles"
          element={
            <ProtectedRoute requiredPermission="APPRAISAL_MANAGE">
              <AppraisalCyclesPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/hr"
          element={
            <ProtectedRoute requiredPermission="HR_PORTAL_ACCESS">
              <RequireHrStepUp>
                <HrPortalHome />
              </RequireHrStepUp>
            </ProtectedRoute>
          }
        />
        <Route
          path="/hr/totp/enroll"
          element={
            <ProtectedRoute requiredPermission="HR_PORTAL_ACCESS">
              <TotpEnrollPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/hr/step-up"
          element={
            <ProtectedRoute requiredPermission="HR_PORTAL_ACCESS">
              <HrStepUpPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/settings/branding"
          element={
            <ProtectedRoute requiredRole="SYSTEM_ADMIN">
              <BrandingSettingsPage />
            </ProtectedRoute>
          }
        />
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
    </PageLoadBoundary>
  );
}
