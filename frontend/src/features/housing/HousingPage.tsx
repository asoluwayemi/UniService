import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Grid, IconButton, InputAdornment, MenuItem, Paper, Stack, Tab, Table,
  TableBody, TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import EditIcon from '@mui/icons-material/EditOutlined';
import HomeWorkIcon from '@mui/icons-material/HomeWorkOutlined';
import SearchIcon from '@mui/icons-material/Search';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { AllocateDialog, MaintenanceDialog, RemoveDialog, UnitDialog, VacateDialog } from './HousingDialogs';
import {
  CATEGORY, MAINTENANCE_STATUS, UNIT_STATUS, UNIT_TYPE, URGENCY, errorMessage, formatDate, formatMoney, gradeRange, openPhoto,
  type Allocation, type Maintenance, type MaintenanceStatus, type Summary, type Unit, type UnitStatus, type WaitingEntry,
  type WaitingList,
} from './types';

type TabKey = 'units' | 'waiting' | 'allocations' | 'maintenance';

/** Housing officer: the register of quarters, the waiting list, allocations and repairs. */
export function HousingPage() {
  const confirm = useConfirm();
  const [tab, setTab] = useState<TabKey>('units');
  const [units, setUnits] = useState<Unit[] | null>(null);
  const [waiting, setWaiting] = useState<WaitingList>({ pointsRule: '', entries: [] });
  const [allocations, setAllocations] = useState<Allocation[]>([]);
  const [maintenance, setMaintenance] = useState<Maintenance[]>([]);
  const [summary, setSummary] = useState<Summary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState<UnitStatus | ''>('');
  const [repairFilter, setRepairFilter] = useState<MaintenanceStatus | 'OPEN' | ''>('OPEN');
  const [editing, setEditing] = useState<Unit | null | undefined>(undefined);
  const [allocating, setAllocating] = useState<Unit | null>(null);
  const [vacating, setVacating] = useState<Allocation | null>(null);
  const [updating, setUpdating] = useState<Maintenance | null>(null);
  const [removing, setRemoving] = useState<WaitingEntry | null>(null);

  const load = useCallback(() => {
    const fail = (e: unknown) => setError(errorMessage(e, 'Could not load housing.'));
    httpClient.get<Unit[]>('/api/housing/units').then((r) => setUnits(r.data)).catch(fail);
    httpClient.get<WaitingList>('/api/housing/waiting-list').then((r) => setWaiting(r.data)).catch(fail);
    httpClient.get<Allocation[]>('/api/housing/allocations').then((r) => setAllocations(r.data)).catch(fail);
    httpClient.get<Maintenance[]>('/api/housing/maintenance').then((r) => setMaintenance(r.data)).catch(fail);
    httpClient.get<Summary>('/api/housing/summary').then((r) => setSummary(r.data)).catch(() => undefined);
  }, []);

  useEffect(() => { load(); }, [load]);

  function saved(message: string) {
    setEditing(undefined);
    setAllocating(null);
    setVacating(null);
    setUpdating(null);
    setRemoving(null);
    setError(null);
    setNotice(message);
    load();
  }

  async function remove(u: Unit) {
    const ok = await confirm({
      title: `Delete ${u.address}?`,
      message: 'Only do this for a unit added by mistake. It is removed from the register for good.',
      confirmText: 'Delete unit',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.delete(`/api/housing/units/${u.id}`);
      saved(`${u.address} deleted.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the unit.'));
    }
  }

  const shownUnits = useMemo(() => {
    const q = search.trim().toLowerCase();
    return (units ?? []).filter((u) => (!status || u.status === status)
      && (!q || [u.address, u.occupant?.staffName, u.occupant?.staffNumber].some((v) => v?.toLowerCase().includes(q))));
  }, [units, search, status]);

  const shownRepairs = maintenance.filter((m) =>
    repairFilter === '' || (repairFilter === 'OPEN' ? m.status !== 'DONE' : m.status === repairFilter));
  const current = allocations.filter((a) => !a.vacatedOn);
  const past = allocations.filter((a) => a.vacatedOn);
  const openRepairs = maintenance.filter((m) => m.status !== 'DONE').length;

  return (
    <Box>
      <PageHeader
        title="Housing"
        subtitle="University quarters, the waiting list, allocations and repairs"
        actions={<Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing(null)}>Add unit</Button>}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}

      {summary && summary.totalUnits > 0 && (
        <Grid container spacing={2} sx={{ mb: 2 }}>
          {[
            ['Occupancy', `${summary.occupancyPercent}%`, `${summary.allocated} of ${summary.totalUnits - summary.condemned} usable units`],
            ['Vacant', String(summary.vacant), `${summary.underRepair} under repair · ${summary.condemned} condemned`],
            ['Waiting list', String(summary.waiting), 'staff waiting for quarters'],
            ['Monthly rent roll', formatMoney(summary.monthlyRentRoll), `${summary.openMaintenance} open repair${summary.openMaintenance === 1 ? '' : 's'}`],
          ].map(([label, value, detail]) => (
            <Grid key={label} size={{ xs: 12, sm: 6, md: 3 }}>
              <Card>
                <CardContent>
                  <Typography variant="overline" color="text.secondary">{label}</Typography>
                  <Typography variant="h5" component="p">{value}</Typography>
                  <Typography variant="caption" color="text.secondary">{detail}</Typography>
                </CardContent>
              </Card>
            </Grid>
          ))}
        </Grid>
      )}

      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab value="units" label="Units" />
        <Tab value="waiting" label={`Waiting list (${waiting.entries.length})`} />
        <Tab value="allocations" label="Allocations" />
        <Tab value="maintenance" label={`Maintenance (${openRepairs})`} />
      </Tabs>

      {tab === 'units' && (
        <>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }}>
            <TextField size="small" placeholder="Search estate, block, unit, occupant…" value={search} sx={{ flex: 1 }}
              onChange={(e) => setSearch(e.target.value)}
              slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }} />
            <TextField select size="small" label="Status" value={status} sx={{ minWidth: 160 }}
              onChange={(e) => setStatus(e.target.value as UnitStatus | '')}>
              <MenuItem value="">All</MenuItem>
              {(Object.keys(UNIT_STATUS) as UnitStatus[]).map((s) => <MenuItem key={s} value={s}>{UNIT_STATUS[s].label}</MenuItem>)}
            </TextField>
          </Stack>
          {units === null && !error && <LoadingState />}
          {units?.length === 0 && (
            <EmptyState icon={<HomeWorkIcon />} title="No quarters recorded yet"
              description="Add the university's flats, duplexes and boys' quarters so you can allocate them to staff." />
          )}
          {units && units.length > 0 && (
            <TableContainer component={Paper}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Unit</TableCell><TableCell>Type</TableCell><TableCell>Eligible</TableCell>
                    <TableCell align="right">Rent / month</TableCell><TableCell>Status</TableCell><TableCell>Occupant</TableCell>
                    <TableCell align="right" />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {shownUnits.map((u) => (
                    <TableRow key={u.id} hover>
                      <TableCell>{u.address}</TableCell>
                      <TableCell>{UNIT_TYPE[u.unitType]}</TableCell>
                      <TableCell>{gradeRange(u.minGrade, u.maxGrade)}</TableCell>
                      <TableCell align="right">{formatMoney(u.monthlyRent)}</TableCell>
                      <TableCell><Chip size="small" label={UNIT_STATUS[u.status].label} color={UNIT_STATUS[u.status].color} /></TableCell>
                      <TableCell>
                        {u.occupant ? (
                          <>
                            {u.occupant.staffName} ({u.occupant.staffNumber})
                            <Typography variant="caption" display="block" color="text.secondary">Since {formatDate(u.occupant.occupiedOn)}</Typography>
                          </>
                        ) : '—'}
                      </TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        {u.status === 'VACANT' && <Button size="small" onClick={() => setAllocating(u)}>Allocate</Button>}
                        {u.occupant && (
                          <Button size="small" onClick={() => setVacating(current.find((a) => a.id === u.occupant!.allocationId) ?? null)}>
                            Vacate
                          </Button>
                        )}
                        <Tooltip title="Edit">
                          <IconButton size="small" aria-label={`Edit ${u.address}`} onClick={() => setEditing(u)}><EditIcon fontSize="small" /></IconButton>
                        </Tooltip>
                        {u.status !== 'ALLOCATED' && (
                          <Tooltip title="Delete">
                            <IconButton size="small" aria-label={`Delete ${u.address}`} onClick={() => remove(u)}><DeleteIcon fontSize="small" /></IconButton>
                          </Tooltip>
                        )}
                      </TableCell>
                    </TableRow>
                  ))}
                  {shownUnits.length === 0 && <TableRow><TableCell colSpan={7}>No units match these filters.</TableCell></TableRow>}
                </TableBody>
              </Table>
            </TableContainer>
          )}
        </>
      )}

      {tab === 'waiting' && (
        <>
          {waiting.pointsRule && <Alert severity="info" sx={{ mb: 2 }}>{waiting.pointsRule}</Alert>}
          {waiting.entries.length === 0 ? (
            <EmptyState bare title="No one is on the waiting list." />
          ) : (
            <TableContainer component={Paper}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>#</TableCell><TableCell>Applicant</TableCell><TableCell>Wants</TableCell>
                    <TableCell align="right">Grade</TableCell><TableCell align="right">Service</TableCell>
                    <TableCell align="right">Waiting</TableCell><TableCell align="right">Points</TableCell><TableCell align="right" />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {waiting.entries.map((w) => (
                    <TableRow key={w.applicationId}>
                      <TableCell>{w.position}</TableCell>
                      <TableCell>
                        {w.staffName} ({w.staffNumber})
                        <Typography variant="caption" display="block" color="text.secondary">
                          Applied {formatDate(w.appliedOn)}{w.reason ? ` · ${w.reason}` : ''}
                        </Typography>
                      </TableCell>
                      <TableCell>
                        {w.preferredType ? UNIT_TYPE[w.preferredType] : 'Any type'}{w.preferredEstate ? ` · ${w.preferredEstate}` : ''}
                      </TableCell>
                      <TableCell align="right">GL {w.gradeLevel ?? '—'} = {w.gradePoints}</TableCell>
                      <TableCell align="right">{w.yearsOfService} yrs = {w.servicePoints}</TableCell>
                      <TableCell align="right">{w.monthsOnList} mo = {w.waitingPoints}</TableCell>
                      <TableCell align="right"><strong>{w.points}</strong></TableCell>
                      <TableCell align="right"><Button size="small" color="error" onClick={() => setRemoving(w)}>Remove</Button></TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}
        </>
      )}

      {tab === 'allocations' && (
        <>
          <Typography variant="h6" component="h2" gutterBottom>Current occupants ({current.length})</Typography>
          {current.length === 0 ? <EmptyState bare title="No unit is occupied." /> : (
            <TableContainer component={Paper} sx={{ mb: 3 }}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Occupant</TableCell><TableCell>Unit</TableCell><TableCell>Since</TableCell>
                    <TableCell align="right">Rent</TableCell><TableCell>Inventory at handover</TableCell><TableCell align="right" />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {current.map((a) => (
                    <TableRow key={a.id}>
                      <TableCell>{a.staffName} ({a.staffNumber})</TableCell>
                      <TableCell>{a.address}</TableCell>
                      <TableCell>{formatDate(a.occupiedOn)}</TableCell>
                      <TableCell align="right">{formatMoney(a.monthlyRent)}</TableCell>
                      <TableCell>{a.inventoryNote ?? '—'}</TableCell>
                      <TableCell align="right"><Button size="small" onClick={() => setVacating(a)}>Vacate</Button></TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}
          {past.length > 0 && (
            <>
              <Typography variant="h6" component="h2" gutterBottom>Past occupants</Typography>
              <TableContainer component={Paper}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Occupant</TableCell><TableCell>Unit</TableCell><TableCell>From</TableCell><TableCell>To</TableCell>
                      <TableCell>Condition on exit</TableCell><TableCell align="right">Damages</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {past.map((a) => (
                      <TableRow key={a.id}>
                        <TableCell>{a.staffName} ({a.staffNumber})</TableCell>
                        <TableCell>{a.address}</TableCell>
                        <TableCell>{formatDate(a.occupiedOn)}</TableCell>
                        <TableCell>{formatDate(a.vacatedOn)}</TableCell>
                        <TableCell>{a.vacateCondition}</TableCell>
                        <TableCell align="right">{a.damagesCharge ? formatMoney(a.damagesCharge) : '—'}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
            </>
          )}
        </>
      )}

      {tab === 'maintenance' && (
        <>
          <TextField select size="small" label="Show" value={repairFilter} sx={{ minWidth: 200, mb: 2 }}
            onChange={(e) => setRepairFilter(e.target.value as MaintenanceStatus | 'OPEN' | '')}>
            <MenuItem value="OPEN">Open (not done)</MenuItem>
            <MenuItem value="REPORTED">Reported</MenuItem>
            <MenuItem value="SCHEDULED">Scheduled</MenuItem>
            <MenuItem value="DONE">Done</MenuItem>
            <MenuItem value="">All</MenuItem>
          </TextField>
          {shownRepairs.length === 0 ? <EmptyState bare title="No repairs to show." /> : (
            <TableContainer component={Paper}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Reported</TableCell><TableCell>Unit / occupant</TableCell><TableCell>Problem</TableCell>
                    <TableCell>Urgency</TableCell><TableCell>Status</TableCell><TableCell align="right" />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {shownRepairs.map((m) => (
                    <TableRow key={m.id}>
                      <TableCell>{formatDate(m.reportedAt)}</TableCell>
                      <TableCell>
                        {m.address}
                        <Typography variant="caption" display="block" color="text.secondary">{m.staffName} ({m.staffNumber})</Typography>
                      </TableCell>
                      <TableCell>
                        {CATEGORY[m.category]}: {m.description}
                        {m.hasPhoto && <Button size="small" onClick={() => openPhoto(`/api/housing/maintenance/${m.id}/photo`)}>Photo</Button>}
                      </TableCell>
                      <TableCell><Chip size="small" label={URGENCY[m.urgency].label} color={URGENCY[m.urgency].color} /></TableCell>
                      <TableCell>
                        <Chip size="small" label={MAINTENANCE_STATUS[m.status].label} color={MAINTENANCE_STATUS[m.status].color} />
                        {m.scheduledFor && m.status === 'SCHEDULED' && (
                          <Typography variant="caption" display="block">for {formatDate(m.scheduledFor)}</Typography>
                        )}
                      </TableCell>
                      <TableCell align="right">
                        {m.status !== 'DONE' && <Button size="small" onClick={() => setUpdating(m)}>Update</Button>}
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </TableContainer>
          )}
        </>
      )}

      <UnitDialog open={editing !== undefined} unit={editing ?? null} onClose={() => setEditing(undefined)} onSaved={saved} />
      {allocating && (
        <AllocateDialog key={allocating.id} unit={allocating} waiting={waiting.entries} onClose={() => setAllocating(null)} onSaved={saved} />
      )}
      <VacateDialog allocation={vacating} onClose={() => setVacating(null)} onSaved={saved} />
      <MaintenanceDialog request={updating} onClose={() => setUpdating(null)} onSaved={saved} />
      <RemoveDialog entry={removing} onClose={() => setRemoving(null)} onSaved={saved} />
    </Box>
  );
}
