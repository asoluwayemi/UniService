import { useEffect, useRef, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import PhotoCameraIcon from '@mui/icons-material/PhotoCamera';
import { httpClient } from '../../app/httpClient';
import { ID_TYPES, errorMessage, type HostOption, type IdType, type Visit } from './types';

/**
 * Takes a photo with the device camera when the browser allows it; otherwise (or if the desk prefers) a file input,
 * which on tablets and phones opens the camera directly.
 */
export function PhotoCapture({ photo, onChange }: { photo: Blob | null; onChange: (b: Blob | null) => void }) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const [live, setLive] = useState(false);
  const [cameraError, setCameraError] = useState<string | null>(null);
  const [preview, setPreview] = useState<string | null>(null);
  const canUseCamera = typeof navigator !== 'undefined' && !!navigator.mediaDevices?.getUserMedia;

  useEffect(() => {
    if (!photo) {
      setPreview(null);
      return;
    }
    const url = URL.createObjectURL(photo);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [photo]);

  useEffect(() => () => stop(), []);

  function stop() {
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    setLive(false);
  }

  async function start() {
    setCameraError(null);
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'user' }, audio: false });
      streamRef.current = stream;
      setLive(true);
      requestAnimationFrame(() => {
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          void videoRef.current.play().catch(() => undefined);
        }
      });
    } catch {
      setCameraError('The camera is not available. Upload a photo instead.');
    }
  }

  function snap() {
    const video = videoRef.current;
    if (!video || !video.videoWidth) return;
    const canvas = document.createElement('canvas');
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    canvas.getContext('2d')?.drawImage(video, 0, 0);
    canvas.toBlob((b) => {
      if (b) onChange(b);
      stop();
    }, 'image/jpeg', 0.9);
  }

  return (
    <Stack spacing={1}>
      <Typography variant="subtitle2">Photo (optional)</Typography>
      {cameraError && <Alert severity="info">{cameraError}</Alert>}
      {live && (
        <Box component="video" ref={videoRef} muted playsInline sx={{ width: '100%', maxWidth: 320, borderRadius: 1, bgcolor: 'black' }} />
      )}
      {preview && !live && (
        <Box component="img" src={preview} alt="Visitor photo" sx={{ width: 120, borderRadius: 1 }} />
      )}
      <Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap>
        {live ? (
          <>
            <Button variant="contained" onClick={snap}>Take photo</Button>
            <Button onClick={stop}>Close camera</Button>
          </>
        ) : (
          canUseCamera && <Button startIcon={<PhotoCameraIcon />} onClick={start}>Use camera</Button>
        )}
        <Button component="label">
          Upload photo
          <input
            hidden
            type="file"
            accept="image/jpeg,image/png"
            capture="user"
            aria-label="Upload visitor photo"
            onChange={(e) => onChange(e.target.files?.[0] ?? null)}
          />
        </Button>
        {photo && <Button color="inherit" onClick={() => onChange(null)}>Remove photo</Button>}
      </Stack>
    </Stack>
  );
}

export function CheckInDialog({ visit, onClose, onDone }: { visit: Visit; onClose: () => void; onDone: (v: Visit) => void }) {
  const [idType, setIdType] = useState<IdType>('NATIONAL_ID');
  const [badge, setBadge] = useState('');
  const [photo, setPhoto] = useState<Blob | null>(null);
  const [override, setOverride] = useState(false);
  const [overrideReason, setOverrideReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const flagged = visit.deniedMatches.length > 0;
  const ready = !flagged || (override && overrideReason.trim().length > 0);

  async function save() {
    setSaving(true);
    setError(null);
    const form = new FormData();
    form.append('details', new Blob([JSON.stringify({
      idType,
      badgeNumber: badge.trim() || null,
      overrideDenied: flagged && override,
      overrideReason: flagged && override ? overrideReason.trim() : null,
    })], { type: 'application/json' }));
    if (photo) form.append('photo', photo, 'visitor.jpg');
    try {
      const res = await httpClient.post<Visit>(`/api/visitors/desk/visits/${visit.id}/check-in`, form);
      onDone(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not check the visitor in.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Check in {visit.visitorName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {flagged && (
            <Alert severity="error" variant="filled">
              <strong>Denied entry list:</strong>{' '}
              {visit.deniedMatches.map((m) => `${m.fullName}: ${m.reason}`).join('; ')}. Do not let them in unless
              security has cleared it.
            </Alert>
          )}
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2" color="text.secondary">
            Visiting {visit.hostName} · {visit.building}{visit.office ? `, ${visit.office}` : ''} · code {visit.visitCode}
          </Typography>
          <TextField select label="ID shown" value={idType} onChange={(e) => setIdType(e.target.value as IdType)}>
            {(Object.keys(ID_TYPES) as IdType[]).map((k) => <MenuItem key={k} value={k}>{ID_TYPES[k]}</MenuItem>)}
          </TextField>
          <TextField
            label="Badge number"
            value={badge}
            onChange={(e) => setBadge(e.target.value)}
            helperText="The number of the badge you hand out. Leave blank to number it automatically."
          />
          <PhotoCapture photo={photo} onChange={setPhoto} />
          {flagged && (
            <>
              <FormControlLabel
                control={<Checkbox checked={override} onChange={(e) => setOverride(e.target.checked)} />}
                label="Security has cleared this visitor"
              />
              {override && (
                <TextField
                  label="Who cleared it and why"
                  value={overrideReason}
                  onChange={(e) => setOverrideReason(e.target.value)}
                  required
                />
              )}
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" size="large" onClick={save} disabled={!ready || saving}>Check in</Button>
      </DialogActions>
    </Dialog>
  );
}

export function WalkInDialog({ onClose, onDone }: { onClose: () => void; onDone: (v: Visit) => void }) {
  const [name, setName] = useState('');
  const [phone, setPhone] = useState('');
  const [organisation, setOrganisation] = useState('');
  const [purpose, setPurpose] = useState('');
  const [building, setBuilding] = useState('');
  const [office, setOffice] = useState('');
  const [plate, setPlate] = useState('');
  const [host, setHost] = useState<HostOption | null>(null);
  const [hostQuery, setHostQuery] = useState('');
  const [hosts, setHosts] = useState<HostOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    const q = hostQuery.trim();
    if (q.length < 2 || (host && q === host.name)) return;
    const timer = setTimeout(() => {
      httpClient
        .post<HostOption[]>('/api/visitors/desk/hosts', { query: q })
        .then((r) => setHosts(r.data))
        .catch(() => setHosts([]));
    }, 250);
    return () => clearTimeout(timer);
  }, [hostQuery, host]);

  const ready = name.trim() && purpose.trim() && building.trim() && host;

  async function save() {
    if (!host) return;
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<Visit>('/api/visitors/desk/walk-ins', {
        visitorName: name.trim(),
        visitorPhone: phone.trim() || null,
        organisation: organisation.trim() || null,
        purpose: purpose.trim(),
        hostUserId: host.userId,
        building: building.trim(),
        office: office.trim() || null,
        vehiclePlate: plate.trim() || null,
      });
      onDone(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not record the walk-in.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Walk-in visitor</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Visitor's full name" value={name} onChange={(e) => setName(e.target.value)} required autoFocus />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Phone number" value={phone} onChange={(e) => setPhone(e.target.value)} fullWidth />
            <TextField label="Organisation" value={organisation} onChange={(e) => setOrganisation(e.target.value)} fullWidth />
          </Stack>
          <TextField label="Purpose of visit" value={purpose} onChange={(e) => setPurpose(e.target.value)} required />
          <Autocomplete
            options={hosts}
            value={host}
            onChange={(_, v) => setHost(v)}
            inputValue={hostQuery}
            onInputChange={(_, v) => setHostQuery(v)}
            filterOptions={(x) => x}
            getOptionLabel={(o) => o.name}
            isOptionEqualToValue={(a, b) => a.userId === b.userId}
            noOptionsText={hostQuery.trim().length < 2 ? 'Type the host’s name' : 'No staff found'}
            renderOption={(props, o) => (
              <li {...props} key={o.userId}>
                <Box>
                  <Typography variant="body2">{o.name}</Typography>
                  <Typography variant="caption" color="text.secondary">
                    {[o.designation, o.unitName].filter(Boolean).join(' · ')}
                  </Typography>
                </Box>
              </li>
            )}
            renderInput={(params) => <TextField {...params} label="Host (member of staff)" required />}
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Building" value={building} onChange={(e) => setBuilding(e.target.value)} required fullWidth />
            <TextField label="Office or room" value={office} onChange={(e) => setOffice(e.target.value)} fullWidth />
          </Stack>
          <TextField label="Vehicle plate (optional)" value={plate} onChange={(e) => setPlate(e.target.value)} />
          <Typography variant="body2" color="text.secondary">
            The host is asked to confirm. You can check the visitor in once they have.
          </Typography>
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" size="large" onClick={save} disabled={!ready || saving}>Ask the host</Button>
      </DialogActions>
    </Dialog>
  );
}

export function DeniedDialog({ onClose, onDone }: { onClose: () => void; onDone: () => void }) {
  const [fullName, setFullName] = useState('');
  const [phone, setPhone] = useState('');
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);

  async function save() {
    try {
      await httpClient.post('/api/visitors/desk/denied', { fullName: fullName.trim(), phone: phone.trim() || null, reason: reason.trim() });
      onDone();
    } catch (e) {
      setError(errorMessage(e, 'Could not add the person.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Add to the denied-entry list</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <TextField label="Full name" value={fullName} onChange={(e) => setFullName(e.target.value)} required autoFocus />
          <TextField label="Phone number" value={phone} onChange={(e) => setPhone(e.target.value)} />
          <TextField label="Reason" value={reason} onChange={(e) => setReason(e.target.value)} required multiline minRows={2} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" color="error" onClick={save} disabled={!fullName.trim() || !reason.trim()}>Add to list</Button>
      </DialogActions>
    </Dialog>
  );
}
