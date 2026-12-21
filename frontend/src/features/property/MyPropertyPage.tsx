import { useEffect, useState } from 'react';
import { Alert, Box, Card, CardContent, Chip, Paper, Stack, TableContainer, Typography } from '@mui/material';
import InventoryIcon from '@mui/icons-material/Inventory2Outlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { AssignmentTable } from './AssignmentTable';
import { CATEGORY, CONDITION, errorMessage, formatDate, type Assignment } from './types';

/** Staff: university property they hold now, and what they held before. */
export function MyPropertyPage() {
  const [rows, setRows] = useState<Assignment[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    httpClient
      .get<Assignment[]>('/api/property/mine')
      .then((r) => setRows(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your property.')));
  }, []);

  const held = rows?.filter((a) => !a.returnedOn) ?? [];
  const past = rows?.filter((a) => a.returnedOn) ?? [];

  return (
    <Box>
      <PageHeader title="My property" subtitle="University items issued to you. They must be returned before you leave." />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {rows === null && !error && <LoadingState variant="cards" rows={2} />}
      {rows && held.length === 0 && (
        <EmptyState icon={<InventoryIcon />} title="You hold no university property"
          description="Items HR issues to you, such as a laptop or office keys, will be listed here." />
      )}
      {held.length > 0 && (
        <Stack spacing={2} sx={{ mb: 3 }}>
          {held.map((a) => (
            <Card key={a.id}>
              <CardContent>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 0.5 }}>
                  <Typography variant="h6" component="h2">{a.itemName}</Typography>
                  {a.overdue && <Chip size="small" color="error" label="Overdue" />}
                </Stack>
                <Typography variant="body2" color="text.secondary">
                  {CATEGORY[a.category]} · Tag {a.tagNumber}{a.serialNumber && ` · S/N ${a.serialNumber}`}
                </Typography>
                <Typography variant="body2" sx={{ mt: 1 }}>
                  Issued {formatDate(a.issuedOn)} in {CONDITION[a.conditionOut].toLowerCase()} condition
                  {a.expectedReturnOn ? ` · return by ${formatDate(a.expectedReturnOn)}` : ''}
                </Typography>
                {a.issueNotes && <Typography variant="body2" color="text.secondary">{a.issueNotes}</Typography>}
              </CardContent>
            </Card>
          ))}
        </Stack>
      )}
      {past.length > 0 && (
        <>
          <Typography variant="h6" component="h2" gutterBottom>Returned</Typography>
          <TableContainer component={Paper}><AssignmentTable rows={past} show="item" /></TableContainer>
        </>
      )}
    </Box>
  );
}
