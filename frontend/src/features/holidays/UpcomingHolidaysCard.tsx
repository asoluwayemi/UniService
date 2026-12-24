import { useEffect, useState } from 'react';
import { Button, Card, CardContent, List, ListItem, ListItemText, Typography } from '@mui/material';
import { useNavigate } from 'react-router-dom';
import { httpClient } from '../../app/httpClient';
import { formatHolidayDate, typeLabel, type HolidayItem } from './types';

/** Dashboard card: the next few public holidays and closures that apply to the signed-in person. */
export function UpcomingHolidaysCard() {
  const navigate = useNavigate();
  const [items, setItems] = useState<HolidayItem[] | null>(null);

  useEffect(() => {
    let live = true;
    httpClient
      .get<HolidayItem[]>('/api/holidays/upcoming')
      .then((r) => live && setItems(Array.isArray(r?.data) ? r.data : []))
      .catch(() => live && setItems([]));
    return () => {
      live = false;
    };
  }, []);

  return (
    <Card sx={{ height: '100%' }}>
      <CardContent>
        <Typography variant="h6" component="h2" gutterBottom>Upcoming holidays</Typography>
        {items === null ? (
          <Typography variant="body2" color="text.secondary">Loading…</Typography>
        ) : items.length === 0 ? (
          <Typography variant="body2" color="text.secondary">No holidays in the next 90 days.</Typography>
        ) : (
          <List dense disablePadding>
            {items.map((h) => (
              <ListItem key={h.id} disableGutters>
                <ListItemText primary={h.name} secondary={`${formatHolidayDate(h.date)} · ${typeLabel(h.type)}`} />
              </ListItem>
            ))}
          </List>
        )}
        <Button size="small" sx={{ mt: 1 }} onClick={() => navigate('/holidays')}>All holidays</Button>
      </CardContent>
    </Card>
  );
}
