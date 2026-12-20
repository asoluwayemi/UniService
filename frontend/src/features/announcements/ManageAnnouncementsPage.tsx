import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, LinearProgress, Stack,
  Table, TableBody, TableCell, TableHead, TableRow, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import CampaignIcon from '@mui/icons-material/CampaignOutlined';
import EditIcon from '@mui/icons-material/EditOutlined';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import PushPinIcon from '@mui/icons-material/PushPin';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { AnnouncementDialog } from './AnnouncementDialog';
import {
  CATEGORY, errorMessage, formatDate, type AnnouncementStatus, type ManagedAnnouncement, type Report, type UnitOption,
} from './types';

const STATUS: Record<AnnouncementStatus, { label: string; color: 'default' | 'success' | 'warning' }> = {
  DRAFT: { label: 'Draft', color: 'warning' },
  PUBLISHED: { label: 'Published', color: 'success' },
  WITHDRAWN: { label: 'Withdrawn', color: 'default' },
};

/** HR writes announcements, publishes them to all staff or chosen units, and sees who has read them. */
export function ManageAnnouncementsPage() {
  const confirm = useConfirm();
  const [list, setList] = useState<ManagedAnnouncement[] | null>(null);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<{ announcement: ManagedAnnouncement | null } | null>(null);
  const [report, setReport] = useState<Report | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<ManagedAnnouncement[]>('/api/announcements')
      .then((r) => setList(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load announcements.')));
  }, []);

  useEffect(() => {
    load();
    httpClient.get<UnitOption[]>('/api/announcements/units').then((r) => setUnits(r.data)).catch(() => {});
  }, [load]);

  async function act(a: ManagedAnnouncement, action: 'publish' | 'withdraw' | 'delete') {
    const options = {
      publish: {
        title: 'Publish this announcement?',
        message: `Everyone it is for (${a.audienceLabel.toLowerCase()}) will see it and be notified.`,
        confirmText: 'Publish',
        tone: 'primary' as const,
      },
      withdraw: {
        title: 'Withdraw this announcement?',
        message: 'Staff will no longer see it. The record of who read it is kept.',
        confirmText: 'Withdraw',
        tone: 'danger' as const,
      },
      delete: {
        title: 'Delete this draft?',
        message: 'The draft will be removed. This cannot be undone.',
        confirmText: 'Delete draft',
        tone: 'danger' as const,
      },
    }[action];
    if (!(await confirm(options))) return;
    setError(null);
    try {
      if (action === 'delete') await httpClient.delete(`/api/announcements/${a.id}`);
      else await httpClient.post(`/api/announcements/${a.id}/${action}`);
      setNotice(
        action === 'publish' ? `Published "${a.title}".` : action === 'withdraw' ? `Withdrew "${a.title}".` : 'Draft deleted.',
      );
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not update the announcement.'));
    }
  }

  async function openReport(a: ManagedAnnouncement) {
    try {
      const res = await httpClient.get<Report>(`/api/announcements/${a.id}/report`);
      setReport(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not load who has read it.'));
    }
  }

  function saved(a: ManagedAnnouncement, published: boolean) {
    setEditing(null);
    setNotice(published ? `Published "${a.title}". Staff have been notified.` : `Saved "${a.title}".`);
    load();
  }

  return (
    <Box>
      <PageHeader
        title="Announcements"
        subtitle="Send notices to all staff or to chosen faculties, departments and units"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing({ announcement: null })}>
            New announcement
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && (
        <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>
          {notice}
        </Alert>
      )}
      {list === null && !error && <LoadingState />}
      {list?.length === 0 && (
        <Card>
          <EmptyState
            icon={<CampaignIcon />}
            title="No announcements yet"
            description="Write one to tell staff about a circular, an event or a closure."
          />
        </Card>
      )}
      {list && list.length > 0 && (
        <Card>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Announcement</TableCell>
                  <TableCell>For</TableCell>
                  <TableCell>Status</TableCell>
                  <TableCell>Read</TableCell>
                  <TableCell align="right">Actions</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {list.map((a) => (
                  <TableRow key={a.id} hover>
                    <TableCell>
                      <Stack direction="row" spacing={1} alignItems="center">
                        {a.pinned && <PushPinIcon fontSize="inherit" color="primary" aria-label="Pinned" />}
                        <Typography variant="body2" fontWeight={600}>
                          {a.title}
                        </Typography>
                      </Stack>
                      <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 0.5 }}>
                        <Chip size="small" label={CATEGORY[a.category].label} color={CATEGORY[a.category].color} />
                        <Typography variant="caption" color="text.secondary">
                          {a.publishedAt ? `Published ${formatDate(a.publishedAt)}` : `Drafted ${formatDate(a.createdAt)}`}
                          {a.expiresOn ? ` · until ${formatDate(a.expiresOn)}` : ''}
                        </Typography>
                      </Stack>
                    </TableCell>
                    <TableCell>
                      <Typography variant="body2">{a.audienceLabel}</Typography>
                    </TableCell>
                    <TableCell>
                      <Chip
                        size="small"
                        label={a.status === 'PUBLISHED' && a.expired ? 'Ended' : STATUS[a.status].label}
                        color={a.status === 'PUBLISHED' && a.expired ? 'default' : STATUS[a.status].color}
                      />
                    </TableCell>
                    <TableCell>
                      {a.status === 'DRAFT' ? (
                        '—'
                      ) : (
                        <Button size="small" onClick={() => openReport(a)}>
                          {a.readCount} read
                          {a.requiresAcknowledgement ? ` · ${a.acknowledgedCount} confirmed` : ''}
                        </Button>
                      )}
                    </TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      {a.status !== 'WITHDRAWN' && (
                        <Tooltip title="Edit">
                          <IconButton size="small" aria-label="Edit" onClick={() => setEditing({ announcement: a })}>
                            <EditIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                      )}
                      {a.status === 'DRAFT' && (
                        <>
                          <Button size="small" onClick={() => act(a, 'publish')}>
                            Publish
                          </Button>
                          <Tooltip title="Delete draft">
                            <IconButton size="small" aria-label="Delete draft" onClick={() => act(a, 'delete')}>
                              <DeleteIcon fontSize="small" />
                            </IconButton>
                          </Tooltip>
                        </>
                      )}
                      {a.status === 'PUBLISHED' && (
                        <Button size="small" color="error" onClick={() => act(a, 'withdraw')}>
                          Withdraw
                        </Button>
                      )}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        </Card>
      )}

      {editing && (
        <AnnouncementDialog
          announcement={editing.announcement}
          units={units}
          onClose={() => setEditing(null)}
          onSaved={saved}
        />
      )}

      {report && <ReportDialog report={report} onClose={() => setReport(null)} />}
    </Box>
  );
}

function ReportDialog({ report, onClose }: { report: Report; onClose: () => void }) {
  const done = report.requiresAcknowledgement ? report.acknowledgedCount : report.readCount;
  const percent = report.audienceSize === 0 ? 0 : Math.round((done / report.audienceSize) * 100);
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>Who has read "{report.title}"</DialogTitle>
      <DialogContent>
        <Typography variant="body2" sx={{ mb: 1 }}>
          {report.readCount} of {report.audienceSize} staff have opened it
          {report.requiresAcknowledgement ? `; ${report.acknowledgedCount} have confirmed reading it` : ''}.
        </Typography>
        <LinearProgress variant="determinate" value={percent} sx={{ height: 6, borderRadius: 3, mb: 2 }} />
        {report.readers.length === 0 ? (
          <Typography variant="body2" color="text.secondary">
            No staff currently fall within this announcement's audience.
          </Typography>
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell>
                  <TableCell>Unit</TableCell>
                  <TableCell>Read</TableCell>
                  {report.requiresAcknowledgement && <TableCell>Confirmed</TableCell>}
                </TableRow>
              </TableHead>
              <TableBody>
                {report.readers.map((r) => (
                  <TableRow key={r.staffNumber}>
                    <TableCell>
                      {r.staffName}
                      <Typography variant="caption" color="text.secondary" display="block">
                        {r.staffNumber}
                      </Typography>
                    </TableCell>
                    <TableCell>{r.unitName ?? '—'}</TableCell>
                    <TableCell>{r.readAt ? formatDate(r.readAt) : <Chip size="small" label="Not yet" />}</TableCell>
                    {report.requiresAcknowledgement && (
                      <TableCell>
                        {r.acknowledgedAt ? (
                          formatDate(r.acknowledgedAt)
                        ) : (
                          <Chip size="small" color="warning" variant="outlined" label="Not yet" />
                        )}
                      </TableCell>
                    )}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}
