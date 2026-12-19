import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, IconButton, Stack, Tab, Table,
  TableBody, TableCell, TableHead, TableRow, Tabs, TextField, Tooltip, Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import InboxIcon from '@mui/icons-material/InboxOutlined';
import MailIcon from '@mui/icons-material/MarkEmailReadOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { IssueLetterDialog } from './IssueLetterDialog';
import { TemplateDialog } from './TemplateDialog';
import {
  downloadLetter, errorMessage, formatDate, type IssuedLetter, type LetterRequest, type LetterTemplate, type Placeholder,
  type StaffOption,
} from './types';

type TabKey = 'requests' | 'issued' | 'templates';

/** HR issues official letters from templates, deals with staff requests and withdraws letters issued in error. */
export function LettersPage() {
  const [tab, setTab] = useState<TabKey>('requests');
  const [requests, setRequests] = useState<LetterRequest[] | null>(null);
  const [letters, setLetters] = useState<IssuedLetter[] | null>(null);
  const [templates, setTemplates] = useState<LetterTemplate[]>([]);
  const [placeholders, setPlaceholders] = useState<Placeholder[]>([]);
  const [staff, setStaff] = useState<StaffOption[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [issuing, setIssuing] = useState<{ request: LetterRequest | null } | null>(null);
  const [editing, setEditing] = useState<{ template: LetterTemplate | null } | null>(null);
  const [reasonFor, setReasonFor] = useState<{ kind: 'decline'; request: LetterRequest } | { kind: 'revoke'; letter: IssuedLetter } | null>(null);
  const [reason, setReason] = useState('');

  const load = useCallback(() => {
    const fail = (e: unknown) => setError(errorMessage(e, 'Could not load letters.'));
    httpClient.get<LetterRequest[]>('/api/letters/requests', { params: { status: 'REQUESTED' } }).then((r) => setRequests(r.data)).catch(fail);
    httpClient.get<IssuedLetter[]>('/api/letters').then((r) => setLetters(r.data)).catch(fail);
    httpClient.get<LetterTemplate[]>('/api/letters/templates').then((r) => setTemplates(r.data)).catch(fail);
  }, []);

  useEffect(() => {
    load();
    httpClient.get<StaffOption[]>('/api/letters/staff').then((r) => setStaff(r.data)).catch(() => {});
    httpClient.get<Placeholder[]>('/api/letters/placeholders').then((r) => setPlaceholders(r.data)).catch(() => {});
  }, [load]);

  async function download(l: IssuedLetter) {
    try {
      await downloadLetter(l, false);
    } catch (e) {
      setError(errorMessage(e, 'Could not download the letter.'));
    }
  }

  function issued(letter: IssuedLetter) {
    setIssuing(null);
    setNotice(`Issued ${letter.referenceNo} to ${letter.staffName}. They have been told it is ready; download it below to print and sign.`);
    setTab('issued');
    load();
  }

  async function submitReason() {
    if (!reasonFor) return;
    try {
      if (reasonFor.kind === 'decline') {
        await httpClient.post(`/api/letters/requests/${reasonFor.request.id}/decline`, { comment: reason.trim() });
        setNotice(`Declined ${reasonFor.request.staffName}'s request. They have been told why.`);
      } else {
        await httpClient.post(`/api/letters/${reasonFor.letter.id}/revoke`, { reason: reason.trim() });
        setNotice(`Withdrew ${reasonFor.letter.referenceNo}. Anyone checking its code will now see it is no longer valid.`);
      }
      setReasonFor(null);
      load();
    } catch (e) {
      setError(errorMessage(e, 'Could not save.'));
    }
  }

  const waiting = requests?.length ?? 0;

  return (
    <Box>
      <PageHeader
        title="Official letters"
        subtitle="Issue letters from templates filled in from the staff record. Each letter gets a reference number and a code anyone can check at the verification page."
        actions={<Button variant="contained" onClick={() => setIssuing({ request: null })}>Issue a letter</Button>}
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}

      <Card>
        <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ px: 2, borderBottom: 1, borderColor: 'divider' }}>
          <Tab value="requests" label={`Requests (${waiting})`} />
          <Tab value="issued" label="Issued" />
          <Tab value="templates" label="Templates" />
        </Tabs>

        {tab === 'requests' && (requests === null ? <LoadingState /> : requests.length === 0 ? (
          <EmptyState bare icon={<InboxIcon />} title="No requests waiting" description="When staff ask for a letter of introduction, a certificate of service or an employment confirmation, the request appears here." />
        ) : (
          <Table>
            <TableHead>
              <TableRow>
                <TableCell>Staff member</TableCell><TableCell>Letter</TableCell><TableCell>Purpose</TableCell>
                <TableCell>Asked on</TableCell><TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {requests.map((r) => (
                <TableRow key={r.id}>
                  <TableCell>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>{r.staffName}</Typography>
                    <Typography variant="body2" color="text.secondary">{r.staffNumber}{r.orgUnitName ? ` · ${r.orgUnitName}` : ''}</Typography>
                  </TableCell>
                  <TableCell>{r.templateName}</TableCell>
                  <TableCell>
                    {r.purpose}
                    {r.addressee && <Typography variant="body2" color="text.secondary">To: {r.addressee.split('\n')[0]}</Typography>}
                  </TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>{formatDate(r.createdAt)}</TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    <Button size="small" onClick={() => { setReason(''); setReasonFor({ kind: 'decline', request: r }); }}>Decline</Button>
                    <Button size="small" variant="contained" sx={{ ml: 1 }} onClick={() => setIssuing({ request: r })}>Prepare letter</Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        ))}

        {tab === 'issued' && (letters === null ? <LoadingState /> : letters.length === 0 ? (
          <EmptyState bare icon={<MailIcon />} title="No letters issued yet" description="Letters you issue are listed here with their reference numbers, and can be downloaded again or withdrawn." />
        ) : (
          <Table>
            <TableHead>
              <TableRow>
                <TableCell>Reference</TableCell><TableCell>Staff member</TableCell><TableCell>Letter</TableCell>
                <TableCell>Issued</TableCell><TableCell>Status</TableCell><TableCell align="right" />
              </TableRow>
            </TableHead>
            <TableBody>
              {letters.map((l) => (
                <TableRow key={l.id}>
                  <TableCell sx={{ fontFamily: 'monospace', whiteSpace: 'nowrap' }}>{l.referenceNo}</TableCell>
                  <TableCell>
                    <Typography variant="body2" sx={{ fontWeight: 600 }}>{l.staffName}</Typography>
                    <Typography variant="body2" color="text.secondary">{l.staffNumber}</Typography>
                  </TableCell>
                  <TableCell>{l.templateName ?? l.heading}</TableCell>
                  <TableCell sx={{ whiteSpace: 'nowrap' }}>
                    {formatDate(l.issuedAt)}
                    <Typography variant="body2" color="text.secondary">by {l.issuedBy}</Typography>
                  </TableCell>
                  <TableCell>
                    {l.revokedAt
                      ? <Tooltip title={l.revokeReason ?? ''}><Chip size="small" color="error" variant="outlined" label="Withdrawn" /></Tooltip>
                      : <Chip size="small" color="success" variant="outlined" label="Valid" />}
                  </TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    {!l.revokedAt && (
                      <Button size="small" color="error" onClick={() => { setReason(''); setReasonFor({ kind: 'revoke', letter: l }); }}>Withdraw</Button>
                    )}
                    <IconButton aria-label={`Download ${l.referenceNo}`} onClick={() => download(l)}><DownloadIcon fontSize="small" /></IconButton>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        ))}

        {tab === 'templates' && (
          <>
            <Stack direction="row" sx={{ justifyContent: 'flex-end', px: 2, pt: 2 }}>
              <Button variant="outlined" onClick={() => setEditing({ template: null })}>New template</Button>
            </Stack>
            <Table>
              <TableHead>
                <TableRow>
                  <TableCell>Template</TableCell><TableCell>Heading</TableCell><TableCell>Who can ask</TableCell>
                  <TableCell>Status</TableCell><TableCell align="right" />
                </TableRow>
              </TableHead>
              <TableBody>
                {templates.map((t) => (
                  <TableRow key={t.id}>
                    <TableCell>
                      <Typography variant="body2" sx={{ fontWeight: 600 }}>{t.name}</Typography>
                      <Typography variant="body2" color="text.secondary" sx={{ fontFamily: 'monospace' }}>{t.code}</Typography>
                    </TableCell>
                    <TableCell>{t.heading}</TableCell>
                    <TableCell>{t.selfService ? 'Staff can request' : 'HR only'}</TableCell>
                    <TableCell>{t.active ? <Chip size="small" variant="outlined" label="In use" /> : <Chip size="small" label="Retired" />}</TableCell>
                    <TableCell align="right"><Button size="small" onClick={() => setEditing({ template: t })}>Edit</Button></TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </>
        )}
      </Card>

      <IssueLetterDialog
        open={issuing !== null}
        request={issuing?.request ?? null}
        templates={templates}
        staff={staff}
        onClose={() => setIssuing(null)}
        onIssued={issued}
      />
      <TemplateDialog
        open={editing !== null}
        template={editing?.template ?? null}
        placeholders={placeholders}
        onClose={() => setEditing(null)}
        onSaved={() => { setEditing(null); setNotice('Template saved.'); load(); }}
      />
      <Dialog open={reasonFor !== null} onClose={() => setReasonFor(null)} fullWidth maxWidth="sm">
        <DialogTitle>
          {reasonFor?.kind === 'decline' ? `Decline ${reasonFor.request.staffName}'s request?` : `Withdraw ${reasonFor?.kind === 'revoke' ? reasonFor.letter.referenceNo : ''}?`}
        </DialogTitle>
        <DialogContent>
          <Typography color="text.secondary" sx={{ mb: 2 }}>
            {reasonFor?.kind === 'decline'
              ? 'The staff member is told the request was declined, with your reason.'
              : 'The letter stays on record but is marked withdrawn. Anyone checking its code will be told it is no longer valid, and the staff member is notified.'}
          </Typography>
          <TextField autoFocus fullWidth required multiline minRows={2} label="Reason" value={reason} onChange={(e) => setReason(e.target.value)} inputProps={{ maxLength: 500 }} />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setReasonFor(null)}>Cancel</Button>
          <Button variant="contained" color="error" onClick={submitReason} disabled={!reason.trim()}>
            {reasonFor?.kind === 'decline' ? 'Decline request' : 'Withdraw letter'}
          </Button>
        </DialogActions>
      </Dialog>
    </Box>
  );
}
