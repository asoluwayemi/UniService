import { useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Dialog, DialogActions, DialogContent, DialogTitle, Stack, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PhotoBox } from './PhotoBox';
import { PHOTO_HINT, REASON, errorMessage, useApiImage, type CardRequest, type IdCard, type StaffOption } from './types';

interface Props {
  staff: StaffOption[];
  request: CardRequest | null;
  onClose: () => void;
  onIssued: (card: IdCard) => void;
}

/**
 * Issues a card: pick the person (or come from their request), check or upload the photo, set the expiry date.
 * A photo sent with the request replaces the one on file when the card is issued.
 */
export function IssueCardDialog({ staff, request, onClose, onIssued }: Props) {
  const [person, setPerson] = useState<StaffOption | null>(
    () => (request ? staff.find((s) => s.id === request.staffProfileId) ?? null : null),
  );
  const [expiresOn, setExpiresOn] = useState(person?.suggestedExpiry ?? '');
  const [photoVersion, setPhotoVersion] = useState(0);
  const [hasPhoto, setHasPhoto] = useState(person?.hasPhoto ?? false);
  const [uploading, setUploading] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setExpiresOn(person?.suggestedExpiry ?? '');
    setHasPhoto(person?.hasPhoto ?? false);
  }, [person]);

  const usesRequestPhoto = !!request?.hasPhoto;
  const photoPath = usesRequestPhoto
    ? `/api/id-cards/requests/${request!.id}/photo`
    : person && hasPhoto
      ? `/api/id-cards/staff/${person.id}/photo`
      : null;
  const photo = useApiImage(photoPath, photoVersion);

  async function upload(file: File | undefined) {
    if (!file || !person) return;
    setUploading(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('file', file);
      await httpClient.post(`/api/id-cards/staff/${person.id}/photo`, form);
      setHasPhoto(true);
      setPhotoVersion((v) => v + 1);
    } catch (e) {
      setError(errorMessage(e, 'The photo could not be uploaded.'));
    } finally {
      setUploading(false);
    }
  }

  async function issue() {
    if (!person) return;
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<IdCard>('/api/id-cards', {
        staffProfileId: person.id,
        requestId: request?.id ?? null,
        expiresOn,
      });
      onIssued(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not issue the card.'));
    } finally {
      setSaving(false);
    }
  }

  const ready = !!person && !!expiresOn && (hasPhoto || usesRequestPhoto);

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Issue an ID card</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {request ? (
            <Alert severity="info">
              {request.staffName} asked for a card: {REASON[request.reason].toLowerCase()}
              {request.note ? ` — "${request.note}"` : ''}.
            </Alert>
          ) : (
            <Autocomplete
              options={staff}
              value={person}
              onChange={(_, v) => setPerson(v)}
              getOptionLabel={(s) => `${s.staffName} (${s.staffNumber})`}
              isOptionEqualToValue={(a, b) => a.id === b.id}
              renderInput={(params) => <TextField {...params} label="Staff member" />}
            />
          )}
          {person && (
            <>
              {person.activeCardNumber && (
                <Alert severity="warning">
                  Card {person.activeCardNumber} will be marked as replaced and stop working when this card is issued.
                </Alert>
              )}
              <Stack direction="row" spacing={2} alignItems="flex-start">
                <PhotoBox src={photo} width={96} label={`Photo of ${person.staffName}`} />
                <Box>
                  <Typography variant="subtitle2">{person.staffName}</Typography>
                  <Typography variant="body2" color="text.secondary">
                    {[person.staffNumber, person.designation, person.unitName].filter(Boolean).join(' · ')}
                  </Typography>
                  {usesRequestPhoto ? (
                    <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 1 }}>
                      This is the photo sent with the request. Issuing the card makes it their photo on file.
                    </Typography>
                  ) : (
                    <Box sx={{ mt: 1 }}>
                      <Button component="label" size="small" variant="outlined" disabled={uploading}>
                        {hasPhoto ? 'Replace photo' : 'Upload photo'}
                        <input
                          hidden
                          type="file"
                          accept="image/jpeg,image/png"
                          aria-label="Staff photo"
                          onChange={(e) => {
                            void upload(e.target.files?.[0]);
                            e.target.value = '';
                          }}
                        />
                      </Button>
                      <Typography variant="caption" color="text.secondary" display="block" sx={{ mt: 0.5 }}>
                        {PHOTO_HINT}
                      </Typography>
                    </Box>
                  )}
                </Box>
              </Stack>
              <TextField
                type="date"
                label="Valid until"
                value={expiresOn}
                onChange={(e) => setExpiresOn(e.target.value)}
                slotProps={{ inputLabel: { shrink: true } }}
                helperText="Suggested: five years, or the end of a fixed-term contract if sooner"
              />
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose} disabled={saving}>
          Cancel
        </Button>
        <Button variant="contained" onClick={issue} disabled={saving || uploading || !ready}>
          Issue card
        </Button>
      </DialogActions>
    </Dialog>
  );
}
