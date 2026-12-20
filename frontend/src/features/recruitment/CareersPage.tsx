import { EmptyState } from '../../components/PageStates';
import { usePageTitle } from '../../app/BrandingContext';
import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Chip, Container, Dialog, DialogActions, DialogContent, DialogTitle,
  Stack, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { errorMessage, type PublicVacancy } from './types';

const EMPTY = { firstName: '', lastName: '', email: '', phone: '', coverLetter: '', cvUrl: '' };

/** Public page: no login required. */
export function CareersPage() {
  usePageTitle('Careers');
  const [vacancies, setVacancies] = useState<PublicVacancy[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [applying, setApplying] = useState<PublicVacancy | null>(null);
  const [form, setForm] = useState(EMPTY);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  useEffect(() => {
    httpClient.get<PublicVacancy[]>('/api/careers/vacancies').then((r) => setVacancies(r.data))
      .catch(() => setError('Could not load vacancies.')).finally(() => setLoaded(true));
  }, []);

  async function submit() {
    if (!applying) return;
    setError(null);
    try {
      await httpClient.post(`/api/careers/vacancies/${applying.id}/apply`, {
        ...form, phone: form.phone || null, coverLetter: form.coverLetter || null, cvUrl: form.cvUrl || null,
      });
      setApplying(null);
      setForm(EMPTY);
      setDone(true);
    } catch (e) {
      setError(errorMessage(e, 'Could not submit your application.'));
    }
  }

  const valid = form.firstName.trim() && form.lastName.trim() && /\S+@\S+\.\S+/.test(form.email);

  return (
    <Container maxWidth="md" sx={{ py: 4 }}>
      <Typography variant="h4" component="h1" gutterBottom>Careers</Typography>
      {done && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setDone(false)}>Application submitted. We will contact you by email.</Alert>}
      {error && !applying && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      <Stack spacing={2}>
        {vacancies.map((v) => (
          <Card key={v.id}>
            <CardContent>
              <Typography variant="h6">{v.title}</Typography>
              <Stack direction="row" spacing={1} sx={{ my: 1 }}>
                {v.orgUnitName && <Chip size="small" label={v.orgUnitName} />}
                <Chip size="small" label={v.category === 'ACADEMIC' ? 'Academic' : 'Non-academic'} />
                <Chip size="small" label={v.employmentType.replace('_', ' ')} />
                {v.closingDate && <Chip size="small" variant="outlined" label={`Closes ${v.closingDate}`} />}
              </Stack>
              {v.description && <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{v.description}</Typography>}
              {v.requirements && (
                <Box sx={{ mt: 1 }}>
                  <Typography variant="subtitle2">Requirements</Typography>
                  <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{v.requirements}</Typography>
                </Box>
              )}
              <Button variant="contained" sx={{ mt: 2 }} onClick={() => { setError(null); setApplying(v); }}>Apply</Button>
            </CardContent>
          </Card>
        ))}
        {loaded && vacancies.length === 0 && <EmptyState title="There are no open vacancies right now." description="Please check back later." />}
      </Stack>

      <Dialog open={!!applying} onClose={() => setApplying(null)} fullWidth maxWidth="sm">
        <DialogTitle>Apply: {applying?.title}</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ mt: 1 }}>
            {error && <Alert severity="error">{error}</Alert>}
            <TextField label="First name" value={form.firstName} onChange={(e) => setForm({ ...form, firstName: e.target.value })} required />
            <TextField label="Last name" value={form.lastName} onChange={(e) => setForm({ ...form, lastName: e.target.value })} required />
            <TextField label="Email" type="email" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} required />
            <TextField label="Phone" value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} />
            <TextField label="Link to your CV" value={form.cvUrl} onChange={(e) => setForm({ ...form, cvUrl: e.target.value })} />
            <TextField label="Cover letter" multiline minRows={4} value={form.coverLetter} onChange={(e) => setForm({ ...form, coverLetter: e.target.value })} />
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setApplying(null)}>Cancel</Button>
          <Button variant="contained" onClick={submit} disabled={!valid}>Submit application</Button>
        </DialogActions>
      </Dialog>
    </Container>
  );
}
