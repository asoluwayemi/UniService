import { useEffect, useState } from 'react';
import { Alert, Box, Card, Chip, IconButton, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import ChevronLeftIcon from '@mui/icons-material/ChevronLeft';
import ChevronRightIcon from '@mui/icons-material/ChevronRight';
import EventIcon from '@mui/icons-material/EventOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { errorMessage, formatHolidayDate, isoDate, typeLabel, type HolidayItem } from './types';

/** Staff: the public holidays and closures that apply to them this year (or another year). */
export function HolidaysPage() {
  const thisYear = new Date().getFullYear();
  const [year, setYear] = useState(thisYear);
  const [items, setItems] = useState<HolidayItem[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let live = true;
    setItems(null);
    httpClient
      .get<HolidayItem[]>('/api/holidays', { params: { year } })
      .then((r) => live && setItems(r.data))
      .catch((e) => {
        if (!live) return;
        setItems([]);
        setError(errorMessage(e, 'Could not load the holidays.'));
      });
    return () => {
      live = false;
    };
  }, [year]);

  const today = isoDate(new Date());

  return (
    <Box>
      <PageHeader
        title="Holidays"
        subtitle="Public holidays and university closures. These days do not count against your leave."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      <Card>
        <Stack direction="row" alignItems="center" spacing={1} sx={{ p: 2 }}>
          <IconButton aria-label="Previous year" onClick={() => setYear(year - 1)}><ChevronLeftIcon /></IconButton>
          <Typography variant="h6" component="h2" sx={{ minWidth: 60, textAlign: 'center' }}>{year}</Typography>
          <IconButton aria-label="Next year" onClick={() => setYear(year + 1)}><ChevronRightIcon /></IconButton>
        </Stack>
        {items === null ? <LoadingState /> : items.length === 0 ? (
          <EmptyState icon={<EventIcon />} title={`No holidays listed for ${year} yet`}
            description="HR adds public holidays as the government announces them." />
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Date</TableCell><TableCell>Holiday</TableCell><TableCell>Type</TableCell><TableCell>Applies to</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((h) => (
                  <TableRow key={h.id} sx={{ opacity: h.date < today ? 0.6 : 1 }}>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatHolidayDate(h.date)}</TableCell>
                    <TableCell>{h.name}</TableCell>
                    <TableCell>
                      <Chip size="small" variant="outlined" color={h.type === 'PUBLIC_HOLIDAY' ? 'primary' : 'default'} label={typeLabel(h.type)} />
                    </TableCell>
                    <TableCell>{h.appliesTo}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </Card>
    </Box>
  );
}
