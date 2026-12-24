import { useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, FormControlLabel, IconButton, List, ListItem,
  ListItemText, MenuItem, Stack, TextField, Tooltip, Typography
} from '@mui/material';
import { alpha, useTheme } from '@mui/material/styles';
import ChevronLeftIcon from '@mui/icons-material/ChevronLeft';
import ChevronRightIcon from '@mui/icons-material/ChevronRight';
import EventBusyIcon from '@mui/icons-material/EventBusyOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  LEAVE_TYPES, covers, humanType, monthRange, weekdayIndex,
  type CalendarDay, type CalendarView
} from './calendarTypes';
import { fetchHolidays, type HolidayItem } from '../holidays/types';

export type CalendarMode = 'unit' | 'team' | 'hr';

const ENDPOINT: Record<CalendarMode, string> = {
  unit: '/api/leave-calendar/my-unit',
  team: '/api/leave-calendar/team',
  hr: '/api/leave-calendar/university',
};

const TITLE: Record<CalendarMode, { title: string; subtitle: string }> = {
  unit: { title: 'Leave calendar', subtitle: 'Who in your unit is away on approved leave this month.' },
  team: {
    title: 'Team leave calendar',
    subtitle: 'Who is away across the units you head. Days where too many people in one unit are away are marked as clashes.',
  },
  hr: {
    title: 'University leave calendar',
    subtitle: 'Who is away across the university. Filter by unit (sub-units included) and leave type.',
  },
};

const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
const SHARES = [20, 30, 40, 50, 75];

function errorMessage(e: unknown, fallback: string): string {
  return (e as { response?: { data?: { message?: string } } }).response?.data?.message ?? fallback;
}

export function LeaveCalendarPage({ mode }: { mode: CalendarMode }) {
  const theme = useTheme();
  const today = new Date();
  const [year, setYear] = useState(today.getFullYear());
  const [month, setMonth] = useState(today.getMonth());
  const [unitId, setUnitId] = useState('');
  const [leaveType, setLeaveType] = useState('');
  const [includePending, setIncludePending] = useState(mode !== 'unit');
  const [clashPercent, setClashPercent] = useState(30);
  const [view, setView] = useState<CalendarView | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [selected, setSelected] = useState<string | null>(null);

  const detailed = mode !== 'unit';

  useEffect(() => {
    const { from, to } = monthRange(year, month);
    const params: Record<string, string | number | boolean> = { from, to };
    if (detailed) {
      if (unitId) params.unitId = Number(unitId);
      if (leaveType) params.leaveType = leaveType;
      params.includePending = includePending;
      params.clashPercent = clashPercent;
    }
    let live = true;
    setLoading(true);
    httpClient
      .get<CalendarView>(ENDPOINT[mode], { params })
      .then((r) => {
        if (!live) return;
        setView(r.data);
        setError(null);
      })
      .catch((e) => live && setError(errorMessage(e, 'Could not load the leave calendar.')))
      .finally(() => live && setLoading(false));
    return () => {
      live = false;
    };
  }, [mode, detailed, year, month, unitId, leaveType, includePending, clashPercent]);

  // Public holidays and closures that apply to the viewer, shown on the calendar.
  const [holidays, setHolidays] = useState<HolidayItem[]>([]);
  useEffect(() => {
    const { from, to } = monthRange(year, month);
    let live = true;
    fetchHolidays(from, to).then((h) => live && setHolidays(h)).catch(() => live && setHolidays([]));
    return () => {
      live = false;
    };
  }, [year, month]);
  const holidayOn = (date: string) => holidays.filter((h) => h.date === date);

  const moveMonth = (delta: number) => {
    const d = new Date(year, month + delta, 1);
    setYear(d.getFullYear());
    setMonth(d.getMonth());
    setSelected(null);
  };

  const monthLabel = new Date(year, month, 1).toLocaleDateString('en-GB', { month: 'long', year: 'numeric' });
  const days = view?.days ?? [];
  const leading = days.length > 0 ? weekdayIndex(days[0].date) : 0;
  const clashDays = days.filter((d) => d.clash).length;
  const selectedEntries = useMemo(
    () => (selected && view ? view.entries.filter((e) => covers(e, selected)) : []),
    [selected, view],
  );

  const cellColour = (day: CalendarDay) => {
    if (day.clash) return alpha(theme.palette.error.main, 0.12);
    if (day.awayCount > 0) return alpha(theme.palette.primary.main, 0.08);
    if (day.pendingCount > 0) return alpha(theme.palette.warning.main, 0.06);
    if (holidayOn(day.date).length > 0) return alpha(theme.palette.success.main, 0.08);
    return 'transparent';
  };

  return (
    <Stack spacing={3}>
      <PageHeader title={TITLE[mode].title} subtitle={TITLE[mode].subtitle} mb={0} />

      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}

      <Card>
        <CardContent>
          <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} alignItems={{ md: 'center' }} justifyContent="space-between">
            <Stack direction="row" alignItems="center" spacing={1}>
              <IconButton aria-label="Previous month" onClick={() => moveMonth(-1)}><ChevronLeftIcon /></IconButton>
              <Typography variant="h6" component="h2" sx={{ minWidth: 170, textAlign: 'center' }}>{monthLabel}</Typography>
              <IconButton aria-label="Next month" onClick={() => moveMonth(1)}><ChevronRightIcon /></IconButton>
            </Stack>
            {detailed && (
              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }} flexWrap="wrap" useFlexGap>
                <TextField select size="small" label="Unit" value={unitId} onChange={(e) => setUnitId(e.target.value)} sx={{ minWidth: 200 }}>
                  <MenuItem value="">{mode === 'hr' ? 'Whole university' : 'All my units'}</MenuItem>
                  {(view?.units ?? []).map((u) => (
                    <MenuItem key={u.id} value={String(u.id)}>{u.name}</MenuItem>
                  ))}
                </TextField>
                <TextField select size="small" label="Leave type" value={leaveType} onChange={(e) => setLeaveType(e.target.value)} sx={{ minWidth: 150 }}>
                  <MenuItem value="">All types</MenuItem>
                  {LEAVE_TYPES.map((t) => (
                    <MenuItem key={t} value={t}>{humanType(t)}</MenuItem>
                  ))}
                </TextField>
                <TextField
                  select size="small" label="Clash when more than" value={clashPercent}
                  onChange={(e) => setClashPercent(Number(e.target.value))} sx={{ minWidth: 180 }}
                >
                  {SHARES.map((s) => (
                    <MenuItem key={s} value={s}>{s}% of a unit is away</MenuItem>
                  ))}
                </TextField>
                <FormControlLabel
                  control={<Checkbox checked={includePending} onChange={(e) => setIncludePending(e.target.checked)} />}
                  label="Include pending requests"
                />
              </Stack>
            )}
          </Stack>

          {view && (
            <Stack direction="row" spacing={1} sx={{ mt: 2 }} flexWrap="wrap" useFlexGap>
              <Chip size="small" label={`${view.staffCount} staff`} />
              <Chip size="small" label={`${view.entries.length} leave ${view.entries.length === 1 ? 'period' : 'periods'}`} />
              {detailed && (
                <Chip size="small" color={clashDays > 0 ? 'error' : 'default'} label={`${clashDays} clash ${clashDays === 1 ? 'day' : 'days'}`} />
              )}
            </Stack>
          )}
        </CardContent>
      </Card>

      {loading && !view ? (
        <LoadingState variant="cards" />
      ) : view && view.scope === 'MY_UNIT' && view.units.length === 0 ? (
        <EmptyState
          icon={<EventBusyIcon />}
          title="You are not in a unit yet"
          description="Once HR places you in a unit, you will see who in it is away here."
        />
      ) : (
        <Card>
          <Box sx={{ display: 'grid', gridTemplateColumns: 'repeat(7, minmax(0, 1fr))', borderTop: 1, borderLeft: 1, borderColor: 'divider' }}>
            {WEEKDAYS.map((w) => (
              <Box key={w} sx={{ p: 1, borderRight: 1, borderBottom: 1, borderColor: 'divider', bgcolor: 'action.hover' }}>
                <Typography variant="caption" fontWeight={600}>{w}</Typography>
              </Box>
            ))}
            {Array.from({ length: leading }).map((_, n) => (
              <Box key={`blank-${n}`} sx={{ borderRight: 1, borderBottom: 1, borderColor: 'divider' }} />
            ))}
            {days.map((day) => {
              const dayNumber = Number(day.date.slice(8));
              const dayHolidays = holidayOn(day.date);
              const label = `${dayNumber}: ${day.awayCount} away${day.pendingCount ? `, ${day.pendingCount} pending` : ''}${day.clash ? ', clash' : ''}${dayHolidays.map((h) => `, ${h.name}`).join('')}`;
              const cell = (
                <Box
                  key={day.date}
                  role="button"
                  tabIndex={0}
                  aria-label={label}
                  aria-pressed={selected === day.date}
                  data-clash={day.clash ? 'true' : undefined}
                  onClick={() => setSelected(day.date)}
                  onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && setSelected(day.date)}
                  sx={{
                    minHeight: 84, p: 1, cursor: 'pointer', borderRight: 1, borderBottom: 1, borderColor: 'divider',
                    bgcolor: cellColour(day),
                    outline: selected === day.date ? `2px solid ${theme.palette.primary.main}` : 'none',
                    outlineOffset: -2,
                  }}
                >
                  <Typography variant="body2" fontWeight={600}>{dayNumber}</Typography>
                  {dayHolidays.map((h) => (
                    <Typography key={h.id} variant="caption" display="block" color="success.main" noWrap>{h.name}</Typography>
                  ))}
                  {day.awayCount > 0 && (
                    <Typography variant="caption" display="block" color={day.clash ? 'error.main' : 'primary.main'}>
                      {day.awayCount} away
                    </Typography>
                  )}
                  {day.pendingCount > 0 && (
                    <Typography variant="caption" display="block" color="text.secondary" sx={{ fontStyle: 'italic' }}>
                      +{day.pendingCount} pending
                    </Typography>
                  )}
                </Box>
              );
              return day.clash ? (
                <Tooltip
                  key={day.date}
                  title={day.clashUnits.map((c) => `${c.unitName}: ${c.away} of ${c.headcount} away`).join(' · ')}
                >
                  {cell}
                </Tooltip>
              ) : cell;
            })}
          </Box>
        </Card>
      )}

      {selected && view && (
        <Card>
          <CardContent>
            <Typography variant="h6" component="h2" gutterBottom>
              Away on {new Date(`${selected}T00:00:00`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' })}
            </Typography>
            {holidayOn(selected).map((h) => (
              <Alert key={h.id} severity="success" icon={false} sx={{ mb: 2 }}>
                {h.name}: no one is expected at work{h.appliesTo === 'Whole university' ? '' : ` in ${h.appliesTo}`}.
              </Alert>
            ))}
            {(() => {
              const day = view.days.find((d) => d.date === selected);
              return day?.clash ? (
                <Alert severity="warning" sx={{ mb: 2 }}>
                  {day.clashUnits.map((c) => `${c.unitName}: ${c.away} of ${c.headcount} away`).join('; ')}
                </Alert>
              ) : null;
            })()}
            {selectedEntries.length === 0 ? (
              <Typography color="text.secondary">Nobody is away on this day.</Typography>
            ) : (
              <List dense disablePadding>
                {selectedEntries.map((e) => (
                  <ListItem key={e.leaveRequestId} disableGutters sx={{ opacity: e.status === 'PENDING' ? 0.7 : 1 }}>
                    <ListItemText
                      primary={e.staffName}
                      secondary={[
                        detailed ? e.unitName : null,
                        e.leaveType ? humanType(e.leaveType) : null,
                        `${e.startDate} – ${e.endDate}`,
                      ].filter(Boolean).join(' · ')}
                    />
                    {e.status === 'PENDING' && <Chip size="small" variant="outlined" color="warning" label="Pending" />}
                  </ListItem>
                ))}
              </List>
            )}
            <Button size="small" sx={{ mt: 1 }} onClick={() => setSelected(null)}>Close</Button>
          </CardContent>
        </Card>
      )}
    </Stack>
  );
}
