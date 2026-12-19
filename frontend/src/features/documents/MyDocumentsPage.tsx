import { PageHeader } from '../../components/PageHeader';
import { useEffect, useState } from 'react';
import { Alert, Box, Button, Chip, Paper, Table, TableBody, TableCell, TableContainer, TableHead, TableRow, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { downloadDocument, errorMessage, expiryChip, type StaffDocument } from './types';

export function MyDocumentsPage() {
  const [docs, setDocs] = useState<StaffDocument[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient.get<StaffDocument[]>('/api/staff-documents/mine').then((r) => setDocs(r.data)).catch(() => setError('Could not load your documents.'));
  }, []);

  return (
    <Box>
      <PageHeader title="My documents" subtitle="Documents on your staff file. Contact HR if something is missing or out of date." />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      <TableContainer component={Paper}>
        <Table size="small">
          <TableHead><TableRow><TableCell>Title</TableCell><TableCell>Type</TableCell><TableCell>Expiry</TableCell><TableCell /></TableRow></TableHead>
          <TableBody>
            {docs?.map((d) => {
              const chip = expiryChip(d.daysToExpiry);
              return (
                <TableRow key={d.id}>
                  <TableCell>{d.title}</TableCell>
                  <TableCell>{d.docType.replace(/_/g, ' ')}</TableCell>
                  <TableCell><Chip size="small" label={chip.label} color={chip.color} /></TableCell>
                  <TableCell align="right">
                    <Button size="small" onClick={() => downloadDocument(d).catch((e) => setError(errorMessage(e, 'Download failed.')))}>Download</Button>
                  </TableCell>
                </TableRow>
              );
            })}
            {docs && docs.length === 0 && <TableRow><TableCell colSpan={4}>HR has not filed any documents for you yet.</TableCell></TableRow>}
          </TableBody>
        </Table>
      </TableContainer>
    </Box>
  );
}
