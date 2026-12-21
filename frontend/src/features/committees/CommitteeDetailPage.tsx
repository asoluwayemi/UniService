import { useCallback, useEffect, useMemo, useState } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import {
  Accordion, AccordionDetails, AccordionSummary, Alert, Box, Button, Card, Chip, Stack, Table, TableBody, TableCell,
  TableHead, TableRow, Typography,
} from '@mui/material';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { CommitteeDialog } from './CommitteeDialog';
import { MemberDialog } from './MemberDialog';
import { MeetingDialog } from './MeetingDialog';
import { MeetingPanel, type PersonOption } from './MeetingPanel';
import {
  BASES, COMMITTEE_TYPES, MEETING_STATUS, ROLES, errorMessage, formatDate, formatDateTime, type CommitteeDetail,
  type MeetingView, type MemberView,
} from './types';

/**
 * One committee: its terms of reference, members and meetings. Members read it; the secretary runs its meetings;
 * HR (with a verified HR session) also manages its membership.
 */
export function CommitteeDetailPage() {
  const { id } = useParams();
  const [params] = useSearchParams();
  const confirm = useConfirm();
  const [data, setData] = useState<CommitteeDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editOpen, setEditOpen] = useState(false);
  const [memberDialog, setMemberDialog] = useState<{ open: boolean; member: MemberView | null }>({ open: false, member: null });
  const [meetingDialog, setMeetingDialog] = useState<{ open: boolean; meeting: MeetingView | null }>({ open: false, meeting: null });
  const [expanded, setExpanded] = useState<number | false>(params.get('meeting') ? Number(params.get('meeting')) : false);

  const load = useCallback(() => {
    httpClient.get<CommitteeDetail>(`/api/committees/${id}`)
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the committee.')));
  }, [id]);

  useEffect(() => { load(); }, [load]);

  const attendees: PersonOption[] = useMemo(() => {
    const seen = new Map<number, string>();
    data?.members.forEach((m) => { if (!seen.has(m.staffId)) seen.set(m.staffId, m.staffName); });
    return [...seen].map(([staffId, staffName]) => ({ staffId, staffName }));
  }, [data]);

  const owners: PersonOption[] = useMemo(() => {
    const seen = new Map<number, string>();
    data?.members.filter((m) => m.current).forEach((m) => seen.set(m.staffId, m.staffName));
    if (data?.secretaryId && data.secretaryName) seen.set(data.secretaryId, data.secretaryName);
    return [...seen].map(([staffId, staffName]) => ({ staffId, staffName }));
  }, [data]);

  function replaceMeeting(m: MeetingView) {
    setData((d) => d && {
      ...d,
      meetings: d.meetings.some((x) => x.id === m.id)
        ? d.meetings.map((x) => (x.id === m.id ? m : x))
        : [m, ...d.meetings].sort((a, b) => b.startsAt.localeCompare(a.startsAt)),
    });
  }

  async function endSeat(m: MemberView) {
    const ok = await confirm({
      title: `End ${m.staffName}'s seat?`,
      message: 'Their membership ends today. They will no longer see this committee or its minutes.',
      confirmText: 'End membership',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      setData((await httpClient.post<CommitteeDetail>(`/api/committees/members/${m.id}/end`)).data);
    } catch (e) {
      setError(errorMessage(e, 'Could not end the membership.'));
    }
  }

  async function dissolve() {
    if (!data) return;
    const ok = await confirm({
      title: `Dissolve ${data.name}?`,
      message: 'All current memberships end today and future meetings are cancelled. Its records stay readable for HR.',
      confirmText: 'Dissolve',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      setData((await httpClient.post<CommitteeDetail>(`/api/committees/${data.id}/dissolve`)).data);
    } catch (e) {
      setError(errorMessage(e, 'Could not dissolve the committee.'));
    }
  }

  if (!data) {
    return (
      <Box>
        {error ? <Alert severity="error">{error}</Alert> : <LoadingState variant="detail" />}
      </Box>
    );
  }

  const active = data.status === 'ACTIVE';
  const current = data.members.filter((m) => m.current);
  const past = data.members.filter((m) => !m.current);

  return (
    <Box>
      <PageHeader
        title={data.name}
        subtitle={[COMMITTEE_TYPES[data.type], data.unitName, data.secretaryName && `Secretary: ${data.secretaryName}`]
          .filter(Boolean).join(' · ')}
        back={data.canManageMembers || !active ? { to: '/committees', label: 'Committees' } : { to: '/my-committees', label: 'My committees' }}
        actions={(
          <Stack direction="row" spacing={1}>
            {data.canManageMeetings && (
              <Button variant="contained" onClick={() => setMeetingDialog({ open: true, meeting: null })}>Schedule meeting</Button>
            )}
            {data.canManageMembers && <Button variant="outlined" onClick={() => setEditOpen(true)}>Edit</Button>}
            {data.canManageMembers && <Button color="error" onClick={dissolve}>Dissolve</Button>}
          </Stack>
        )}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {!active && <Alert severity="info" sx={{ mb: 2 }}>This committee was dissolved on {formatDate(data.dissolvedOn)}.</Alert>}

      {data.termsOfReference && (
        <Card sx={{ mb: 3, px: 2.5, py: 2 }}>
          <Typography variant="h6" sx={{ mb: 1 }}>Terms of reference</Typography>
          <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{data.termsOfReference}</Typography>
        </Card>
      )}

      <Card sx={{ mb: 3 }}>
        <Stack direction="row" alignItems="center" sx={{ px: 2.5, pt: 2 }}>
          <Typography variant="h6" sx={{ flex: 1 }}>Members</Typography>
          {data.canManageMembers && (
            <Button size="small" variant="outlined" onClick={() => setMemberDialog({ open: true, member: null })}>Add member</Button>
          )}
        </Stack>
        {current.length === 0 ? (
          <Typography variant="body2" color="text.secondary" sx={{ px: 2.5, py: 2 }}>No current members.</Typography>
        ) : (
          <MemberTable rows={current} manage={data.canManageMembers}
            onEdit={(m) => setMemberDialog({ open: true, member: m })} onEnd={endSeat} />
        )}
        {past.length > 0 && (
          <Accordion disableGutters elevation={0} sx={{ '&:before': { display: 'none' } }}>
            <AccordionSummary expandIcon={<ExpandMoreIcon />}>
              <Typography variant="body2" color="text.secondary">Past and future seats ({past.length})</Typography>
            </AccordionSummary>
            <AccordionDetails sx={{ p: 0 }}>
              <MemberTable rows={past} manage={false} onEdit={() => undefined} onEnd={() => undefined} />
            </AccordionDetails>
          </Accordion>
        )}
      </Card>

      <Typography variant="h6" sx={{ mb: 1 }}>Meetings</Typography>
      {data.meetings.length === 0 && (
        <Typography variant="body2" color="text.secondary">No meetings yet.</Typography>
      )}
      {data.meetings.map((m) => (
        <Accordion key={m.id} expanded={expanded === m.id} onChange={(_, open) => setExpanded(open ? m.id : false)}>
          <AccordionSummary expandIcon={<ExpandMoreIcon />}>
            <Stack direction="row" spacing={2} alignItems="center" sx={{ width: '100%' }}>
              <Box sx={{ flex: 1 }}>
                <Typography sx={{ fontWeight: 600 }}>{m.title}</Typography>
                <Typography variant="body2" color="text.secondary">{formatDateTime(m.startsAt)}{m.venue && `, ${m.venue}`}</Typography>
              </Box>
              <Chip size="small" variant="outlined" label={MEETING_STATUS[m.status].label} color={MEETING_STATUS[m.status].color} />
            </Stack>
          </AccordionSummary>
          <AccordionDetails>
            <MeetingPanel
              meeting={m}
              canManage={data.canManageMeetings}
              attendees={attendees}
              owners={owners}
              onChanged={replaceMeeting}
              onEdit={() => setMeetingDialog({ open: true, meeting: m })}
            />
          </AccordionDetails>
        </Accordion>
      ))}

      <CommitteeDialog open={editOpen} committee={data} onClose={() => setEditOpen(false)}
        onSaved={(c) => { setEditOpen(false); setData(c); }} />
      <MemberDialog open={memberDialog.open} committeeId={data.id} member={memberDialog.member}
        onClose={() => setMemberDialog({ open: false, member: null })}
        onSaved={(c) => { setMemberDialog({ open: false, member: null }); setData(c); }} />
      <MeetingDialog open={meetingDialog.open} committeeId={data.id} meeting={meetingDialog.meeting}
        onClose={() => setMeetingDialog({ open: false, meeting: null })}
        onSaved={(m) => { setMeetingDialog({ open: false, meeting: null }); replaceMeeting(m); setExpanded(m.id); }} />
    </Box>
  );
}

function MemberTable({ rows, manage, onEdit, onEnd }: {
  rows: MemberView[]; manage: boolean; onEdit: (m: MemberView) => void; onEnd: (m: MemberView) => void;
}) {
  return (
    <Table size="small">
      <TableHead>
        <TableRow>
          <TableCell>Name</TableCell><TableCell>Role</TableCell><TableCell>How they joined</TableCell><TableCell>Term</TableCell>
          {manage && <TableCell align="right" />}
        </TableRow>
      </TableHead>
      <TableBody>
        {rows.map((m) => (
          <TableRow key={m.id}>
            <TableCell>
              {m.staffName}
              <Typography variant="body2" color="text.secondary">{m.staffNumber}</Typography>
            </TableCell>
            <TableCell>{ROLES[m.role]}</TableCell>
            <TableCell>{BASES[m.basis]}</TableCell>
            <TableCell sx={{ whiteSpace: 'nowrap' }}>
              {formatDate(m.termStart)} – {m.endedOn ? `ended ${formatDate(m.endedOn)}` : m.termEnd ? formatDate(m.termEnd) : 'open-ended'}
              {m.endingSoon && <Chip size="small" color="warning" variant="outlined" label="Ending soon" sx={{ ml: 1 }} />}
            </TableCell>
            {manage && (
              <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                <Button size="small" onClick={() => onEdit(m)}>Edit</Button>
                <Button size="small" color="error" onClick={() => onEnd(m)}>End</Button>
              </TableCell>
            )}
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}
