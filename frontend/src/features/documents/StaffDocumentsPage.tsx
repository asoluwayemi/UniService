import { PageHeader } from '../../components/PageHeader';
import { useCallback, useEffect, useState } from 'react';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  Alert, Box, Button, Chip, MenuItem, Paper, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow,
  TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { DOCUMENT_TYPES, downloadDocument, errorMessage, expiryChip, type StaffDocument } from './types';

interface StaffSummary { id: number; staffNumber: string; firstName: string; lastName: string }

export function StaffDocumentsPage() {
  const confirm = useConfirm();
  const [staff, setStaff] = useState<StaffSummary[]>([]);
  const [staffId, setStaffId] = useState('');
  const [docs, setDocs] = useState<StaffDocument[]>([]);
  const [expiring, setExpiring] = useState<StaffDocument[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);

  const [file, setFile] = useState<File | null>(null);
  const [title, setTitle] = useState('');
  const [docType, setDocType] = useState('CONTRACT');
  const [expiry, setExpiry] = useState('');

  const loadExpiring = useCallback(() => {
    httpClient.get<StaffDocument[]>('/api/staff-documents/expiring', { params: { days: 60 } })
      .then((r) => setExpiring(r.data)).catch((e) => setError(errorMessage(e, 'Could not load expiring documents.')));
  }, []);

  const loadDocs = useCallback((id: string) => {
    if (!id) { setDocs([]); return; }
    httpClient.get<StaffDocument[]>(`/api/staff-documents/staff/${id}`).then((r) => setDocs(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load documents.')));
  }, []);

  useEffect(() => {
    httpClient.get<StaffSummary[]>('/api/staff').then((r) => setStaff(r.data)).catch(() => {});
    loadExpiring();
  }, [loadExpiring]);

  useEffect(() => loadDocs(staffId), [staffId, loadDocs]);

  async function upload() {
    if (!file || !staffId) return;
    const form = new FormData();
    form.append('file', file);
    form.append('docType', docType);
    form.append('title', title);
    if (expiry) form.append('expiryDate', expiry);
    setError(null);
    try {
      await httpClient.post(`/api/staff-documents/staff/${staffId}`, form);
      setInfo('Document uploaded.');
      setFile(null); setTitle(''); setExpiry('');
      loadDocs(staffId);
      loadExpiring();
    } catch (e) {
      setError(errorMessage(e, 'Upload failed.'));
    }
  }

  async function remove(d: StaffDocument) {
    if (!(await confirm({ title: 'Remove this document?', message: `"${d.title}" will be removed from ${d.staffName}'s file.`, confirmText: 'Remove', tone: 'danger' }))) return;
    try {
      await httpClient.delete(`/api/staff-documents/${d.id}`);
      loadDocs(staffId);
      loadExpiring();
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the document.'));
    }
  }

  const table = (rows: StaffDocument[], showStaff: boolean, withDelete: boolean) => (
    <TableContainer component={Paper}>
      <Table size="small">
        <TableHead>
          <TableRow>{showStaff && <TableCell>Staff</TableCell>}<TableCell>Title</TableCell><TableCell>Type</TableCell><TableCell>Expiry</TableCell><TableCell /></TableRow>
        </TableHead>
        <TableBody>
          {rows.map((d) => {
            const chip = expiryChip(d.daysToExpiry);
            return (
              <TableRow key={d.id}>
                {showStaff && <TableCell>{d.staffName} ({d.staffNumber})</TableCell>}
                <TableCell>{d.title}</TableCell>
                <TableCell>{d.docType.replace(/_/g, ' ')}</TableCell>
                <TableCell><Chip size="small" label={chip.label} color={chip.color} /></TableCell>
                <TableCell align="right">
                  <Button size="small" onClick={() => downloadDocument(d).catch((e) => setError(errorMessage(e, 'Download failed.')))}>Download</Button>
                  {withDelete && <Button size="small" color="error" onClick={() => remove(d)}>Remove</Button>}
                </TableCell>
              </TableRow>
            );
          })}
          {rows.length === 0 && <TableRow><TableCell colSpan={showStaff ? 5 : 4}>Nothing here.</TableCell></TableRow>}
        </TableBody>
      </Table>
    </TableContainer>
  );

  return (
    <Box>
      <PageHeader title="Staff documents" subtitle="Documents on each staff file, with expiry tracking for certificates and permits." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {info && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setInfo(null)}>{info}</Alert>}

      <Typography variant="h6" gutterBottom>Expired or expiring within 60 days</Typography>
      <Box sx={{ mb: 4 }}>{table(expiring, true, false)}</Box>

      <Typography variant="h6" gutterBottom>Staff file</Typography>
      <TextField select size="small" label="Staff member" value={staffId} onChange={(e) => setStaffId(e.target.value)} sx={{ minWidth: 320, mb: 2 }}>
        {staff.map((s) => <MenuItem key={s.id} value={String(s.id)}>{s.firstName} {s.lastName} ({s.staffNumber})</MenuItem>)}
      </TextField>
      {staffId && (
        <Stack spacing={2}>
          <Stack direction="row" spacing={2} alignItems="center" flexWrap="wrap" useFlexGap>
            <Button variant="outlined" component="label">{file ? file.name : 'Choose file'}
              <input hidden type="file" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
            </Button>
            <TextField size="small" label="Title" value={title} onChange={(e) => setTitle(e.target.value)} />
            <TextField select size="small" label="Type" value={docType} onChange={(e) => setDocType(e.target.value)} sx={{ minWidth: 200 }}>
              {DOCUMENT_TYPES.map((t) => <MenuItem key={t} value={t}>{t.replace(/_/g, ' ')}</MenuItem>)}
            </TextField>
            <TextField size="small" type="date" label="Expiry (optional)" value={expiry} onChange={(e) => setExpiry(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} />
            <Button variant="contained" disabled={!file || !title.trim()} onClick={upload}>Upload</Button>
          </Stack>
          {table(docs, false, true)}
        </Stack>
      )}
    </Box>
  );
}
