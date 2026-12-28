import { useState } from 'react';
import { Alert, Button, Card, CardContent, Chip, List, ListItem, ListItemText, Stack, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { CATEGORY_LABELS, citation, errorMessage, formatDate, type PromotionOutput } from './types';

/** For the promotion assessment: the applicant's verified publications since their last promotion. */
export function ResearchOutputCard({ applicationId }: { applicationId: number }) {
  const [data, setData] = useState<PromotionOutput | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function load() {
    setBusy(true);
    setError(null);
    try {
      setData((await httpClient.get<PromotionOutput>(`/api/research/promotions/${applicationId}/publications`)).data);
    } catch (e) {
      setError(errorMessage(e, 'Could not load the research output.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card>
      <CardContent>
        <Stack direction="row" sx={{ alignItems: 'center', mb: 1 }}>
          <Typography variant="h6" sx={{ flexGrow: 1 }}>Research output</Typography>
          {!data && <Button variant="outlined" size="small" onClick={load} disabled={busy}>Show verified publications</Button>}
        </Stack>
        {error && <Alert severity="error">{error}</Alert>}
        {!data && !error && (
          <Typography variant="body2" color="text.secondary">Publications verified by the research office since the applicant’s last promotion.</Typography>
        )}
        {data && (
          <>
            <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
              {data.count} verified {data.count === 1 ? 'publication' : 'publications'}
              {data.since ? ` since ${formatDate(data.since)}` : ''}; {data.indexed} indexed in Scopus or Web of Science.
            </Typography>
            {data.publications.length > 0 && (
              <List dense disablePadding>
                {data.publications.map((p) => (
                  <ListItem key={p.id} disableGutters>
                    <ListItemText
                      primary={<>{p.title} <Chip size="small" variant="outlined" label={CATEGORY_LABELS[p.category]} sx={{ ml: 0.5 }} /></>}
                      secondary={citation(p)}
                    />
                  </ListItem>
                ))}
              </List>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}
