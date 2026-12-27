import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField, Typography } from '@mui/material';
import DownloadIcon from '@mui/icons-material/Download';
import { httpClient } from '../../app/httpClient';
import { LoadingState } from '../../components/PageStates';
import { VEHICLE_TYPE, downloadReportCsv, errorMessage, naira, type Report } from './types';

/** Trips per unit and month, distance and fuel per vehicle, and idle vehicles, each exportable as CSV. */
export function TransportReports() {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [report, setReport] = useState<Report | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback((f?: string, t?: string) => {
    setError(null);
    httpClient.get<Report>('/api/transport/manage/reports', { params: f && t ? { from: f, to: t } : undefined })
      .then((r) => { setReport(r.data); setFrom(r.data.from); setTo(r.data.to); })
      .catch((e) => setError(errorMessage(e, 'Could not load the reports.')));
  }, []);
  useEffect(() => load(), [load]);

  async function csv(kind: 'vehicles' | 'units' | 'idle') {
    try {
      await downloadReportCsv(kind, from, to);
    } catch (e) {
      setError(errorMessage(e, 'Could not export the report.'));
    }
  }

  const exportButton = (kind: 'vehicles' | 'units' | 'idle') => (
    <Button size="small" startIcon={<DownloadIcon />} onClick={() => csv(kind)}>Export CSV</Button>
  );

  return (
    <Stack spacing={2}>
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems="center">
        <TextField label="From" type="date" value={from} onChange={(e) => setFrom(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <TextField label="To" type="date" value={to} onChange={(e) => setTo(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
        <Button variant="contained" onClick={() => load(from, to)} disabled={!from || !to}>Show</Button>
      </Stack>
      {error && <Alert severity="error">{error}</Alert>}
      {!report && !error && <LoadingState />}
      {report && (
        <>
          <Card>
            <CardContent>
              <Stack direction="row" justifyContent="space-between" alignItems="center">
                <Typography variant="h6">Distance and fuel per vehicle</Typography>
                {exportButton('vehicles')}
              </Stack>
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Vehicle</TableCell>
                      <TableCell align="right">Trips</TableCell>
                      <TableCell align="right">Distance</TableCell>
                      <TableCell align="right">Fuel</TableCell>
                      <TableCell align="right">Fuel cost</TableCell>
                      <TableCell align="right">Km per litre</TableCell>
                      <TableCell align="right">Fuel cost per km</TableCell>
                      <TableCell align="right">Maintenance</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {report.vehicles.map((v) => (
                      <TableRow key={v.vehicleId}>
                        <TableCell>{v.label}</TableCell>
                        <TableCell align="right">{v.trips}</TableCell>
                        <TableCell align="right">{v.distanceKm.toLocaleString()} km</TableCell>
                        <TableCell align="right">{v.litres} l</TableCell>
                        <TableCell align="right">{naira(v.fuelCost)}</TableCell>
                        <TableCell align="right">{v.kmPerLitre ?? '—'}</TableCell>
                        <TableCell align="right">{v.costPerKm != null ? naira(v.costPerKm) : '—'}</TableCell>
                        <TableCell align="right">{naira(v.maintenanceCost)}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            </CardContent>
          </Card>
          <Card>
            <CardContent>
              <Stack direction="row" justifyContent="space-between" alignItems="center">
                <Typography variant="h6">Trips per unit and month</Typography>
                {exportButton('units')}
              </Stack>
              {report.units.length === 0 ? <Typography color="text.secondary">No trips in this period.</Typography> : (
                <Table size="small">
                  <TableHead>
                    <TableRow><TableCell>Month</TableCell><TableCell>Unit</TableCell><TableCell align="right">Trips</TableCell></TableRow>
                  </TableHead>
                  <TableBody>
                    {report.units.map((u) => (
                      <TableRow key={u.month + u.unitName}><TableCell>{u.month}</TableCell><TableCell>{u.unitName}</TableCell><TableCell align="right">{u.trips}</TableCell></TableRow>
                    ))}
                  </TableBody>
                </Table>
              )}
            </CardContent>
          </Card>
          <Card>
            <CardContent>
              <Stack direction="row" justifyContent="space-between" alignItems="center">
                <Typography variant="h6">Idle vehicles</Typography>
                {exportButton('idle')}
              </Stack>
              {report.idle.length === 0 ? <Typography color="text.secondary">Every vehicle in service made at least one trip.</Typography> : (
                <Typography>{report.idle.map((v) => `${v.plateNumber} (${VEHICLE_TYPE[v.type]})`).join(', ')}</Typography>
              )}
            </CardContent>
          </Card>
        </>
      )}
    </Stack>
  );
}
