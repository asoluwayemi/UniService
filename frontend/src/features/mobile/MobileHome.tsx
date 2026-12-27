import { useEffect, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Alert, Badge, Box, Button, Card, CardActionArea, CardActions, CardContent, Chip, Divider, List, ListItemButton,
  ListItemIcon, ListItemText, Stack, Typography,
} from '@mui/material';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLongOutlined';
import BeachAccessIcon from '@mui/icons-material/BeachAccessOutlined';
import ContactsIcon from '@mui/icons-material/ContactsOutlined';
import NotificationsIcon from '@mui/icons-material/NotificationsOutlined';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import AddIcon from '@mui/icons-material/Add';
import TaskAltIcon from '@mui/icons-material/TaskAlt';
import ChevronRightIcon from '@mui/icons-material/ChevronRight';
import PersonIcon from '@mui/icons-material/PersonOutline';
import ElderlyIcon from '@mui/icons-material/ElderlyOutlined';
import SupportAgentIcon from '@mui/icons-material/SupportAgentOutlined';
import MenuBookIcon from '@mui/icons-material/MenuBookOutlined';
import DescriptionIcon from '@mui/icons-material/DescriptionOutlined';
import MailIcon from '@mui/icons-material/MailOutline';
import AssignmentIcon from '@mui/icons-material/AssignmentOutlined';
import FlightTakeoffIcon from '@mui/icons-material/FlightTakeoffOutlined';
import EventIcon from '@mui/icons-material/EventOutlined';
import CampaignIcon from '@mui/icons-material/CampaignOutlined';
import SpaceDashboardIcon from '@mui/icons-material/SpaceDashboardOutlined';
import { useAuth } from '../../app/AuthContext';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { longDate, timeOfDayGreeting } from '../dashboard/greeting';
import type { PendingAction } from '../dashboard/PendingActionsCard';
import { downloadPayslipPdf, money, periodLabel, type Payslip } from '../payroll/types';
import type { MyCards } from '../idcards/types';
import { InstallAppHint } from './InstallAppHint';

interface LeaveBalance {
  annualEntitlementDays: number;
  usedDaysThisYear: number;
  remainingDaysThisYear: number;
}

/** null while loading, 'failed' when it could not load, otherwise the data. */
type Loaded<T> = T | null | 'failed';

function useLoad<T>(url: string, pick?: (data: T) => T): Loaded<T> {
  const [value, setValue] = useState<Loaded<T>>(null);
  useEffect(() => {
    let live = true;
    httpClient
      .get<T>(url)
      .then((r) => live && setValue(pick ? pick(r.data) : r.data))
      .catch(() => live && setValue('failed'));
    return () => {
      live = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [url]);
  return value;
}

interface TileProps {
  icon: ReactNode;
  label: string;
  to: string;
  children: ReactNode;
  action?: ReactNode;
}

/** A big tappable square: the whole card opens the page, an optional button underneath does the quick action. */
function Tile({ icon, label, to, children, action }: TileProps) {
  const navigate = useNavigate();
  return (
    <Card sx={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      <CardActionArea onClick={() => navigate(to)} sx={{ flexGrow: 1, alignItems: 'flex-start' }} aria-label={label}>
        <CardContent sx={{ p: 2, '&:last-child': { pb: 2 } }}>
          <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1, color: 'primary.main' }}>
            {icon}
            <Typography variant="subtitle2" color="text.secondary">{label}</Typography>
          </Stack>
          {children}
        </CardContent>
      </CardActionArea>
      {action && <CardActions sx={{ px: 1.5, pt: 0, pb: 1.5 }}>{action}</CardActions>}
    </Card>
  );
}

function Muted({ children }: { children: ReactNode }) {
  return <Typography variant="body2" color="text.secondary">{children}</Typography>;
}

interface QuickLink {
  label: string;
  to: string;
  icon: ReactNode;
}

/**
 * The phone home screen for staff: their latest payslip, leave balance, ID card, unread notifications and
 * what is waiting for them, then big links to the self-service pages they use most.
 */
export function MobileHome({ onShowFullDashboard }: { onShowFullDashboard?: () => void }) {
  const { user, hasRole } = useAuth();
  const navigate = useNavigate();
  const payslips = useLoad<Payslip[]>('/api/payroll/payslips/mine');
  const balance = useLoad<LeaveBalance>('/api/leave-requests/balance');
  const cards = useLoad<MyCards>('/api/id-cards/mine');
  const unread = useLoad<{ count: number }>('/api/notifications/unread-count');
  const actions = useLoad<PendingAction[]>('/api/dashboard/actions');
  const [downloadFailed, setDownloadFailed] = useState(false);

  if (!user) return null;

  const latest = payslips && payslips !== 'failed' ? payslips[0] ?? null : null;
  const card = cards && cards !== 'failed' ? cards.cards.find((c) => c.status === 'ACTIVE') ?? null : null;
  const academic = hasRole('ACADEMIC_STAFF') || hasRole('HOD') || hasRole('DEAN');

  const links: QuickLink[] = [
    { label: 'My profile', to: '/staff/me', icon: <PersonIcon /> },
    { label: 'My retirement & pension', to: '/my-retirement', icon: <ElderlyIcon /> },
    { label: 'My HR requests', to: '/my-hr-requests', icon: <SupportAgentIcon /> },
    ...(academic ? [{ label: 'My teaching', to: '/my-teaching', icon: <MenuBookIcon /> }] : []),
    { label: 'My appraisal', to: '/my-appraisal', icon: <AssignmentIcon /> },
    { label: 'My documents', to: '/my-documents', icon: <DescriptionIcon /> },
    { label: 'My letters', to: '/my-letters', icon: <MailIcon /> },
    { label: 'Travel', to: '/my-travel', icon: <FlightTakeoffIcon /> },
    { label: 'Holidays', to: '/holidays', icon: <EventIcon /> },
    { label: 'Announcements', to: '/announcements', icon: <CampaignIcon /> },
  ];

  function download(slip: Payslip) {
    setDownloadFailed(false);
    downloadPayslipPdf(slip).catch(() => setDownloadFailed(true));
  }

  return (
    <Stack spacing={2} data-testid="mobile-home">
      <PageHeader title={`${timeOfDayGreeting()}, ${user.firstName}`} documentTitle="Home" subtitle={longDate()} mb={0} />
      <InstallAppHint />
      {downloadFailed && (
        <Alert severity="error" onClose={() => setDownloadFailed(false)}>Could not download the payslip. Try again.</Alert>
      )}

      <Box sx={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 1.5 }}>
        <Tile
          icon={<ReceiptLongIcon fontSize="small" />}
          label="Latest payslip"
          to="/my-payslips"
          action={latest && (
            <Button size="small" startIcon={<DownloadIcon />} onClick={() => download(latest)}>Download</Button>
          )}
        >
          {payslips === null && <Muted>Loading…</Muted>}
          {payslips === 'failed' && <Muted>Not available</Muted>}
          {payslips && payslips !== 'failed' && !latest && <Muted>None issued yet</Muted>}
          {latest && (
            <>
              <Typography variant="h6" component="p" sx={{ fontWeight: 700 }}>{money(latest.net)}</Typography>
              <Muted>Net pay · {periodLabel(latest.period)}</Muted>
            </>
          )}
        </Tile>

        <Tile
          icon={<BeachAccessIcon fontSize="small" />}
          label="Leave balance"
          to="/leave"
          action={<Button size="small" startIcon={<AddIcon />} onClick={() => navigate('/leave?apply=1')}>Apply for leave</Button>}
        >
          {balance === null && <Muted>Loading…</Muted>}
          {balance === 'failed' && <Muted>Not available</Muted>}
          {balance && balance !== 'failed' && (
            <>
              <Typography variant="h6" component="p" sx={{ fontWeight: 700 }}>
                {balance.remainingDaysThisYear} {balance.remainingDaysThisYear === 1 ? 'day' : 'days'}
              </Typography>
              <Muted>left of {balance.annualEntitlementDays} this year</Muted>
            </>
          )}
        </Tile>

        <Tile icon={<ContactsIcon fontSize="small" />} label="My ID card" to="/my-id-card">
          {cards === null && <Muted>Loading…</Muted>}
          {cards === 'failed' && <Muted>Not available</Muted>}
          {cards && cards !== 'failed' && !card && <Muted>No valid card</Muted>}
          {card && (
            <>
              <Chip size="small" color="success" label="Valid" sx={{ mb: 0.5 }} />
              <Muted>Expires {new Date(card.expiresOn).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' })}</Muted>
            </>
          )}
        </Tile>

        <Tile
          icon={
            <Badge color="error" badgeContent={unread && unread !== 'failed' ? unread.count : 0} max={99}>
              <NotificationsIcon fontSize="small" />
            </Badge>
          }
          label="Notifications"
          to="/notifications"
        >
          {unread === null && <Muted>Loading…</Muted>}
          {unread === 'failed' && <Muted>Open to see them</Muted>}
          {unread && unread !== 'failed' && (
            <>
              <Typography variant="h6" component="p" sx={{ fontWeight: 700 }}>{unread.count}</Typography>
              <Muted>unread</Muted>
            </>
          )}
        </Tile>
      </Box>

      {actions !== 'failed' && (
        <Card>
          <CardContent sx={{ pb: 1 }}>
            <Stack direction="row" alignItems="center" spacing={1}>
              <Typography variant="h6" component="h2">Waiting for you</Typography>
              {actions && actions.length > 0 && <Chip size="small" color="primary" label={actions.length} />}
            </Stack>
            {actions === null && <Muted>Loading…</Muted>}
            {actions?.length === 0 && (
              <Stack direction="row" alignItems="center" spacing={1} sx={{ mt: 1 }}>
                <TaskAltIcon color="success" fontSize="small" />
                <Muted>Nothing needs your attention right now.</Muted>
              </Stack>
            )}
          </CardContent>
          {actions && actions.length > 0 && (
            <List disablePadding aria-label="Waiting for you">
              {actions.slice(0, 6).map((a, index) => (
                <Box key={`${a.category}-${a.title}-${index}`}>
                  {index > 0 && <Divider component="div" />}
                  <ListItemButton onClick={() => navigate(a.link)} sx={{ py: 1.25, minHeight: 56 }}>
                    <ListItemText
                      primary={a.title}
                      secondary={[a.category, a.overdue ? 'Overdue' : a.dueDate ? `Due ${a.dueDate}` : null, a.count > 1 ? `${a.count} items` : null]
                        .filter(Boolean).join(' · ')}
                      slotProps={{
                        primary: { sx: { fontWeight: a.overdue ? 700 : 500 } },
                        secondary: { sx: { color: a.overdue ? 'error.main' : undefined } },
                      }}
                    />
                    <ChevronRightIcon sx={{ color: 'text.secondary' }} />
                  </ListItemButton>
                </Box>
              ))}
            </List>
          )}
        </Card>
      )}

      <Card>
        <CardContent sx={{ pb: 0 }}>
          <Typography variant="h6" component="h2">My self-service</Typography>
        </CardContent>
        <List aria-label="My self-service">
          {links.map((l) => (
            <ListItemButton key={l.to} onClick={() => navigate(l.to)} sx={{ minHeight: 52 }}>
              <ListItemIcon sx={{ minWidth: 40, color: 'primary.main' }}>{l.icon}</ListItemIcon>
              <ListItemText primary={l.label} slotProps={{ primary: { sx: { fontWeight: 500, fontSize: '0.9375rem' } } }} />
              <ChevronRightIcon sx={{ color: 'text.secondary' }} />
            </ListItemButton>
          ))}
        </List>
      </Card>

      {onShowFullDashboard && (
        <Button variant="text" startIcon={<SpaceDashboardIcon />} onClick={onShowFullDashboard} sx={{ alignSelf: 'center' }}>
          Show the full dashboard
        </Button>
      )}
    </Stack>
  );
}
