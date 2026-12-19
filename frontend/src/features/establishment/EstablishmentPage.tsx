import { usePageTitle } from '../../app/BrandingContext';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Grid, Link, List,
  ListItem, ListItemText, MenuItem, Stack, Tab, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs,
  TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import type { OrgUnit } from '../organization/types';
import { PostDialog } from './PostDialog';
import {
  CATEGORY_LABEL, errorMessage, type EstablishmentOverview, type PostHolder, type PostRow,
} from './types';

type TabKey = 'units' | 'posts' | 'unplaced';

function PostStatus({ row }: { row: PostRow }) {
  if (row.over > 0) return <Chip size="small" color="error" label={`${row.over} over`} />;
  if (row.free > 0) return <Chip size="small" color="success" variant="outlined" label={`${row.free} free`} />;
  if (row.inRecruitment > 0) return <Chip size="small" color="info" variant="outlined" label="Recruiting" />;
  return <Chip size="small" label="Full" />;
}

function Tile({ label, value, hint }: { label: string; value: number | string; hint?: string }) {
  return (
    <Card variant="outlined">
      <CardContent>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
        <Typography variant="h4" sx={{ fontWeight: 800 }}>{value}</Typography>
        {hint && <Typography variant="caption" color="text.secondary">{hint}</Typography>}
      </CardContent>
    </Card>
  );
}

/** Approved posts per unit and rank, how many are filled, and who is in a post the unit has no approval for. */
export function EstablishmentPage() {
  usePageTitle('Staff establishment');
  const { hasPermission } = useAuth();
  const canWrite = hasPermission('STAFF_WRITE');
  const [data, setData] = useState<EstablishmentOverview | null>(null);
  const [orgUnits, setOrgUnits] = useState<OrgUnit[]>([]);
  const [tab, setTab] = useState<TabKey>('units');
  const [unitFilter, setUnitFilter] = useState<number | ''>('');
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [editing, setEditing] = useState<{ post: PostRow | null } | null>(null);
  const [holders, setHolders] = useState<{ post: PostRow; list: PostHolder[] | null } | null>(null);
  const [deleting, setDeleting] = useState<PostRow | null>(null);

  const load = useCallback(() => {
    httpClient.get<EstablishmentOverview>('/api/establishment')
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the establishment.')));
  }, []);

  useEffect(() => {
    load();
    httpClient.get<OrgUnit[]>('/api/org/units')
      .then((r) => setOrgUnits(Array.isArray(r.data) ? r.data.filter((u) => u.status === 'ACTIVE') : []))
      .catch(() => {});
  }, [load]);

  const posts = useMemo(() => (data?.posts ?? []).filter((p) => unitFilter === '' || p.orgUnitId === unitFilter), [data, unitFilter]);
  const unplaced = useMemo(
    () => (data?.notOnEstablishment ?? []).filter((s) => unitFilter === '' || s.orgUnitId === unitFilter), [data, unitFilter]);

  function showUnit(id: number) {
    setUnitFilter(id);
    setTab('posts');
  }

  function openHolders(post: PostRow) {
    setHolders({ post, list: null });
    httpClient.get<PostHolder[]>(`/api/establishment/posts/${post.id}/staff`)
      .then((r) => setHolders({ post, list: r.data }))
      .catch((e) => { setHolders(null); setError(errorMessage(e, 'Could not load the staff in this post.')); });
  }

  async function confirmDelete() {
    if (!deleting) return;
    try {
      await httpClient.delete(`/api/establishment/posts/${deleting.id}`);
      setNotice(`Removed ${deleting.designation}, ${deleting.orgUnitName}.`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the post.'));
    } finally {
      setDeleting(null);
    }
  }

  const t = data?.totals;

  return (
    <Stack spacing={3}>
      <Stack direction="row" justifyContent="space-between" alignItems="flex-end" flexWrap="wrap" gap={2}>
        <Box>
          <Typography variant="h4" component="h1">Staff establishment</Typography>
          <Typography color="text.secondary">
            Approved posts for each rank in each unit. Vacancies raised against a post can only be published while posts are free.
          </Typography>
        </Box>
        {canWrite && <Button variant="contained" onClick={() => setEditing({ post: null })}>Add post</Button>}
      </Stack>

      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}

      {t && (
        <Grid container spacing={2}>
          <Grid size={{ xs: 6, md: 3 }}><Tile label="Approved posts" value={t.approved} /></Grid>
          <Grid size={{ xs: 6, md: 3 }}><Tile label="Filled" value={t.filled} hint={t.approved ? `${Math.round((t.filled / t.approved) * 100)}% of approved` : undefined} /></Grid>
          <Grid size={{ xs: 6, md: 3 }}><Tile label="Being recruited" value={t.inRecruitment} hint="Open vacancies" /></Grid>
          <Grid size={{ xs: 6, md: 3 }}><Tile label="Free" value={t.free} hint="Not yet advertised" /></Grid>
        </Grid>
      )}
      {t && t.postsOver > 0 && (
        <Alert severity="warning">
          {t.postsOver} {t.postsOver === 1 ? 'post has' : 'posts have'} more staff than approved. Get more posts approved or move staff before hiring again.
        </Alert>
      )}

      <Card>
        <Stack direction="row" justifyContent="space-between" alignItems="center" flexWrap="wrap" sx={{ px: 2, borderBottom: 1, borderColor: 'divider' }}>
          <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)}>
            <Tab value="units" label={`By unit${data ? ` (${data.units.length})` : ''}`} />
            <Tab value="posts" label={`Posts${data ? ` (${posts.length})` : ''}`} />
            <Tab value="unplaced" label={`Not on the establishment${data ? ` (${unplaced.length})` : ''}`} />
          </Tabs>
          {tab !== 'units' && (
            <TextField select size="small" label="Unit" value={unitFilter} onChange={(e) => setUnitFilter(e.target.value === '' ? '' : Number(e.target.value))} sx={{ minWidth: 220, my: 1 }}>
              <MenuItem value="">All units</MenuItem>
              {(data?.units ?? []).map((u) => <MenuItem key={u.orgUnitId} value={u.orgUnitId}>{u.orgUnitName}</MenuItem>)}
            </TextField>
          )}
        </Stack>

        {!data && !error && <Typography sx={{ p: 3 }} color="text.secondary">Loading…</Typography>}

        {data && tab === 'units' && (
          <TableContainer>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Unit</TableCell><TableCell align="right">Approved</TableCell><TableCell align="right">Filled</TableCell>
                  <TableCell align="right">Recruiting</TableCell><TableCell align="right">Free</TableCell><TableCell>Needs attention</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {data.units.map((u) => (
                  <TableRow key={u.orgUnitId} hover sx={{ cursor: 'pointer' }} onClick={() => showUnit(u.orgUnitId)}>
                    <TableCell><Link component="button" underline="hover" onClick={() => showUnit(u.orgUnitId)}>{u.orgUnitName}</Link></TableCell>
                    <TableCell align="right">{u.approved}</TableCell>
                    <TableCell align="right">{u.filled}</TableCell>
                    <TableCell align="right">{u.inRecruitment}</TableCell>
                    <TableCell align="right">{u.free}</TableCell>
                    <TableCell>
                      <Stack direction="row" spacing={1}>
                        {u.postsOver > 0 && <Chip size="small" color="error" label={`${u.postsOver} over`} />}
                        {u.notOnEstablishment > 0 && <Chip size="small" color="warning" variant="outlined" label={`${u.notOnEstablishment} not on establishment`} />}
                      </Stack>
                    </TableCell>
                  </TableRow>
                ))}
                {data.units.length === 0 && (
                  <TableRow><TableCell colSpan={6}>No approved posts yet.{canWrite ? ' Use "Add post" to set up the establishment.' : ''}</TableCell></TableRow>
                )}
              </TableBody>
            </Table>
          </TableContainer>
        )}

        {data && tab === 'posts' && (
          <TableContainer>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Unit</TableCell><TableCell>Rank</TableCell><TableCell>Grade</TableCell><TableCell>Category</TableCell>
                  <TableCell align="right">Approved</TableCell><TableCell align="right">Filled</TableCell>
                  <TableCell align="right">Recruiting</TableCell><TableCell>Status</TableCell><TableCell />
                </TableRow>
              </TableHead>
              <TableBody>
                {posts.map((p) => (
                  <TableRow key={p.id}>
                    <TableCell>{p.orgUnitName}</TableCell>
                    <TableCell>
                      {p.designation}
                      {p.notes && <Typography variant="caption" color="text.secondary" display="block">{p.notes}</Typography>}
                    </TableCell>
                    <TableCell>{p.gradeLevel ?? '—'}</TableCell>
                    <TableCell>{CATEGORY_LABEL[p.category]}</TableCell>
                    <TableCell align="right">{p.approved}</TableCell>
                    <TableCell align="right">{p.filled}</TableCell>
                    <TableCell align="right">{p.inRecruitment}</TableCell>
                    <TableCell><PostStatus row={p} /></TableCell>
                    <TableCell align="right">
                      <Stack direction="row" spacing={1} justifyContent="flex-end">
                        <Button size="small" onClick={() => openHolders(p)} disabled={p.filled === 0}>Staff</Button>
                        {canWrite && <Button size="small" onClick={() => setEditing({ post: p })}>Change</Button>}
                        {canWrite && <Button size="small" color="error" onClick={() => setDeleting(p)}>Remove</Button>}
                      </Stack>
                    </TableCell>
                  </TableRow>
                ))}
                {posts.length === 0 && <TableRow><TableCell colSpan={9}>No posts{unitFilter !== '' ? ' in this unit' : ''}.</TableCell></TableRow>}
              </TableBody>
            </Table>
          </TableContainer>
        )}

        {data && tab === 'unplaced' && (
          <>
            <Typography variant="body2" color="text.secondary" sx={{ px: 2, pt: 2 }}>
              Active staff whose designation matches none of their unit's approved posts. Add a post for the rank, or correct the designation on their record.
            </Typography>
            <TableContainer>
              <Table size="small">
                <TableHead>
                  <TableRow><TableCell>Name</TableCell><TableCell>Staff no.</TableCell><TableCell>Unit</TableCell><TableCell>Designation</TableCell></TableRow>
                </TableHead>
                <TableBody>
                  {unplaced.map((s) => (
                    <TableRow key={s.staffProfileId}>
                      <TableCell><Link component={RouterLink} to={`/staff/${s.staffProfileId}`}>{s.staffName}</Link></TableCell>
                      <TableCell>{s.staffNumber}</TableCell>
                      <TableCell>{s.orgUnitName}</TableCell>
                      <TableCell>{s.designation}</TableCell>
                    </TableRow>
                  ))}
                  {unplaced.length === 0 && <TableRow><TableCell colSpan={4}>Everyone is in an approved post.</TableCell></TableRow>}
                </TableBody>
              </Table>
            </TableContainer>
          </>
        )}
      </Card>

      <PostDialog
        open={!!editing}
        post={editing?.post ?? null}
        orgUnits={orgUnits}
        defaultUnitId={unitFilter === '' ? null : unitFilter}
        onClose={() => setEditing(null)}
        onSaved={(row) => {
          setEditing(null);
          setNotice(`Saved ${row.designation}, ${row.orgUnitName}: ${row.approved} approved.`);
          load();
        }}
      />

      <Dialog open={!!holders} onClose={() => setHolders(null)} fullWidth maxWidth="xs">
        <DialogTitle>{holders && `${holders.post.designation}, ${holders.post.orgUnitName}`}</DialogTitle>
        <DialogContent>
          {holders?.list == null ? <Typography color="text.secondary">Loading…</Typography> : (
            <List dense>
              {holders.list.map((h) => (
                <ListItem key={h.staffProfileId} disableGutters>
                  <ListItemText
                    primary={<Link component={RouterLink} to={`/staff/${h.staffProfileId}`}>{h.staffName}</Link>}
                    secondary={`${h.staffNumber} · ${h.employmentType.replace('_', ' ').toLowerCase()}`}
                  />
                </ListItem>
              ))}
            </List>
          )}
        </DialogContent>
        <DialogActions><Button onClick={() => setHolders(null)}>Close</Button></DialogActions>
      </Dialog>

      <Dialog open={!!deleting} onClose={() => setDeleting(null)}>
        <DialogTitle>Remove this post?</DialogTitle>
        <DialogContent>
          <Typography>
            {deleting && `${deleting.designation}, ${deleting.orgUnitName} (${deleting.approved} approved) will be removed from the establishment.`}
            {deleting && deleting.filled > 0 && ` Its ${deleting.filled} staff will then show as not on the establishment.`}
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDeleting(null)}>Cancel</Button>
          <Button color="error" variant="contained" onClick={confirmDelete}>Remove</Button>
        </DialogActions>
      </Dialog>
    </Stack>
  );
}
