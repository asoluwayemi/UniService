import { useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { LoadingState } from '../../components/PageStates';
import { AssignmentTable } from './AssignmentTable';
import {
  CATEGORIES, CATEGORY, CONDITION, CONDITIONS, EDITABLE_STATUSES, STATUS, errorMessage, formatDate, today,
  type Assignment, type Options, type PropertyCategory, type PropertyCondition, type PropertyItem, type PropertyStatus,
} from './types';

interface ItemForm {
  tagNumber: string;
  name: string;
  category: PropertyCategory;
  serialNumber: string;
  description: string;
  condition: PropertyCondition;
  location: string;
  orgUnitId: number | null;
  purchaseDate: string;
  purchaseValue: string;
  status: PropertyStatus;
}

function formFor(item: PropertyItem | null): ItemForm {
  return {
    tagNumber: item?.tagNumber ?? '',
    name: item?.name ?? '',
    category: item?.category ?? 'LAPTOP',
    serialNumber: item?.serialNumber ?? '',
    description: item?.description ?? '',
    condition: item?.condition ?? 'NEW',
    location: item?.location ?? '',
    orgUnitId: item?.orgUnitId ?? null,
    purchaseDate: item?.purchaseDate ?? '',
    purchaseValue: item?.purchaseValue == null ? '' : String(item.purchaseValue),
    status: item?.status ?? 'IN_STORE',
  };
}

/** Add an item to the register, or edit one (null item = add). */
export function ItemDialog({ open, item, options, onClose, onSaved }: {
  open: boolean; item: PropertyItem | null; options: Options; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [form, setForm] = useState<ItemForm>(formFor(item));
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (open) {
      setForm(formFor(item));
      setError(null);
    }
  }, [open, item]);

  const issued = item?.status === 'ISSUED';
  const unit = options.units.find((u) => u.id === form.orgUnitId) ?? null;

  async function save() {
    setSaving(true);
    setError(null);
    const body = {
      ...form,
      purchaseDate: form.purchaseDate || null,
      purchaseValue: form.purchaseValue === '' ? null : Number(form.purchaseValue),
      status: issued ? null : form.status,
    };
    try {
      if (item) await httpClient.put(`/api/property/items/${item.id}`, body);
      else await httpClient.post('/api/property/items', body);
      onSaved(item ? `${form.tagNumber} updated.` : `${form.tagNumber} added to the register.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not save the item.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={open} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>{item ? `Edit ${item.tagNumber}` : 'Add property'}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Tag number" required value={form.tagNumber}
              onChange={(e) => setForm({ ...form, tagNumber: e.target.value })} sx={{ flex: 1 }} />
            <TextField select label="Category" value={form.category}
              onChange={(e) => setForm({ ...form, category: e.target.value as PropertyCategory })} sx={{ flex: 1 }}>
              {CATEGORIES.map((c) => <MenuItem key={c} value={c}>{CATEGORY[c]}</MenuItem>)}
            </TextField>
          </Stack>
          <TextField label="Name" required value={form.name} placeholder="e.g. Dell Latitude 5420"
            onChange={(e) => setForm({ ...form, name: e.target.value })} />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField label="Serial number" value={form.serialNumber}
              onChange={(e) => setForm({ ...form, serialNumber: e.target.value })} sx={{ flex: 1 }} />
            <TextField select label="Condition" value={form.condition}
              onChange={(e) => setForm({ ...form, condition: e.target.value as PropertyCondition })} sx={{ flex: 1 }}>
              {CONDITIONS.map((c) => <MenuItem key={c} value={c}>{CONDITION[c]}</MenuItem>)}
            </TextField>
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <Autocomplete
              sx={{ flex: 1 }}
              options={options.units}
              value={unit}
              getOptionLabel={(u) => u.name}
              isOptionEqualToValue={(a, b) => a.id === b.id}
              onChange={(_, v) => setForm({ ...form, orgUnitId: v?.id ?? null })}
              renderInput={(params) => <TextField {...params} label="Unit" />}
            />
            <TextField label="Location" value={form.location} placeholder="e.g. Senate building, room 12"
              onChange={(e) => setForm({ ...form, location: e.target.value })} sx={{ flex: 1 }} />
          </Stack>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField type="date" label="Purchase date" value={form.purchaseDate}
              onChange={(e) => setForm({ ...form, purchaseDate: e.target.value })}
              slotProps={{ inputLabel: { shrink: true } }} sx={{ flex: 1 }} />
            <TextField type="number" label="Purchase value (₦)" value={form.purchaseValue}
              onChange={(e) => setForm({ ...form, purchaseValue: e.target.value })}
              slotProps={{ htmlInput: { min: 0, step: '0.01' } }} sx={{ flex: 1 }} />
          </Stack>
          {issued ? (
            <Alert severity="info">This item is with {item?.holder?.staffName}. Record its return to change its status.</Alert>
          ) : (
            <TextField select label="Status" value={form.status}
              onChange={(e) => setForm({ ...form, status: e.target.value as PropertyStatus })}
              helperText="To give the item to someone, save it in store and use Issue.">
              {EDITABLE_STATUSES.map((s) => <MenuItem key={s} value={s}>{STATUS[s].label}</MenuItem>)}
            </TextField>
          )}
          <TextField label="Description" multiline minRows={2} value={form.description}
            onChange={(e) => setForm({ ...form, description: e.target.value })} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || !form.tagNumber.trim() || !form.name.trim()}>
          {item ? 'Save changes' : 'Add item'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/** Give an item in store to a staff member. */
export function IssueDialog({ item, options, onClose, onSaved }: {
  item: PropertyItem | null; options: Options; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [staffId, setStaffId] = useState<number | null>(null);
  const [issuedOn, setIssuedOn] = useState(today());
  const [condition, setCondition] = useState<PropertyCondition>('GOOD');
  const [expected, setExpected] = useState('');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (item) {
      setStaffId(null);
      setIssuedOn(today());
      setCondition(item.condition);
      setExpected('');
      setNotes('');
      setError(null);
    }
  }, [item]);

  const staff = options.staff.find((s) => s.id === staffId) ?? null;

  async function save() {
    if (!item || staffId === null) return;
    setSaving(true);
    setError(null);
    try {
      await httpClient.post(`/api/property/items/${item.id}/issue`, {
        staffProfileId: staffId, issuedOn, conditionOut: condition, expectedReturnOn: expected || null, notes: notes || null,
      });
      onSaved(`${item.tagNumber} issued to ${staff?.staffName}.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not issue the item.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={item !== null} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>Issue {item?.name} ({item?.tagNumber})</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Autocomplete
            options={options.staff}
            value={staff}
            getOptionLabel={(s) => `${s.staffName} (${s.staffNumber})${s.unitName ? ` · ${s.unitName}` : ''}`}
            isOptionEqualToValue={(a, b) => a.id === b.id}
            onChange={(_, v) => setStaffId(v?.id ?? null)}
            renderInput={(params) => <TextField {...params} label="Staff member" required />}
          />
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField type="date" label="Date issued" value={issuedOn} onChange={(e) => setIssuedOn(e.target.value)}
              slotProps={{ inputLabel: { shrink: true } }} sx={{ flex: 1 }} />
            <TextField select label="Condition out" value={condition}
              onChange={(e) => setCondition(e.target.value as PropertyCondition)} sx={{ flex: 1 }}>
              {CONDITIONS.map((c) => <MenuItem key={c} value={c}>{CONDITION[c]}</MenuItem>)}
            </TextField>
          </Stack>
          <TextField type="date" label="Expected return" value={expected} onChange={(e) => setExpected(e.target.value)}
            helperText="Leave empty if it stays with them while in post." slotProps={{ inputLabel: { shrink: true } }} />
          <TextField label="Notes" multiline minRows={2} value={notes} onChange={(e) => setNotes(e.target.value)}
            placeholder="e.g. With charger and bag" />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save} disabled={saving || staffId === null || !issuedOn}>Issue item</Button>
      </DialogActions>
    </Dialog>
  );
}

type Outcome = 'IN_STORE' | 'UNDER_REPAIR' | 'LOST';

/** Record that an issued item came back (or could not be handed back). */
export function ReturnDialog({ item, onClose, onSaved }: {
  item: PropertyItem | null; onClose: () => void; onSaved: (message: string) => void;
}) {
  const [returnedOn, setReturnedOn] = useState(today());
  const [condition, setCondition] = useState<PropertyCondition | ''>('');
  const [outcome, setOutcome] = useState<Outcome>('IN_STORE');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    if (item) {
      setReturnedOn(today());
      setCondition('');
      setOutcome('IN_STORE');
      setNotes('');
      setError(null);
    }
  }, [item]);

  const lost = outcome === 'LOST';

  async function save() {
    if (!item) return;
    setSaving(true);
    setError(null);
    try {
      await httpClient.post(`/api/property/items/${item.id}/return`, {
        returnedOn, conditionIn: condition || null, outcome, notes: notes || null,
      });
      onSaved(lost ? `${item.tagNumber} recorded lost.` : `${item.tagNumber} returned.`);
    } catch (e) {
      setError(errorMessage(e, 'Could not record the return.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open={item !== null} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>Return {item?.name} ({item?.tagNumber})</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          {item?.holder && (
            <Typography variant="body2">
              With {item.holder.staffName} since {formatDate(item.holder.issuedOn)}.
            </Typography>
          )}
          <TextField select label="What happens to it" value={outcome} onChange={(e) => setOutcome(e.target.value as Outcome)}>
            <MenuItem value="IN_STORE">Returned to store</MenuItem>
            <MenuItem value="UNDER_REPAIR">Returned and sent for repair</MenuItem>
            <MenuItem value="LOST">Not handed back: record it lost</MenuItem>
          </TextField>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2}>
            <TextField type="date" label={lost ? 'Date recorded' : 'Date returned'} value={returnedOn}
              onChange={(e) => setReturnedOn(e.target.value)} slotProps={{ inputLabel: { shrink: true } }} sx={{ flex: 1 }} />
            {!lost && (
              <TextField select label="Condition in" required value={condition}
                onChange={(e) => setCondition(e.target.value as PropertyCondition)} sx={{ flex: 1 }}>
                {CONDITIONS.map((c) => <MenuItem key={c} value={c}>{CONDITION[c]}</MenuItem>)}
              </TextField>
            )}
          </Stack>
          <TextField label="Notes" multiline minRows={2} value={notes} onChange={(e) => setNotes(e.target.value)} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" color={lost ? 'error' : 'primary'} onClick={save}
          disabled={saving || !returnedOn || (!lost && !condition)}>
          {lost ? 'Record lost' : 'Record return'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}

/** Everyone who has held an item. */
export function ItemHistoryDialog({ item, onClose }: { item: PropertyItem | null; onClose: () => void }) {
  const [rows, setRows] = useState<Assignment[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!item) return;
    setRows(null);
    setError(null);
    httpClient
      .get<Assignment[]>(`/api/property/items/${item.id}/history`)
      .then((r) => setRows(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load the history.')));
  }, [item]);

  return (
    <Dialog open={item !== null} onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle>History of {item?.name} ({item?.tagNumber})</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error">{error}</Alert>}
        {rows === null && !error && <LoadingState rows={3} />}
        {rows?.length === 0 && <Typography color="text.secondary">This item has never been issued.</Typography>}
        {rows && rows.length > 0 && <AssignmentTable rows={rows} show="staff" />}
      </DialogContent>
      <DialogActions><Button onClick={onClose}>Close</Button></DialogActions>
    </Dialog>
  );
}
