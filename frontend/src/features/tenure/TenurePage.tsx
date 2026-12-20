import { usePageTitle } from '../../app/BrandingContext';
import { useCallback, useEffect, useState } from 'react';
import { Link as RouterLink } from 'react-router-dom';
import {
  Alert, Box, Button, Card, Chip, Link, MenuItem, Paper, Stack, Tab, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, Tabs, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import { DecisionDialog } from './DecisionDialog';
import { errorMessage, relative, type DecisionKind, type TenureOverview, type TenureRow } from './types';

type TabKey = 'probation' | 'contracts' | 'retirements';

const INTRO: Record<TabKey, string> = {
  probation: 'Staff whose probation ends soon or has ended without a decision. Confirm the appointment or extend probation.',
  contracts: 'Contract and adjunct staff whose contracts end soon. Renew the contract, or start an exit for those leaving.',
  retirements: 'Staff due to retire: at 65 (70 for professors) or after 35 years of service, whichever comes first. '
    + 'Start the exit early so pension and clearance are ready on the day.',
};

/** HR forecast of probation ends, contract ends and retirements. */
export function TenurePage() {
  usePageTitle('Probation & retirement');
  const { hasPermission } = useAuth();
  const canDecide = hasPermission('STAFF_WRITE');
  const canExit = hasPermission('SEPARATION_MANAGE');
  const [months, setMonths] = useState(12);
  const [tab, setTab] = useState<TabKey>('probation');
  const [data, setData] = useState<TenureOverview | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [decision, setDecision] = useState<{ kind: DecisionKind; row: TenureRow } | null>(null);

  const load = useCallback(() => {
    setData(null);
    httpClient.get<TenureOverview>('/api/tenure/overview', { params: { months } })
      .then((r) => setData(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the forecast.')));
  }, [months]);

  useEffect(() => { load(); }, [load]);

  const rows = data ? data[tab] : null;

  return (
    <Stack spacing={3}>
      <Stack direction="row" justifyContent="space-between" alignItems="flex-end" flexWrap="wrap" gap={2}>
        <Box>
          <Typography variant="h4" component="h1">Probation & retirement</Typography>
          <Typography color="text.secondary">What falls due, soonest first. Overdue items stay at the top until decided.</Typography>
        </Box>
        <TextField select size="small" label="Looking ahead" value={months} onChange={(e) => setMonths(Number(e.target.value))} sx={{ minWidth: 160 }}>
          {[3, 6, 12, 24, 60].map((m) => <MenuItem key={m} value={m}>{m < 12 ? `${m} months` : `${m / 12} year${m === 12 ? '' : 's'}`}</MenuItem>)}
        </TextField>
      </Stack>
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}
      <Card>
        <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ px: 2, borderBottom: 1, borderColor: 'divider' }}>
          <Tab value="probation" label={`Probation${data ? ` (${data.probation.length})` : ''}`} />
          <Tab value="contracts" label={`Contracts${data ? ` (${data.contracts.length})` : ''}`} />
          <Tab value="retirements" label={`Retirements${data ? ` (${data.retirements.length})` : ''}`} />
        </Tabs>
        <Typography variant="body2" color="text.secondary" sx={{ px: 2, pt: 2 }}>{INTRO[tab]}</Typography>
        <TableContainer component={Paper} elevation={0}>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Staff</TableCell>
                <TableCell>Unit</TableCell>
                <TableCell>{tab === 'retirements' ? 'Retires on' : 'Ends on'}</TableCell>
                <TableCell>{tab === 'retirements' ? 'Rule' : 'Basis'}</TableCell>
                <TableCell />
              </TableRow>
            </TableHead>
            <TableBody>
              {rows?.map((r) => (
                <TableRow key={r.staffProfileId} hover>
                  <TableCell>
                    <Link component={RouterLink} to={`/staff/${r.staffProfileId}`}>{r.staffName}</Link>
                    <Typography variant="caption" display="block" color="text.secondary">
                      {r.staffNumber}{r.designation ? ` · ${r.designation}` : ''}
                    </Typography>
                  </TableCell>
                  <TableCell>{r.orgUnitName ?? '—'}</TableCell>
                  <TableCell>
                    {r.dueDate}
                    <Typography variant="caption" display="block" color={r.overdue ? 'error' : 'text.secondary'}>
                      {r.overdue ? `Overdue, ${relative(r.daysLeft)}` : relative(r.daysLeft)}
                    </Typography>
                  </TableCell>
                  <TableCell>
                    {r.basis}
                    {r.exitCaseOpen && <Chip size="small" color="success" label="Exit in progress" sx={{ ml: 1 }} />}
                  </TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    {tab === 'probation' && canDecide && (
                      <>
                        <Button size="small" variant="contained" onClick={() => setDecision({ kind: 'confirm', row: r })}>Confirm</Button>
                        <Button size="small" onClick={() => setDecision({ kind: 'extend-probation', row: r })} sx={{ ml: 1 }}>Extend</Button>
                      </>
                    )}
                    {tab === 'contracts' && canDecide && (
                      <Button size="small" variant="contained" onClick={() => setDecision({ kind: 'renew-contract', row: r })}>Renew</Button>
                    )}
                    {tab !== 'probation' && canExit && !r.exitCaseOpen && (
                      <Button size="small" component={RouterLink} to="/offboarding" sx={{ ml: 1 }}>Start exit</Button>
                    )}
                  </TableCell>
                </TableRow>
              ))}
              {rows?.length === 0 && (
                <TableRow><TableCell colSpan={5}>Nothing falls due in this period.</TableCell></TableRow>
              )}
              {rows === null && !error && <TableRow><TableCell colSpan={5}>Loading…</TableCell></TableRow>}
            </TableBody>
          </Table>
        </TableContainer>
      </Card>
      {decision && (
        <DecisionDialog
          kind={decision.kind}
          staffProfileId={decision.row.staffProfileId}
          staffName={decision.row.staffName}
          initialDate={decision.kind === 'confirm' && decision.row.overdue ? decision.row.dueDate : undefined}
          onClose={() => setDecision(null)}
          onDone={() => {
            setNotice(`Saved for ${decision.row.staffName}.`);
            setDecision(null);
            load();
          }}
        />
      )}
    </Stack>
  );
}
