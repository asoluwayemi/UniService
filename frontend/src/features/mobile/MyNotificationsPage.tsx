import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Alert, Box, Card, Divider, List, ListItemButton, ListItemText } from '@mui/material';
import NotificationsIcon from '@mui/icons-material/NotificationsNoneOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';

interface NotificationItem {
  id: number;
  message: string;
  link: string | null;
  read: boolean;
  createdAt: string;
}

/** All of a person's notifications, newest first; opening one marks it read and goes to what it is about. */
export function MyNotificationsPage() {
  const navigate = useNavigate();
  const [items, setItems] = useState<NotificationItem[] | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    httpClient
      .get<NotificationItem[]>('/api/notifications')
      .then((r) => setItems(r.data))
      .catch(() => setFailed(true));
  }, []);

  function open(n: NotificationItem) {
    if (!n.read) {
      setItems((list) => list && list.map((x) => (x.id === n.id ? { ...x, read: true } : x)));
      httpClient.post(`/api/notifications/${n.id}/read`).catch(() => undefined);
    }
    if (n.link) navigate(n.link);
  }

  return (
    <Box>
      <PageHeader title="Notifications" subtitle="Updates about your requests, approvals and records." />
      {failed && <Alert severity="error">Could not load your notifications.</Alert>}
      {!failed && items === null && <LoadingState variant="cards" rows={4} />}
      {items?.length === 0 && (
        <EmptyState icon={<NotificationsIcon />} title="You’re all caught up" description="New notifications appear here." />
      )}
      {items && items.length > 0 && (
        <Card>
          <List disablePadding aria-label="Notifications">
            {items.map((n, index) => (
              <Box key={n.id}>
                {index > 0 && <Divider component="div" />}
                <ListItemButton onClick={() => open(n)} sx={{ py: 1.5, alignItems: 'flex-start' }}>
                  <ListItemText
                    primary={n.message}
                    secondary={new Date(n.createdAt).toLocaleString()}
                    slotProps={{ primary: { sx: { fontWeight: n.read ? 400 : 700 } } }}
                  />
                </ListItemButton>
              </Box>
            ))}
          </List>
        </Card>
      )}
    </Box>
  );
}
