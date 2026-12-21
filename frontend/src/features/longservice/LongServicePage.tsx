import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, IconButton, MenuItem, Stack, Tab, Table, TableBody, TableCell, TableHead, TableRow, Tabs,
  TextField, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import EmojiEventsIcon from '@mui/icons-material/EmojiEventsOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { RecordAwardDialog, type RecordAwardPreset } from './RecordAwardDialog';
import {
  awardSummary, downloadCertificate, errorMessage, formatDate, type Anniversary, type Award, type DueMilestone,
  type StaffOption,
} from './types';

type TabKey = 'due' | 'upcoming' | 'awards' | 'milestones';

/** HR: who reaches a service milestone, recording the award presented, certificates and the milestones themselves. */
export function LongServicePage() {
  const confirm = useConfirm();
  const thisYear = new Date().getFullYear();
  const [tab, setTab] = useState<TabKey>('due');
  const [year, setYear] = useState(thisYear);
  const [due, setDue] = useState<DueMilestone[] | null>(null);
  const [upcoming, setUpcoming] = useState<Anniversary[] | null>(null);
  const [awards, setAwards] = useState<Award[] | null>(null);
  const [milestones, setMilestones] = useState<number[]>([]);
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [milestoneText, setMilestoneText] = useState('');
  const [recording, setRecording] = useState<{ preset: RecordAwardPreset | null } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const loadDue = useCallback(() => {
    setDue(null);
    httpClient
      .get<DueMilestone[]>('/api/long-service/due', { params: { year } })
      .then((r) => setDue(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load milestones.')));
  }, [year]);

  const loadRest = useCallback(() => {
    httpClient.get<Anniversary[]>('/api/long-service/upcoming').then((r) => setUpcoming(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load upcoming anniversaries.')));
    httpClient.get<Award[]>('/api/long-service/awards').then((r) => setAwards(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load awards.')));
    httpClient.get<{ years: number[] }>('/api/long-service/milestones').then((r) => {
      setMilestones(r.data.years);
      setMilestoneText(r.data.years.join(', '));
    }).catch((e) => setError(errorMessage(e, 'Could not load milestones.')));
    httpClient.get<StaffOption[]>('/api/long-service/staff').then((r) => setStaff(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load staff.')));
  }, []);

  useEffect(loadDue, [loadDue]);
  useEffect(loadRest, [loadRest]);

  function saved(a: Award) {
    setRecording(null);
    setNotice(`Recorded ${a.staffName}'s ${a.milestoneYears}-year award.`);
    loadDue();
    loadRest();
  }

  async function remove(a: Award) {
    const ok = await confirm({
      title: 'Delete this award?',
      message: `${a.staffName}'s ${a.milestoneYears}-year award will be removed and its certificate will no longer be available.`,
      confirmText: 'Delete award',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.delete(`/api/long-service/awards/${a.id}`);
      setNotice('Award deleted.');
      loadDue();
      loadRest();
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the award.'));
    }
  }

  async function download(a: Award) {
    try {
      await downloadCertificate(a, false);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the certificate.'));
    }
  }

  async function saveMilestones() {
    const years = milestoneText.split(/[\s,]+/).filter(Boolean).map(Number);
    if (years.length === 0 || years.some((y) => !Number.isInteger(y))) {
      setError('List the milestones as whole numbers of years, separated by commas.');
      return;
    }
    try {
      const res = await httpClient.put<{ years: number[] }>('/api/long-service/milestones', { years });
      setMilestones(res.data.years);
      setMilestoneText(res.data.years.join(', '));
      setNotice('Milestones saved.');
      loadDue();
      loadRest();
    } catch (e) {
      setError(errorMessage(e, 'Could not save the milestones.'));
    }
  }

  const awardById = new Map((awards ?? []).map((a) => [a.id, a]));
  const previous = awards && awards.length > 0 ? awards[0] : null;

  return (
    <Box>
      <PageHeader
        title="Long-service awards"
        subtitle="Staff reaching service milestones, the awards presented and their certificates"
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setRecording({ preset: null })}>
            Record award
          </Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}

      <Tabs value={tab} onChange={(_, v) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="due" label="Milestones by year" />
        <Tab value="upcoming" label="Next 90 days" />
        <Tab value="awards" label="Awards" />
        <Tab value="milestones" label="Settings" />
      </Tabs>

      {tab === 'due' && (
        <Card>
          <Box sx={{ p: 2 }}>
            <TextField select size="small" label="Year" value={year} onChange={(e) => setYear(Number(e.target.value))} sx={{ width: 140 }}>
              {[thisYear - 2, thisYear - 1, thisYear, thisYear + 1, thisYear + 2].map((y) => (
                <MenuItem key={y} value={y}>{y}</MenuItem>
              ))}
            </TextField>
          </Box>
          {due === null ? <LoadingState /> : due.length === 0 ? (
            <EmptyState icon={<EmojiEventsIcon />} title={`Nobody reaches a milestone in ${year}`}
              description="Staff completing a long-service milestone in the year appear here." />
          ) : (
            <Box sx={{ overflowX: 'auto' }}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Service from</TableCell>
                    <TableCell>Milestone</TableCell><TableCell>Date</TableCell><TableCell>Award</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {due.map((d) => {
                    const award = d.awardId ? awardById.get(d.awardId) : undefined;
                    return (
                      <TableRow key={`${d.staffProfileId}-${d.milestoneYears}`}>
                        <TableCell>
                          {d.staffName}
                          <Typography variant="caption" color="text.secondary" display="block">{d.staffNumber}</Typography>
                        </TableCell>
                        <TableCell>{d.unitName}</TableCell>
                        <TableCell>{formatDate(d.serviceStartDate)}</TableCell>
                        <TableCell>{d.milestoneYears} years</TableCell>
                        <TableCell>{formatDate(d.milestoneDate)}</TableCell>
                        <TableCell>
                          {d.awardId ? (
                            <Chip size="small" color="success" label={award ? `Presented ${formatDate(award.datePresented)}` : 'Awarded'} />
                          ) : (
                            <Button size="small" onClick={() => setRecording({ preset: { staffProfileId: d.staffProfileId, milestoneYears: d.milestoneYears } })}>
                              Record award
                            </Button>
                          )}
                        </TableCell>
                      </TableRow>
                    );
                  })}
                </TableBody>
              </Table>
            </Box>
          )}
        </Card>
      )}

      {tab === 'upcoming' && (
        <Card>
          {upcoming === null ? <LoadingState /> : upcoming.length === 0 ? (
            <EmptyState icon={<EmojiEventsIcon />} title="No anniversaries in the next 90 days"
              description="Service anniversaries coming up soon appear here." />
          ) : (
            <Box sx={{ overflowX: 'auto' }}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Staff</TableCell><TableCell>Unit</TableCell><TableCell>Date</TableCell><TableCell>Years</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {upcoming.map((a) => (
                    <TableRow key={a.staffProfileId}>
                      <TableCell>{a.staffName}</TableCell>
                      <TableCell>{a.unitName}</TableCell>
                      <TableCell>
                        {formatDate(a.date)}
                        <Typography variant="caption" color="text.secondary" display="block">
                          {a.daysAway === 0 ? 'Today' : `In ${a.daysAway} day${a.daysAway === 1 ? '' : 's'}`}
                        </Typography>
                      </TableCell>
                      <TableCell>
                        <Stack direction="row" spacing={1} alignItems="center">
                          <span>{a.years}</span>
                          {a.milestone && <Chip size="small" color="primary" label="Milestone" />}
                        </Stack>
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Box>
          )}
        </Card>
      )}

      {tab === 'awards' && (
        <Card>
          {awards === null ? <LoadingState /> : awards.length === 0 ? (
            <EmptyState icon={<EmojiEventsIcon />} title="No awards recorded yet"
              description="Record the award presented to a member of staff at each milestone." />
          ) : (
            <Box sx={{ overflowX: 'auto' }}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Staff</TableCell><TableCell>Milestone</TableCell><TableCell>Presented</TableCell>
                    <TableCell>Award</TableCell><TableCell>Ceremony</TableCell><TableCell align="right">Actions</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {awards.map((a) => (
                    <TableRow key={a.id}>
                      <TableCell>
                        {a.staffName}
                        <Typography variant="caption" color="text.secondary" display="block">{a.staffNumber}</Typography>
                      </TableCell>
                      <TableCell>{a.milestoneYears} years</TableCell>
                      <TableCell>{formatDate(a.datePresented)}</TableCell>
                      <TableCell>{awardSummary(a)}</TableCell>
                      <TableCell>{a.ceremonyName}</TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        <Tooltip title="Download certificate">
                          <IconButton aria-label={`Certificate for ${a.staffName}`} onClick={() => download(a)}>
                            <DownloadIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                        <Tooltip title="Delete award">
                          <IconButton aria-label={`Delete award for ${a.staffName}`} onClick={() => remove(a)}>
                            <DeleteIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </Box>
          )}
        </Card>
      )}

      {tab === 'milestones' && (
        <Card sx={{ p: 2 }}>
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
            The years of service the university celebrates. Current: {milestones.join(', ') || 'none'}.
          </Typography>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
            <TextField
              label="Milestones (years)"
              value={milestoneText}
              onChange={(e) => setMilestoneText(e.target.value)}
              helperText="Separate with commas, e.g. 10, 15, 20, 25, 30, 35"
              sx={{ minWidth: 320 }}
            />
            <Button variant="contained" onClick={saveMilestones}>Save milestones</Button>
          </Stack>
        </Card>
      )}

      <RecordAwardDialog
        open={recording !== null}
        staff={staff}
        milestones={milestones}
        preset={recording?.preset ?? null}
        previous={previous}
        onClose={() => setRecording(null)}
        onSaved={saved}
      />
    </Box>
  );
}
