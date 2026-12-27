import { useState, type ReactNode } from 'react';
import {
  Box, Button, Card, CardContent, Stack, Table, TableBody, TableCell, TableContainer, TableHead, TableRow,
  ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import { useTheme } from '@mui/material/styles';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import { display, downloadCsv, SUPPRESSED, type Column, type Row } from './types';

/** Series colours: the university's primary colour first, then the theme's status hues, all readable on white. */
export function useSeriesColours(): string[] {
  const theme = useTheme();
  return [theme.palette.primary.main, '#0086c9', '#dc6803', '#079455', '#7a5af8', '#475467', '#d92d20', '#0e9384', '#c11574', '#854a0e'];
}

/** A round axis maximum (1, 2, 2.5 or 5 times a power of ten) at or above the largest value. */
export function niceMax(value: number): number {
  if (value <= 0) return 1;
  const power = 10 ** Math.floor(Math.log10(value));
  for (const step of [1, 2, 2.5, 5, 10]) if (step * power >= value) return step * power;
  return 10 * power;
}

function shortNumber(v: number): string {
  if (Math.abs(v) >= 1_000_000) return `${+(v / 1_000_000).toFixed(1)}M`;
  if (Math.abs(v) >= 10_000) return `${+(v / 1_000).toFixed(0)}k`;
  if (Math.abs(v) >= 1_000) return `${+(v / 1_000).toFixed(1)}k`;
  return `${+v.toFixed(1)}`;
}

// ---- horizontal bars (labels stay readable at phone width) ----

export interface BarDatum { label: string; value: number | null; suppressed?: boolean }

export function BarList({ data, colour, format = (v: number) => v.toLocaleString() }: { data: BarDatum[]; colour?: string; format?: (v: number) => string }) {
  const [primary] = useSeriesColours();
  const max = Math.max(1, ...data.map((d) => d.value ?? 0));
  if (data.length === 0) return <Typography variant="body2" color="text.secondary">No data for these filters.</Typography>;
  return (
    <Stack spacing={1} aria-hidden>
      {data.map((d) => (
        <Box key={d.label} sx={{ display: 'grid', gridTemplateColumns: 'minmax(90px, 38%) 1fr auto', alignItems: 'center', gap: 1 }}>
          <Typography variant="body2" noWrap title={d.label}>{d.label}</Typography>
          <Box sx={{ height: 14, bgcolor: 'action.hover', borderRadius: 1, overflow: 'hidden' }}>
            {d.suppressed ? (
              <Box sx={{ height: '100%', width: '12%', backgroundImage: `repeating-linear-gradient(45deg, ${colour ?? primary} 0 3px, transparent 3px 6px)`, opacity: 0.5 }} />
            ) : (
              <Box sx={{ height: '100%', width: `${((d.value ?? 0) / max) * 100}%`, bgcolor: colour ?? primary, borderRadius: 1, minWidth: (d.value ?? 0) > 0 ? 3 : 0 }} />
            )}
          </Box>
          <Typography variant="body2" sx={{ minWidth: 40, textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
            {d.suppressed ? SUPPRESSED : format(d.value ?? 0)}
          </Typography>
        </Box>
      ))}
    </Stack>
  );
}

// ---- line chart ----

const W = 640;
const H = 240;
const PAD = { left: 48, right: 12, top: 12, bottom: 30 };

function labelEvery(n: number, maxLabels = 8): number {
  return Math.max(1, Math.ceil(n / maxLabels));
}

export function LineChart({ labels, values, title, colour }: { labels: string[]; values: number[]; title: string; colour?: string }) {
  const [primary] = useSeriesColours();
  const c = colour ?? primary;
  if (values.length === 0) return <Typography variant="body2" color="text.secondary">No data for these filters.</Typography>;
  const max = niceMax(Math.max(...values));
  const iw = W - PAD.left - PAD.right;
  const ih = H - PAD.top - PAD.bottom;
  const x = (i: number) => PAD.left + (values.length === 1 ? iw / 2 : (i / (values.length - 1)) * iw);
  const y = (v: number) => PAD.top + ih - (v / max) * ih;
  const path = values.map((v, i) => `${i === 0 ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`).join(' ');
  const area = `${path} L${x(values.length - 1).toFixed(1)},${y(0)} L${x(0).toFixed(1)},${y(0)} Z`;
  const every = labelEvery(labels.length);
  return (
    <Box component="svg" viewBox={`0 0 ${W} ${H}`} role="img" aria-label={title} sx={{ width: '100%', height: 'auto', display: 'block' }}>
      <title>{title}</title>
      {[0, 0.25, 0.5, 0.75, 1].map((f) => (
        <g key={f}>
          <line x1={PAD.left} x2={W - PAD.right} y1={y(max * f)} y2={y(max * f)} stroke="#e4e7ec" />
          <text x={PAD.left - 6} y={y(max * f) + 4} textAnchor="end" fontSize="11" fill="#667085">{shortNumber(max * f)}</text>
        </g>
      ))}
      <path d={area} fill={c} opacity={0.08} />
      <path d={path} fill="none" stroke={c} strokeWidth={2.5} strokeLinejoin="round" />
      {labels.map((l, i) => (i % every === 0 || i === labels.length - 1) && (
        <text key={l} x={x(i)} y={H - 10} textAnchor="middle" fontSize="11" fill="#667085">{l}</text>
      ))}
    </Box>
  );
}

// ---- column chart (grouped or stacked) ----

export interface Series { name: string; values: number[] }

export function ColumnChart({ categories, series, title, stacked = false, format = shortNumber }: {
  categories: string[]; series: Series[]; title: string; stacked?: boolean; format?: (v: number) => string;
}) {
  const colours = useSeriesColours();
  if (categories.length === 0 || series.length === 0) return <Typography variant="body2" color="text.secondary">No data for these filters.</Typography>;
  const totals = categories.map((_, i) => (stacked ? series.reduce((s, x) => s + (x.values[i] ?? 0), 0) : Math.max(...series.map((x) => x.values[i] ?? 0))));
  const max = niceMax(Math.max(...totals));
  const iw = W - PAD.left - PAD.right;
  const ih = H - PAD.top - PAD.bottom;
  const band = iw / categories.length;
  const barW = Math.max(2, band * 0.7);
  const y = (v: number) => PAD.top + ih - (v / max) * ih;
  const every = labelEvery(categories.length);
  return (
    <Box>
      <Box component="svg" viewBox={`0 0 ${W} ${H}`} role="img" aria-label={title} sx={{ width: '100%', height: 'auto', display: 'block' }}>
        <title>{title}</title>
        {[0, 0.25, 0.5, 0.75, 1].map((f) => (
          <g key={f}>
            <line x1={PAD.left} x2={W - PAD.right} y1={y(max * f)} y2={y(max * f)} stroke="#e4e7ec" />
            <text x={PAD.left - 6} y={y(max * f) + 4} textAnchor="end" fontSize="11" fill="#667085">{format(max * f)}</text>
          </g>
        ))}
        {categories.map((cat, i) => {
          const x0 = PAD.left + i * band + (band - barW) / 2;
          let base = 0;
          return (
            <g key={cat}>
              {series.map((s, j) => {
                const v = s.values[i] ?? 0;
                if (stacked) {
                  const rect = <rect key={s.name} x={x0} width={barW} y={y(base + v)} height={Math.max(0, y(base) - y(base + v))} fill={colours[j % colours.length]} />;
                  base += v;
                  return rect;
                }
                const w = barW / series.length;
                return <rect key={s.name} x={x0 + j * w} width={Math.max(1, w - 1)} y={y(v)} height={Math.max(0, y(0) - y(v))} fill={colours[j % colours.length]} rx={1} />;
              })}
              {(i % every === 0 || i === categories.length - 1) && (
                <text x={x0 + barW / 2} y={H - 10} textAnchor="middle" fontSize="11" fill="#667085">{cat}</text>
              )}
            </g>
          );
        })}
      </Box>
      {series.length > 1 && <Legend names={series.map((s) => s.name)} />}
    </Box>
  );
}

export function Legend({ names }: { names: string[] }) {
  const colours = useSeriesColours();
  return (
    <Stack direction="row" flexWrap="wrap" useFlexGap spacing={1.5} sx={{ mt: 1 }}>
      {names.map((n, i) => (
        <Stack key={n} direction="row" spacing={0.75} alignItems="center">
          <Box sx={{ width: 10, height: 10, borderRadius: 0.5, bgcolor: colours[i % colours.length] }} />
          <Typography variant="caption">{n}</Typography>
        </Stack>
      ))}
    </Stack>
  );
}

// ---- the card every chart sits in: chart or table, and CSV ----

export function DataTable({ columns, rows, caption }: { columns: Column[]; rows: Row[]; caption: string }) {
  return (
    <TableContainer sx={{ maxHeight: 360 }}>
      <Table size="small" stickyHeader aria-label={caption}>
        <TableHead>
          <TableRow>{columns.map((c) => <TableCell key={c.key} align={c.numeric ? 'right' : 'left'}>{c.label}</TableCell>)}</TableRow>
        </TableHead>
        <TableBody>
          {rows.map((r, i) => (
            <TableRow key={i}>
              {columns.map((c) => <TableCell key={c.key} align={c.numeric ? 'right' : 'left'}>{display(r[c.key] ?? null)}</TableCell>)}
            </TableRow>
          ))}
          {rows.length === 0 && <TableRow><TableCell colSpan={columns.length}>No data for these filters.</TableCell></TableRow>}
        </TableBody>
      </Table>
    </TableContainer>
  );
}

export function ChartCard({ title, subtitle, columns, rows, csvName, children, tableOnly = false }: {
  title: string; subtitle?: ReactNode; columns: Column[]; rows: Row[]; csvName: string; children?: ReactNode; tableOnly?: boolean;
}) {
  const [view, setView] = useState<'chart' | 'table'>(tableOnly ? 'table' : 'chart');
  return (
    <Card component="section" aria-label={title} sx={{ height: '100%' }}>
      <CardContent>
        <Stack direction="row" alignItems="flex-start" justifyContent="space-between" flexWrap="wrap" useFlexGap spacing={1} sx={{ mb: 1.5 }}>
          <Box sx={{ minWidth: 0 }}>
            <Typography variant="subtitle1" component="h2">{title}</Typography>
            {subtitle && <Typography variant="caption" color="text.secondary" component="div">{subtitle}</Typography>}
          </Box>
          <Stack direction="row" spacing={1} alignItems="center">
            {!tableOnly && (
              <ToggleButtonGroup size="small" exclusive value={view} onChange={(_, v) => v && setView(v)} aria-label={`${title} view`}>
                <ToggleButton value="chart">Chart</ToggleButton>
                <ToggleButton value="table">Table</ToggleButton>
              </ToggleButtonGroup>
            )}
            <Button size="small" startIcon={<DownloadIcon fontSize="small" />} onClick={() => downloadCsv(csvName, columns, rows)}
              aria-label={`Download ${title} as CSV`}>
              CSV
            </Button>
          </Stack>
        </Stack>
        {view === 'chart' && !tableOnly ? children : <DataTable columns={columns} rows={rows} caption={title} />}
      </CardContent>
    </Card>
  );
}
