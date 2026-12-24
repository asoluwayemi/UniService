import { useEffect, useState } from 'react';
import {
  Alert, Box, Button, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Divider, FormControlLabel,
  MenuItem, Stack, TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircleOutline';
import WarningIcon from '@mui/icons-material/WarningAmberOutlined';
import { httpClient } from '../../app/httpClient';
import { LoadingState } from '../../components/PageStates';
import { errorMessage, formatDate, type DetailGroup, type DetailType, type MyExercise, type VerificationForm } from './types';

interface Props {
  exerciseId: number;
  onClose: () => void;
  onSubmitted: (result: MyExercise) => void;
}

const DATE_FIELDS = new Set(['dateOfBirth', 'dateOfFirstAppointment']);

/** Staff confirm or correct each group of details and confirm their documents, then submit. */
export function VerificationFormDialog({ exerciseId, onClose, onSubmitted }: Props) {
  const [form, setForm] = useState<VerificationForm | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [wrong, setWrong] = useState<Partial<Record<DetailType, Record<string, string>>>>({});
  const [documentsConfirmed, setDocumentsConfirmed] = useState(false);
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    httpClient
      .get<VerificationForm>(`/api/verification/mine/${exerciseId}`)
      .then((r) => setForm(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your details.')));
  }, [exerciseId]);

  function mark(group: DetailGroup, isWrong: boolean) {
    const next = { ...wrong };
    if (isWrong) next[group.changeType] = Object.fromEntries(group.fields.map((f) => [f.key, f.value ?? '']));
    else delete next[group.changeType];
    setWrong(next);
  }

  function setField(type: DetailType, key: string, value: string) {
    setWrong({ ...wrong, [type]: { ...wrong[type], [key]: value } });
  }

  /** Only the fields that actually differ from the record are sent. */
  function corrections(): Partial<Record<DetailType, Record<string, string>>> {
    const out: Partial<Record<DetailType, Record<string, string>>> = {};
    for (const group of form?.details ?? []) {
      const values = wrong[group.changeType];
      if (!values) continue;
      const changed = Object.fromEntries(
        group.fields.filter((f) => (values[f.key] ?? '').trim() !== (f.value ?? '')).map((f) => [f.key, values[f.key].trim()]),
      );
      if (Object.keys(changed).length > 0) out[group.changeType] = changed;
    }
    return out;
  }

  const unchangedWrong = form?.details.filter((g) => wrong[g.changeType] && !corrections()[g.changeType]) ?? [];

  async function submit() {
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<MyExercise>(`/api/verification/mine/${exerciseId}/submit`, {
        corrections: corrections(),
        documentsConfirmed,
        note: note.trim() || null,
      });
      onSubmitted(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not submit your verification.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>{form?.title ?? 'Staff verification'}</DialogTitle>
      <DialogContent dividers>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {!form && !error && <LoadingState variant="detail" />}
        {form && (
          <Stack spacing={2}>
            {form.queryNote && (
              <Alert severity="warning">
                <strong>HR asked you to put something right:</strong> {form.queryNote}
              </Alert>
            )}
            {form.instructions && <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{form.instructions}</Typography>}
            <Typography variant="body2" color="text.secondary">
              Check each detail below. If something is wrong, choose “Wrong” and give the correct value: HR reviews it as a
              change request before your record is updated. {form.pastClose
                ? `The close date (${formatDate(form.closesOn)}) has passed, so this is a late submission.`
                : `Please submit by ${formatDate(form.closesOn)}.`}
            </Typography>

            {form.details.map((group) => {
              const isWrong = !!wrong[group.changeType];
              return (
                <Box key={group.changeType} sx={{ border: 1, borderColor: isWrong ? 'warning.main' : 'divider', borderRadius: 1, p: 1.5 }}>
                  <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} justifyContent="space-between" alignItems={{ sm: 'center' }}>
                    <Box>
                      <Typography variant="subtitle2">{group.label}</Typography>
                      <Typography variant="body2" color={group.display ? 'text.primary' : 'text.secondary'}>
                        {group.display ?? 'Not on your record'}
                      </Typography>
                    </Box>
                    {group.changePending ? (
                      <Chip size="small" color="info" label="A change is already waiting for HR" />
                    ) : (
                      <ToggleButtonGroup
                        size="small"
                        exclusive
                        value={isWrong ? 'wrong' : 'correct'}
                        onChange={(_, v) => v && mark(group, v === 'wrong')}
                        aria-label={group.label}
                      >
                        <ToggleButton value="correct">Correct</ToggleButton>
                        <ToggleButton value="wrong">Wrong</ToggleButton>
                      </ToggleButtonGroup>
                    )}
                  </Stack>
                  {isWrong && (
                    <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mt: 1.5 }}>
                      {group.fields.map((f) =>
                        f.key === 'orgUnitCode' ? (
                          <TextField
                            key={f.key}
                            select
                            size="small"
                            label="Correct unit"
                            value={wrong[group.changeType]?.[f.key] ?? ''}
                            onChange={(e) => setField(group.changeType, f.key, e.target.value)}
                            sx={{ minWidth: 260 }}
                          >
                            {form.units.map((u) => <MenuItem key={u.id} value={u.code}>{u.name}</MenuItem>)}
                          </TextField>
                        ) : (
                          <TextField
                            key={f.key}
                            size="small"
                            label={`Correct ${f.label.toLowerCase()}`}
                            type={DATE_FIELDS.has(f.key) ? 'date' : 'text'}
                            value={wrong[group.changeType]?.[f.key] ?? ''}
                            onChange={(e) => setField(group.changeType, f.key, e.target.value)}
                            slotProps={{ inputLabel: { shrink: true } }}
                          />
                        ),
                      )}
                    </Stack>
                  )}
                </Box>
              );
            })}

            <Divider />
            <Typography variant="subtitle2">Documents on file</Typography>
            {form.documents.length === 0 ? (
              <Typography variant="body2" color="text.secondary">No particular documents are required for this exercise.</Typography>
            ) : (
              <Stack spacing={0.5}>
                {form.documents.map((d) => (
                  <Stack key={d.type} direction="row" spacing={1} alignItems="center">
                    {d.onFile ? <CheckCircleIcon color="success" fontSize="small" /> : <WarningIcon color="warning" fontSize="small" />}
                    <Typography variant="body2">
                      {d.label}: {d.onFile ? `on file (${d.titles.join(', ')})` : 'not on file. Upload it under My documents or bring it to HR.'}
                    </Typography>
                  </Stack>
                ))}
              </Stack>
            )}
            <FormControlLabel
              control={<Checkbox checked={documentsConfirmed} onChange={(e) => setDocumentsConfirmed(e.target.checked)} />}
              label="I confirm the documents HR holds for me are mine and up to date"
            />
            <TextField
              label="Note to HR (optional)"
              value={note}
              onChange={(e) => setNote(e.target.value)}
              multiline
              minRows={2}
              slotProps={{ htmlInput: { maxLength: 1000 } }}
            />
            {unchangedWrong.length > 0 && (
              <Alert severity="info">
                You marked {unchangedWrong.map((g) => g.label.toLowerCase()).join(', ')} as wrong but did not change it.
              </Alert>
            )}
          </Stack>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button
          variant="contained"
          onClick={submit}
          disabled={!form || !documentsConfirmed || saving || unchangedWrong.length > 0}
        >
          Submit verification
        </Button>
      </DialogActions>
    </Dialog>
  );
}
