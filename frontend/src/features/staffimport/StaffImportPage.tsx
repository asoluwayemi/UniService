import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Accordion, AccordionDetails, AccordionSummary, Alert, Box, Button, Card, CardContent, Chip, FormControlLabel,
  Radio, RadioGroup, Stack, Table, TableBody, TableCell, TableHead, TablePagination, TableRow, ToggleButton,
  ToggleButtonGroup, Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import UploadFileIcon from '@mui/icons-material/UploadFileOutlined';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import HistoryIcon from '@mui/icons-material/HistoryOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  ACTION_LABEL, COLUMN_GUIDE, download, errorMessage, formatDateTime, type ImportMode, type ImportSummary,
  type Preview, type RowAction,
} from './types';

type Filter = 'ALL' | RowAction;
const PAGE_SIZE = 50;

/** HR: add or update many staff at once from a CSV file, with a preview before anything is saved. */
export function StaffImportPage() {
  const confirm = useConfirm();
  const fileInput = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [checking, setChecking] = useState(false);
  const [preview, setPreview] = useState<Preview | null>(null);
  const [filter, setFilter] = useState<Filter>('ALL');
  const [page, setPage] = useState(0);
  const [mode, setMode] = useState<ImportMode>('ALL_OR_NOTHING');
  const [importing, setImporting] = useState(false);
  const [history, setHistory] = useState<ImportSummary[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const loadHistory = useCallback(() => {
    httpClient.get<ImportSummary[]>('/api/staff-imports')
      .then((r) => setHistory(r.data))
      .catch((e) => { setHistory([]); setError(errorMessage(e, 'Could not load earlier imports.')); });
  }, []);
  useEffect(loadHistory, [loadHistory]);

  const rows = useMemo(
    () => (preview ? preview.rows.filter((r) => filter === 'ALL' || r.action === filter) : []),
    [preview, filter],
  );

  const check = async () => {
    if (!file) return;
    setChecking(true);
    setError(null);
    setNotice(null);
    try {
      const body = new FormData();
      body.append('file', file);
      const r = await httpClient.post<Preview>('/api/staff-imports/preview', body);
      setPreview(r.data);
      setFilter(r.data.errorRows > 0 ? 'ERROR' : 'ALL');
      setPage(0);
      setMode(r.data.errorRows > 0 ? 'SKIP_ERRORS' : 'ALL_OR_NOTHING');
    } catch (e) {
      setError(errorMessage(e, 'Could not read the file.'));
    } finally {
      setChecking(false);
    }
  };

  const clearFile = () => {
    setPreview(null);
    setFile(null);
    if (fileInput.current) fileInput.current.value = '';
  };

  const runImport = async () => {
    if (!preview) return;
    const saving = preview.newRows + preview.updateRows;
    const ok = await confirm({
      title: `Import ${saving} staff ${saving === 1 ? 'record' : 'records'}?`,
      message: mode === 'SKIP_ERRORS' && preview.errorRows > 0
        ? `${preview.errorRows} ${preview.errorRows === 1 ? 'row has' : 'rows have'} problems and will be left out.`
        : 'Every row will be imported, or none if a problem turns up.',
      confirmText: 'Import',
    });
    if (!ok) return;
    setImporting(true);
    setError(null);
    try {
      const r = await httpClient.post<ImportSummary>(`/api/staff-imports/${preview.id}/apply`, { mode });
      const s = r.data;
      setNotice(`Imported ${preview.fileName}: ${s.createdCount} added, ${s.updatedCount} updated, `
        + `${s.skippedCount} left out.${s.linksSent > 0 ? ` ${s.linksSent} new staff were emailed a link to set their password.` : ''}`);
      clearFile();
      loadHistory();
    } catch (e) {
      setError(errorMessage(e, 'The import did not go through. Nothing was saved.'));
    } finally {
      setImporting(false);
    }
  };

  const discard = async () => {
    if (!preview) return;
    try {
      await httpClient.delete(`/api/staff-imports/${preview.id}`);
    } catch {
      // the upload is dropped anyway when the next one is checked
    }
    clearFile();
  };

  const report = (id: number, fileName: string) =>
    download(`/api/staff-imports/${id}/error-report`, `${fileName.replace(/\.csv$/i, '')}-problems.csv`)
      .catch((e) => setError(errorMessage(e, 'Could not download the problem report.')));

  const saving = preview ? preview.newRows + preview.updateRows : 0;
  const canImport = preview !== null && saving > 0 && (mode === 'SKIP_ERRORS' || preview.errorRows === 0);

  return (
    <Box>
      <PageHeader
        title="Bulk staff import"
        subtitle="Add or update many staff at once from a spreadsheet. You see what would change before anything is saved."
        actions={
          <Button
            variant="outlined"
            startIcon={<DownloadIcon />}
            onClick={() => download('/api/staff-imports/template', 'staff-import-template.csv')
              .catch((e) => setError(errorMessage(e, 'Could not download the template.')))}
          >
            Download template
          </Button>
        }
      />

      <Stack spacing={3}>
        {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
        {notice && <Alert severity="success" onClose={() => setNotice(null)}>{notice}</Alert>}

        <Card>
          <CardContent>
            <Typography variant="h6" gutterBottom>Upload a file</Typography>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
              Fill in the template in Excel, save it as CSV (File › Save As › CSV UTF-8) and upload it here.
              Up to 5,000 rows and 5 MB. For an existing staff member, only the cells you fill in are changed.
            </Typography>
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
              <Button component="label" variant="outlined" startIcon={<UploadFileIcon />}>
                Choose CSV file
                <input
                  ref={fileInput}
                  hidden
                  type="file"
                  accept=".csv,text/csv"
                  aria-label="CSV file"
                  onChange={(e) => { setFile(e.target.files?.[0] ?? null); setPreview(null); }}
                />
              </Button>
              <Typography variant="body2" sx={{ flexGrow: 1 }}>{file ? file.name : 'No file chosen'}</Typography>
              <Button variant="contained" disabled={!file || checking} onClick={check}>
                {checking ? 'Checking…' : 'Check file'}
              </Button>
            </Stack>
            <Accordion disableGutters elevation={0} sx={{ mt: 2, '&:before': { display: 'none' } }}>
              <AccordionSummary expandIcon={<ExpandMoreIcon />} sx={{ px: 0 }}>
                <Typography variant="body2" fontWeight={600}>What goes in each column</Typography>
              </AccordionSummary>
              <AccordionDetails sx={{ px: 0 }}>
                <Table size="small">
                  <TableBody>
                    {COLUMN_GUIDE.map((g) => (
                      <TableRow key={g.column}>
                        <TableCell sx={{ fontWeight: 500, width: '35%' }}>{g.column}</TableCell>
                        <TableCell>{g.hint}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </AccordionDetails>
            </Accordion>
          </CardContent>
        </Card>

        {preview && (
          <Card>
            <CardContent>
              <Typography variant="h6" gutterBottom>Preview of {preview.fileName}</Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>Nothing has been saved yet.</Typography>
              <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap sx={{ mb: 2 }}>
                <Chip label={`${preview.totalRows} rows`} />
                <Chip color="success" variant="outlined" label={`${preview.newRows} new`} />
                <Chip color="info" variant="outlined" label={`${preview.updateRows} to update`} />
                {preview.unchangedRows > 0 && <Chip variant="outlined" label={`${preview.unchangedRows} no change`} />}
                <Chip color={preview.errorRows > 0 ? 'error' : 'default'} variant="outlined" label={`${preview.errorRows} with problems`} />
              </Stack>
              {preview.ignoredColumns.length > 0 && (
                <Alert severity="info" sx={{ mb: 2 }}>
                  These columns are not part of the template and were ignored: {preview.ignoredColumns.join(', ')}.
                </Alert>
              )}
              {preview.newRows > 0 && (
                <Alert severity={preview.setPasswordLinksAvailable ? 'info' : 'warning'} sx={{ mb: 2 }}>
                  {preview.setPasswordLinksAvailable
                    ? 'Each new staff member gets a sign-in account (user name = staff number) and an email with a link to set their password.'
                    : 'Each new staff member gets a sign-in account (user name = staff number), but email is not set up, so no '
                      + 'set-password link can be sent. They can use "Forgot password" once email is set up.'}
                </Alert>
              )}

              <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between" sx={{ mb: 1 }}>
                <ToggleButtonGroup
                  size="small"
                  exclusive
                  value={filter}
                  onChange={(_, v: Filter | null) => { if (v) { setFilter(v); setPage(0); } }}
                  aria-label="Show rows"
                >
                  <ToggleButton value="ALL">All</ToggleButton>
                  <ToggleButton value="NEW">New</ToggleButton>
                  <ToggleButton value="UPDATE">Update</ToggleButton>
                  <ToggleButton value="ERROR">Problems</ToggleButton>
                </ToggleButtonGroup>
                {preview.errorRows > 0 && (
                  <Button size="small" startIcon={<DownloadIcon />} onClick={() => report(preview.id, preview.fileName)}>
                    Download problem report
                  </Button>
                )}
              </Stack>

              {rows.length === 0 ? (
                <EmptyState bare title="No rows to show" />
              ) : (
                <Box sx={{ overflowX: 'auto' }}>
                  <Table size="small">
                    <TableHead>
                      <TableRow>
                        <TableCell>Row</TableCell>
                        <TableCell>Staff number</TableCell>
                        <TableCell>Name</TableCell>
                        <TableCell>Result</TableCell>
                        <TableCell>Details</TableCell>
                      </TableRow>
                    </TableHead>
                    <TableBody>
                      {rows.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE).map((r) => (
                        <TableRow key={r.rowNumber}>
                          <TableCell>{r.rowNumber}</TableCell>
                          <TableCell>{r.staffNumber ?? '—'}</TableCell>
                          <TableCell>{r.name ?? '—'}</TableCell>
                          <TableCell>
                            <Chip size="small" color={ACTION_LABEL[r.action].color} label={ACTION_LABEL[r.action].label} />
                          </TableCell>
                          <TableCell>
                            {r.errors.length > 0 ? (
                              <Box component="ul" sx={{ m: 0, pl: 2 }}>
                                {r.errors.map((e, idx) => (
                                  <Typography component="li" variant="body2" color="error" key={idx}>
                                    {e.column ? <strong>{e.column}: </strong> : null}{e.message}
                                  </Typography>
                                ))}
                              </Box>
                            ) : r.action === 'UPDATE' ? (
                              <Typography variant="body2">Changes: {r.changes.join(', ')}</Typography>
                            ) : (
                              <Typography variant="body2" color="text.secondary">{r.changes.join(', ')}</Typography>
                            )}
                          </TableCell>
                        </TableRow>
                      ))}
                    </TableBody>
                  </Table>
                  {rows.length > PAGE_SIZE && (
                    <TablePagination
                      component="div"
                      count={rows.length}
                      page={page}
                      rowsPerPage={PAGE_SIZE}
                      rowsPerPageOptions={[PAGE_SIZE]}
                      onPageChange={(_, p) => setPage(p)}
                    />
                  )}
                </Box>
              )}

              <RadioGroup sx={{ mt: 2 }} value={mode} onChange={(e) => setMode(e.target.value as ImportMode)}>
                <FormControlLabel
                  value="ALL_OR_NOTHING"
                  control={<Radio />}
                  label="All or nothing: import only if every row is valid"
                />
                <FormControlLabel
                  value="SKIP_ERRORS"
                  control={<Radio />}
                  label="Import the valid rows and leave out the rows with problems"
                />
              </RadioGroup>
              {mode === 'ALL_OR_NOTHING' && preview.errorRows > 0 && (
                <Alert severity="warning" sx={{ mt: 1 }}>
                  Fix the rows with problems and upload the file again, or choose to leave them out.
                </Alert>
              )}
              <Stack direction="row" spacing={2} sx={{ mt: 2 }}>
                <Button variant="contained" disabled={!canImport || importing} onClick={runImport}>
                  {importing ? 'Importing…' : `Import ${saving} ${saving === 1 ? 'row' : 'rows'}`}
                </Button>
                <Button onClick={discard} disabled={importing}>Discard</Button>
              </Stack>
            </CardContent>
          </Card>
        )}

        <Card>
          <CardContent>
            <Typography variant="h6" gutterBottom>Earlier imports</Typography>
            {history === null ? (
              <LoadingState rows={3} />
            ) : history.length === 0 ? (
              <EmptyState bare icon={<HistoryIcon />} title="No imports yet" />
            ) : (
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Uploaded</TableCell>
                      <TableCell>File</TableCell>
                      <TableCell>By</TableCell>
                      <TableCell>Status</TableCell>
                      <TableCell align="right">Added</TableCell>
                      <TableCell align="right">Updated</TableCell>
                      <TableCell align="right">Left out</TableCell>
                      <TableCell />
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {history.map((h) => (
                      <TableRow key={h.id}>
                        <TableCell>{formatDateTime(h.uploadedAt)}</TableCell>
                        <TableCell>{h.fileName}<Typography variant="caption" display="block" color="text.secondary">{h.totalRows} rows</Typography></TableCell>
                        <TableCell>{h.importedBy ?? h.uploadedBy}</TableCell>
                        <TableCell>
                          {h.status === 'IMPORTED' ? (
                            <Chip size="small" color="success" label={h.mode === 'SKIP_ERRORS' ? 'Imported (valid rows)' : 'Imported'} />
                          ) : (
                            <Chip size="small" label="Not imported" />
                          )}
                        </TableCell>
                        <TableCell align="right">{h.status === 'IMPORTED' ? h.createdCount : '—'}</TableCell>
                        <TableCell align="right">{h.status === 'IMPORTED' ? h.updatedCount : '—'}</TableCell>
                        <TableCell align="right">{h.status === 'IMPORTED' ? h.skippedCount : '—'}</TableCell>
                        <TableCell align="right">
                          {h.hasErrorReport && (
                            <Button size="small" startIcon={<DownloadIcon />} onClick={() => report(h.id, h.fileName)}>
                              Problems ({h.errorRows})
                            </Button>
                          )}
                        </TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            )}
          </CardContent>
        </Card>
      </Stack>
    </Box>
  );
}
