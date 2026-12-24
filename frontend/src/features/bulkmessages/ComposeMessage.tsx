import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Card, CardContent, Checkbox, Chip, Divider, FormControlLabel, MenuItem,
  Radio, RadioGroup, Stack, TextField, Typography,
} from '@mui/material';
import AttachFileIcon from '@mui/icons-material/AttachFile';
import SendIcon from '@mui/icons-material/SendOutlined';
import VisibilityIcon from '@mui/icons-material/VisibilityOutlined';
import { httpClient } from '../../app/httpClient';
import { useConfirm } from '../../components/ConfirmDialog';
import {
  errorMessage, formatDateTime, formatSize, plural, smsSegments, type AttachmentInfo, type ComposeRequest,
  type MessageSummary, type Preview, type Settings, type StaffCategory, type StaffOption, type UnitOption,
} from './types';

interface Props {
  settings: Settings;
  units: UnitOption[];
  onSent: (message: MessageSummary) => void;
}

type Mode = 'filter' | 'pick';

/** HR writes the message, picks who gets it and how, checks a preview, and sends it now or later. */
export function ComposeMessage({ settings, units, onSent }: Props) {
  const confirm = useConfirm();
  const [subject, setSubject] = useState('');
  const [body, setBody] = useState('');
  const [smsText, setSmsText] = useState('');
  const [sendEmail, setSendEmail] = useState(settings.emailConfigured);
  const [sendSms, setSendSms] = useState(!settings.emailConfigured);
  const [mode, setMode] = useState<Mode>('filter');
  const [category, setCategory] = useState<StaffCategory | ''>('');
  const [unitIds, setUnitIds] = useState<number[]>([]);
  const [gradeMin, setGradeMin] = useState('');
  const [gradeMax, setGradeMax] = useState('');
  const [picked, setPicked] = useState<StaffOption[]>([]);
  const [staffQuery, setStaffQuery] = useState('');
  const [staffOptions, setStaffOptions] = useState<StaffOption[]>([]);
  const [attachment, setAttachment] = useState<AttachmentInfo | null>(null);
  const [uploading, setUploading] = useState(false);
  const [later, setLater] = useState(false);
  const [scheduledFor, setScheduledFor] = useState('');
  const [preview, setPreview] = useState<Preview | null>(null);
  const [previewKey, setPreviewKey] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const fileInput = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (mode !== 'pick' || staffQuery.trim().length < 2) {
      setStaffOptions([]);
      return;
    }
    const handle = setTimeout(() => {
      httpClient
        .get<StaffOption[]>('/api/bulk-messages/staff', { params: { q: staffQuery.trim() } })
        .then((r) => setStaffOptions(r.data))
        .catch(() => setStaffOptions([]));
    }, 250);
    return () => clearTimeout(handle);
  }, [mode, staffQuery]);

  const request: ComposeRequest = useMemo(
    () => ({
      subject,
      body,
      smsText: sendSms ? smsText : null,
      sendEmail,
      sendSms,
      audience:
        mode === 'pick'
          ? { category: null, unitIds: [], gradeMin: null, gradeMax: null, staffIds: picked.map((s) => s.id) }
          : {
              category: category || null,
              unitIds,
              gradeMin: gradeMin === '' ? null : Number(gradeMin),
              gradeMax: gradeMax === '' ? null : Number(gradeMax),
              staffIds: [],
            },
      attachmentKey: sendEmail && attachment ? attachment.key : null,
      scheduledFor: later && scheduledFor ? new Date(scheduledFor).toISOString() : null,
      previewStaffId: null,
    }),
    [subject, body, smsText, sendEmail, sendSms, mode, picked, category, unitIds, gradeMin, gradeMax, attachment, later, scheduledFor],
  );
  const requestKey = JSON.stringify(request);
  const previewIsCurrent = preview !== null && previewKey === requestKey;
  const sms = smsSegments(smsText);
  const smsTooLong = sendSms && sms.segments > settings.smsMaxSegments;
  const chosenUnits = units.filter((u) => unitIds.includes(u.id));

  function insert(name: string) {
    setBody((b) => `${b}{${name}}`);
  }

  async function upload(file: File) {
    if (file.size > settings.maxAttachmentBytes) {
      setError(`The attachment must be ${formatSize(settings.maxAttachmentBytes)} or smaller.`);
      return;
    }
    setUploading(true);
    setError(null);
    try {
      const form = new FormData();
      form.append('file', file);
      const res = await httpClient.post<AttachmentInfo>('/api/bulk-messages/attachments', form);
      setAttachment(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not upload the attachment.'));
    } finally {
      setUploading(false);
    }
  }

  function check(): string | null {
    if (!sendEmail && !sendSms) return 'Choose email, SMS or both.';
    if (!subject.trim()) return 'Write a subject.';
    if (!body.trim()) return 'Write the message.';
    if (sendSms && !smsText.trim()) return 'Write the SMS text.';
    if (mode === 'pick' && picked.length === 0) return 'Pick at least one staff member.';
    if (later && !scheduledFor) return 'Choose when to send it.';
    return null;
  }

  async function runPreview() {
    const problem = check();
    if (problem) {
      setError(problem);
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const res = await httpClient.post<Preview>('/api/bulk-messages/preview', request);
      setPreview(res.data);
      setPreviewKey(requestKey);
    } catch (e) {
      setPreview(null);
      setError(errorMessage(e, 'Could not prepare the preview.'));
    } finally {
      setBusy(false);
    }
  }

  async function send() {
    if (!preview || !previewIsCurrent) return;
    const channels = [sendEmail && 'email', sendSms && 'SMS'].filter(Boolean).join(' and ');
    const when = request.scheduledFor ? `on ${formatDateTime(request.scheduledFor)}` : 'now';
    const ok = await confirm({
      title: `Send to ${plural(preview.recipients, 'person', 'people')}?`,
      message: `"${subject.trim()}" goes by ${channels} ${when} to ${preview.audienceLabel.toLowerCase()}. This cannot be undone once sending starts.`,
      confirmText: request.scheduledFor ? 'Schedule' : 'Send',
    });
    if (!ok) return;
    setBusy(true);
    setError(null);
    try {
      const res = await httpClient.post<MessageSummary>('/api/bulk-messages', request);
      onSent(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not send the message.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Stack spacing={2}>
      {!settings.emailConfigured && (
        <Alert severity="warning">
          Email is not set up on this server, so messages can only go by SMS. Ask the system administrator to turn on
          email.
        </Alert>
      )}
      {!settings.smsDelivers && (
        <Alert severity="info">
          SMS is in log-only mode: texts are written to the server log and do not reach phones until an SMS provider is
          set up.
        </Alert>
      )}
      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}

      <Card>
        <CardContent>
          <Stack spacing={2}>
            <Typography variant="subtitle1" fontWeight={600}>How to send</Typography>
            <Stack direction="row" spacing={2}>
              <FormControlLabel
                control={<Checkbox checked={sendEmail} disabled={!settings.emailConfigured} onChange={(e) => setSendEmail(e.target.checked)} />}
                label={settings.emailConfigured ? 'Email' : 'Email (not set up)'}
              />
              <FormControlLabel control={<Checkbox checked={sendSms} onChange={(e) => setSendSms(e.target.checked)} />} label="SMS" />
            </Stack>

            <Divider />
            <Typography variant="subtitle1" fontWeight={600}>Recipients</Typography>
            <RadioGroup row value={mode} onChange={(e) => setMode(e.target.value as Mode)}>
              <FormControlLabel value="filter" control={<Radio />} label="Serving staff by group" />
              <FormControlLabel value="pick" control={<Radio />} label="Hand-pick staff" />
            </RadioGroup>
            {mode === 'filter' ? (
              <Stack spacing={2}>
                <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
                  <TextField
                    select
                    label="Staff category"
                    value={category}
                    onChange={(e) => setCategory(e.target.value as StaffCategory | '')}
                    slotProps={{ select: { displayEmpty: true }, inputLabel: { shrink: true } }}
                    sx={{ minWidth: 220 }}
                  >
                    <MenuItem value="">All categories</MenuItem>
                    <MenuItem value="ACADEMIC">Academic staff</MenuItem>
                    <MenuItem value="NON_ACADEMIC">Non-academic staff</MenuItem>
                  </TextField>
                  <TextField
                    type="number"
                    label="Lowest grade level"
                    value={gradeMin}
                    onChange={(e) => setGradeMin(e.target.value)}
                    slotProps={{ htmlInput: { min: 1, max: 20 } }}
                  />
                  <TextField
                    type="number"
                    label="Highest grade level"
                    value={gradeMax}
                    onChange={(e) => setGradeMax(e.target.value)}
                    slotProps={{ htmlInput: { min: 1, max: 20 } }}
                  />
                </Stack>
                <Autocomplete
                  multiple
                  options={units}
                  value={chosenUnits}
                  getOptionLabel={(u) => u.name}
                  isOptionEqualToValue={(a, b) => a.id === b.id}
                  onChange={(_, value) => setUnitIds(value.map((u) => u.id))}
                  renderInput={(params) => (
                    <TextField
                      {...params}
                      label="Units"
                      placeholder={chosenUnits.length ? '' : 'Whole university'}
                      helperText="Leave everything empty for all serving staff. A unit includes every unit under it."
                    />
                  )}
                />
              </Stack>
            ) : (
              <Autocomplete
                multiple
                options={staffOptions}
                value={picked}
                filterOptions={(x) => x}
                getOptionLabel={(s) => `${s.name} (${s.staffNumber})`}
                isOptionEqualToValue={(a, b) => a.id === b.id}
                onInputChange={(_, v) => setStaffQuery(v)}
                onChange={(_, value) => setPicked(value)}
                noOptionsText={staffQuery.trim().length < 2 ? 'Type at least two letters' : 'No serving staff found'}
                renderInput={(params) => (
                  <TextField {...params} label="Staff" placeholder="Search by name or staff number" />
                )}
              />
            )}

            <Divider />
            <Typography variant="subtitle1" fontWeight={600}>Message</Typography>
            <TextField label="Subject" value={subject} onChange={(e) => setSubject(e.target.value)} slotProps={{ htmlInput: { maxLength: 200 } }} />
            <TextField
              label={sendEmail ? 'Email message' : 'Message (kept in the history)'}
              value={body}
              onChange={(e) => setBody(e.target.value)}
              multiline
              minRows={6}
            />
            <Box>
              <Typography variant="caption" color="text.secondary">
                Placeholders, filled in for each person (click to add to the message):
              </Typography>
              <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap" sx={{ mt: 0.5 }}>
                {settings.placeholders.map((p) => (
                  <Chip key={p} size="small" variant="outlined" label={`{${p}}`} onClick={() => insert(p)} />
                ))}
              </Stack>
            </Box>
            {sendSms && (
              <TextField
                label="SMS text"
                value={smsText}
                onChange={(e) => setSmsText(e.target.value)}
                multiline
                minRows={2}
                error={smsTooLong}
                helperText={
                  `${sms.characters} character${sms.characters === 1 ? '' : 's'}, ${plural(sms.segments, 'segment')} ` +
                  `of ${sms.perSegment}${sms.unicode ? ' (special characters make it Unicode)' : ''}. ` +
                  (smsTooLong ? `Too long: the most allowed is ${settings.smsMaxSegments} segments.` : 'Placeholders can change the length per person.')
                }
                slotProps={{ htmlInput: { maxLength: 1000 } }}
              />
            )}
            {sendEmail && (
              <Stack direction="row" spacing={1} alignItems="center">
                <input
                  ref={fileInput}
                  type="file"
                  hidden
                  data-testid="attachment-input"
                  onChange={(e) => {
                    const f = e.target.files?.[0];
                    if (f) void upload(f);
                    e.target.value = '';
                  }}
                />
                <Button startIcon={<AttachFileIcon />} disabled={uploading} onClick={() => fileInput.current?.click()}>
                  {uploading ? 'Uploading...' : attachment ? 'Replace attachment' : 'Attach a file'}
                </Button>
                {attachment && (
                  <Chip label={`${attachment.filename} (${formatSize(attachment.sizeBytes)})`} onDelete={() => setAttachment(null)} />
                )}
                {!attachment && (
                  <Typography variant="caption" color="text.secondary">
                    Optional, email only, up to {formatSize(settings.maxAttachmentBytes)}
                  </Typography>
                )}
              </Stack>
            )}

            <Divider />
            <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} alignItems={{ sm: 'center' }}>
              <FormControlLabel control={<Checkbox checked={later} onChange={(e) => setLater(e.target.checked)} />} label="Send later" />
              {later && (
                <TextField
                  type="datetime-local"
                  label="Send on"
                  value={scheduledFor}
                  onChange={(e) => setScheduledFor(e.target.value)}
                  slotProps={{ inputLabel: { shrink: true } }}
                />
              )}
            </Stack>
          </Stack>
        </CardContent>
      </Card>

      <Stack direction="row" spacing={1}>
        <Button variant="outlined" startIcon={<VisibilityIcon />} onClick={runPreview} disabled={busy || smsTooLong}>
          Preview
        </Button>
        <Button
          variant="contained"
          startIcon={<SendIcon />}
          onClick={send}
          disabled={busy || !previewIsCurrent || !preview || preview.recipients === 0 || smsTooLong}
        >
          {later ? 'Schedule' : 'Send'}
        </Button>
        {preview && !previewIsCurrent && (
          <Typography variant="body2" color="text.secondary" sx={{ alignSelf: 'center' }}>
            The message has changed: preview it again before sending.
          </Typography>
        )}
      </Stack>

      {preview && (
        <Card data-testid="preview">
          <CardContent>
            <Stack spacing={1.5}>
              <Typography variant="subtitle1" fontWeight={600}>
                {plural(preview.recipients, 'recipient')}: {preview.audienceLabel}
              </Typography>
              <Stack direction="row" spacing={1} useFlexGap flexWrap="wrap">
                {request.sendEmail && <Chip color="success" variant="outlined" label={`${preview.withEmail} by email`} />}
                {request.sendEmail && preview.missingEmail > 0 && (
                  <Chip color="warning" variant="outlined" label={`${preview.missingEmail} without an email address`} />
                )}
                {request.sendSms && <Chip color="success" variant="outlined" label={`${preview.withPhone} by SMS`} />}
                {request.sendSms && preview.missingPhone > 0 && (
                  <Chip color="warning" variant="outlined" label={`${preview.missingPhone} without a phone number`} />
                )}
                {preview.optedOut > 0 && (
                  <Chip variant="outlined" label={`${preview.optedOut} turned notifications off (skipped)`} />
                )}
                {preview.sms && (
                  <Chip
                    variant="outlined"
                    label={`SMS: up to ${plural(preview.sms.segments, 'segment')} (${preview.sms.characters} characters)`}
                  />
                )}
              </Stack>
              {preview.recipients === 0 && <Alert severity="warning">No serving staff match these recipients.</Alert>}
              {preview.sample && (
                <Box sx={{ bgcolor: 'action.hover', borderRadius: 1, p: 2 }}>
                  <Typography variant="caption" color="text.secondary">
                    What {preview.sample.staffName} will get
                  </Typography>
                  {request.sendEmail && (
                    <>
                      <Typography variant="body2" sx={{ mt: 1 }}>
                        <strong>To:</strong> {preview.sample.email ?? 'no email address'} &nbsp; <strong>Subject:</strong> {preview.sample.subject}
                      </Typography>
                      <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap', mt: 1 }}>{preview.sample.body}</Typography>
                    </>
                  )}
                  {request.sendSms && preview.sample.smsText && (
                    <Typography variant="body2" sx={{ mt: 1 }}>
                      <strong>SMS to {preview.sample.phone ?? 'no phone number'}:</strong> {preview.sample.smsText}
                    </Typography>
                  )}
                </Box>
              )}
            </Stack>
          </CardContent>
        </Card>
      )}
    </Stack>
  );
}
