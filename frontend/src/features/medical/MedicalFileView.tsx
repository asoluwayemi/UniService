import type { ReactNode } from 'react';
import {
  Box, Card, CardContent, Chip, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography,
} from '@mui/material';
import { EmptyState } from '../../components/PageStates';
import {
  CHECK_TYPE, OUTCOME, RELATIONSHIP, SCHEME, dateRange, formatDate, type MedicalFile,
} from './types';

interface Props {
  file: MedicalFile;
  /** Extra controls per section, e.g. "Record a check" for medical staff. */
  fitnessActions?: ReactNode;
  sickNoteActions?: ReactNode;
  insuranceActions?: ReactNode;
  /** Shown in the sick-notes table's last column, e.g. a "Record as leave" button. */
  sickNoteRowAction?: (id: number, recordedAsLeave: boolean) => ReactNode;
  /** Shown beside each dependant, e.g. "Ask to remove" on My health. */
  dependantAction?: (id: number, name: string) => ReactNode;
  /** Shown instead of "Not enrolled", e.g. the schemes a member can join. */
  notEnrolledContent?: ReactNode;
  /** Shown under the enrolment, e.g. provider-change requests. */
  insuranceExtra?: ReactNode;
}

function Section({ title, actions, children }: { title: string; actions?: ReactNode; children: ReactNode }) {
  return (
    <Card>
      <CardContent>
        <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1.5 }} spacing={2}>
          <Typography variant="h6" component="h2">{title}</Typography>
          {actions}
        </Stack>
        {children}
      </CardContent>
    </Card>
  );
}

/**
 * A medical file as the server sent it. Confidential fields come back empty for HR, so this view only shows clinical
 * notes and sick-note reasons when the file says it carries them.
 */
export function MedicalFileView({
  file, fitnessActions, sickNoteActions, insuranceActions, sickNoteRowAction, dependantAction, notEnrolledContent, insuranceExtra,
}: Props) {
  const clinical = file.clinicalAccess;
  const ins = file.insurance;
  return (
    <Stack spacing={3}>
      <Section title="Fitness for duty" actions={fitnessActions}>
        {file.fitnessChecks.length === 0 ? (
          <EmptyState bare title="No fitness checks recorded" />
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small" aria-label="Fitness checks">
              <TableHead>
                <TableRow>
                  <TableCell>Date</TableCell>
                  <TableCell>Check</TableCell>
                  <TableCell>Examiner</TableCell>
                  <TableCell>Outcome</TableCell>
                  <TableCell>Next due</TableCell>
                  {clinical && <TableCell>Clinical notes</TableCell>}
                </TableRow>
              </TableHead>
              <TableBody>
                {file.fitnessChecks.map((c) => (
                  <TableRow key={c.id}>
                    <TableCell>{formatDate(c.checkDate)}</TableCell>
                    <TableCell>{CHECK_TYPE[c.checkType]}</TableCell>
                    <TableCell>{c.examiner}</TableCell>
                    <TableCell>
                      <Chip size="small" color={OUTCOME[c.outcome].color} label={OUTCOME[c.outcome].label} />
                      {c.restrictions && (
                        <Typography variant="body2" sx={{ mt: 0.5 }}>Restrictions: {c.restrictions}</Typography>
                      )}
                      {c.reviewDate && (
                        <Typography variant="body2" sx={{ mt: 0.5 }}>Review on {formatDate(c.reviewDate)}</Typography>
                      )}
                    </TableCell>
                    <TableCell>{c.current ? formatDate(c.nextDueDate) || '—' : '—'}</TableCell>
                    {clinical && <TableCell sx={{ whiteSpace: 'pre-wrap' }}>{c.clinicalNotes ?? ''}</TableCell>}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </Section>

      <Section title="Sick notes" actions={sickNoteActions}>
        {!clinical && file.sickNotes.length > 0 && (
          <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
            Only the dates are shown. The reason stays with the staff clinic.
          </Typography>
        )}
        {file.sickNotes.length === 0 ? (
          <EmptyState bare title="No sick notes recorded" />
        ) : (
          <Box sx={{ overflowX: 'auto' }}>
            <Table size="small" aria-label="Sick notes">
              <TableHead>
                <TableRow>
                  <TableCell>Dates off</TableCell>
                  <TableCell>Days</TableCell>
                  <TableCell>Type</TableCell>
                  {clinical && <TableCell>Doctor</TableCell>}
                  {clinical && <TableCell>Reason</TableCell>}
                  <TableCell>Leave record</TableCell>
                </TableRow>
              </TableHead>
              <TableBody>
                {file.sickNotes.map((n) => (
                  <TableRow key={n.id}>
                    <TableCell>{dateRange(n.startDate, n.endDate)}</TableCell>
                    <TableCell>{n.numberOfDays}</TableCell>
                    <TableCell>{n.label}</TableCell>
                    {clinical && <TableCell>{n.issuingDoctor}</TableCell>}
                    {clinical && <TableCell>{n.reason}</TableCell>}
                    <TableCell>
                      {sickNoteRowAction ? sickNoteRowAction(n.id, n.recordedAsLeave) : n.recordedAsLeave ? 'Recorded as sick leave' : 'Not recorded'}
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </Box>
        )}
      </Section>

      <Section title="Health insurance" actions={insuranceActions}>
        {!ins ? (
          notEnrolledContent ?? <EmptyState bare title="Not enrolled on a health insurance scheme" />
        ) : (
          <Stack spacing={2}>
            <Box sx={{ display: 'grid', gap: 1.5, gridTemplateColumns: { xs: '1fr', sm: 'repeat(3, 1fr)' } }}>
              <Field label="Scheme" value={[ins.healthSchemeName ?? SCHEME[ins.scheme], ins.hmoName].filter(Boolean).join(' · ')} />
              <Field label="Card number" value={ins.membershipNumber ?? 'Not issued yet'} />
              <Field label="Primary provider" value={ins.providerName ?? '—'} />
              <Field label="Plan" value={ins.plan ?? '—'} />
              <Field label="Start date" value={formatDate(ins.startDate)} />
              <Field label="End date" value={ins.endDate ? formatDate(ins.endDate) : 'Open'} />
            </Box>
            <Typography variant="subtitle2" component="h3">Dependants covered</Typography>
            {ins.dependants.length === 0 ? (
              <Typography variant="body2" color="text.secondary">No dependants.</Typography>
            ) : (
              <Table size="small" aria-label="Dependants">
                <TableHead>
                  <TableRow>
                    <TableCell>Name</TableCell>
                    <TableCell>Relationship</TableCell>
                    <TableCell>Date of birth</TableCell>
                    <TableCell>Card number</TableCell>
                    {dependantAction && <TableCell />}
                  </TableRow>
                </TableHead>
                <TableBody>
                  {ins.dependants.map((d) => (
                    <TableRow key={d.id}>
                      <TableCell>{d.fullName}</TableCell>
                      <TableCell>{RELATIONSHIP[d.relationship]}</TableCell>
                      <TableCell>{formatDate(d.dateOfBirth) || '—'}</TableCell>
                      <TableCell>{d.cardNumber ?? 'Not issued yet'}</TableCell>
                      {dependantAction && <TableCell align="right">{dependantAction(d.id, d.fullName)}</TableCell>}
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            )}
            {insuranceExtra}
          </Stack>
        )}
      </Section>
    </Stack>
  );
}

function Field({ label, value }: { label: string; value: string }) {
  return (
    <Box>
      <Typography variant="caption" color="text.secondary">{label}</Typography>
      <Typography variant="body2">{value}</Typography>
    </Box>
  );
}
