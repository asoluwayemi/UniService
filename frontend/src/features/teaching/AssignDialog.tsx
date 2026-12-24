import { useState } from 'react';
import {
  Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, MenuItem, Radio, Stack, TextField, Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import { DAYS, KINDS, titleCase, type Course, type Day, type LecturerLoad, type Offering, type SlotKind } from './types';

interface Row {
  staffProfileId: number | '';
  sharePercent: number;
}

export interface AssignmentValue {
  courseId: number;
  lecturers: { staffProfileId: number; sharePercent: number }[];
  coordinatorId: number | null;
}

/**
 * Offers a course (when {@code offering} is null) or changes who teaches it: lecturers from the department with their
 * share of the weekly hours, and the coordinator. Lecturers who are away for the semester cannot be picked.
 */
export function AssignDialog({ courses, offering, lecturers, onClose, onSave }: {
  courses: Course[];
  offering: Offering | null;
  lecturers: LecturerLoad[];
  onClose: () => void;
  onSave: (value: AssignmentValue) => Promise<void>;
}) {
  const [courseId, setCourseId] = useState<number | ''>(offering?.course.id ?? '');
  const [rows, setRows] = useState<Row[]>(
    offering && offering.lecturers.length > 0
      ? offering.lecturers.map((l) => ({ staffProfileId: l.staffProfileId, sharePercent: l.sharePercent }))
      : [{ staffProfileId: '', sharePercent: 100 }],
  );
  const [coordinator, setCoordinator] = useState<number | null>(offering?.coordinatorId ?? null);
  const [saving, setSaving] = useState(false);

  const chosen = rows.filter((r) => r.staffProfileId !== '');
  const total = chosen.reduce((sum, r) => sum + r.sharePercent, 0);
  const course = offering?.course ?? courses.find((c) => c.id === courseId);
  const coordinatorOk = chosen.length <= 1 || chosen.some((r) => r.staffProfileId === coordinator);
  const valid = !!course && (chosen.length === 0 || total === 100) && coordinatorOk;
  const alreadyOn = new Set(offering?.lecturers.map((l) => l.staffProfileId) ?? []);

  function update(i: number, patch: Partial<Row>) {
    setRows(rows.map((r, j) => (j === i ? { ...r, ...patch } : r)));
  }

  async function save() {
    if (!course) return;
    setSaving(true);
    const list = chosen.map((r) => ({ staffProfileId: Number(r.staffProfileId), sharePercent: r.sharePercent }));
    const coord = list.length === 1 ? list[0].staffProfileId : list.length === 0 ? null : coordinator;
    try {
      await onSave({ courseId: course.id, lecturers: list, coordinatorId: coord });
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>{offering ? `Lecturers for ${offering.course.code}` : 'Offer a course'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {!offering && (
            <TextField select label="Course" value={courseId} onChange={(e) => setCourseId(Number(e.target.value))}>
              {courses.map((c) => (
                <MenuItem key={c.id} value={c.id}>{c.code} {c.title} ({c.weeklyHours} h/week)</MenuItem>
              ))}
            </TextField>
          )}
          {course && (
            <Typography variant="body2" color="text.secondary">
              {course.weeklyHours} contact hours a week: {course.lectureHours} lecture, {course.tutorialHours} tutorial, {course.practicalHours} practical.
            </Typography>
          )}
          {rows.map((r, i) => (
            <Stack key={i} direction="row" spacing={1} sx={{ alignItems: 'center' }}>
              <Radio
                checked={r.staffProfileId !== '' && coordinator === r.staffProfileId}
                onChange={() => r.staffProfileId !== '' && setCoordinator(r.staffProfileId)}
                disabled={r.staffProfileId === ''}
                slotProps={{ input: { 'aria-label': `Coordinator ${i + 1}` } }}
              />
              <TextField select size="small" label={`Lecturer ${i + 1}`} value={r.staffProfileId} sx={{ flexGrow: 1 }}
                onChange={(e) => update(i, { staffProfileId: Number(e.target.value) })}>
                {lecturers.map((l) => (
                  <MenuItem key={l.staffProfileId} value={l.staffProfileId}
                    disabled={(!l.available && !alreadyOn.has(l.staffProfileId)) || rows.some((x, j) => j !== i && x.staffProfileId === l.staffProfileId)}>
                    {l.name} · {l.hours}/{l.norm} h
                    {!l.available && ` · unavailable (${l.absences.map((a) => a.kind.toLowerCase()).join(', ')})`}
                  </MenuItem>
                ))}
              </TextField>
              <TextField size="small" type="number" label="Share %" value={r.sharePercent} sx={{ width: 100 }}
                onChange={(e) => update(i, { sharePercent: Number(e.target.value) })} />
              <IconButton aria-label={`Remove lecturer ${i + 1}`} onClick={() => setRows(rows.filter((_, j) => j !== i))}>
                <DeleteIcon fontSize="small" />
              </IconButton>
            </Stack>
          ))}
          <Button sx={{ alignSelf: 'flex-start' }} onClick={() => setRows([...rows, { staffProfileId: '', sharePercent: Math.max(0, 100 - total) }])}>
            Add a lecturer
          </Button>
          {chosen.length > 0 && total !== 100 && <Alert severity="warning">The shares add up to {total}%. They must add up to 100%.</Alert>}
          {chosen.length > 1 && !coordinatorOk && <Alert severity="info">Pick the coordinator with the round button.</Alert>}
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={!valid || saving}>{offering ? 'Save lecturers' : 'Offer course'}</Button>
      </DialogActions>
    </Dialog>
  );
}

export interface SlotValue {
  kind: SlotKind;
  dayOfWeek: Day;
  startTime: string;
  endTime: string;
  venue: string;
}

/** Places one weekly class of an offering. */
export function SlotDialog({ offering, onClose, onSave }: { offering: Offering; onClose: () => void; onSave: (v: SlotValue) => Promise<void> }) {
  const [v, setV] = useState<SlotValue>({ kind: 'LECTURE', dayOfWeek: 'MONDAY', startTime: '08:00', endTime: '10:00', venue: '' });
  const [saving, setSaving] = useState(false);
  const valid = v.venue.trim() !== '' && v.endTime > v.startTime;
  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="xs">
      <DialogTitle>Place a class for {offering.course.code}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          <TextField select label="Class" value={v.kind} onChange={(e) => setV({ ...v, kind: e.target.value as SlotKind })}>
            {KINDS.map((k) => <MenuItem key={k} value={k}>{titleCase(k)}</MenuItem>)}
          </TextField>
          <TextField select label="Day" value={v.dayOfWeek} onChange={(e) => setV({ ...v, dayOfWeek: e.target.value as Day })}>
            {DAYS.map((d) => <MenuItem key={d} value={d}>{titleCase(d)}</MenuItem>)}
          </TextField>
          <Stack direction="row" spacing={2}>
            <TextField label="Starts" type="time" value={v.startTime} onChange={(e) => setV({ ...v, startTime: e.target.value })} fullWidth slotProps={{ inputLabel: { shrink: true } }} />
            <TextField label="Ends" type="time" value={v.endTime} onChange={(e) => setV({ ...v, endTime: e.target.value })} fullWidth slotProps={{ inputLabel: { shrink: true } }} />
          </Stack>
          <TextField label="Venue" value={v.venue} onChange={(e) => setV({ ...v, venue: e.target.value })} required />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" disabled={!valid || saving} onClick={async () => {
          setSaving(true);
          try { await onSave(v); } finally { setSaving(false); }
        }}>Place class</Button>
      </DialogActions>
    </Dialog>
  );
}
