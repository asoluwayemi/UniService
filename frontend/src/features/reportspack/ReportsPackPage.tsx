import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, CircularProgress, Grid, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import DescriptionIcon from '@mui/icons-material/DescriptionOutlined';
import PictureAsPdfIcon from '@mui/icons-material/PictureAsPdfOutlined';
import TableViewIcon from '@mui/icons-material/TableViewOutlined';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import {
  REPORT_DESCRIPTIONS, downloadReport, errorMessage, loadOptions, type PackOptions, type ReportFormat,
} from './types';

/** HR: one-click audit-ready reports for an "as at" date and a session year, as a spreadsheet or a PDF. */
export function ReportsPackPage() {
  const [options, setOptions] = useState<PackOptions | null>(null);
  const [asAt, setAsAt] = useState('');
  const [session, setSession] = useState('');
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState<string | null>(null);

  useEffect(() => {
    loadOptions()
      .then((o) => {
        setOptions(o);
        setAsAt(o.today);
        setSession(o.defaultSession);
      })
      .catch((e) => setError(errorMessage(e, 'Could not load the reports pack.')));
  }, []);

  const dateProblem = !asAt ? 'Choose a date.' : options && asAt > options.today ? 'The date cannot be in the future.' : null;

  async function download(slug: string, title: string, format: ReportFormat) {
    setError(null);
    setDone(null);
    setBusy(`${slug}.${format}`);
    try {
      await downloadReport(slug, format, asAt, session);
      setDone(`${title} downloaded.`);
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(null);
    }
  }

  const sessions = options?.sessions ?? [];

  return (
    <Box>
      <PageHeader
        title="Reports pack"
        subtitle="Audit-ready reports for the council, NUC and auditors. Every download is recorded in the audit log."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {done && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setDone(null)}>{done}</Alert>}
      {!options && !error && <LoadingState variant="cards" rows={3} />}
      {options && (
        <>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 3 }}>
            <TextField
              type="date"
              size="small"
              label="As at"
              value={asAt}
              onChange={(e) => setAsAt(e.target.value)}
              slotProps={{ inputLabel: { shrink: true }, htmlInput: { max: options.today } }}
              error={!!dateProblem}
              helperText={dateProblem ?? 'Who was serving on this date.'}
              sx={{ minWidth: 200 }}
            />
            <TextField
              select
              size="small"
              label="Session"
              value={sessions.some((s) => s.name === session) ? session : ''}
              onChange={(e) => setSession(e.target.value)}
              helperText="For movements, leave and training."
              sx={{ minWidth: 200 }}
            >
              {sessions.map((s) => <MenuItem key={s.name} value={s.name}>{s.name}</MenuItem>)}
            </TextField>
          </Stack>
          {options.reports.length === 0 ? (
            <EmptyState title="No reports available" />
          ) : (
            <Grid container spacing={2}>
              {options.reports.map((r) => (
                <Grid key={r.slug} size={{ xs: 12, md: 6 }}>
                  <Card variant="outlined" sx={{ height: '100%' }} component="section" aria-label={r.title}>
                    <CardContent>
                      <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1 }}>
                        <DescriptionIcon color="primary" fontSize="small" />
                        <Typography variant="subtitle1" component="h2" fontWeight={600}>{r.title}</Typography>
                      </Stack>
                      <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
                        {REPORT_DESCRIPTIONS[r.slug] ?? ''}
                      </Typography>
                      <Stack direction="row" spacing={1}>
                        {(['csv', 'pdf'] as ReportFormat[]).map((f) => {
                          const key = `${r.slug}.${f}`;
                          return (
                            <Button
                              key={f}
                              size="small"
                              variant={f === 'pdf' ? 'contained' : 'outlined'}
                              startIcon={busy === key ? <CircularProgress size={14} /> : f === 'pdf' ? <PictureAsPdfIcon /> : <TableViewIcon />}
                              disabled={busy !== null || !!dateProblem}
                              onClick={() => download(r.slug, r.title, f)}
                            >
                              {f === 'pdf' ? 'PDF' : 'Excel (CSV)'}
                            </Button>
                          );
                        })}
                      </Stack>
                    </CardContent>
                  </Card>
                </Grid>
              ))}
            </Grid>
          )}
        </>
      )}
    </Box>
  );
}
