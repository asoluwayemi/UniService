import { useCallback, useEffect, useState } from 'react';
import { Alert, Box, Button, Card, CardContent, Chip, Grid, List, ListItem, ListItemText, Stack, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { DecisionDialog } from './DecisionDialog';
import type { DecisionKind, TenureSummary } from './types';

interface Props {
  /** HR view of a staff member; omit for the signed-in staff member's own record. */
  staffProfileId?: number;
  staffName?: string;
  /** Show confirm / extend / renew actions (HR with STAFF_WRITE). */
  canDecide?: boolean;
}

function Fact({ label, value, note }: { label: string; value: string | null; note?: string | null }) {
  return (
    <Box>
      <Typography variant="caption" color="text.secondary">{label}</Typography>
      <Typography sx={{ fontWeight: 700 }}>{value ?? '—'}</Typography>
      {note && <Typography variant="caption" color="text.secondary">{note}</Typography>}
    </Box>
  );
}

/** Probation, confirmation, contract and retirement dates, with HR's decisions on them. */
export function TenureCard({ staffProfileId, staffName = '', canDecide = false }: Props) {
  const [summary, setSummary] = useState<TenureSummary | null>(null);
  const [failed, setFailed] = useState(false);
  const [dialog, setDialog] = useState<DecisionKind | null>(null);

  const url = staffProfileId ? `/api/tenure/staff/${staffProfileId}` : '/api/tenure/mine';
  const load = useCallback(() => {
    httpClient.get<TenureSummary>(url)
      .then((r) => {
        if (!Array.isArray(r.data?.events)) { setFailed(true); return; }
        setSummary(r.data);
        setFailed(false);
      })
      .catch(() => setFailed(true));
  }, [url]);

  useEffect(() => { load(); }, [load]);

  if (failed) return null;
  if (!summary) return null;

  const isContract = summary.employmentType === 'CONTRACT' || summary.employmentType === 'ADJUNCT';
  const confirmation = summary.confirmedOn
    ? `Confirmed ${summary.confirmedOn}`
    : summary.probationEndDate ? 'On probation' : 'Not recorded';
  const history = summary.events.filter((e) => !e.eventType.endsWith('_NOTICE'));

  return (
    <Card>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 2 }} flexWrap="wrap" gap={1}>
          <Box>
            <Typography variant="h6" sx={{ fontWeight: 800 }}>Appointment & retirement</Typography>
            <Typography variant="body2" color="text.secondary">
              {staffProfileId ? 'Probation, contract and retirement dates for this staff member.' : 'Your probation, contract and retirement dates.'}
            </Typography>
          </Box>
          {canDecide && staffProfileId && (
            <Stack direction="row" spacing={1}>
              {!summary.confirmedOn && !isContract && (
                <>
                  <Button size="small" variant="contained" onClick={() => setDialog('confirm')}>Confirm appointment</Button>
                  {summary.probationEndDate
                    ? <Button size="small" variant="outlined" onClick={() => setDialog('extend-probation')}>Extend probation</Button>
                    : <Button size="small" variant="outlined" onClick={() => setDialog('probation')}>Set probation end</Button>}
                </>
              )}
              {(isContract || summary.contractEndDate) && (
                <Button size="small" variant="outlined" onClick={() => setDialog('renew-contract')}>Renew contract</Button>
              )}
            </Stack>
          )}
        </Stack>

        <Grid container spacing={2}>
          <Grid size={{ xs: 6, md: 3 }}>
            <Fact label="Service started" value={summary.serviceStartDate} />
          </Grid>
          {!isContract && (
            <Grid size={{ xs: 6, md: 3 }}>
              <Fact label="Confirmation" value={confirmation}
                note={!summary.confirmedOn && summary.probationEndDate
                  ? `Probation ends ${summary.probationEndDate}${summary.probationEstimated ? ' (estimated)' : ''}` : null} />
            </Grid>
          )}
          {(isContract || summary.contractEndDate) && (
            <Grid size={{ xs: 6, md: 3 }}>
              <Fact label="Contract ends" value={summary.contractEndDate} />
            </Grid>
          )}
          {!isContract && (
            <Grid size={{ xs: 6, md: 3 }}>
              <Fact label="Retirement date" value={summary.retirementDate} note={summary.retirementBasis} />
            </Grid>
          )}
        </Grid>
        {!isContract && !summary.retirementDate && (
          <Alert severity="info" sx={{ mt: 2 }}>
            The retirement date needs a date of birth and a first appointment date on the record.
          </Alert>
        )}

        {history.length > 0 && (
          <>
            <Typography variant="subtitle2" sx={{ mt: 2 }}>History</Typography>
            <List dense disablePadding>
              {history.map((e) => (
                <ListItem key={e.id} disableGutters divider>
                  <ListItemText
                    primary={<Stack direction="row" spacing={1} alignItems="center">
                      <Chip size="small" label={e.label} />
                      <Typography variant="body2">
                        {e.previousDate ? `${e.previousDate} → ` : ''}{e.newDate}
                      </Typography>
                    </Stack>}
                    secondary={`${e.comment ? `${e.comment} · ` : ''}${e.recordedBy ?? ''} · ${e.createdAt.slice(0, 10)}`}
                  />
                </ListItem>
              ))}
            </List>
          </>
        )}
      </CardContent>
      {dialog && staffProfileId && (
        <DecisionDialog
          kind={dialog}
          staffProfileId={staffProfileId}
          staffName={staffName}
          initialDate={dialog === 'confirm' && summary.probationEndDate && summary.probationEndDate <= new Date().toISOString().slice(0, 10)
            ? summary.probationEndDate : undefined}
          onClose={() => setDialog(null)}
          onDone={(s) => { setDialog(null); setSummary(s); }}
        />
      )}
    </Card>
  );
}
