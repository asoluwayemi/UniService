import { useState } from 'react';
import {
  Alert, Box, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Link, List, ListItem, ListItemText,
  Paper, Stack, TextField, Typography,
} from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import RadioButtonUncheckedIcon from '@mui/icons-material/RadioButtonUnchecked';
import { httpClient } from '../../app/httpClient';
import { errorMessage, formatDate, openPackDocument, type OnboardingTask, type PackItem } from './types';

/** Asks for an optional note, then ticks the task off. */
export function CompleteDialog({ task, onClose, onDone }: {
  task: OnboardingTask | null; onClose: () => void; onDone: (t: OnboardingTask) => void;
}) {
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function submit() {
    if (!task) return;
    setBusy(true);
    try {
      const res = await httpClient.post<OnboardingTask>(`/api/onboarding/tasks/${task.id}/complete`, { note: note.trim() || null });
      setNote('');
      setError(null);
      onDone(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not mark the task as done.'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open={task !== null} onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Mark as done</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {task && <Typography sx={{ mb: 2 }}>{task.title}{task.staffName ? ` for ${task.staffName}` : ''}</Typography>}
        <TextField label="Note (optional)" value={note} onChange={(e) => setNote(e.target.value)} fullWidth multiline minRows={2}
          inputProps={{ maxLength: 1000 }} helperText="For example: email account created, card number 1234." />
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={submit} disabled={busy}>Mark as done</Button>
      </DialogActions>
    </Dialog>
  );
}

/** The tasks of one checklist, with who does each and when it is due. */
export function ChecklistTasks({ tasks, onTick, onReopen }: {
  tasks: OnboardingTask[]; onTick?: (t: OnboardingTask) => void; onReopen?: (t: OnboardingTask) => void;
}) {
  return (
    <List dense disablePadding>
      {tasks.map((t) => (
        <ListItem key={t.id} divider alignItems="flex-start"
          secondaryAction={t.canComplete && (t.status === 'PENDING'
            ? onTick && <Button size="small" onClick={() => onTick(t)}>Mark done</Button>
            : onReopen && <Button size="small" color="inherit" onClick={() => onReopen(t)}>Reopen</Button>)}>
          <Box sx={{ mr: 1.5, mt: 0.5 }}>
            {t.status === 'DONE' ? <CheckCircleIcon color="success" fontSize="small" aria-label="Done" />
              : <RadioButtonUncheckedIcon color={t.overdue ? 'error' : 'disabled'} fontSize="small" aria-label="Open" />}
          </Box>
          <ListItemText
            primary={<Stack direction="row" spacing={1} alignItems="center" flexWrap="wrap">
              <span>{t.title}</span>
              {t.overdue && <Chip size="small" color="error" label="Overdue" />}
            </Stack>}
            secondary={<>
              {t.ownerLabel}{t.dueDate ? ` · due ${formatDate(t.dueDate)}` : ''}
              {t.description && <><br />{t.description}</>}
              {t.status === 'DONE' && <><br />Done {formatDate(t.completedAt)}{t.completedBy ? ` by ${t.completedBy}` : ''}{t.completionNote ? `: ${t.completionNote}` : ''}</>}
            </>}
            sx={{ pr: 12 }}
          />
        </ListItem>
      ))}
    </List>
  );
}

/** The welcome pack: documents open through the onboarding API, links in a new tab. */
export function WelcomePack({ items, onError }: { items: PackItem[]; onError?: (m: string) => void }) {
  if (items.length === 0) return null;
  return (
    <Paper sx={{ p: 2 }}>
      <Typography variant="subtitle1" gutterBottom>Welcome pack</Typography>
      <List dense disablePadding>
        {items.map((i) => (
          <ListItem key={i.id} disableGutters>
            {i.document
              ? <Link component="button" onClick={() => openPackDocument(i.id).catch(() => onError?.('Could not open the document.'))}>
                {i.title}</Link>
              : <Link href={i.url ?? undefined} target="_blank" rel="noopener noreferrer">{i.title}</Link>}
            {i.fileName && i.fileName !== i.title && <Typography variant="caption" color="text.secondary" sx={{ ml: 1 }}>{i.fileName}</Typography>}
          </ListItem>
        ))}
      </List>
    </Paper>
  );
}
