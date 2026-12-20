import { useEffect, useRef, useState, type ChangeEvent } from 'react';
import { isAxiosError } from 'axios';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Divider,
  Grid,
  Stack,
  TextField,
  Typography,
} from '@mui/material';
import UploadIcon from '@mui/icons-material/Upload';
import { httpClient } from '../../app/httpClient';
import { useBranding, type Branding } from '../../app/BrandingContext';
import { BrandMark } from '../../components/BrandMark';
import { PageHeader } from '../../components/PageHeader';
import { useConfirm } from '../../components/ConfirmDialog';

interface FormState {
  name: string;
  shortName: string;
  tagline: string;
  primaryColor: string;
  address: string;
  contactEmail: string;
  website: string;
}

const PRESETS = ['#1d4ed8', '#0f766e', '#15803d', '#7c2d12', '#9f1239', '#6d28d9', '#0f172a', '#b45309'];

function toForm(b: Branding): FormState {
  return {
    name: b.name,
    shortName: b.shortName,
    tagline: b.tagline ?? '',
    primaryColor: b.primaryColor,
    address: b.address ?? '',
    contactEmail: b.contactEmail ?? '',
    website: b.website ?? '',
  };
}

function errorText(err: unknown, fallback: string): string {
  if (isAxiosError(err)) {
    const data = err.response?.data as { message?: string; errors?: Record<string, string> } | undefined;
    if (data?.errors) return Object.entries(data.errors).map(([k, v]) => `${k}: ${v}`).join('; ');
    if (data?.message) return data.message;
  }
  return fallback;
}

const HEX = /^#[0-9a-fA-F]{6}$/;

export function BrandingSettingsPage() {
  const { branding, setBranding } = useBranding();
  const confirm = useConfirm();
  const [form, setForm] = useState<FormState>(() => toForm(branding));
  const [saving, setSaving] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [message, setMessage] = useState<{ kind: 'success' | 'error'; text: string } | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);

  // Load the saved values rather than trusting the cached copy in the browser.
  useEffect(() => {
    httpClient.get<Branding>('/api/branding').then((res) => setForm(toForm(res.data))).catch(() => {});
  }, []);

  const set = (key: keyof FormState) => (e: ChangeEvent<HTMLInputElement>) => setForm((f) => ({ ...f, [key]: e.target.value }));
  const colourValid = HEX.test(form.primaryColor);

  async function save() {
    setSaving(true);
    setMessage(null);
    try {
      const res = await httpClient.put<Branding>('/api/branding', form);
      setBranding(res.data);
      setForm(toForm(res.data));
      setMessage({ kind: 'success', text: 'Branding saved. Everyone sees it the next time a page loads.' });
    } catch (err) {
      setMessage({ kind: 'error', text: errorText(err, 'The branding could not be saved.') });
    } finally {
      setSaving(false);
    }
  }

  async function upload(e: ChangeEvent<HTMLInputElement>) {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setUploading(true);
    setMessage(null);
    try {
      const data = new FormData();
      data.append('file', file);
      const res = await httpClient.post<Branding>('/api/branding/logo', data);
      setBranding(res.data);
      setMessage({ kind: 'success', text: 'Logo uploaded.' });
    } catch (err) {
      setMessage({ kind: 'error', text: errorText(err, 'The logo could not be uploaded.') });
    } finally {
      setUploading(false);
    }
  }

  async function removeLogo() {
    const ok = await confirm({
      title: 'Remove the logo?',
      message: 'The app will show the university’s initials in its colour instead.',
      confirmText: 'Remove logo',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      const res = await httpClient.delete<Branding>('/api/branding/logo');
      setBranding(res.data);
      setMessage({ kind: 'success', text: 'Logo removed.' });
    } catch (err) {
      setMessage({ kind: 'error', text: errorText(err, 'The logo could not be removed.') });
    }
  }

  return (
    <Box>
      <PageHeader
        title="Branding"
        subtitle="The university’s name, logo and colour. They appear on the sign-in page, across the app, in the browser tab and in emails."
        actions={
          <Button variant="contained" onClick={save} disabled={saving || !colourValid || form.name.trim().length < 2 || !form.shortName.trim()}>
            {saving ? 'Saving…' : 'Save changes'}
          </Button>
        }
      />

      {message && (
        <Alert severity={message.kind} sx={{ mb: 2 }} onClose={() => setMessage(null)}>
          {message.text}
        </Alert>
      )}

      <Grid container spacing={3}>
        <Grid size={{ xs: 12, md: 7 }}>
          <Card>
            <CardContent>
              <Typography variant="h6" component="h2" gutterBottom>Identity</Typography>
              <Stack spacing={2}>
                <TextField label="University name" value={form.name} onChange={set('name')} required fullWidth
                  helperText="In full, as on official letters, e.g. University of Ibadan" slotProps={{ htmlInput: { maxLength: 150 } }} />
                <TextField label="Short name" value={form.shortName} onChange={set('shortName')} required fullWidth
                  helperText="Used in the browser tab and email subjects, e.g. UI" slotProps={{ htmlInput: { maxLength: 30 } }} />
                <TextField label="Tagline or motto" value={form.tagline} onChange={set('tagline')} fullWidth
                  slotProps={{ htmlInput: { maxLength: 200 } }} />
              </Stack>

              <Divider sx={{ my: 3 }} />
              <Typography variant="h6" component="h2" gutterBottom>Contact</Typography>
              <Stack spacing={2}>
                <TextField label="Postal address" value={form.address} onChange={set('address')} fullWidth multiline minRows={2}
                  slotProps={{ htmlInput: { maxLength: 300 } }} />
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
                  <TextField label="HR contact email" value={form.contactEmail} onChange={set('contactEmail')} fullWidth type="email" />
                  <TextField label="Website" value={form.website} onChange={set('website')} fullWidth placeholder="https://" />
                </Stack>
              </Stack>
            </CardContent>
          </Card>
        </Grid>

        <Grid size={{ xs: 12, md: 5 }}>
          <Stack spacing={3}>
            <Card>
              <CardContent>
                <Typography variant="h6" component="h2" gutterBottom>Logo</Typography>
                <Stack direction="row" spacing={2} alignItems="center">
                  <BrandMark size={64} />
                  <Box>
                    <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
                      PNG, JPEG or WebP, up to 512 KB. A square image on a transparent background works best.
                    </Typography>
                    <Stack direction="row" spacing={1}>
                      <Button variant="outlined" startIcon={<UploadIcon />} onClick={() => fileInput.current?.click()} disabled={uploading}>
                        {uploading ? 'Uploading…' : branding.logoUrl ? 'Replace' : 'Upload logo'}
                      </Button>
                      {branding.logoUrl && (
                        <Button color="error" onClick={removeLogo}>Remove</Button>
                      )}
                    </Stack>
                    <input ref={fileInput} type="file" accept="image/png,image/jpeg,image/webp" hidden onChange={upload} data-testid="logo-input" />
                  </Box>
                </Stack>
              </CardContent>
            </Card>

            <Card>
              <CardContent>
                <Typography variant="h6" component="h2" gutterBottom>Colour</Typography>
                <Stack direction="row" spacing={1} sx={{ mb: 2, flexWrap: 'wrap', rowGap: 1 }}>
                  {PRESETS.map((c) => (
                    <Box
                      key={c}
                      component="button"
                      type="button"
                      aria-label={`Use colour ${c}`}
                      onClick={() => setForm((f) => ({ ...f, primaryColor: c }))}
                      sx={{
                        width: 28, height: 28, borderRadius: 1, bgcolor: c, cursor: 'pointer',
                        border: form.primaryColor.toLowerCase() === c ? '3px solid #0f172a' : '1px solid rgba(15,23,42,0.15)',
                      }}
                    />
                  ))}
                </Stack>
                <Stack direction="row" spacing={1.5} alignItems="center">
                  <Box component="input" type="color" value={colourValid ? form.primaryColor : '#1d4ed8'}
                    onChange={(e: ChangeEvent<HTMLInputElement>) => setForm((f) => ({ ...f, primaryColor: e.target.value }))}
                    aria-label="Pick a colour"
                    sx={{ width: 44, height: 36, p: 0, border: 'none', bgcolor: 'transparent', cursor: 'pointer' }} />
                  <TextField label="Hex code" value={form.primaryColor} onChange={set('primaryColor')} error={!colourValid}
                    helperText={colourValid ? 'Used for buttons, links and highlights' : 'Use a code like #1d4ed8'} sx={{ flexGrow: 1 }} />
                </Stack>
                <Box sx={{ mt: 2, p: 2, borderRadius: 2, bgcolor: '#f8fafc', border: 1, borderColor: 'divider' }}>
                  <Typography variant="overline" color="text.secondary">Preview</Typography>
                  <Stack direction="row" spacing={1} alignItems="center" sx={{ mt: 0.5 }}>
                    <Box sx={{ px: 1.5, py: 0.75, borderRadius: 1, bgcolor: colourValid ? form.primaryColor : '#1d4ed8', color: '#fff', fontWeight: 600, fontSize: 13 }}>
                      Primary button
                    </Box>
                    <Typography sx={{ color: colourValid ? form.primaryColor : '#1d4ed8', fontWeight: 600 }}>A link</Typography>
                  </Stack>
                </Box>
              </CardContent>
            </Card>
          </Stack>
        </Grid>
      </Grid>
    </Box>
  );
}
