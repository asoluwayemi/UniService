import { useEffect, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { Avatar, Box, Button, Card, CardActionArea, CardContent, Chip, Stack, Typography } from '@mui/material';
import { alpha } from '@mui/material/styles';
import ChevronRightIcon from '@mui/icons-material/ChevronRight';
import { PageHeader } from '../../components/PageHeader';
import { longDate, roleLabel, timeOfDayGreeting } from './greeting';
import GroupsIcon from '@mui/icons-material/Groups';
import AccountTreeIcon from '@mui/icons-material/AccountTree';
import SchoolIcon from '@mui/icons-material/School';
import AccountBalanceIcon from '@mui/icons-material/AccountBalance';
import ApartmentIcon from '@mui/icons-material/Apartment';
import GroupWorkIcon from '@mui/icons-material/GroupWork';
import FactCheckIcon from '@mui/icons-material/FactCheck';
import ManageAccountsIcon from '@mui/icons-material/ManageAccounts';
import BadgeIcon from '@mui/icons-material/Badge';
import BeachAccessIcon from '@mui/icons-material/BeachAccess';
import TrendingUpIcon from '@mui/icons-material/TrendingUp';
import AssignmentIcon from '@mui/icons-material/Assignment';
import LockIcon from '@mui/icons-material/LockOutlined';

import { useAuth } from '../../app/AuthContext';
import { httpClient } from '../../app/httpClient';
import { RecentNotificationsCard } from './RecentNotificationsCard';
import { AnnouncementsCard } from '../announcements/AnnouncementsCard';
import type { StaffProfileSummary } from '../staff/types';
import type { OrgUnit, ChangeRequest } from '../organization/types';
import type { UserSummary } from '../auth/types';

interface QuickActionTile {
  id: string;
  label: string;
  subtitle: string;
  to: string;
  icon: ReactNode;
}

interface OrgUnitCounts {
  college: number;
  faculty: number;
  department: number;
  unit: number;
}

export function AdminDashboardHome({ top }: { top?: ReactNode } = {}) {
  const { user, hasPermission, hasRole } = useAuth();
  const navigate = useNavigate();

  const canReadStaff = hasPermission('STAFF_READ') || hasPermission('STAFF_READ_SUBTREE');
  const canReadOrg = hasPermission('ORG_READ') || hasPermission('ORG_READ_SUBTREE');
  const isSystemAdmin = hasRole('SYSTEM_ADMIN');

  const isHrPortalTier = hasPermission('HR_PORTAL_ACCESS');
  const stepUpActive = !!user?.hrStepUpExpiresAt && new Date(user.hrStepUpExpiresAt) > new Date();
  const hrGateOk = !isHrPortalTier || stepUpActive;

  const [staffCount, setStaffCount] = useState<number | null>(null);
  const [academicCount, setAcademicCount] = useState(0);
  const [orgUnitCounts, setOrgUnitCounts] = useState<OrgUnitCounts | null>(null);
  const [pendingApprovalsCount, setPendingApprovalsCount] = useState<number | null>(null);
  const [userCount, setUserCount] = useState<number | null>(null);

  useEffect(() => {
    if (!canReadStaff || !hrGateOk) return;
    httpClient
      .get<StaffProfileSummary[]>('/api/staff')
      .then((res) => {
        setStaffCount(res.data.length);
        setAcademicCount(res.data.filter((s) => s.category === 'ACADEMIC').length);
      })
      .catch(() => setStaffCount(0));
  }, [canReadStaff, hrGateOk]);

  useEffect(() => {
    if (!canReadOrg || !hrGateOk) return;
    httpClient
      .get<OrgUnit[]>('/api/org/units')
      .then((res) => {
        const active = res.data.filter((u) => u.status === 'ACTIVE');
        setOrgUnitCounts({
          college: active.filter((u) => u.type === 'COLLEGE').length,
          faculty: active.filter((u) => u.type === 'FACULTY').length,
          department: active.filter((u) => u.type === 'DEPARTMENT').length,
          unit: active.filter((u) => u.type === 'UNIT').length,
        });
      })
      .catch(() => setOrgUnitCounts({ college: 0, faculty: 0, department: 0, unit: 0 }));
  }, [canReadOrg, hrGateOk]);

  useEffect(() => {
    if (!isSystemAdmin) return;
    if (hrGateOk) {
      httpClient
        .get<ChangeRequest[]>('/api/org/change-requests/pending')
        .then((res) => setPendingApprovalsCount(res.data.length))
        .catch(() => setPendingApprovalsCount(0));
    }
    httpClient
      .get<UserSummary[]>('/api/auth/users')
      .then((res) => setUserCount(res.data.length))
      .catch(() => setUserCount(0));
  }, [isSystemAdmin, hrGateOk]);

  if (!user) return null;

  const quickActionTiles: QuickActionTile[] = [
    { id: 'academic', label: 'Academic Staff Portal', subtitle: 'Teaching, research and postgraduate supervision', to: '/academic-portal', icon: <SchoolIcon /> },
    ...(canReadStaff ? [{ id: 'staff', label: 'Staff Directory', subtitle: 'Find staff and open their records', to: '/staff', icon: <BadgeIcon /> }] : []),
    { id: 'leave', label: 'Request leave', subtitle: 'Entitlements, handover and allowances', to: '/leave', icon: <BeachAccessIcon /> },
    { id: 'career', label: 'Career progression', subtitle: 'Check eligibility and apply for promotion', to: '/career', icon: <TrendingUpIcon /> },
    { id: 'appraisal', label: 'My appraisal', subtitle: 'Targets and self-evaluation', to: '/my-appraisal', icon: <AssignmentIcon /> },
    ...(canReadOrg ? [{ id: 'org', label: 'Organisation chart', subtitle: 'Colleges, faculties and departments', to: '/organization', icon: <AccountTreeIcon /> }] : []),
  ];

  const orgCards = orgUnitCounts && [
    { label: 'Colleges', count: orgUnitCounts.college, icon: <AccountBalanceIcon fontSize="small" /> },
    { label: 'Faculties', count: orgUnitCounts.faculty, icon: <ApartmentIcon fontSize="small" /> },
    { label: 'Departments', count: orgUnitCounts.department, icon: <AccountTreeIcon fontSize="small" /> },
    { label: 'Units', count: orgUnitCounts.unit, icon: <GroupWorkIcon fontSize="small" /> },
  ];

  const stats = [
    canReadStaff && {
      label: 'Total Staff',
      value: staffCount,
      note: staffCount !== null ? `${academicCount} academic · ${staffCount - academicCount} non-academic` : 'Active staff records',
      icon: <GroupsIcon fontSize="small" />,
      to: '/staff',
    },
    isSystemAdmin && {
      label: 'Pending Approvals',
      value: pendingApprovalsCount,
      note: 'Organisation changes awaiting a decision',
      icon: <FactCheckIcon fontSize="small" />,
      to: '/organization/approvals',
    },
    isSystemAdmin && {
      label: 'System Users',
      value: userCount,
      note: 'Accounts that can sign in',
      icon: <ManageAccountsIcon fontSize="small" />,
      to: '/admin/users',
    },
  ].filter(Boolean) as { label: string; value: number | null; note: string; icon: ReactNode; to: string }[];

  return (
    <Stack spacing={3}>
      <PageHeader
        title={`${timeOfDayGreeting()}, ${user.firstName}`}
        documentTitle="Dashboard"
        subtitle={`${longDate()} · ${roleLabel(user.roles)}`}
      />

      {top}
      <AnnouncementsCard />

      {!hrGateOk && (
        <Card>
          <CardContent sx={{ p: 3 }}>
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
              <Avatar sx={{ bgcolor: (t) => alpha(t.palette.primary.main, 0.1), color: 'primary.main' }}>
                <LockIcon />
              </Avatar>
              <Box sx={{ flexGrow: 1 }}>
                <Typography variant="subtitle1" component="h2">HR verification required</Typography>
                <Typography variant="body2" color="text.secondary">
                  Your role can see sensitive HR figures. Confirm it is you with your authenticator app to show them here.
                </Typography>
              </Box>
              <Button variant="contained" onClick={() => navigate('/hr/step-up')}>
                Verify now
              </Button>
            </Stack>
          </CardContent>
        </Card>
      )}

      {hrGateOk && (
        <>
          {stats.length > 0 && (
            <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(2, 1fr)', md: 'repeat(3, 1fr)' }, gap: 2 }}>
              {stats.map((s) => (
                <Card key={s.label}>
                  <CardActionArea onClick={() => navigate(s.to)} sx={{ height: '100%' }}>
                    <CardContent sx={{ p: 2.5 }}>
                      <Stack direction="row" justifyContent="space-between" alignItems="flex-start">
                        <Box>
                          <Typography variant="body2" color="text.secondary" sx={{ fontWeight: 500 }}>
                            {s.label}
                          </Typography>
                          <Typography sx={{ fontSize: '1.75rem', fontWeight: 700, lineHeight: 1.3, mt: 0.5 }}>
                            {s.value ?? '—'}
                          </Typography>
                        </Box>
                        <Avatar variant="rounded" sx={{ bgcolor: (t) => alpha(t.palette.primary.main, 0.08), color: 'primary.main', width: 36, height: 36 }}>
                          {s.icon}
                        </Avatar>
                      </Stack>
                      <Typography variant="body2" color="text.secondary" sx={{ mt: 1 }}>
                        {s.note}
                      </Typography>
                    </CardContent>
                  </CardActionArea>
                </Card>
              ))}
            </Box>
          )}

          {canReadOrg && orgCards && (
            <Box>
              <Typography variant="h6" component="h2" sx={{ mb: 1.5 }}>
                Organisation
              </Typography>
              <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr 1fr', md: 'repeat(4, 1fr)' }, gap: 2 }}>
                {orgCards.map((card) => (
                  <Card key={card.label}>
                    <CardActionArea onClick={() => navigate('/organization')}>
                      <CardContent sx={{ p: 2 }}>
                        <Stack direction="row" spacing={1.5} alignItems="center">
                          <Box sx={{ color: 'text.secondary', display: 'flex' }}>{card.icon}</Box>
                          <Typography variant="body2" color="text.secondary" sx={{ flexGrow: 1 }}>
                            {card.label}
                          </Typography>
                          <Typography sx={{ fontSize: '1.25rem', fontWeight: 700 }}>{card.count}</Typography>
                        </Stack>
                      </CardContent>
                    </CardActionArea>
                  </Card>
                ))}
              </Box>
            </Box>
          )}

          <Box>
            <Typography variant="h6" component="h2" sx={{ mb: 1.5 }}>
              Shortcuts
            </Typography>
            <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: 'repeat(2, 1fr)', md: 'repeat(3, 1fr)' }, gap: 2 }}>
              {quickActionTiles.map((tile) => (
                <Card key={tile.id}>
                  <CardActionArea onClick={() => navigate(tile.to)} sx={{ height: '100%' }}>
                    <CardContent sx={{ p: 2 }}>
                      <Stack direction="row" spacing={1.75} alignItems="center">
                        <Avatar variant="rounded" sx={{ bgcolor: (t) => alpha(t.palette.primary.main, 0.08), color: 'primary.main', width: 40, height: 40 }}>
                          {tile.icon}
                        </Avatar>
                        <Box sx={{ flexGrow: 1, minWidth: 0 }}>
                          <Typography variant="subtitle1" component="p" sx={{ lineHeight: 1.3 }}>
                            {tile.label}
                          </Typography>
                          <Typography variant="body2" color="text.secondary">
                            {tile.subtitle}
                          </Typography>
                        </Box>
                        <ChevronRightIcon sx={{ color: 'text.disabled' }} />
                      </Stack>
                    </CardContent>
                  </CardActionArea>
                </Card>
              ))}
            </Box>
          </Box>

          <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: '7fr 5fr' }, gap: 3 }}>
            <RecentNotificationsCard />
            <Card>
              <CardContent sx={{ p: 3 }}>
                <Typography variant="h6" component="h2" sx={{ mb: 0.5 }}>
                  Your access
                </Typography>
                <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
                  What you can see and do comes from these roles. Ask a system administrator if something is missing.
                </Typography>
                <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap>
                  {(user.roles ?? []).map((role) => (
                    <Chip key={role} label={roleLabel([role])} variant="outlined" />
                  ))}
                </Stack>
              </CardContent>
            </Card>
          </Box>
        </>
      )}
    </Stack>
  );
}
