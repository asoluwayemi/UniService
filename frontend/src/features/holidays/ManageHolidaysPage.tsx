import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, IconButton, Stack, Table, TableBody, TableCell, TableHead, TableRow, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import ChevronLeftIcon from '@mui/icons-material/ChevronLeft';
import ChevronRightIcon from '@mui/icons-material/ChevronRight';
import ContentCopyIcon from '@mui/icons-material/ContentCopyOutlined';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import EditIcon from '@mui/icons-material/EditOutlined';
import EventIcon from '@mui/icons-material/EventOutlined';
import FlagIcon from '@mui/icons-material/FlagOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { HolidayDialog } from './HolidayDialog';
import { errorMessage, formatHolidayDate, typeLabel, type FillResult, type ManagedHoliday, type UnitOption } from './types';

/** HR: the year's public holidays, university closures and other non-working days. */
export function ManageHolidaysPage() {
  const confirm = useConfirm();
  const [year, setYear] = useState(new Date().getFullYear());
  const [items, setItems] = useState<ManagedHoliday[] | null>(null);
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [editing, setEditing] = useState<{ holiday: ManagedHoliday | null } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    setItems(null);
    httpClient
      .get<ManagedHoliday[]>('/api/holidays/manage', { params: { year } })
      .then((r) => setItems(r.data))
      .catch((e) => {
        setItems([]);
        setError(errorMessage(e, 'Could not load the holidays.'));
      });
  }, [year]);

  useEffect(load, [load]);
  useEffect(() => {
    httpClient.get<UnitOption[]>('/api/holidays/manage/units').then((r) => setUnits(r.data ?? [])).catch(() => setUnits([]));
  }, []);

  function filled(r: FillResult, what: string) {
    setItems(r.holidays);
    const parts = [`${what}: ${r.added} ${r.added === 1 ? 'day' : 'days'} added.`];
    if (r.skipped.length > 0) parts.push(`Not added: ${r.skipped.join('; ')}.`);
    setNotice(parts.join(' '));
  }

  async function addFixed() {
    try {
      const r = await httpClient.post<FillResult>('/api/holidays/manage/nigeria-fixed', null, { params: { year } });
      filled(r.data, "Nigeria's fixed holidays");
    } catch (e) {
      setError(errorMessage(e, 'Could not add the holidays.'));
    }
  }

  async function copyPrevious() {
    try {
      const r = await httpClient.post<FillResult>('/api/holidays/manage/copy-previous', null, { params: { year } });
      filled(r.data, `Copied from ${year - 1}`);
    } catch (e) {
      setError(errorMessage(e, 'Could not copy last year’s list.'));
    }
  }

  async function remove(h: ManagedHoliday) {
    const ok = await confirm({
      title: `Remove ${h.name}?`,
      message: `${formatHolidayDate(h.date)} becomes a normal working day again. Leave already requested keeps its day count.`,
      confirmText: 'Remove',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.delete(`/api/holidays/manage/${h.id}`);
      setNotice(`${h.name} removed.`);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not remove the day.'));
    }
  }

  function saved(h: ManagedHoliday) {
    setEditing(null);
    setNotice(`${h.name} saved.`);
    load();
  }

  return (
    <Box>
      <PageHeader
        title="Public holidays & closures"
        subtitle="Days off for everyone or for particular units. Leave, overtime and attendance all use this list."
        actions={
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing({ holiday: null })}>Add day</Button>
        }
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}

      <Card>
        <Stack direction={{ xs: 'column', md: 'row' }} spacing={2} alignItems={{ md: 'center' }} justifyContent="space-between" sx={{ p: 2 }}>
          <Stack direction="row" alignItems="center" spacing={1}>
            <IconButton aria-label="Previous year" onClick={() => setYear(year - 1)}><ChevronLeftIcon /></IconButton>
            <Typography variant="h6" component="h2" sx={{ minWidth: 60, textAlign: 'center' }}>{year}</Typography>
            <IconButton aria-label="Next year" onClick={() => setYear(year + 1)}><ChevronRightIcon /></IconButton>
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
            <Button variant="outlined" startIcon={<ContentCopyIcon />} onClick={copyPrevious}>Copy {year - 1}’s list</Button>
            <Button variant="outlined" startIcon={<FlagIcon />} onClick={addFixed}>Add Nigeria’s fixed holidays</Button>
          </Stack>
        </Stack>
        <Typography variant="body2" color="text.secondary" sx={{ px: 2, pb: 2 }}>
          Easter, Eid-el-Fitr, Eid-el-Kabir and Maulud move each year: add them by hand when the government announces the dates.
        </Typography>
        {items === null ? <LoadingState /> : items.length === 0 ? (
          <EmptyState icon={<EventIcon />} title={`Nothing listed for ${year}`}
            description="Copy last year's list or add Nigeria's fixed public holidays to get started." />
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small">
              <TableHead>
                <TableRow>
                  <TableCell>Date</TableCell><TableCell>Name</TableCell><TableCell>Type</TableCell>
                  <TableCell>Applies to</TableCell><TableCell align="right">Actions</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {items.map((h) => (
                  <TableRow key={h.id}>
                    <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatHolidayDate(h.date)}</TableCell>
                    <TableCell>
                      {h.name}
                      {h.fixedDate && <Chip size="small" variant="outlined" label="Every year" sx={{ ml: 1 }} />}
                      {h.notes && <Typography variant="caption" color="text.secondary" display="block">{h.notes}</Typography>}
                    </TableCell>
                    <TableCell>{typeLabel(h.type)}</TableCell>
                    <TableCell>{h.appliesTo}</TableCell>
                    <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                      <Tooltip title="Edit">
                        <IconButton size="small" aria-label={`Edit ${h.name}`} onClick={() => setEditing({ holiday: h })}><EditIcon fontSize="small" /></IconButton>
                      </Tooltip>
                      <Tooltip title="Remove">
                        <IconButton size="small" aria-label={`Remove ${h.name}`} onClick={() => remove(h)}><DeleteIcon fontSize="small" /></IconButton>
                      </Tooltip>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </Card>

      {editing && (
        <HolidayDialog
          holiday={editing.holiday}
          defaultDate={`${year}-01-01`}
          units={units}
          onClose={() => setEditing(null)}
          onSaved={saved}
        />
      )}
    </Box>
  );
}
