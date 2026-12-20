import { useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Chip, Stack, Typography } from '@mui/material';
import CampaignIcon from '@mui/icons-material/CampaignOutlined';
import PushPinIcon from '@mui/icons-material/PushPin';
import CheckCircleIcon from '@mui/icons-material/CheckCircleOutline';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { CATEGORY, errorMessage, formatDate, type Feed, type FeedItem } from './types';

/** Announcements sent to the signed-in person. Opening the page marks them as read. */
export function AnnouncementsPage() {
  const [items, setItems] = useState<FeedItem[] | null>(null);
  const [newIds, setNewIds] = useState<Set<number>>(new Set());
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<number | null>(null);

  useEffect(() => {
    httpClient
      .get<Feed>('/api/announcements/feed')
      .then((res) => {
        setItems(res.data.items);
        const unread = res.data.items.filter((i) => !i.read).map((i) => i.id);
        setNewIds(new Set(unread));
        if (unread.length > 0) httpClient.post('/api/announcements/feed/read').catch(() => undefined);
      })
      .catch((e) => setError(errorMessage(e, 'Could not load announcements.')));
  }, []);

  async function acknowledge(item: FeedItem) {
    setBusy(item.id);
    setError(null);
    try {
      const res = await httpClient.post<Feed>(`/api/announcements/feed/${item.id}/acknowledge`);
      setItems(res.data.items);
    } catch (e) {
      setError(errorMessage(e, 'Could not record your confirmation.'));
    } finally {
      setBusy(null);
    }
  }

  const waiting = items?.filter((i) => i.requiresAcknowledgement && !i.acknowledgedAt).length ?? 0;

  return (
    <Box>
      <PageHeader title="Announcements" subtitle="Notices from the university to you and your unit" />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {waiting > 0 && (
        <Alert severity="warning" sx={{ mb: 2 }}>
          {waiting === 1 ? 'One announcement asks' : `${waiting} announcements ask`} you to confirm you have read it.
        </Alert>
      )}
      {items === null && !error && <LoadingState variant="cards" rows={3} />}
      {items?.length === 0 && (
        <Card>
          <EmptyState icon={<CampaignIcon />} title="No announcements" description="Notices sent to you will appear here." />
        </Card>
      )}
      <Stack spacing={2}>
        {items?.map((item) => (
          <Card key={item.id} variant="outlined" sx={item.pinned ? { borderColor: 'primary.main' } : undefined}>
            <CardContent>
              <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1, flexWrap: 'wrap', rowGap: 1 }}>
                <Chip size="small" label={CATEGORY[item.category].label} color={CATEGORY[item.category].color} />
                {item.pinned && <Chip size="small" icon={<PushPinIcon />} label="Pinned" variant="outlined" />}
                {newIds.has(item.id) && <Chip size="small" label="New" color="secondary" />}
                <Typography variant="caption" color="text.secondary">
                  {formatDate(item.publishedAt)}
                  {item.publishedBy ? ` · ${item.publishedBy}` : ''} · {item.audienceLabel}
                </Typography>
              </Stack>
              <Typography variant="h6" component="h2" gutterBottom>
                {item.title}
              </Typography>
              <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>
                {item.body}
              </Typography>
              {(item.requiresAcknowledgement || item.expiresOn) && (
                <Stack direction="row" spacing={2} alignItems="center" sx={{ mt: 2, flexWrap: 'wrap', rowGap: 1 }}>
                  {item.requiresAcknowledgement &&
                    (item.acknowledgedAt ? (
                      <Chip
                        icon={<CheckCircleIcon />}
                        color="success"
                        variant="outlined"
                        label={`You confirmed reading this on ${formatDate(item.acknowledgedAt)}`}
                      />
                    ) : (
                      <Button variant="contained" disabled={busy === item.id} onClick={() => acknowledge(item)}>
                        I have read this
                      </Button>
                    ))}
                  {item.expiresOn && (
                    <Typography variant="caption" color="text.secondary">
                      Shown until {formatDate(item.expiresOn)}
                    </Typography>
                  )}
                </Stack>
              )}
            </CardContent>
          </Card>
        ))}
      </Stack>
    </Box>
  );
}
