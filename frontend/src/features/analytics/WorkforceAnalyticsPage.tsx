import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { Alert, Box, Card, CardContent, Grid, MenuItem, Paper, Stack, TextField, Typography } from '@mui/material';
import { PageHeader } from '../../components/PageHeader';
import { LoadingState } from '../../components/PageStates';
import { httpClient } from '../../app/httpClient';
import { BarList, ChartCard, ColumnChart, LineChart, type BarDatum } from './Charts';
import {
  count, money, unitTree, type Column, type Row, type Slice, type UnitBreakdown, type UnitOption, type WorkforceAnalytics,
} from './types';

function isoDate(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
}

function defaultFrom(): string {
  return `${new Date().getFullYear() - 3}-01-01`;
}

function sliceBars(slices: Slice[]): BarDatum[] {
  return slices.map((s) => ({ label: s.label, value: s.count, suppressed: s.suppressed }));
}

function sliceRows(slices: Slice[]): Row[] {
  return slices.map((s) => ({ label: s.label, count: count(s.count, s.suppressed) }));
}

const SLICE_COLUMNS = (what: string): Column[] => [{ key: 'label', label: what }, { key: 'count', label: 'Staff', numeric: true }];

function breakdownColumns(keys: string[], labels: (k: string) => string): Column[] {
  return [{ key: 'unit', label: 'Unit' }, ...keys.map((k) => ({ key: k, label: labels(k), numeric: true })), { key: 'total', label: 'Total', numeric: true }];
}

function breakdownRows(rows: UnitBreakdown[]): Row[] {
  return rows.map((b) => {
    const r: Row = { unit: b.unitName, total: count(b.total, b.totalSuppressed) };
    for (const c of b.cells) r[c.key] = count(c.count, c.suppressed);
    return r;
  });
}

function titleCase(key: string): string {
  if (key.toUpperCase() !== key) return key;
  const s = key.toLowerCase().replace(/_/g, ' ');
  return s.charAt(0).toUpperCase() + s.slice(1);
}

function shortMonth(ym: string): string {
  const [y, m] = ym.split('-');
  return `${['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'][Number(m) - 1]} ${y.slice(2)}`;
}

function Stat({ value, label }: { value: string; label: string }) {
  return (
    <Card sx={{ flex: '1 1 150px' }}>
      <CardContent>
        <Typography variant="h4" component="p">{value}</Typography>
        <Typography variant="body2" color="text.secondary">{label}</Typography>
      </CardContent>
    </Card>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Box component="section" sx={{ mb: 3 }}>
      <Typography variant="h6" component="h2" sx={{ mb: 1.5 }}>{title}</Typography>
      <Grid container spacing={2}>{children}</Grid>
    </Box>
  );
}

const half = { xs: 12, md: 6 } as const;
const full = { xs: 12 } as const;

export function WorkforceAnalyticsPage() {
  const [units, setUnits] = useState<UnitOption[]>([]);
  const [unitId, setUnitId] = useState<string>('');
  const [category, setCategory] = useState<string>('');
  const [from, setFrom] = useState<string>(defaultFrom);
  const [to, setTo] = useState<string>(() => isoDate(new Date()));
  const [data, setData] = useState<WorkforceAnalytics | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    httpClient.get<UnitOption[]>('/api/analytics/units').then((r) => setUnits(r.data)).catch(() => setUnits([]));
  }, []);

  const rangeOk = from !== '' && to !== '' && from <= to;

  useEffect(() => {
    if (!rangeOk) return;
    let live = true;
    setLoading(true);
    setError(null);
    const params: Record<string, string> = { from, to };
    if (unitId) params.unitId = unitId;
    if (category) params.category = category;
    httpClient.get<WorkforceAnalytics>('/api/analytics/workforce', { params })
      .then((r) => { if (live) setData(r.data); })
      .catch((e) => { if (live) setError(e?.response?.data?.message ?? 'Could not load the workforce analytics.'); })
      .finally(() => { if (live) setLoading(false); });
    return () => { live = false; };
  }, [unitId, category, from, to, rangeOk]);

  const tree = useMemo(() => unitTree(units), [units]);

  return (
    <Box>
      <PageHeader title="Workforce analytics"
        subtitle="Headcount, staff mix, turnover, retirements, vacancies, leave and cost across the university. Groups of fewer than five people are shown as <5." />

      <Paper sx={{ p: 2, mb: 3 }}>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} flexWrap="wrap" useFlexGap>
          <TextField select label="Unit (with its sub-units)" value={unitId} onChange={(e) => setUnitId(e.target.value)} sx={{ minWidth: 240, flex: 2 }}>
            <MenuItem value="">Whole university</MenuItem>
            {tree.map(({ unit, depth }) => (
              <MenuItem key={unit.id} value={String(unit.id)} sx={{ pl: 2 + depth * 2 }}>{unit.name}</MenuItem>
            ))}
          </TextField>
          <TextField select label="Staff category" value={category} onChange={(e) => setCategory(e.target.value)} sx={{ minWidth: 180, flex: 1 }}>
            <MenuItem value="">All staff</MenuItem>
            <MenuItem value="ACADEMIC">Academic</MenuItem>
            <MenuItem value="NON_ACADEMIC">Non-academic</MenuItem>
          </TextField>
          <TextField label="From" type="date" value={from} onChange={(e) => setFrom(e.target.value)} sx={{ flex: 1, minWidth: 150 }}
            slotProps={{ inputLabel: { shrink: true } }} error={!rangeOk} />
          <TextField label="To" type="date" value={to} onChange={(e) => setTo(e.target.value)} sx={{ flex: 1, minWidth: 150 }}
            slotProps={{ inputLabel: { shrink: true } }} error={!rangeOk} helperText={!rangeOk ? 'Must be on or after the start date' : undefined} />
        </Stack>
      </Paper>

      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {loading && !data && <LoadingState variant="cards" />}
      {data && <Dashboard data={data} />}
    </Box>
  );
}

function Dashboard({ data }: { data: WorkforceAnalytics }) {
  const { summary, mix } = data;
  const scope = data.filters.unitName ?? 'Whole university';

  const reasons = new Map<string, number>();
  for (const y of data.turnover) for (const r of y.leaversByReason) reasons.set(r.label, (reasons.get(r.label) ?? 0) + (r.count ?? 0));
  const reasonRows: Row[] = [...reasons.entries()].map(([label, n]) => ({ label, count: n }));

  return (
    <Box>
      <Typography variant="body2" color="text.secondary" sx={{ mb: 1.5 }}>
        {scope}{data.filters.category ? ` · ${titleCase(data.filters.category)} staff` : ''} · {data.filters.from} to {data.filters.to}
      </Typography>
      <Stack direction="row" flexWrap="wrap" useFlexGap spacing={2} sx={{ mb: 3 }}>
        <Stat value={summary.headcount.toLocaleString()} label="Current headcount" />
        <Stat value={summary.joiners.toLocaleString()} label="Joiners in period" />
        <Stat value={summary.leavers.toLocaleString()} label="Leavers in period" />
        <Stat value={summary.turnoverRate == null ? '–' : `${summary.turnoverRate}%`} label="Turnover in period" />
        <Stat value={summary.retiringWithinFiveYears.toLocaleString()} label="Retiring within 5 years" />
        <Stat value={summary.vacantPosts.toLocaleString()} label={`Vacant of ${summary.approvedPosts.toLocaleString()} approved posts`} />
      </Stack>

      <Section title="Headcount and turnover">
        <Grid size={full}>
          <ChartCard title="Headcount over time" subtitle="At the end of each month, from hire dates and completed separations."
            csvName="headcount-by-month.csv"
            columns={[{ key: 'month', label: 'Month' }, { key: 'headcount', label: 'Headcount', numeric: true },
              { key: 'joiners', label: 'Joiners', numeric: true }, { key: 'leavers', label: 'Leavers', numeric: true }]}
            rows={data.headcount.map((m) => ({ ...m }))}>
            <LineChart title="Headcount over time" labels={data.headcount.map((m) => shortMonth(m.month))} values={data.headcount.map((m) => m.headcount)} />
          </ChartCard>
        </Grid>
        <Grid size={half}>
          <ChartCard title="Joiners and leavers by year" subtitle="Turnover = leavers ÷ average of opening and closing headcount."
            csvName="turnover-by-year.csv"
            columns={[{ key: 'year', label: 'Year' }, { key: 'openingHeadcount', label: 'Opening', numeric: true },
              { key: 'closingHeadcount', label: 'Closing', numeric: true }, { key: 'joiners', label: 'Joiners', numeric: true },
              { key: 'leavers', label: 'Leavers', numeric: true }, { key: 'turnoverRate', label: 'Turnover %', numeric: true },
              { key: 'reasons', label: 'Reasons' }]}
            rows={data.turnover.map((y) => ({
              year: String(y.year), openingHeadcount: y.openingHeadcount, closingHeadcount: y.closingHeadcount, joiners: y.joiners,
              leavers: y.leavers, turnoverRate: y.turnoverRate, reasons: y.leaversByReason.map((r) => `${r.label}: ${r.count}`).join('; '),
            }))}>
            <ColumnChart title="Joiners and leavers by year" categories={data.turnover.map((y) => String(y.year))}
              series={[{ name: 'Joiners', values: data.turnover.map((y) => y.joiners) }, { name: 'Leavers', values: data.turnover.map((y) => y.leavers) }]} />
          </ChartCard>
        </Grid>
        <Grid size={half}>
          <ChartCard title="Reasons for leaving" subtitle="Completed separations in the years shown." csvName="leavers-by-reason.csv"
            columns={SLICE_COLUMNS('Reason')} rows={reasonRows}>
            <BarList data={[...reasons.entries()].map(([label, value]) => ({ label, value }))} />
          </ChartCard>
        </Grid>
      </Section>

      <Section title="Current staff mix">
        <MixCard title="By staff category" slices={mix.byCategory} what="Category" csv="mix-by-category.csv" />
        <MixCard title="By grade level" slices={mix.byGradeLevel} what="Grade level" csv="mix-by-grade-level.csv" />
        <MixCard title="By gender" slices={mix.byGender} what="Gender" csv="mix-by-gender.csv" />
        <MixCard title="By age band" slices={mix.byAgeBand} what="Age band" csv="mix-by-age-band.csv" />
        <MixCard title="By highest qualification" slices={mix.byQualification} what="Qualification" csv="mix-by-qualification.csv"
          subtitle="From the qualifications recorded on staff profiles." />
        {mix.byAcademicRank.length > 0 && (
          <MixCard title="Academic staff by rank" slices={mix.byAcademicRank} what="Rank" csv="mix-by-academic-rank.csv" subtitle="Read from designations." />
        )}
        <Grid size={half}>
          <ChartCard title="Gender by unit" subtitle="Each unit where staff are posted. <5 hides groups of fewer than five." tableOnly
            csvName="gender-by-unit.csv" columns={breakdownColumns(mix.genderKeys, titleCase)} rows={breakdownRows(mix.genderByUnit)} />
        </Grid>
        <Grid size={half}>
          <ChartCard title="Age band by unit" subtitle="Each unit where staff are posted. <5 hides groups of fewer than five." tableOnly
            csvName="age-band-by-unit.csv" columns={breakdownColumns(mix.ageBandKeys, (k) => k)} rows={breakdownRows(mix.ageBandByUnit)} />
        </Grid>
      </Section>

      <Section title="Planning ahead">
        <Grid size={half}>
          <ChartCard title="Retirements ahead" subtitle="Statutory retirement dates in the next five years." csvName="retirements-ahead.csv"
            columns={[{ key: 'label', label: 'When' }, { key: 'from', label: 'From' }, { key: 'to', label: 'To' },
              { key: 'academic', label: 'Academic', numeric: true }, { key: 'nonAcademic', label: 'Non-academic', numeric: true },
              { key: 'total', label: 'Total', numeric: true }]}
            rows={data.retirements.map((r) => ({ ...r }))}>
            <ColumnChart stacked title="Retirements ahead" categories={data.retirements.map((r) => `${r.yearsAhead} yr`)}
              series={[{ name: 'Academic', values: data.retirements.map((r) => r.academic) }, { name: 'Non-academic', values: data.retirements.map((r) => r.nonAcademic) }]} />
          </ChartCard>
        </Grid>
        <Grid size={half}>
          <ChartCard title="Vacancies against the establishment"
            subtitle={`${data.vacancies.filled.toLocaleString()} of ${data.vacancies.approved.toLocaleString()} approved posts filled; ${data.vacancies.over} over establishment.`}
            csvName="establishment-gaps.csv"
            columns={[{ key: 'unitName', label: 'Unit' }, { key: 'approved', label: 'Approved', numeric: true }, { key: 'filled', label: 'Filled', numeric: true },
              { key: 'vacant', label: 'Vacant', numeric: true }, { key: 'over', label: 'Over', numeric: true }]}
            rows={data.vacancies.units.map((u) => ({ ...u }))}>
            <BarList data={data.vacancies.units.filter((u) => u.vacant > 0).slice(0, 12).map((u) => ({ label: u.unitName, value: u.vacant }))} colour="#dc6803" />
          </ChartCard>
        </Grid>
        <Grid size={half}>
          <ChartCard title="Leave days taken by type" subtitle="Approved leave starting in the period." csvName="leave-by-type.csv"
            columns={[{ key: 'label', label: 'Leave type' }, { key: 'days', label: 'Days', numeric: true }, { key: 'requests', label: 'Requests', numeric: true }]}
            rows={data.leave.map((l) => ({ ...l }))}>
            <BarList data={data.leave.map((l) => ({ label: l.label, value: l.days }))} colour="#0086c9" />
          </ChartCard>
        </Grid>
        {data.teaching && (
          <Grid size={half}>
            <ChartCard title="Teaching load" csvName="teaching-load.csv"
              subtitle={`${data.teaching.semester ?? 'Current semester'}: ${data.teaching.lecturers} lecturers, average ${data.teaching.averageHours ?? '–'} contact hours a week.`}
              columns={[{ key: 'departmentName', label: 'Department' }, { key: 'facultyName', label: 'Faculty' },
                { key: 'lecturers', label: 'Lecturers', numeric: true }, { key: 'totalHours', label: 'Hours', numeric: true },
                { key: 'totalNorm', label: 'Norm', numeric: true }, { key: 'averageHours', label: 'Avg hours', numeric: true },
                { key: 'overloaded', label: 'Over', numeric: true }, { key: 'underloaded', label: 'Under', numeric: true }]}
              rows={data.teaching.rows.map((t) => ({ ...t }))}>
              <BarList data={data.teaching.rows.map((t) => ({ label: t.departmentName, value: t.averageHours }))} colour="#079455"
                format={(v) => `${v} h`} />
            </ChartCard>
          </Grid>
        )}
      </Section>

      {data.pay && <PaySection data={data} />}
    </Box>
  );
}

function MixCard({ title, slices, what, csv, subtitle }: { title: string; slices: Slice[]; what: string; csv: string; subtitle?: string }) {
  return (
    <Grid size={half}>
      <ChartCard title={title} subtitle={subtitle} csvName={csv} columns={SLICE_COLUMNS(what)} rows={sliceRows(slices)}>
        <BarList data={sliceBars(slices)} />
      </ChartCard>
    </Grid>
  );
}

function PaySection({ data }: { data: WorkforceAnalytics }) {
  const pay = data.pay!;
  const months = pay.months;
  const byUnit = (pick: (r: (typeof pay.rows)[number]) => number) =>
    pay.units.map((u) => ({
      name: u.name,
      values: months.map((m) => pay.rows.filter((r) => r.month === m && r.unitId === u.id).reduce((s, r) => s + pick(r), 0)),
    })).filter((s) => s.values.some((v) => v > 0));
  const columns: Column[] = [
    { key: 'month', label: 'Month' }, { key: 'unitName', label: 'Unit' },
    { key: 'payrollGross', label: 'Gross pay', numeric: true }, { key: 'employerCost', label: 'Employer cost', numeric: true },
    { key: 'payslips', label: 'Payslips', numeric: true }, { key: 'overtimeAmount', label: 'Overtime paid', numeric: true },
    { key: 'overtimeHours', label: 'Overtime hours', numeric: true },
  ];
  const rows: Row[] = pay.rows.map((r) => ({ ...r }));
  const labels = months.map(shortMonth);
  return (
    <Section title="Pay and overtime cost">
      <Grid size={full}>
        <Typography variant="caption" color="text.secondary">
          Shown because you may see pay data. Finalised payroll runs and paid overtime, by the unit staff are in now.
          Total gross pay {money(pay.totalPayrollGross)}; employer cost {money(pay.totalEmployerCost)}; overtime {money(pay.totalOvertime)}.
        </Typography>
      </Grid>
      <Grid size={half}>
        <ChartCard title="Payroll cost by unit and month" csvName="payroll-cost-by-unit-month.csv" columns={columns} rows={rows}>
          <ColumnChart stacked title="Payroll cost by unit and month" categories={labels} series={byUnit((r) => r.employerCost)} />
        </ChartCard>
      </Grid>
      <Grid size={half}>
        <ChartCard title="Overtime paid by unit and month" csvName="overtime-cost-by-unit-month.csv" columns={columns} rows={rows}>
          <ColumnChart stacked title="Overtime paid by unit and month" categories={labels} series={byUnit((r) => r.overtimeAmount)} />
        </ChartCard>
      </Grid>
    </Section>
  );
}
