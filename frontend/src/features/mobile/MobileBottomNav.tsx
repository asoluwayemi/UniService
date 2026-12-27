import { useEffect, useState } from 'react';
import { matchPath, useLocation, useNavigate } from 'react-router-dom';
import { Badge, BottomNavigation, BottomNavigationAction, Box, Paper } from '@mui/material';
import HomeIcon from '@mui/icons-material/HomeOutlined';
import BeachAccessIcon from '@mui/icons-material/BeachAccessOutlined';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLongOutlined';
import NotificationsIcon from '@mui/icons-material/NotificationsOutlined';
import MenuIcon from '@mui/icons-material/Menu';
import { httpClient } from '../../app/httpClient';
import { useIsPhone } from '../../components/useIsPhone';

export const BOTTOM_NAV_HEIGHT = 64;

const TABS = [
  { value: 'home', label: 'Home', to: '/dashboard', icon: <HomeIcon /> },
  { value: 'leave', label: 'Leave', to: '/leave', icon: <BeachAccessIcon />, also: ['/leave/*'] },
  { value: 'payslips', label: 'Payslips', to: '/my-payslips', icon: <ReceiptLongIcon /> },
  { value: 'notifications', label: 'Notifications', to: '/notifications', icon: <NotificationsIcon /> },
] as const;

function tabFor(pathname: string): string | false {
  for (const tab of TABS) {
    const patterns: readonly string[] = [tab.to, ...('also' in tab ? tab.also : [])];
    if (patterns.some((p) => matchPath(p, pathname))) return tab.value;
  }
  return false;
}

/**
 * The bar at the bottom of the screen on phones: Home, Leave, Payslips, Notifications and More (the full menu).
 * Draws nothing on tablets and desktops. Leaves room under the page so the bar never covers its end.
 */
export function MobileBottomNav({ onMore }: { onMore: () => void }) {
  const phone = useIsPhone();
  const location = useLocation();
  const navigate = useNavigate();
  const [unread, setUnread] = useState(0);

  useEffect(() => {
    if (!phone) return;
    // Refreshed on every page change; the bell in the top bar already polls.
    httpClient
      .get<{ count: number }>('/api/notifications/unread-count')
      .then((r) => setUnread(r.data.count))
      .catch(() => undefined);
  }, [phone, location.pathname]);

  if (!phone) return null;

  return (
    <>
      <Box aria-hidden sx={{ height: BOTTOM_NAV_HEIGHT }} />
      <Paper
        component="nav"
        aria-label="Quick navigation"
        elevation={0}
        sx={{
          position: 'fixed',
          left: 0,
          right: 0,
          bottom: 0,
          zIndex: (theme) => theme.zIndex.appBar,
          borderTop: 1,
          borderColor: 'divider',
          borderRadius: 0,
          pb: 'env(safe-area-inset-bottom)',
        }}
      >
        <BottomNavigation
          showLabels
          value={tabFor(location.pathname)}
          onChange={(_, value: string) => {
            if (value === 'more') {
              onMore();
              return;
            }
            const tab = TABS.find((t) => t.value === value);
            if (tab) navigate(tab.to);
          }}
          sx={{
            height: BOTTOM_NAV_HEIGHT,
            '& .MuiBottomNavigationAction-root': { minWidth: 0, px: 0.5 },
            '& .MuiBottomNavigationAction-label, & .MuiBottomNavigationAction-label.Mui-selected': { fontSize: '0.6875rem', whiteSpace: 'nowrap' },
          }}
        >
          {TABS.map((tab) => (
            <BottomNavigationAction
              key={tab.value}
              value={tab.value}
              label={tab.label}
              icon={
                tab.value === 'notifications' ? (
                  <Badge color="error" badgeContent={unread} max={99}>{tab.icon}</Badge>
                ) : (
                  tab.icon
                )
              }
            />
          ))}
          <BottomNavigationAction value="more" label="More" icon={<MenuIcon />} />
        </BottomNavigation>
      </Paper>
    </>
  );
}
