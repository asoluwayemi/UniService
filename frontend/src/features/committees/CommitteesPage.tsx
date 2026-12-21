import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink, useNavigate } from 'react-router-dom';
import {
  Alert, Box, Button, Card, Chip, Link, Table, TableBody, TableCell, TableHead, TableRow, Typography,
} from '@mui/material';
import GroupsIcon from '@mui/icons-material/GroupsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { CommitteeDialog } from './CommitteeDialog';
import {
  COMMITTEE_TYPES, ROLES, errorMessage, formatDate, formatDateTime, type CommitteeSummary, type TermEnding,
} from './types';

/** HR's register of committees and boards, with seats whose term runs out soon. */
export function CommitteesPage() {
  const navigate = useNavigate();
  const [list, setList] = useState<CommitteeSummary[] | null>(null);
  const [ending, setEnding] = useState<TermEnding[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState(false);

  const load = useCallback(() => {
    httpClient.get<CommitteeSummary[]>('/api/committees')
      .then((r) => setList(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load committees.')));
    httpClient.get<TermEnding[]>('/api/committees/terms-ending')
      .then((r) => setEnding(r.data))
      .catch(() => setEnding([]));
  }, []);

  useEffect(() => { load(); }, [load]);

  return (
    <Box>
      <PageHeader
        title="Committees"
        subtitle="Senate, Council committees, faculty boards and panels: their members, terms of office, meetings and minutes."
        actions={<Button variant="contained" onClick={() => setOpen(true)}>New committee</Button>}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {!list && !error && <LoadingState />}

      {ending.length > 0 && (
        <Card sx={{ mb: 3 }}>
          <Box sx={{ px: 2.5, pt: 2 }}>
            <Typography variant="h6">Terms ending within 60 days</Typography>
            <Typography variant="body2" color="text.secondary">Renew, re-elect or replace these members before their seats run out.</Typography>
          </Box>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Member</TableCell><TableCell>Committee</TableCell><TableCell>Role</TableCell><TableCell>Term ends</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {ending.map((t) => (
                <TableRow key={t.memberId}>
                  <TableCell>{t.staffName}</TableCell>
                  <TableCell><Link component={RouterLink} to={`/committees/${t.committeeId}`}>{t.committeeName}</Link></TableCell>
                  <TableCell>{ROLES[t.role]}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>
                    {formatDate(t.termEnd)} <Typography component="span" variant="body2" color="text.secondary">({t.daysLeft} days)</Typography>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}

      {list && (
        <Card>
          {list.length === 0 ? (
            <EmptyState
              icon={<GroupsIcon />}
              title="No committees yet"
              description="Add Senate, Council committees, faculty boards and panels to keep their members and minutes in one place."
              action={<Button variant="outlined" onClick={() => setOpen(true)}>New committee</Button>}
              bare
            />
          ) : (
            <Table>
              <TableHead>
                <TableRow>
                  <TableCell>Committee</TableCell><TableCell>Secretary</TableCell><TableCell align="right">Members</TableCell>
                  <TableCell>Next meeting</TableCell><TableCell>Status</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {list.map((c) => (
                  <TableRow key={c.id} hover sx={{ cursor: 'pointer' }} onClick={() => navigate(`/committees/${c.id}`)}>
                    <TableCell>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>{c.name}</Typography>
                      <Typography variant="body2" color="text.secondary">
                        {COMMITTEE_TYPES[c.type]}{c.unitName && ` · ${c.unitName}`}
                      </Typography>
                    </TableCell>
                    <TableCell>{c.secretaryName ?? '—'}</TableCell>
                    <TableCell align="right">
                      {c.memberCount}
                      {c.termsEndingSoon > 0 && (
                        <Chip size="small" color="warning" variant="outlined" sx={{ ml: 1 }} label={`${c.termsEndingSoon} ending`} />
                      )}
                    </TableCell>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{c.nextMeeting ? formatDateTime(c.nextMeeting) : '—'}</TableCell>
                    <TableCell>
                      {c.status === 'ACTIVE'
                        ? <Chip size="small" color="success" variant="outlined" label="Active" />
                        : <Chip size="small" variant="outlined" label={`Dissolved ${formatDate(c.dissolvedOn)}`} />}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          )}
        </Card>
      )}

      <CommitteeDialog
        open={open}
        onClose={() => setOpen(false)}
        onSaved={(c) => { setOpen(false); navigate(`/committees/${c.id}`); }}
      />
    </Box>
  );
}
