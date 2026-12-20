import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Badge, Button, Card, CardContent, Chip, Divider, List, ListItemButton, ListItemText, Stack, Typography } from '@mui/material';
import PushPinIcon from '@mui/icons-material/PushPin';
import { httpClient } from '../../app/httpClient';
import { CATEGORY, formatDate, type Feed } from './types';

/** The latest few announcements on the dashboard; hidden while there are none. */
export function AnnouncementsCard() {
  const navigate = useNavigate();
  const [feed, setFeed] = useState<Feed | null>(null);

  useEffect(() => {
    httpClient.get<Feed>('/api/announcements/feed').then((res) => setFeed(res.data)).catch(() => setFeed(null));
  }, []);

  if (!feed?.items?.length) return null;

  return (
    <Card>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
          <Badge color="secondary" badgeContent={feed.unread} invisible={feed.unread === 0}>
            <Typography variant="h6" sx={{ pr: 1 }}>Announcements</Typography>
          </Badge>
          <Button size="small" onClick={() => navigate('/announcements')}>
            View all
          </Button>
        </Stack>
        <List disablePadding>
          {feed.items.slice(0, 3).map((item, index) => (
            <div key={item.id}>
              {index > 0 && <Divider component="li" />}
              <ListItemButton onClick={() => navigate('/announcements')} sx={{ px: 0 }}>
                <ListItemText
                  primary={
                    <Stack direction="row" spacing={1} alignItems="center">
                      {item.pinned && <PushPinIcon fontSize="inherit" color="primary" aria-label="Pinned" />}
                      <Typography variant="body2" sx={{ fontWeight: item.read ? 500 : 700 }}>
                        {item.title}
                      </Typography>
                      {item.category !== 'GENERAL' && (
                        <Chip size="small" label={CATEGORY[item.category].label} color={CATEGORY[item.category].color} />
                      )}
                      {item.requiresAcknowledgement && !item.acknowledgedAt && (
                        <Chip size="small" variant="outlined" color="warning" label="Please confirm" />
                      )}
                    </Stack>
                  }
                  secondary={`${formatDate(item.publishedAt)}${item.publishedBy ? ` · ${item.publishedBy}` : ''}`}
                />
              </ListItemButton>
            </div>
          ))}
        </List>
      </CardContent>
    </Card>
  );
}
