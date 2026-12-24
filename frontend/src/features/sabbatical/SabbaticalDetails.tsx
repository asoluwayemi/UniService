import { useState, type ReactNode } from 'react';
import {
  Alert, Button, Chip, Dialog, DialogActions, DialogContent, DialogTitle, Divider, Stack, Table, TableBody, TableCell,
  TableRow, TextField, Typography,
} from '@mui/material';
import AttachFileIcon from '@mui/icons-material/AttachFile';
import { httpClient } from '../../app/httpClient';
import {
  KIND, STATUS, bondSummary, downloadFile, errorMessage, formatDate, period, title, type Application, type FileInfo,
} from './types';

export function StatusChips({ application: a }: { application: Application }) {
  return (
    <Stack direction="row" spacing={0.5} sx={{ flexWrap: 'wrap', rowGap: 0.5 }}>
      <Chip size="small" label={STATUS[a.status].label} color={STATUS[a.status].color} />
      {a.reportOverdue && <Chip size="small" color="error" label="Report overdue" />}
      {a.bond && !a.bond.signed && <Chip size="small" color="warning" variant="outlined" label="Bond not signed" />}
      {a.awaitingResumption && <Chip size="small" color="warning" variant="outlined" label="Return not recorded" />}
      {a.resumptionDate && <Chip size="small" variant="outlined" label={`Back ${formatDate(a.resumptionDate)}`} />}
      {a.bond?.leftOwing && <Chip size="small" color="error" label="Left owing bond" />}
    </Stack>
  );
}

/** Everything about one application: the plan, the three decisions, the bond and the progress reports. */
export function SabbaticalDetailsDialog({
  application: a, onClose, actions,
}: { application: Application; onClose: () => void; actions?: ReactNode }) {
  const [error, setError] = useState<string | null>(null);

  async function download(kind: 'document' | 'bond' | 'report' | 'host-report', file: FileInfo, reportId?: number) {
    try {
      await downloadFile(a.id, kind, file.fileName, reportId);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the file.'));
    }
  }

  const row = (label: string, value: ReactNode) => (
    <TableRow>
      <TableCell component="th" sx={{ width: 190, color: 'text.secondary', border: 0, py: 0.5, pl: 0 }}>{label}</TableCell>
      <TableCell sx={{ border: 0, py: 0.5 }}>{value}</TableCell>
    </TableRow>
  );
  const fileButton = (kind: 'document' | 'bond' | 'report' | 'host-report', file: FileInfo | null, reportId?: number) =>
    file && (
      <Button size="small" startIcon={<AttachFileIcon />} onClick={() => download(kind, file, reportId)}>
        {file.fileName}
      </Button>
    );
  const decision = (step: string, by: string | null, at: string | null, comment: string | null, waitingFor: string | null) =>
    row(step, by ? `${by}, ${formatDate(at)}${comment ? ` — ${comment}` : ''}` : waitingFor ? `Waiting for ${waitingFor}` : '—');

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>
        {title(a)}
        <Typography variant="body2" color="text.secondary">
          {a.staffName} · {a.staffNumber}{a.unitName ? ` · ${a.unitName}` : ''}
        </Typography>
      </DialogTitle>
      <DialogContent>
        <Stack spacing={2}>
          {error && <Alert severity="error">{error}</Alert>}
          <StatusChips application={a} />
          <Table size="small">
            <TableBody>
              {row('Type', KIND[a.kind])}
              {a.programme && row('Programme', a.programme)}
              {row('Host institution', `${a.hostInstitution}, ${a.country}`)}
              {row('Period', period(a))}
              {row('Funding', a.funding)}
              {row('Work plan', <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{a.workPlan}</Typography>)}
              {a.supportingDocument && row('Supporting document', fileButton('document', a.supportingDocument))}
            </TableBody>
          </Table>
          <Divider />
          <Typography variant="subtitle2">Decisions</Typography>
          <Table size="small">
            <TableBody>
              {decision('Head of department', a.headDecidedBy, a.headDecidedAt, a.headComment,
                a.status === 'PENDING_HEAD' ? a.headApproverName : null)}
              {decision('Dean', a.deanDecidedBy, a.deanDecidedAt, a.deanComment,
                a.status === 'PENDING_DEAN' ? a.deanApproverName : null)}
              {decision('Appointments & promotions', a.hrDecidedBy, a.hrDecidedAt, a.hrComment,
                a.status === 'PENDING_HR' ? 'HR' : null)}
            </TableBody>
          </Table>
          {a.status === 'APPROVED' && (
            <>
              <Divider />
              <Typography variant="subtitle2">While away and on return</Typography>
              <Table size="small">
                <TableBody>
                  {a.leaveRequestId && row('Leave record', 'Recorded as study leave (does not use annual leave)')}
                  {a.bond && row('Bond', (
                    <Stack spacing={0.5}>
                      <span>{a.bond.signed ? `Signed ${formatDate(a.bond.signedOn)}` : 'Not yet signed'} · {bondSummary(a.bond)}</span>
                      {fileButton('bond', a.bond.document)}
                    </Stack>
                  ))}
                  {row('Resumption', a.resumptionDate ? formatDate(a.resumptionDate) : 'Not yet recorded')}
                  {a.reportsDue.length > 0 && row('Reports to file', a.reportsDue
                    .map((r) => `Report ${r.periodNo} by ${formatDate(r.dueDate)}${r.overdue ? ' (overdue)' : ''}`).join('; '))}
                </TableBody>
              </Table>
              {a.reports.map((r) => (
                <Alert key={r.id} severity="info" icon={false}>
                  <Typography variant="subtitle2">Report {r.periodNo}, filed {formatDate(r.submittedAt)}</Typography>
                  <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap' }}>{r.summary}</Typography>
                  <Stack direction="row" spacing={1}>
                    {fileButton('report', r.document, r.id)}
                    {fileButton('host-report', r.hostReport, r.id)}
                  </Stack>
                </Alert>
              ))}
            </>
          )}
        </Stack>
      </DialogContent>
      <DialogActions>
        {actions}
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}

/** Approve or decline with a comment; a reason is required to decline. */
export function DecisionDialog({
  application, url, approveLabel, onClose, onDone,
}: { application: Application; url: string; approveLabel: string; onClose: () => void; onDone: (a: Application) => void }) {
  const [comment, setComment] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  async function decide(approve: boolean) {
    if (!approve && !comment.trim()) {
      setError('Give a reason for not approving.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const res = await httpClient.post<Application>(url, { approve, comment: comment.trim() || null });
      onDone(res.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not record the decision.'));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="sm">
      <DialogTitle>Decide: {application.staffName}</DialogTitle>
      <DialogContent>
        <Stack spacing={2} sx={{ mt: 1 }}>
          {error && <Alert severity="error">{error}</Alert>}
          <Typography variant="body2">{title(application)} · {period(application)}</Typography>
          <TextField label="Comment" value={comment} onChange={(e) => setComment(e.target.value)} multiline minRows={3}
            helperText="Required if you do not approve" slotProps={{ htmlInput: { maxLength: 1000 } }} />
        </Stack>
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button color="error" disabled={saving} onClick={() => decide(false)}>Do not approve</Button>
        <Button variant="contained" disabled={saving} onClick={() => decide(true)}>{approveLabel}</Button>
      </DialogActions>
    </Dialog>
  );
}
