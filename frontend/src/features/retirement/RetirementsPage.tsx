import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, CardContent, Chip, Link, MenuItem, Stack, Table, TableBody, TableCell, TableHead, TableRow,
  TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import ElderlyIcon from '@mui/icons-material/ElderlyOutlined';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  CATEGORY, EXIT_STATUS, HORIZONS, downloadRetirementsCsv, errorMessage, rowCountdown, type RetirementRow,
  type RetirementsAhead, type StaffCategory,
} from './types';

interface UnitOption { id: number; name: string }

/** HR: staff retiring in the next 3 to 24 months, past-due staff still serving, and opening the retirement case. */
export function RetirementsPage() {
  const confirm = useConfirm();
  const [months, setMonths] = useState<number>(12);
  const [orgUnitId, setOrgUnitId] = useState<number | ''>('');
  const [category, setCategory] = useState<StaffCategory | ''>('');
  const [data, setData] = useState<RetirementsAhead | null>(null);
  const [units, setUnits] = useState<UnitOption[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState<number | null>(null);

  const load = useCallback(() => {
    const params: Record<string, string | number> = { months };
    if (orgUnitId !== '') params.orgUnitId = orgUnitId;
    if (category !== '') params.category = category;
    httpClient.get<RetirementsAhead>('/api/retirement/ahead', { params })
      .then((r) => { setData(r.data); setError(null); })
      .catch((e) => setError(errorMessage(e, 'Could not load the retirements.')));
  }, [months, orgUnitId, category]);

  useEffect(load, [load]);

  useEffect(() => {
    httpClient.get<UnitOption[]>('/api/org/units')
      .then((r) => setUnits(Array.isArray(r.data) ? r.data.map((u) => ({ id: u.id, name: u.name })) : []))
      .catch(() => setUnits([]));
  }, []);

  // Fall back to the units seen in the list when the full unit list cannot be read.
  const unitOptions = useMemo(() => {
    if (units && units.length > 0) return [...units].sort((a, b) => a.name.localeCompare(b.name));
    const seen = new Map<number, string>();
    data?.rows.forEach((r) => { if (r.orgUnitId != null && r.orgUnitName) seen.set(r.orgUnitId, r.orgUnitName); });
    return [...seen].map(([id, name]) => ({ id, name })).sort((a, b) => a.name.localeCompare(b.name));
  }, [units, data]);

  async function startCase(row: RetirementRow) {
    const ok = await confirm({
      title: `Start the retirement case for ${row.staffName}?`,
      message: `This opens an approved retirement exit in Offboarding with last working day ${row.pastDue ? 'today' : row.retirementDate}, `
        + 'starts their exit clearance and tells them.',
      confirmText: 'Start retirement case',
    });
    if (!ok) return;
    setBusy(row.staffProfileId);
    httpClient.post(`/api/retirement/staff/${row.staffProfileId}/start-case`, {})
      .then(() => { setNotice(`Retirement case started for ${row.staffName}. Clearance is under Offboarding.`); load(); })
      .catch((e) => setError(errorMessage(e, 'Could not start the retirement case.')))
      .finally(() => setBusy(null));
  }

  function exportCsv() {
    downloadRetirementsCsv(months, orgUnitId, category).catch((e) => setError(errorMessage(e, 'Could not download the list.')));
  }

  return (
    <Box>
      <PageHeader title="Retirements ahead" subtitle="Statutory retirements coming up, and staff past their date who are still serving"
                  actions={<Button startIcon={<DownloadIcon />} variant="outlined" onClick={exportCsv}>Export CSV</Button>} />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {data && data.pastDue > 0 && (
        <Alert severity="error" sx={{ mb: 2 }}>
          {data.pastDue} staff member{data.pastDue === 1 ? ' is' : 's are'} past the statutory retirement date and still
          recorded as serving.
        </Alert>
      )}
      {data && data.missingDates > 0 && (
        <Alert severity="warning" sx={{ mb: 2 }}>
          {data.missingDates} staff member{data.missingDates === 1 ? ' has' : 's have'} no date of birth or first appointment
          recorded, so their retirement date cannot be worked out.
        </Alert>
      )}
      <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} sx={{ mb: 2 }} alignItems={{ md: 'center' }}>
        <ToggleButtonGroup size="small" exclusive value={months} onChange={(_, v: number | null) => v && setMonths(v)} aria-label="Horizon">
          {HORIZONS.map((h) => <ToggleButton key={h} value={h}>Next {h} months</ToggleButton>)}
        </ToggleButtonGroup>
        <TextField select size="small" label="Unit" value={orgUnitId} sx={{ minWidth: 220 }}
                   onChange={(e) => setOrgUnitId(e.target.value === '' ? '' : Number(e.target.value))}>
          <MenuItem value="">All units</MenuItem>
          {unitOptions.map((u) => <MenuItem key={u.id} value={u.id}>{u.name}</MenuItem>)}
        </TextField>
        <TextField select size="small" label="Category" value={category} sx={{ minWidth: 180 }}
                   onChange={(e) => setCategory(e.target.value as StaffCategory | '')}>
          <MenuItem value="">All staff</MenuItem>
          {(Object.keys(CATEGORY) as StaffCategory[]).map((c) => <MenuItem key={c} value={c}>{CATEGORY[c]}</MenuItem>)}
        </TextField>
      </Stack>
      {data === null && !error && <LoadingState />}
      {data && data.rows.length === 0 && (
        <EmptyState icon={<ElderlyIcon />} title="No retirements" description={`Nobody retires in the next ${data.months} months with these filters.`} />
      )}
      {data && data.rows.length > 0 && (
        <Card>
          <CardContent sx={{ pb: 0 }}>
            <Typography variant="body2" color="text.secondary">
              {data.rows.length} staff member{data.rows.length === 1 ? '' : 's'}. Staff and their heads are told 12, 6 and 3
              months before.
            </Typography>
          </CardContent>
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Staff</TableCell>
                  <TableCell>Unit</TableCell>
                  <TableCell>Retires on</TableCell>
                  <TableCell>Rule</TableCell>
                  <TableCell>Time left</TableCell>
                  <TableCell>Checklist</TableCell>
                  <TableCell>Exit case</TableCell>
                  <TableCell align="right" />
                </TableRow>
              </TableHead>
              <TableBody>
                {data.rows.map((r) => (
                  <TableRow key={r.staffProfileId} hover sx={r.pastDue ? { bgcolor: 'rgba(211, 47, 47, 0.06)' } : undefined}>
                    <TableCell>
                      <Link component={RouterLink} to={`/staff/${r.staffProfileId}`} sx={{ fontWeight: 700 }}>{r.staffName}</Link>
                      <Typography variant="caption" display="block" color="text.secondary">
                        {r.staffNumber}{r.designation ? ` · ${r.designation}` : ''}{r.category ? ` · ${CATEGORY[r.category]}` : ''}
                      </Typography>
                    </TableCell>
                    <TableCell>{r.orgUnitName ?? '—'}</TableCell>
                    <TableCell>{r.retirementDate}</TableCell>
                    <TableCell>{r.basisLabel}</TableCell>
                    <TableCell>
                      {r.pastDue
                        ? <Chip size="small" color="error" label={`Past due · ${rowCountdown(r)}`} />
                        : <Chip size="small" color={r.totalMonthsLeft < 3 ? 'warning' : 'default'} label={rowCountdown(r)} />}
                    </TableCell>
                    <TableCell>{r.checklistDone} / {r.checklistTotal}</TableCell>
                    <TableCell>{r.exitStatus ? EXIT_STATUS[r.exitStatus] ?? r.exitStatus : 'Not started'}</TableCell>
                    <TableCell align="right">
                      {r.canStartCase && (
                        <Button size="small" variant="contained" disabled={busy === r.staffProfileId} onClick={() => startCase(r)}>
                          Start retirement case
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
    </Box>
  );
}
