import { Navigate, Route, Routes } from 'react-router-dom';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { ProfileChangesPage } from '../features/profilechange/ProfileChangesPage';
import { TenurePage } from '../features/tenure/TenurePage';
import { EstablishmentPage } from '../features/establishment/EstablishmentPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { ResetPasswordPage } from '../features/auth/pages/ResetPasswordPage';
import { DashboardLayout } from '../features/dashboard/DashboardLayout';
import { DashboardHome } from '../features/dashboard/DashboardHome';
import { ChangePasswordPage } from '../features/account/ChangePasswordPage';
import { UsersPage } from '../features/admin/UsersPage';
import { OrgUnitsPage } from '../features/organization/OrgUnitsPage';
import { MyRequestsPage } from '../features/organization/MyRequestsPage';
import { ApprovalsPage } from '../features/organization/ApprovalsPage';
import { StaffDirectoryPage } from '../features/staff/StaffDirectoryPage';
import { StaffProfileDetailPage } from '../features/staff/StaffProfileDetailPage';
import { MyProfilePage } from '../features/staff/MyProfilePage';
import { AppraisalCyclesPage } from '../features/appraisal/AppraisalCyclesPage';
import { MyAppraisalPage } from '../features/appraisal/MyAppraisalPage';
import { PendingAppraisalActionsPage } from '../features/appraisal/PendingAppraisalActionsPage';
import { AppraisalDetailPage } from '../features/appraisal/AppraisalDetailPage';
import { TotpEnrollPage } from '../features/hr/TotpEnrollPage';
import { HrStepUpPage } from '../features/hr/HrStepUpPage';
import { HrPortalHome } from '../features/hr/HrPortalHome';
import { LeaveRequestsPage } from '../features/leave/LeaveRequestsPage';
import { LeaveCalendarPage } from '../features/leave/LeaveCalendarPage';
import { CareerProgressionPage } from '../features/promotion/CareerProgressionPage';
import { PromotionReviewPage } from '../features/promotion/PromotionReviewPage';
import { PromotionApplicationDetailPage } from '../features/promotion/PromotionApplicationDetailPage';
import { DeveloperPage } from '../features/devops/DeveloperPage';
import { RecruitmentPage } from '../features/recruitment/RecruitmentPage';
import { CareersPage } from '../features/recruitment/CareersPage';
import { MyOnboardingPage } from '../features/recruitment/MyOnboardingPage';
import { PayrollPage } from '../features/payroll/PayrollPage';
import { MyPayslipsPage } from '../features/payroll/MyPayslipsPage';
import { MyLoansPage } from '../features/loans/MyLoansPage';
import { LoansPage } from '../features/loans/LoansPage';
import { MyOvertimePage } from '../features/overtime/MyOvertimePage';
import { OvertimeApprovalsPage } from '../features/overtime/OvertimeApprovalsPage';
import { OvertimePage } from '../features/overtime/OvertimePage';
import { MyLettersPage } from '../features/letters/MyLettersPage';
import { LettersPage } from '../features/letters/LettersPage';
import { VerifyLetterPage } from '../features/letters/VerifyLetterPage';
import { AnnouncementsPage } from '../features/announcements/AnnouncementsPage';
import { ManageAnnouncementsPage } from '../features/announcements/ManageAnnouncementsPage';
import { SurveysPage } from '../features/surveys/SurveysPage';
import { ManageSurveysPage } from '../features/surveys/ManageSurveysPage';
import { MyIdCardPage } from '../features/idcards/MyIdCardPage';
import { IdCardsPage } from '../features/idcards/IdCardsPage';
import { VerifyCardPage } from '../features/idcards/VerifyCardPage';
import { MyHealthPage } from '../features/medical/MyHealthPage';
import { MedicalRecordsPage, RequireMedicalAccess } from '../features/medical/MedicalRecordsPage';
import { MyServicePage } from '../features/longservice/MyServicePage';
import { LongServicePage } from '../features/longservice/LongServicePage';
import { CommitteesPage } from '../features/committees/CommitteesPage';
import { CommitteeDetailPage } from '../features/committees/CommitteeDetailPage';
import { MyCommitteesPage } from '../features/committees/MyCommitteesPage';
import { MyPropertyPage } from '../features/property/MyPropertyPage';
import { PropertyPage } from '../features/property/PropertyPage';
import { MyTravelPage } from '../features/travel/MyTravelPage';
import { TravelApprovalsPage } from '../features/travel/TravelApprovalsPage';
import { TravelManagePage } from '../features/travel/TravelManagePage';
import { MyAttendancePage } from '../features/attendance/MyAttendancePage';
import { AttendanceReportPage } from '../features/attendance/AttendanceReportPage';
import { ReportsPage } from '../features/reports/ReportsPage';
import { AuditLogPage } from '../features/audit/AuditLogPage';
import { MyDocumentsPage } from '../features/documents/MyDocumentsPage';
import { StaffDocumentsPage } from '../features/documents/StaffDocumentsPage';
import { MyExitPage } from '../features/separation/MyExitPage';
import { OffboardingPage } from '../features/separation/OffboardingPage';
import { MyTrainingPage } from '../features/training/MyTrainingPage';
import { TrainingPage } from '../features/training/TrainingPage';
import { MyCasesPage } from '../features/discipline/MyCasesPage';
import { DisciplinePage } from '../features/discipline/DisciplinePage';
import { MyBenefitsPage } from '../features/benefits/MyBenefitsPage';
import { BenefitsPage } from '../features/benefits/BenefitsPage';

import { DeanPortalPage } from '../features/leadership/DeanPortalPage';
import { HodPortalPage } from '../features/leadership/HodPortalPage';
import { HouPortalPage } from '../features/leadership/HouPortalPage';
import { AcademicPortalPage } from '../features/academic/AcademicPortalPage';

import { BrandingSettingsPage } from '../features/settings/BrandingSettingsPage';
import { NotFoundPage } from '../features/dashboard/NotFoundPage';
import { ProtectedRoute } from '../components/ProtectedRoute';
import { RequireHrStepUp } from '../components/RequireHrStepUp';

export function AppRouter() {
  return (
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
        <Route path="/my-payslips" element={<MyPayslipsPage />} />
        <Route path="/my-loans" element={<MyLoansPage />} />
        <Route path="/my-overtime" element={<MyOvertimePage />} />
        <Route path="/overtime/approvals" element={<OvertimeApprovalsPage />} />
        <Route path="/my-letters" element={<MyLettersPage />} />
        <Route path="/my-id-card" element={<MyIdCardPage />} />
        <Route path="/my-health" element={<MyHealthPage />} />
        <Route path="/my-service" element={<MyServicePage />} />
        <Route path="/my-committees" element={<MyCommitteesPage />} />
        <Route path="/committees/:id" element={<CommitteeDetailPage />} />
        <Route path="/my-property" element={<MyPropertyPage />} />
        <Route path="/my-travel" element={<MyTravelPage />} />
        <Route path="/travel/approvals" element={<TravelApprovalsPage />} />
        <Route path="/announcements" element={<AnnouncementsPage />} />
        <Route path="/surveys" element={<SurveysPage />} />
        <Route path="/attendance" element={<MyAttendancePage />} />
        <Route path="/my-documents" element={<MyDocumentsPage />} />
        <Route path="/my-exit" element={<MyExitPage />} />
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
          path="/reports"
          element={
            <ProtectedRoute requiredPermission="REPORT_READ">
              <ReportsPage />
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
  );
}
