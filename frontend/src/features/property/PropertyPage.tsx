import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Chip, IconButton, InputAdornment, MenuItem, Paper, Stack, Tab, Table, TableBody,
  TableCell, TableContainer, TableHead, TableRow, Tabs, TextField, Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import EditIcon from '@mui/icons-material/EditOutlined';
import HistoryIcon from '@mui/icons-material/History';
import InventoryIcon from '@mui/icons-material/Inventory2Outlined';
import SearchIcon from '@mui/icons-material/Search';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { AssignmentTable } from './AssignmentTable';
import { IssueDialog, ItemDialog, ItemHistoryDialog, ReturnDialog } from './PropertyDialogs';
import {
  CATEGORIES, CATEGORY, CONDITION, STATUS, STATUSES, errorMessage, formatDate, formatMoney,
  type Assignment, type Options, type PropertyCategory, type PropertyItem, type PropertyStatus, type StaffOption,
} from './types';

type TabKey = 'register' | 'staff';

/** HR: the register of university property, issuing items to staff and recording their return. */
export function PropertyPage() {
  const confirm = useConfirm();
  const [tab, setTab] = useState<TabKey>('register');
  const [items, setItems] = useState<PropertyItem[] | null>(null);
  const [options, setOptions] = useState<Options>({ staff: [], units: [] });
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const [status, setStatus] = useState<PropertyStatus | ''>('');
  const [category, setCategory] = useState<PropertyCategory | ''>('');
  const [editing, setEditing] = useState<PropertyItem | null | undefined>(undefined);
  const [issuing, setIssuing] = useState<PropertyItem | null>(null);
  const [returning, setReturning] = useState<PropertyItem | null>(null);
  const [history, setHistory] = useState<PropertyItem | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<PropertyItem[]>('/api/property/items')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the property register.')));
  }, []);

  useEffect(() => {
    load();
    httpClient.get<Options>('/api/property/options').then((r) => setOptions(r.data)).catch(() => undefined);
  }, [load]);

  function saved(message: string) {
    setEditing(undefined);
    setIssuing(null);
    setReturning(null);
    setError(null);
    setNotice(message);
    load();
  }

  async function remove(item: PropertyItem) {
    const ok = await confirm({
      title: `Delete ${item.tagNumber}?`,
      message: 'Only do this for an item added by mistake. It is removed from the register for good.',
      confirmText: 'Delete item',
      tone: 'danger',
    });
    if (!ok) return;
    try {
      await httpClient.delete(`/api/property/items/${item.id}`);
      saved(`${item.tagNumber} deleted.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not delete the item.'));
    }
  }

  const shown = useMemo(() => {
    const q = search.trim().toLowerCase();
    return (items ?? []).filter((i) =>
      (!status || i.status === status)
      && (!category || i.category === category)
      && (!q || [i.tagNumber, i.name, i.serialNumber, i.location, i.orgUnitName, i.holder?.staffName, i.holder?.staffNumber]
        .some((v) => v?.toLowerCase().includes(q))));
  }, [items, search, status, category]);

  const issuedCount = items?.filter((i) => i.status === 'ISSUED').length ?? 0;
  const overdueCount = items?.filter((i) => i.holder?.overdue).length ?? 0;

  return (
    <Box>
      <PageHeader
        title="University property"
        subtitle="Laptops, phones, keys, vehicles and other items the university owns, and who holds them"
        actions={<Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing(null)}>Add property</Button>}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}

      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }}>
        <Tab value="register" label="Register" />
        <Tab value="staff" label="By staff member" />
      </Tabs>

      {tab === 'register' && (
        <>
          {items && items.length > 0 && (
            <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
              {items.length} item{items.length === 1 ? '' : 's'} · {issuedCount} issued
              {overdueCount > 0 && ` · ${overdueCount} overdue for return`}
            </Typography>
          )}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ mb: 2 }}>
            <TextField
              size="small" placeholder="Search tag, name, serial, holder…" value={search} sx={{ flex: 1 }}
              onChange={(e) => setSearch(e.target.value)}
              slotProps={{ input: { startAdornment: <InputAdornment position="start"><SearchIcon fontSize="small" /></InputAdornment> } }}
            />
            <TextField select size="small" label="Status" value={status} sx={{ minWidth: 160 }}
              onChange={(e) => setStatus(e.target.value as PropertyStatus | '')}>
              <MenuItem value="">All</MenuItem>
              {STATUSES.map((s) => <MenuItem key={s} value={s}>{STATUS[s].label}</MenuItem>)}
            </TextField>
            <TextField select size="small" label="Category" value={category} sx={{ minWidth: 160 }}
              onChange={(e) => setCategory(e.target.value as PropertyCategory | '')}>
              <MenuItem value="">All</MenuItem>
              {CATEGORIES.map((c) => <MenuItem key={c} value={c}>{CATEGORY[c]}</MenuItem>)}
            </TextField>
          </Stack>

          {items === null && !error && <LoadingState />}
          {items?.length === 0 && (
            <EmptyState
              icon={<InventoryIcon />}
              title="No property recorded yet"
              description="Add laptops, phones, keys, vehicles and other items so you can issue them to staff."
            />
          )}
          {items && items.length > 0 && (
            <TableContainer component={Paper}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Tag</TableCell>
                    <TableCell>Item</TableCell>
                    <TableCell>Condition</TableCell>
                    <TableCell>Status</TableCell>
                    <TableCell>Held by / location</TableCell>
                    <TableCell align="right">Value (₦)</TableCell>
                    <TableCell align="right" />
                  </TableRow>
                </TableHead>
                <TableBody>
                  {shown.map((i) => (
                    <TableRow key={i.id} hover>
                      <TableCell>{i.tagNumber}</TableCell>
                      <TableCell>
                        {i.name}
                        <Typography variant="caption" display="block" color="text.secondary">
                          {CATEGORY[i.category]}{i.serialNumber && ` · S/N ${i.serialNumber}`}
                        </Typography>
                      </TableCell>
                      <TableCell>{CONDITION[i.condition]}</TableCell>
                      <TableCell>
                        <Chip size="small" label={STATUS[i.status].label} color={STATUS[i.status].color} />
                        {i.holder?.overdue && <Chip size="small" label="Overdue" color="error" sx={{ ml: 0.5 }} />}
                      </TableCell>
                      <TableCell>
                        {i.holder ? (
                          <>
                            {i.holder.staffName} ({i.holder.staffNumber})
                            <Typography variant="caption" display="block" color="text.secondary">
                              Since {formatDate(i.holder.issuedOn)}
                              {i.holder.expectedReturnOn && ` · due back ${formatDate(i.holder.expectedReturnOn)}`}
                            </Typography>
                          </>
                        ) : [i.orgUnitName, i.location].filter(Boolean).join(' · ') || '—'}
                      </TableCell>
                      <TableCell align="right">{formatMoney(i.purchaseValue) || '—'}</TableCell>
                      <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                        {i.status === 'IN_STORE' && <Button size="small" onClick={() => setIssuing(i)}>Issue</Button>}
                        {i.status === 'ISSUED' && <Button size="small" onClick={() => setReturning(i)}>Return</Button>}
                        <Tooltip title="History">
                          <IconButton size="small" aria-label={`History of ${i.tagNumber}`} onClick={() => setHistory(i)}>
                            <HistoryIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                        <Tooltip title="Edit">
                          <IconButton size="small" aria-label={`Edit ${i.tagNumber}`} onClick={() => setEditing(i)}>
                            <EditIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                        {i.status !== 'ISSUED' && (
                          <Tooltip title="Delete">
                            <IconButton size="small" aria-label={`Delete ${i.tagNumber}`} onClick={() => remove(i)}>
                              <DeleteIcon fontSize="small" />
                            </IconButton>
                          </Tooltip>
                        )}
                      </TableCell>
                    </TableRow>
                  ))}
                  {shown.length === 0 && (
                    <TableRow><TableCell colSpan={7}>No items match these filters.</TableCell></TableRow>
                  )}
                </TableBody>
              </Table>
            </TableContainer>
          )}
        </>
      )}

      {tab === 'staff' && <StaffHistory staff={options.staff} />}

      <ItemDialog open={editing !== undefined} item={editing ?? null} options={options}
        onClose={() => setEditing(undefined)} onSaved={saved} />
      <IssueDialog item={issuing} options={options} onClose={() => setIssuing(null)} onSaved={saved} />
      <ReturnDialog item={returning} onClose={() => setReturning(null)} onSaved={saved} />
      <ItemHistoryDialog item={history} onClose={() => setHistory(null)} />
    </Box>
  );
}

/** Everything one staff member has held, current items first. */
function StaffHistory({ staff }: { staff: StaffOption[] }) {
  const [person, setPerson] = useState<StaffOption | null>(null);
  const [rows, setRows] = useState<Assignment[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!person) return;
    setRows(null);
    setError(null);
    httpClient
      .get<Assignment[]>(`/api/property/staff/${person.id}/history`)
      .then((r) => setRows(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load their property.')));
  }, [person]);

  const held = rows?.filter((a) => !a.returnedOn).length ?? 0;

  return (
    <Box>
      <Autocomplete
        sx={{ maxWidth: 480, mb: 2 }}
        options={staff}
        value={person}
        getOptionLabel={(s) => `${s.staffName} (${s.staffNumber})${s.unitName ? ` · ${s.unitName}` : ''}`}
        isOptionEqualToValue={(a, b) => a.id === b.id}
        onChange={(_, v) => setPerson(v)}
        renderInput={(params) => <TextField {...params} label="Staff member" />}
      />
      {error && <Alert severity="error">{error}</Alert>}
      {person && rows === null && !error && <LoadingState rows={3} />}
      {rows && rows.length === 0 && <EmptyState bare title={`${person?.staffName} has never been issued university property.`} />}
      {rows && rows.length > 0 && (
        <>
          <Typography variant="body2" sx={{ mb: 1 }}>
            {held > 0 ? `Holds ${held} item${held === 1 ? '' : 's'} now.` : 'Holds nothing now.'}
          </Typography>
          <TableContainer component={Paper}><AssignmentTable rows={rows} show="item" /></TableContainer>
        </>
      )}
    </Box>
  );
}
