import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, Chip, Link, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography,
} from '@mui/material';
import GroupsIcon from '@mui/icons-material/GroupsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  BASES, COMMITTEE_TYPES, ROLES, errorMessage, formatDate, formatDateTime, type MeetingBrief, type MyCommittees,
} from './types';

/** A staff member's committee seats, their upcoming meetings, recent minutes and the actions they owe. */
export function MyCommitteesPage() {
  const [data, setData] = useState<MyCommittees | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<number | null>(null);

  const load = useCallback(() => {
    httpClient.get<MyCommittees>('/api/committees/mine')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your committees.')));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function markDone(id: number) {
    setBusy(id);
    try {
      await httpClient.post(`/api/committees/actions/${id}/done`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not mark the action done.'));
    } finally {
      setBusy(null);
    }
  }

  const openActions = data?.actions.filter((a) => a.status === 'OPEN') ?? [];
  const doneActions = data?.actions.filter((a) => a.status === 'DONE') ?? [];

  return (
    <Box>
      <PageHeader
        title="My committees"
        subtitle="Committees and boards you sit on, their coming meetings and minutes, and the actions you have been given."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {!data && !error && <LoadingState />}

      {data && data.memberships.length === 0 && openActions.length === 0 && (
        <Card>
          <EmptyState
            icon={<GroupsIcon />}
            title="You are not on any committee"
            description="When HR adds you to a committee or board it appears here, with its meetings and minutes."
            bare
          />
        </Card>
      )}

      {data && openActions.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <Box sx={{ px: 2.5, pt: 2 }}><Typography variant="h6">My action items</Typography></Box>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Action</TableCell><TableCell>From</TableCell><TableCell>Due</TableCell><TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {openActions.map((a) => (
                <TableRow key={a.id}>
                  <TableCell>{a.description}</TableCell>
                  <TableCell>
                    <Link component={RouterLink} to={`/committees/${a.committeeId}`}>{a.committeeName}</Link>
                    <Typography variant="body2" color="text.secondary">{a.meetingTitle}, {formatDate(a.meetingDate)}</Typography>
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>
                    {a.dueOn ? formatDate(a.dueOn) : 'No date'}
                    {a.overdue && <Chip size="small" color="error" variant="outlined" label="Overdue" sx={{ ml: 1 }} />}
                  </TableCell>
                  <TableCell align="right">
                    <Button size="small" variant="outlined" disabled={busy === a.id} onClick={() => markDone(a.id)}>
                      Mark done
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}

      {data && data.memberships.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <Box sx={{ px: 2.5, pt: 2 }}><Typography variant="h6">Memberships</Typography></Box>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Committee</TableCell><TableCell>Role</TableCell><TableCell>Term</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {data.memberships.map((m) => (
                <TableRow key={m.committeeId}>
                  <TableCell>
                    <Link component={RouterLink} to={`/committees/${m.committeeId}`} sx={{ fontWeight: 600 }}>{m.committeeName}</Link>
                    <Typography variant="body2" color="text.secondary">{COMMITTEE_TYPES[m.type]}</Typography>
                  </TableCell>
                  <TableCell>
                    {ROLES[m.role]}{m.termStart && ` (${BASES[m.basis].toLowerCase()})`}
                    {m.secretary && <Chip size="small" label="You run its meetings" variant="outlined" sx={{ ml: 1 }} />}
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>
                    {m.termStart ? `${formatDate(m.termStart)} – ${m.termEnd ? formatDate(m.termEnd) : 'open-ended'}` : ''}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}

      {data && data.memberships.length > 0 && (
        <Stack direction={{ xs: 'column', md: 'row' }} spacing={3} sx={{ mb: 3 }}>
          <MeetingList title="Coming meetings" meetings={data.upcoming} empty="No meetings scheduled." />
          <MeetingList title="Recent minutes" meetings={data.recent} empty="No meetings held yet." />
        </Stack>
      )}

      {data && doneActions.length > 0 && (
        <Typography variant="body2" color="text.secondary">
          {doneActions.length} completed action{doneActions.length === 1 ? '' : 's'}.
        </Typography>
      )}
    </Box>
  );
}

function MeetingList({ title, meetings, empty }: { title: string; meetings: MeetingBrief[]; empty: string }) {
  return (
    <Card sx={{ flex: 1 }}>
      <Box sx={{ px: 2.5, py: 2 }}>
        <Typography variant="h6" sx={{ mb: 1 }}>{title}</Typography>
        {meetings.length === 0 && <Typography variant="body2" color="text.secondary">{empty}</Typography>}
        <Stack spacing={1.5}>
          {meetings.map((m) => (
            <Box key={m.id}>
              <Link component={RouterLink} to={`/committees/${m.committeeId}?meeting=${m.id}`} sx={{ fontWeight: 600 }}>
                {m.committeeName}: {m.title}
              </Link>
              <Typography variant="body2" color="text.secondary">
                {formatDateTime(m.startsAt)}{m.venue && `, ${m.venue}`}
                {m.status === 'HELD' && !m.hasMinutes && ' · minutes not yet recorded'}
              </Typography>
            </Box>
          ))}
        </Stack>
      </Box>
    </Card>
  );
}
