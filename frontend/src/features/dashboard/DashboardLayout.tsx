import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Link as RouterLink, Outlet, matchPath, useLocation, useNavigate } from 'react-router-dom';
import {
  AppBar,
  Autocomplete,
  Avatar,
  Box,
  Breadcrumbs,
  Button,
  Chip,
  Collapse,
  Divider,
  Drawer,
  IconButton,
  InputAdornment,
  List,
  ListItemButton,
  ListItemIcon,
  ListItemText,
  Menu,
  MenuItem,
  Stack,
  TextField,
  Toolbar,
  Typography,
  useMediaQuery,
} from '@mui/material';
import { alpha, useTheme } from '@mui/material/styles';
import MenuIcon from '@mui/icons-material/Menu';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import UnfoldMoreIcon from '@mui/icons-material/UnfoldMore';
import SearchIcon from '@mui/icons-material/Search';
import VerifiedUserIcon from '@mui/icons-material/VerifiedUser';
import EmojiEventsIcon from '@mui/icons-material/EmojiEventsOutlined';
import DashboardIcon from '@mui/icons-material/SpaceDashboardOutlined';
import LockIcon from '@mui/icons-material/LockOutlined';
import GroupIcon from '@mui/icons-material/GroupOutlined';
import LogoutIcon from '@mui/icons-material/Logout';
import AccountTreeIcon from '@mui/icons-material/AccountTreeOutlined';
import PlaylistAddCheckIcon from '@mui/icons-material/PlaylistAddCheck';
import FactCheckIcon from '@mui/icons-material/FactCheckOutlined';
import BadgeIcon from '@mui/icons-material/BadgeOutlined';
import PersonIcon from '@mui/icons-material/PersonOutline';
import AdminPanelSettingsIcon from '@mui/icons-material/AdminPanelSettingsOutlined';
import AssignmentIcon from '@mui/icons-material/AssignmentOutlined';
import AssignmentTurnedInIcon from '@mui/icons-material/AssignmentTurnedInOutlined';
import EventNoteIcon from '@mui/icons-material/EventNoteOutlined';
import BeachAccessIcon from '@mui/icons-material/BeachAccessOutlined';
import TrendingUpIcon from '@mui/icons-material/TrendingUp';
import SchoolIcon from '@mui/icons-material/SchoolOutlined';
import ApartmentIcon from '@mui/icons-material/ApartmentOutlined';
import RateReviewIcon from '@mui/icons-material/RateReviewOutlined';
import FlagIcon from '@mui/icons-material/FlagOutlined';
import ReviewsIcon from '@mui/icons-material/ReviewsOutlined';
import ExitToAppIcon from '@mui/icons-material/ExitToApp';
import RocketLaunchIcon from '@mui/icons-material/RocketLaunchOutlined';
import WorkIcon from '@mui/icons-material/WorkOutline';
import ChecklistIcon from '@mui/icons-material/Checklist';
import PaymentsIcon from '@mui/icons-material/PaymentsOutlined';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLongOutlined';
import AccessTimeIcon from '@mui/icons-material/AccessTime';
import MoreTimeIcon from '@mui/icons-material/MoreTime';
import EventAvailableIcon from '@mui/icons-material/EventAvailableOutlined';
import BarChartIcon from '@mui/icons-material/BarChartOutlined';
import SummarizeIcon from '@mui/icons-material/SummarizeOutlined';
import InsightsIcon from '@mui/icons-material/InsightsOutlined';
import HistoryIcon from '@mui/icons-material/History';
import FolderIcon from '@mui/icons-material/FolderOutlined';
import DescriptionIcon from '@mui/icons-material/DescriptionOutlined';
import LogoutOutlinedIcon from '@mui/icons-material/LogoutOutlined';
import PersonOffIcon from '@mui/icons-material/PersonOffOutlined';
import GavelIcon from '@mui/icons-material/GavelOutlined';
import SavingsIcon from '@mui/icons-material/SavingsOutlined';
import ManageAccountsIcon from '@mui/icons-material/ManageAccountsOutlined';
import HourglassBottomIcon from '@mui/icons-material/HourglassBottomOutlined';
import GroupWorkIcon from '@mui/icons-material/GroupWorkOutlined';
import RequestQuoteIcon from '@mui/icons-material/RequestQuoteOutlined';
import PaletteIcon from '@mui/icons-material/PaletteOutlined';
import MailIcon from '@mui/icons-material/MarkEmailReadOutlined';
import CampaignIcon from '@mui/icons-material/CampaignOutlined';
import ForwardToInboxIcon from '@mui/icons-material/ForwardToInboxOutlined';
import PollIcon from '@mui/icons-material/PollOutlined';
import ContactsIcon from '@mui/icons-material/ContactsOutlined';
import MedicalServicesIcon from '@mui/icons-material/MedicalServicesOutlined';
import GroupsIcon from '@mui/icons-material/GroupsOutlined';
import InventoryIcon from '@mui/icons-material/Inventory2Outlined';
import FlightTakeoffIcon from '@mui/icons-material/FlightTakeoffOutlined';
import HomeWorkIcon from '@mui/icons-material/HomeWorkOutlined';
import HistoryEduIcon from '@mui/icons-material/HistoryEduOutlined';
import MenuBookIcon from '@mui/icons-material/MenuBookOutlined';
import ScienceIcon from '@mui/icons-material/ScienceOutlined';
import SupportAgentIcon from '@mui/icons-material/SupportAgentOutlined';
import CalendarMonthIcon from '@mui/icons-material/CalendarMonthOutlined';
import EventIcon from '@mui/icons-material/EventOutlined';
import UploadFileIcon from '@mui/icons-material/UploadFileOutlined';
import ElderlyIcon from '@mui/icons-material/ElderlyOutlined';
import DirectionsCarIcon from '@mui/icons-material/DirectionsCarOutlined';
import StairsIcon from '@mui/icons-material/StairsOutlined';
import EmojiPeopleIcon from '@mui/icons-material/EmojiPeopleOutlined';
import HowToRegIcon from '@mui/icons-material/HowToRegOutlined';
import RecordVoiceOverIcon from '@mui/icons-material/RecordVoiceOverOutlined';
import AccountBalanceIcon from '@mui/icons-material/AccountBalanceOutlined';
import BalanceIcon from '@mui/icons-material/BalanceOutlined';
import VolunteerActivismIcon from '@mui/icons-material/VolunteerActivismOutlined';
import WorkHistoryIcon from '@mui/icons-material/WorkHistoryOutlined';

import { PageLoadBoundary } from '../../components/PageLoadBoundary';
import { useAuth } from '../../app/AuthContext';
import { useBranding } from '../../app/BrandingContext';
import { httpClient } from '../../app/httpClient';
import { NotificationBell } from '../../components/NotificationBell';
import { BrandMark } from '../../components/BrandMark';
import { shell } from '../../theme';
import { MobileBottomNav } from '../mobile/MobileBottomNav';

const DRAWER_WIDTH = 264;
const OPEN_SECTIONS_KEY = 'uniservice.nav.closed';

interface NavItem {
  label: string;
  to: string;
  icon: ReactNode;
  /** Other paths that belong to this item, e.g. a detail page under a list. */
  also?: string[];
}

interface NavSection {
  label: string;
  items: NavItem[];
}

/** Pages that are not in the menu but still need a name in the breadcrumb. */
const EXTRA_TITLES: { pattern: string; section: string; title: string }[] = [
  { pattern: '/academic-portal', section: 'My work', title: 'Academic Staff Portal' },
  { pattern: '/promotions/:id', section: 'My work', title: 'Promotion application' },
  { pattern: '/appraisals/:id', section: 'Performance', title: 'Appraisal' },
  { pattern: '/hr/step-up', section: 'HR portal', title: 'Verify your identity' },
  { pattern: '/hr/totp/enroll', section: 'HR portal', title: 'Set up authenticator' },
  { pattern: '/notifications', section: 'My records', title: 'Notifications' },
  { pattern: '/my-trips', section: 'Requests', title: 'My trips' },
];

function formatRoleLabel(role: string): string {
  return role
    .toLowerCase()
    .split('_')
    .map((word) => (word === 'hod' || word === 'hou' ? word.toUpperCase() : word[0]!.toUpperCase() + word.slice(1)))
    .join(' ');
}

function readClosedSections(): Set<string> {
  try {
    return new Set(JSON.parse(window.localStorage.getItem(OPEN_SECTIONS_KEY) ?? '[]') as string[]);
  } catch {
    return new Set();
  }
}

export function DashboardLayout() {
  const { user, hasRole, hasPermission, logout, refreshUser } = useAuth();
  const { branding } = useBranding();
  const theme = useTheme();
  const wide = useMediaQuery(theme.breakpoints.up('md'));
  const navigate = useNavigate();
  const location = useLocation();
  const [mobileOpen, setMobileOpen] = useState(false);
  const [closed, setClosed] = useState<Set<string>>(readClosedSections);
  const [userMenu, setUserMenu] = useState<HTMLElement | null>(null);
  const searchRef = useRef<HTMLInputElement>(null);

  async function handleLogout() {
    setUserMenu(null);
    await logout();
    navigate('/login', { replace: true });
  }

  async function handleExitHrServices() {
    setUserMenu(null);
    try {
      await httpClient.post('/api/hr/step-up/exit');
      await refreshUser();
      navigate('/dashboard');
    } catch {
      // the HR session simply runs out on its own
    }
  }

  const stepUpActive = !!user?.hrStepUpExpiresAt && new Date(user.hrStepUpExpiresAt) > new Date();

  const sections: NavSection[] = useMemo(() => {
    const result: NavSection[] = [];
    const add = (label: string, items: (NavItem | false)[]) => {
      const kept = items.filter(Boolean) as NavItem[];
      if (kept.length > 0) result.push({ label, items: kept });
    };
    const i = (label: string, to: string, icon: ReactNode, also?: string[]): NavItem => ({ label, to, icon, also });

    if (stepUpActive) {
      add('HR portal', [i('HR portal home', '/hr', <AdminPanelSettingsIcon fontSize="small" />)]);
      add('People', [
        hasPermission('STAFF_READ') && i('Staff directory', '/staff', <BadgeIcon fontSize="small" />, ['/staff/:id']),
        hasPermission('HR_USER_MANAGE') && i('Staff registration', '/admin/users', <GroupIcon fontSize="small" />),
        hasPermission('STAFF_IMPORT') && i('Bulk staff import', '/staff-import', <UploadFileIcon fontSize="small" />),
        hasPermission('STAFF_WRITE') && i('Profile changes', '/profile-changes', <ManageAccountsIcon fontSize="small" />),
        hasPermission('DOCUMENT_MANAGE') && i('Staff documents', '/staff-documents', <FolderIcon fontSize="small" />),
        hasPermission('LETTER_MANAGE') && i('Official letters', '/letters', <MailIcon fontSize="small" />),
        hasPermission('ID_CARD_MANAGE') && i('ID cards', '/id-cards', <ContactsIcon fontSize="small" />),
        (hasPermission('MEDICAL_MANAGE') || hasRole('HR_ADMIN')) && i('Medical records', '/medical', <MedicalServicesIcon fontSize="small" />),
        hasPermission('SPEAKUP_HANDLE') && i('Grievance & whistleblowing', '/speak-up/cases', <RecordVoiceOverIcon fontSize="small" />),
        hasPermission('AWARD_MANAGE') && i('Long-service awards', '/long-service', <EmojiEventsIcon fontSize="small" />),
        hasPermission('PROPERTY_MANAGE') && i('University property', '/property', <InventoryIcon fontSize="small" />),
        hasPermission('ANNOUNCEMENT_MANAGE') && i('Announcements', '/announcements/manage', <CampaignIcon fontSize="small" />),
        hasPermission('BULK_MESSAGE_SEND') && i('Bulk messages', '/bulk-messages', <ForwardToInboxIcon fontSize="small" />),
        hasPermission('COMMITTEE_MANAGE') && i('Committees', '/committees', <GroupsIcon fontSize="small" />, ['/committees/:id']),
        hasPermission('SURVEY_MANAGE') && i('Surveys', '/surveys/manage', <PollIcon fontSize="small" />),
        hasPermission('VERIFICATION_MANAGE') && i('Staff verification', '/verification/manage', <VerifiedUserIcon fontSize="small" />),
        hasPermission('DECLARATION_REVIEW') && i('Asset declarations', '/declarations/manage', <BalanceIcon fontSize="small" />),
        hasPermission('STAFF_READ') && i('Probation & retirement', '/tenure', <HourglassBottomIcon fontSize="small" />),
        hasPermission('ENGAGEMENT_MANAGE') && i('Casual & contract staff', '/engagements/manage', <WorkHistoryIcon fontSize="small" />),
        hasPermission('RETIREMENT_MANAGE') && i('Retirements ahead', '/retirements', <ElderlyIcon fontSize="small" />),
        hasPermission('STAFF_READ') && i('Leave calendar', '/leave/calendar/university', <CalendarMonthIcon fontSize="small" />),
        hasPermission('CALENDAR_MANAGE') && i('Public holidays', '/holidays/manage', <EventIcon fontSize="small" />),
      ]);
      add('Organisation', [
        hasPermission('ORG_READ') && i('Organisation chart', '/organization', <AccountTreeIcon fontSize="small" />),
        hasPermission('STAFF_READ') && i('Establishment', '/establishment', <GroupWorkIcon fontSize="small" />),
        hasPermission('ORG_WRITE') && i('My change requests', '/organization/my-requests', <PlaylistAddCheckIcon fontSize="small" />),
        hasRole('SYSTEM_ADMIN') && i('Approvals queue', '/organization/approvals', <FactCheckIcon fontSize="small" />),
      ]);
      add('Talent', [
        hasPermission('RECRUITMENT_MANAGE') && i('Recruitment', '/recruitment', <WorkIcon fontSize="small" />),
        hasPermission('ONBOARDING_MANAGE') && i('Onboarding', '/onboarding', <ChecklistIcon fontSize="small" />),
        hasPermission('APPRAISAL_MANAGE') && i('Appraisal cycles', '/appraisal-cycles', <EventNoteIcon fontSize="small" />),
        hasPermission('FEEDBACK360_MANAGE') && i('360 feedback', '/feedback-360/manage', <ReviewsIcon fontSize="small" />),
        hasPermission('PROMOTION_MANAGE') && i('Promotion review', '/promotions/review', <TrendingUpIcon fontSize="small" />),
        hasPermission('TRAINING_MANAGE') && i('Training & development', '/training', <SchoolIcon fontSize="small" />),
        hasPermission('SUCCESSION_MANAGE') && i('Succession planning', '/succession', <StairsIcon fontSize="small" />),
        hasPermission('TEACHING_MANAGE') && i('Teaching & timetable', '/teaching/manage', <MenuBookIcon fontSize="small" />),
        hasPermission('RESEARCH_MANAGE') && i('Research office', '/research/manage', <ScienceIcon fontSize="small" />),
      ]);
      add('Employee relations', [
        hasPermission('ATTENDANCE_MANAGE') && i('Attendance report', '/attendance/report', <EventAvailableIcon fontSize="small" />),
        hasPermission('ROSTER_MANAGE') && i('Duty rosters', '/rosters/manage', <EventAvailableIcon fontSize="small" />),
        hasPermission('DISCIPLINE_MANAGE') && i('Discipline & grievances', '/discipline', <GavelIcon fontSize="small" />),
        hasPermission('BENEFITS_MANAGE') && i('Pensions & benefits', '/benefits', <SavingsIcon fontSize="small" />),
        hasPermission('SEPARATION_MANAGE') && i('Exit & offboarding', '/offboarding', <PersonOffIcon fontSize="small" />),
        hasPermission('EXIT_INTERVIEW_VIEW') && i('Exit interviews', '/exit-interviews', <PersonOffIcon fontSize="small" />, ['/exit-interviews/trends']),
        hasPermission('TRAVEL_MANAGE') && i('Travel', '/travel/manage', <FlightTakeoffIcon fontSize="small" />),
        hasPermission('TRANSPORT_MANAGE') && i('Transport', '/transport/manage', <DirectionsCarIcon fontSize="small" />),
        hasPermission('HOUSING_MANAGE') && i('Housing', '/housing', <HomeWorkIcon fontSize="small" />),
        hasPermission('SABBATICAL_MANAGE') && i('Sabbaticals & study fellowships', '/sabbatical/manage', <HistoryEduIcon fontSize="small" />),
        hasPermission('HELPDESK_MANAGE') && i('Helpdesk', '/helpdesk', <SupportAgentIcon fontSize="small" />),
      ]);
      add('Administration', [
        hasPermission('DEPLOYMENT_TRIGGER') && i('Developer tools', '/developer', <RocketLaunchIcon fontSize="small" />),
      ]);
      return result;
    }

    add('Overview', [
      i('Dashboard', '/dashboard', <DashboardIcon fontSize="small" />),
      i('Announcements', '/announcements', <CampaignIcon fontSize="small" />),
      i('Surveys', '/surveys', <PollIcon fontSize="small" />),
      i('Staff verification', '/verification', <VerifiedUserIcon fontSize="small" />),
    ]);
    add('My records', [
      i('My profile', '/staff/me', <PersonIcon fontSize="small" />),
      i('My documents', '/my-documents', <DescriptionIcon fontSize="small" />),
      i('My letters', '/my-letters', <MailIcon fontSize="small" />),
      i('My ID card', '/my-id-card', <ContactsIcon fontSize="small" />),
      i('My health', '/my-health', <MedicalServicesIcon fontSize="small" />),
      i('Asset declarations', '/my-declarations', <BalanceIcon fontSize="small" />),
      i('My service', '/my-service', <EmojiEventsIcon fontSize="small" />),
      i('My committees', '/my-committees', <GroupsIcon fontSize="small" />, ['/committees/:id']),
      i('My property', '/my-property', <InventoryIcon fontSize="small" />),
      i('My housing', '/my-housing', <HomeWorkIcon fontSize="small" />),
      i('Attendance', '/attendance', <AccessTimeIcon fontSize="small" />),
      i('My shifts', '/my-shifts', <EventAvailableIcon fontSize="small" />),
      i('My onboarding', '/my-onboarding', <ChecklistIcon fontSize="small" />),
      i('Onboarding tasks', '/onboarding-tasks', <PlaylistAddCheckIcon fontSize="small" />),
    ]);
    add('Pay & benefits', [
      i('My payslips', '/my-payslips', <ReceiptLongIcon fontSize="small" />),
      i('Loans & deductions', '/my-loans', <RequestQuoteIcon fontSize="small" />),
      i('My overtime', '/my-overtime', <MoreTimeIcon fontSize="small" />),
      i('Pension & benefits', '/my-benefits', <SavingsIcon fontSize="small" />),
      i('My union', '/my-union', <GroupsIcon fontSize="small" />),
    ]);
    add('Requests', [
      i('Leave', '/leave', <BeachAccessIcon fontSize="small" />),
      i('Overtime approvals', '/overtime/approvals', <MoreTimeIcon fontSize="small" />),
      i('Leave calendar', '/leave/calendar', <CalendarMonthIcon fontSize="small" />),
      i('Holidays', '/holidays', <EventIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU') || hasPermission('STAFF_READ_SUBTREE')) &&
        i('Team leave calendar', '/leave/calendar/team', <CalendarMonthIcon fontSize="small" />),
      i('Training', '/my-training', <SchoolIcon fontSize="small" />),
      i('Conduct & grievances', '/my-cases', <GavelIcon fontSize="small" />),
      i('Resignation & retirement', '/my-exit', <LogoutOutlinedIcon fontSize="small" />, ['/my-exit-interview']),
      i('My retirement & pension', '/my-retirement', <ElderlyIcon fontSize="small" />),
      i('Travel', '/my-travel', <FlightTakeoffIcon fontSize="small" />),
      i('My HR requests', '/my-hr-requests', <SupportAgentIcon fontSize="small" />),
      i('My visitors', '/my-visitors', <EmojiPeopleIcon fontSize="small" />),
      i('Speak up', '/speak-up', <RecordVoiceOverIcon fontSize="small" />),
      hasPermission('VISITOR_DESK') && i('Visitor desk', '/visitor-desk', <HowToRegIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU')) && i('Travel to approve', '/travel/approvals', <FlightTakeoffIcon fontSize="small" />),
      i('Transport', '/my-transport', <DirectionsCarIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU') || hasPermission('ROSTER_MANAGE')) && i('Shift swaps to approve', '/rosters/swaps', <EventAvailableIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU')) && i('Transport to approve', '/transport/approvals', <DirectionsCarIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU')) && i('Temporary staff in my unit', '/my-unit-engagements', <WorkHistoryIcon fontSize="small" />),
      i('Sabbatical & study leave', '/my-sabbatical', <HistoryEduIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU') || hasRole('COLLEGE_ADMIN')) && i('Sabbaticals to review', '/sabbatical/approvals', <HistoryEduIcon fontSize="small" />),
    ]);
    add('Performance', [
      i('My appraisal', '/my-appraisal', <AssignmentIcon fontSize="small" />, ['/appraisals/:id']),
      i('Awaiting my action', '/appraisals/pending', <AssignmentTurnedInIcon fontSize="small" />),
      i('My goals', '/my-goals', <FlagIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU')) && i('Team goals', '/goals/team', <FlagIcon fontSize="small" />),
      i('360 feedback', '/my-feedback', <ReviewsIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('HOD') || hasRole('HOU')) && i('360 feedback for my staff', '/feedback-360/approvals', <ReviewsIcon fontSize="small" />),
      i('Career progression', '/career', <TrendingUpIcon fontSize="small" />, ['/promotions/:id']),
      hasRole('DEAN') && i('Dean portal', '/dean', <SchoolIcon fontSize="small" />),
      !hasRole('DEAN') && hasRole('HOD') && i('HoD portal', '/hod', <ApartmentIcon fontSize="small" />),
      !hasRole('DEAN') && !hasRole('HOD') && hasRole('HOU') && i('HoU portal', '/hou', <RateReviewIcon fontSize="small" />),
      (hasRole('ACADEMIC_STAFF') || hasRole('HOD') || hasRole('DEAN')) && i('My teaching', '/my-teaching', <MenuBookIcon fontSize="small" />),
      hasRole('HOD') && i('Teaching load', '/teaching/department', <MenuBookIcon fontSize="small" />),
      (hasRole('DEAN') || hasRole('COLLEGE_ADMIN')) && i('Faculty teaching load', '/teaching/faculty', <MenuBookIcon fontSize="small" />),
      i('My research', '/my-research', <ScienceIcon fontSize="small" />),
    ]);
    add('Finance', [
      hasPermission('PAYROLL_MANAGE') && i('Payroll', '/payroll', <PaymentsIcon fontSize="small" />),
      hasPermission('PAYROLL_MANAGE') && i('Staff loans', '/loans', <RequestQuoteIcon fontSize="small" />),
      hasPermission('PAYROLL_MANAGE') && i('Overtime', '/overtime', <MoreTimeIcon fontSize="small" />),
      hasPermission('BENEFITS_MANAGE') && i('Pensions & benefits', '/benefits', <SavingsIcon fontSize="small" />),
      hasPermission('UNION_MANAGE') && i('Union dues', '/unions', <GroupsIcon fontSize="small" />),
      hasPermission('HEALTH_INSURANCE_MANAGE') && i('Health insurance', '/health-insurance', <MedicalServicesIcon fontSize="small" />),
    ]);
    add('Reports & audit', [
      hasPermission('REPORT_READ') && i('HR reports', '/reports', <BarChartIcon fontSize="small" />),
      hasPermission('REPORTS_PACK') && i('Reports pack', '/reports-pack', <SummarizeIcon fontSize="small" />),
      hasPermission('ANALYTICS_VIEW') && i('Workforce analytics', '/analytics/workforce', <InsightsIcon fontSize="small" />),
      hasPermission('AUDIT_READ') && i('Audit log', '/audit', <HistoryIcon fontSize="small" />),
    ]);
    add('Administration', [
      hasPermission('HR_PORTAL_ACCESS') && i('HR portal', '/hr', <AdminPanelSettingsIcon fontSize="small" />),
      hasRole('SYSTEM_ADMIN') && i('Branding', '/settings/branding', <PaletteIcon fontSize="small" />),
      hasPermission('DEPLOYMENT_TRIGGER') && i('Developer tools', '/developer', <RocketLaunchIcon fontSize="small" />),
    ]);
    return result;
  }, [stepUpActive, hasPermission, hasRole]);

  function matches(item: NavItem): boolean {
    return [item.to, ...(item.also ?? [])].some((p) => matchPath({ path: p, end: true }, location.pathname) !== null);
  }

  const current = useMemo(() => {
    for (const s of sections) {
      const hit = s.items.find(matches);
      if (hit) return { section: s.label, title: hit.label };
    }
    const extra = EXTRA_TITLES.find((e) => matchPath({ path: e.pattern, end: true }, location.pathname));
    if (extra) return { section: extra.section, title: extra.title };
    if (location.pathname === '/account/password') return { section: 'Account', title: 'Account & security' };
    return null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sections, location.pathname]);

  // Open the section holding the current page, even if the user had folded it away.
  useEffect(() => {
    if (current && closed.has(current.section)) {
      setClosed((prev) => {
        const next = new Set(prev);
        next.delete(current.section);
        return next;
      });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [current?.section]);

  useEffect(() => {
    try {
      window.localStorage.setItem(OPEN_SECTIONS_KEY, JSON.stringify([...closed]));
    } catch {
      // not remembered between visits, which is fine
    }
  }, [closed]);

  // Ctrl+K / Cmd+K jumps to the page search.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        searchRef.current?.focus();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, []);

  const toggleSection = (label: string) =>
    setClosed((prev) => {
      const next = new Set(prev);
      if (next.has(label)) next.delete(label);
      else next.add(label);
      return next;
    });

  const allItems = useMemo(
    () => sections.flatMap((s) => s.items.map((item) => ({ ...item, section: s.label }))),
    [sections],
  );

  const initials = user ? `${user.firstName[0] ?? ''}${user.lastName[0] ?? ''}`.toUpperCase() : 'U';
  const roleLabel = stepUpActive
    ? 'HR portal (verified)'
    : (user?.roles ?? [])[0]
      ? formatRoleLabel((user?.roles ?? [])[0]!)
      : 'Staff';
  const accent = theme.palette.primary.main;

  const drawerContent = (
    <Stack sx={{ height: '100%', bgcolor: shell.sidebar, color: shell.sidebarText }}>
      <Box
        component={RouterLink}
        to={stepUpActive ? '/hr' : '/dashboard'}
        sx={{ px: 2.25, py: 2, display: 'flex', alignItems: 'center', gap: 1.5, textDecoration: 'none', color: 'inherit' }}
      >
        <BrandMark size={36} onDark />
        <Box sx={{ minWidth: 0 }}>
          <Typography sx={{ fontWeight: 700, color: '#fff', fontSize: branding.name.length > 22 ? 13.5 : 15, lineHeight: 1.2 }} noWrap title={branding.name}>
            {branding.name}
          </Typography>
          <Typography sx={{ color: shell.sidebarMuted, fontSize: 11.5, lineHeight: 1.3 }} noWrap>
            {stepUpActive ? 'HR portal' : 'Staff portal'}
          </Typography>
        </Box>
      </Box>

      <Box component="nav" aria-label="Main" sx={{ flexGrow: 1, overflowY: 'auto', px: 1.25, pb: 2 }}>
        {sections.map((section) => {
          const isOpen = !closed.has(section.label);
          const collapsible = section.items.length > 1;
          return (
            <Box key={section.label} sx={{ mt: 1.5 }}>
              <ListItemButton
                onClick={collapsible ? () => toggleSection(section.label) : undefined}
                disableRipple={!collapsible}
                aria-expanded={collapsible ? isOpen : undefined}
                sx={{
                  px: 1.25,
                  py: 0.25,
                  borderRadius: 1,
                  cursor: collapsible ? 'pointer' : 'default',
                  '&:hover': { bgcolor: collapsible ? 'rgba(255,255,255,0.04)' : 'transparent' },
                }}
              >
                <Typography
                  component="span"
                  sx={{ flexGrow: 1, color: shell.sidebarMuted, fontWeight: 600, fontSize: 11, letterSpacing: '0.06em', textTransform: 'uppercase' }}
                >
                  {section.label}
                </Typography>
                {collapsible && (
                  <ExpandMoreIcon
                    sx={{ fontSize: 16, color: shell.sidebarMuted, transition: 'transform 0.15s', transform: isOpen ? 'none' : 'rotate(-90deg)' }}
                  />
                )}
              </ListItemButton>
              <Collapse in={isOpen || !collapsible} timeout="auto">
                <List dense disablePadding sx={{ mt: 0.25 }}>
                  {section.items.map((item) => {
                    const active = matches(item);
                    return (
                      <ListItemButton
                        key={item.to}
                        component={RouterLink}
                        to={item.to}
                        onClick={() => setMobileOpen(false)}
                        aria-current={active ? 'page' : undefined}
                        sx={{
                          mb: 0.25,
                          borderRadius: 1.5,
                          py: 0.75,
                          px: 1.25,
                          position: 'relative',
                          color: active ? '#fff' : shell.sidebarText,
                          bgcolor: active ? alpha(accent, 0.28) : 'transparent',
                          '&:hover': { bgcolor: active ? alpha(accent, 0.34) : 'rgba(255,255,255,0.06)', color: '#fff' },
                          '&::before': active
                            ? { content: '""', position: 'absolute', left: -10, top: 8, bottom: 8, width: 3, borderRadius: 2, bgcolor: theme.palette.primary.light }
                            : undefined,
                        }}
                      >
                        <ListItemIcon sx={{ minWidth: 32, color: active ? '#fff' : shell.sidebarMuted }}>{item.icon}</ListItemIcon>
                        <ListItemText primary={item.label} slotProps={{ primary: { fontSize: 13.5, fontWeight: active ? 600 : 500 } }} />
                      </ListItemButton>
                    );
                  })}
                </List>
              </Collapse>
            </Box>
          );
        })}
      </Box>

      <Box sx={{ p: 1.25, borderTop: '1px solid rgba(255,255,255,0.08)' }}>
        <ListItemButton
          onClick={(e) => setUserMenu(e.currentTarget)}
          aria-label="Account menu"
          aria-haspopup="menu"
          sx={{ borderRadius: 1.5, px: 1, py: 0.75, '&:hover': { bgcolor: 'rgba(255,255,255,0.06)' } }}
        >
          <Avatar sx={{ width: 34, height: 34, bgcolor: stepUpActive ? '#047857' : accent, fontSize: 13, fontWeight: 600, mr: 1.25 }}>
            {initials}
          </Avatar>
          <Box sx={{ minWidth: 0, flexGrow: 1 }}>
            <Typography variant="body2" sx={{ color: '#fff', fontWeight: 600 }} noWrap>
              {user?.firstName} {user?.lastName}
            </Typography>
            <Typography sx={{ color: shell.sidebarMuted, fontSize: 11.5 }} noWrap>
              {roleLabel}
            </Typography>
          </Box>
          <UnfoldMoreIcon sx={{ fontSize: 18, color: shell.sidebarMuted }} />
        </ListItemButton>
      </Box>
    </Stack>
  );

  return (
    <Box sx={{ display: 'flex', bgcolor: shell.canvas, minHeight: '100vh' }}>
      <AppBar
        position="fixed"
        color="inherit"
        sx={{
          width: { sm: `calc(100% - ${DRAWER_WIDTH}px)` },
          ml: { sm: `${DRAWER_WIDTH}px` },
          bgcolor: alpha('#ffffff', 0.92),
          backdropFilter: 'blur(8px)',
          borderBottom: `1px solid ${shell.border}`,
        }}
      >
        <Toolbar sx={{ gap: 2, px: { xs: 2, sm: 3 }, minHeight: { xs: 56, sm: 60 } }}>
          <IconButton edge="start" onClick={() => setMobileOpen((v) => !v)} sx={{ display: { sm: 'none' } }} aria-label="Open menu">
            <MenuIcon />
          </IconButton>

          <Breadcrumbs aria-label="Breadcrumb" sx={{ flexGrow: 1, minWidth: 0, '& .MuiBreadcrumbs-ol': { flexWrap: 'nowrap' } }}>
            {current && wide && (
              <Typography variant="body2" color="text.secondary" noWrap>
                {current.section}
              </Typography>
            )}
            <Typography variant="body2" color="text.primary" sx={{ fontWeight: 600 }} noWrap>
              {current?.title ?? (branding.shortName || branding.name)}
            </Typography>
          </Breadcrumbs>

          <Autocomplete
            options={allItems}
            groupBy={(o) => o.section}
            getOptionLabel={(o) => o.label}
            onChange={(_, value) => {
              if (value) {
                navigate(value.to);
                searchRef.current?.blur();
              }
            }}
            value={null}
            blurOnSelect
            clearOnBlur
            size="small"
            sx={{ width: 260, display: { xs: 'none', md: 'block' } }}
            renderOption={(props, option) => {
              const { key, ...rest } = props as typeof props & { key: string };
              return (
                <li key={key} {...rest}>
                  <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.25, color: 'text.secondary', '& svg': { fontSize: 18 } }}>
                    {option.icon}
                    <Typography variant="body2" color="text.primary">{option.label}</Typography>
                  </Box>
                </li>
              );
            }}
            renderInput={(params) => (
              <TextField
                {...params}
                inputRef={searchRef}
                placeholder="Go to page…"
                slotProps={{
                  input: {
                    ...params.InputProps,
                    startAdornment: (
                      <InputAdornment position="start">
                        <SearchIcon sx={{ fontSize: 18, color: 'text.secondary' }} />
                      </InputAdornment>
                    ),
                    endAdornment: (
                      <Typography component="kbd" sx={{ fontSize: 11, color: 'text.secondary', border: 1, borderColor: 'divider', borderRadius: 0.75, px: 0.6, mr: 0.5 }}>
                        Ctrl K
                      </Typography>
                    ),
                  },
                }}
                sx={{ '& .MuiOutlinedInput-root': { bgcolor: shell.canvas, pr: '8px !important' } }}
              />
            )}
          />

          {stepUpActive && (
            <Stack direction="row" spacing={1} alignItems="center">
              <Chip
                icon={<VerifiedUserIcon />}
                label="HR portal"
                color="success"
                variant="outlined"
                sx={{ display: { xs: 'none', sm: 'flex' } }}
              />
              <Button variant="outlined" color="inherit" startIcon={<ExitToAppIcon />} onClick={handleExitHrServices}>
                Exit
              </Button>
            </Stack>
          )}

          <Box sx={{ color: 'text.secondary' }}>
            <NotificationBell />
          </Box>
        </Toolbar>
      </AppBar>

      <Menu
        anchorEl={userMenu}
        open={userMenu !== null}
        onClose={() => setUserMenu(null)}
        anchorOrigin={{ vertical: 'top', horizontal: 'right' }}
        transformOrigin={{ vertical: 'bottom', horizontal: 'left' }}
        slotProps={{ paper: { sx: { minWidth: 220 } } }}
      >
        <Box sx={{ px: 2, py: 1 }}>
          <Typography variant="body2" sx={{ fontWeight: 600 }}>{user?.firstName} {user?.lastName}</Typography>
          <Typography variant="caption" color="text.secondary">{user?.email}</Typography>
        </Box>
        <Divider />
        <MenuItem component={RouterLink} to="/staff/me" onClick={() => setUserMenu(null)}>
          <ListItemIcon><PersonIcon fontSize="small" /></ListItemIcon>
          My profile
        </MenuItem>
        <MenuItem component={RouterLink} to="/account/password" onClick={() => setUserMenu(null)}>
          <ListItemIcon><LockIcon fontSize="small" /></ListItemIcon>
          Account & security
        </MenuItem>
        <Divider />
        {stepUpActive && (
          <MenuItem onClick={handleExitHrServices}>
            <ListItemIcon><ExitToAppIcon fontSize="small" /></ListItemIcon>
            Exit HR portal
          </MenuItem>
        )}
        <MenuItem onClick={handleLogout}>
          <ListItemIcon><LogoutIcon fontSize="small" /></ListItemIcon>
          Sign out
        </MenuItem>
      </Menu>

      <Drawer
        variant="temporary"
        open={mobileOpen}
        onClose={() => setMobileOpen(false)}
        ModalProps={{ keepMounted: true }}
        sx={{ display: { xs: 'block', sm: 'none' }, '& .MuiDrawer-paper': { width: DRAWER_WIDTH, border: 'none' } }}
      >
        {drawerContent}
      </Drawer>

      <Drawer
        variant="permanent"
        sx={{
          display: { xs: 'none', sm: 'block' },
          width: DRAWER_WIDTH,
          flexShrink: 0,
          '& .MuiDrawer-paper': { width: DRAWER_WIDTH, boxSizing: 'border-box', border: 'none' },
        }}
        open
      >
        {drawerContent}
      </Drawer>

      <Box
        component="main"
        sx={{
          flexGrow: 1,
          minWidth: 0,
          px: { xs: 2, sm: 4 },
          pb: { xs: 3, sm: 5 },
          width: { sm: `calc(100% - ${DRAWER_WIDTH}px)` },
          minHeight: '100vh',
        }}
      >
        <Toolbar sx={{ minHeight: { xs: 56, sm: 60 } }} />
        <Box sx={{ pt: { xs: 2, sm: 3 }, maxWidth: 1440, mx: 'auto' }}>
          <PageLoadBoundary resetKey={location.pathname}>
            <Outlet />
          </PageLoadBoundary>
        </Box>
        <MobileBottomNav onMore={() => setMobileOpen(true)} />
      </Box>
    </Box>
  );
}
