import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Badge, Card, CardContent, Chip, Divider, List, ListItemButton, ListItemText, Stack, Typography,
} from '@mui/material';
import TaskAltIcon from '@mui/icons-material/TaskAlt';
import { httpClient } from '../../app/httpClient';

export interface PendingAction {
  category: string;
  title: string;
  detail: string | null;
  link: string;
  dueDate: string | null;
  overdue: boolean;
  count: number;
}

const VISIBLE = 8;

/** "Waiting for me": to-dos and review queues across modules, most urgent first. Hidden if it cannot load. */
export function PendingActionsCard() {
  const navigate = useNavigate();
  const [actions, setActions] = useState<PendingAction[] | null>(null);
  const [failed, setFailed] = useState(false);
  const [showAll, setShowAll] = useState(false);

  useEffect(() => {
    httpClient
      .get<PendingAction[]>('/api/dashboard/actions')
      .then((res) => setActions(res.data))
      .catch(() => setFailed(true));
  }, []);

  if (failed) return null;

  const shown = actions && (showAll ? actions : actions.slice(0, VISIBLE));

  return (
    <Card>
      <CardContent>
        <Stack direction="row" alignItems="center" spacing={1} sx={{ mb: 1 }}>
          <Typography variant="h6">Waiting for you</Typography>
          {actions && actions.length > 0 && <Chip size="small" color="primary" label={actions.length} />}
        </Stack>

        {actions === null && <Typography variant="body2" color="text.secondary">Loading…</Typography>}

        {actions?.length === 0 && (
          <Stack direction="row" alignItems="center" spacing={1}>
            <TaskAltIcon color="success" fontSize="small" />
            <Typography variant="body2" color="text.secondary">Nothing needs your attention right now.</Typography>
          </Stack>
        )}

        {shown && shown.length > 0 && (
          <List disablePadding>
            {shown.map((a, index) => (
              <div key={`${a.category}-${a.title}-${index}`}>
                {index > 0 && <Divider component="li" />}
                <ListItemButton onClick={() => navigate(a.link)} sx={{ px: 0, gap: 2 }}>
                  <Chip size="small" variant="outlined" label={a.category} sx={{ minWidth: 92 }} />
                  <ListItemText
                    primary={a.title}
                    secondary={a.detail}
                    slotProps={{ primary: { sx: { fontWeight: a.overdue ? 700 : 500 } } }}
                  />
                  {a.count > 1 && <Badge badgeContent={a.count} color="primary" sx={{ mr: 2 }} />}
                  {a.overdue && <Chip size="small" color="error" label="Overdue" />}
                  {!a.overdue && a.dueDate && <Typography variant="caption" color="text.secondary" sx={{ whiteSpace: 'nowrap' }}>Due {a.dueDate}</Typography>}
                </ListItemButton>
              </div>
            ))}
          </List>
        )}

        {actions && actions.length > VISIBLE && (
          <Typography
            variant="body2"
            color="primary"
            sx={{ cursor: 'pointer', mt: 1 }}
            onClick={() => setShowAll((v) => !v)}
          >
            {showAll ? 'Show fewer' : `Show all ${actions.length}`}
          </Typography>
        )}
      </CardContent>
    </Card>
  );
}
