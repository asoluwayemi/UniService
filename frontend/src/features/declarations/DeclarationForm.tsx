import {
  Box, Button, Card, CardContent, IconButton, MenuItem, Stack, Table, TableBody, TableCell, TableHead, TableRow, TextField,
  Tooltip, Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/DeleteOutline';
import {
  SECTIONS, displayValue, formatMoney, rowProblems, type DeclarationContent, type FieldDef, type SectionDef,
} from './types';

type Value = string | number | boolean | null;
type Row = Record<string, Value>;

function emptyRow(section: SectionDef): Row {
  return Object.fromEntries(section.fields.map((f) => [f.key, f.type === 'yesno' ? false : null]));
}

function FieldInput({ field, value, onChange }: { field: FieldDef; value: Value; onChange: (v: Value) => void }) {
  const common = { label: field.label, size: 'small' as const, required: field.required, fullWidth: true };
  if (field.type === 'select') {
    return (
      <TextField select {...common} value={value ?? ''} onChange={(e) => onChange(e.target.value || null)}>
        {!field.required && <MenuItem value="">—</MenuItem>}
        {Object.entries(field.options ?? {}).map(([k, label]) => <MenuItem key={k} value={k}>{label}</MenuItem>)}
      </TextField>
    );
  }
  if (field.type === 'yesno') {
    return (
      <TextField select {...common} value={value ? 'yes' : 'no'} onChange={(e) => onChange(e.target.value === 'yes')}>
        <MenuItem value="no">No</MenuItem>
        <MenuItem value="yes">Yes</MenuItem>
      </TextField>
    );
  }
  if (field.type === 'money' || field.type === 'year') {
    return (
      <TextField
        {...common}
        type="number"
        value={value ?? ''}
        onChange={(e) => onChange(e.target.value === '' ? null : Number(e.target.value))}
        slotProps={{ htmlInput: field.type === 'year' ? { min: 1900, max: 2100 } : { min: 0, step: '0.01' } }}
      />
    );
  }
  if (field.type === 'date') {
    return (
      <TextField {...common} type="date" value={value ?? ''} onChange={(e) => onChange(e.target.value || null)}
        slotProps={{ inputLabel: { shrink: true } }} />
    );
  }
  return (
    <TextField {...common} value={value ?? ''} onChange={(e) => onChange(e.target.value)}
      slotProps={{ htmlInput: { maxLength: field.maxLength } }} />
  );
}

/** The declaration as a form the staff member fills in. */
export function DeclarationEditor({ content, onChange, giftThreshold }: {
  content: DeclarationContent;
  onChange: (c: DeclarationContent) => void;
  giftThreshold: number | null;
}) {
  function setRows(section: SectionDef, rows: Row[]) {
    onChange({ ...content, [section.key]: rows });
  }
  return (
    <Stack spacing={2}>
      {SECTIONS.map((s) => {
        const rows = content[s.key] as Row[];
        return (
          <Card key={s.key} variant="outlined">
            <CardContent>
              <Typography variant="overline" color="text.secondary">{s.group}</Typography>
              <Typography variant="h6" component="h3">{s.title}</Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
                {s.help}
                {s.key === 'gifts' && giftThreshold != null && ` Threshold: ${formatMoney(giftThreshold)}.`}
              </Typography>
              <Stack spacing={1.5}>
                {rows.map((r, idx) => {
                  const problems = rowProblems(s, r).filter((p) => !p.endsWith('is required'));
                  return (
                    <Box key={idx} sx={{ p: 1.5, border: 1, borderColor: 'divider', borderRadius: 1 }}>
                      <Stack direction={{ xs: 'column', md: 'row' }} spacing={1} alignItems={{ md: 'flex-start' }}>
                        {s.fields.map((f) => (
                          <FieldInput key={f.key} field={f} value={r[f.key] ?? null}
                            onChange={(v) => setRows(s, rows.map((x, i) => (i === idx ? { ...x, [f.key]: v } : x)))} />
                        ))}
                        <Tooltip title="Remove">
                          <IconButton aria-label={`Remove ${s.title} entry ${idx + 1}`}
                            onClick={() => setRows(s, rows.filter((_, i) => i !== idx))}>
                            <DeleteIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                      </Stack>
                      {problems.map((p) => <Typography key={p} variant="caption" color="error">{p}</Typography>)}
                    </Box>
                  );
                })}
                {rows.length === 0 && <Typography variant="body2" color="text.secondary">Nothing to declare.</Typography>}
                <Box>
                  <Button size="small" startIcon={<AddIcon />} onClick={() => setRows(s, [...rows, emptyRow(s)])}
                    disabled={rows.length >= 50}>
                    Add to {s.title.toLowerCase()}
                  </Button>
                </Box>
              </Stack>
            </CardContent>
          </Card>
        );
      })}
      <Card variant="outlined">
        <CardContent>
          <Typography variant="overline" color="text.secondary">Conflicts of interest</Typography>
          <Typography variant="h6" component="h3" gutterBottom>Anything else</Typography>
          <TextField
            label="Any other interest that could conflict with your duties"
            value={content.otherConflicts ?? ''}
            onChange={(e) => onChange({ ...content, otherConflicts: e.target.value })}
            fullWidth multiline minRows={2}
            slotProps={{ htmlInput: { maxLength: 2000 } }}
          />
        </CardContent>
      </Card>
    </Stack>
  );
}

/** The declaration, read-only: for submitted versions and for reviewers. */
export function DeclarationContentView({ content, giftThreshold }: { content: DeclarationContent; giftThreshold: number | null }) {
  return (
    <Stack spacing={2}>
      {SECTIONS.map((s) => {
        const rows = content[s.key] as Row[];
        return (
          <Box key={s.key}>
            <Typography variant="subtitle1" component="h3" fontWeight={600}>
              {s.title}
              {s.key === 'gifts' && giftThreshold != null && (
                <Typography component="span" variant="caption" color="text.secondary"> (over {formatMoney(giftThreshold)})</Typography>
              )}
            </Typography>
            {rows.length === 0 ? (
              <Typography variant="body2" color="text.secondary">None declared.</Typography>
            ) : (
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>{s.fields.map((f) => <TableCell key={f.key}>{f.label}</TableCell>)}</TableRow>
                  </TableHead>
                  <TableBody>
                    {rows.map((r, i) => (
                      <TableRow key={i}>
                        {s.fields.map((f) => <TableCell key={f.key}>{displayValue(f, r[f.key])}</TableCell>)}
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            )}
          </Box>
        );
      })}
      <Box>
        <Typography variant="subtitle1" component="h3" fontWeight={600}>Other conflicts of interest</Typography>
        <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }} color={content.otherConflicts ? 'text.primary' : 'text.secondary'}>
          {content.otherConflicts || 'None declared.'}
        </Typography>
      </Box>
    </Stack>
  );
}
