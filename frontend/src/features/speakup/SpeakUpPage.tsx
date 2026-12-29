import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Autocomplete, Box, Button, Card, CardContent, Chip, FormControlLabel, MenuItem, Stack, Switch, Tab, Tabs,
  TextField, ToggleButton, ToggleButtonGroup, Typography,
} from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { MessageThread } from './MessageThread';
import {
  CATEGORY, GRIEVANCE_CATEGORIES, KIND, STATUS, WHISTLEBLOWING_CATEGORIES, errorMessage, formatDate,
  type AnonymousReceipt, type CaseKind, type Colleague, type ReporterView, type SpeakUpCategory,
} from './types';

type TabKey = 'mine' | 'new' | 'check';

/** Staff side of grievances and whistleblowing: raise a concern, follow your named cases, check an anonymous report. */
export function SpeakUpPage() {
  const [tab, setTab] = useState<TabKey>('mine');
  const [mine, setMine] = useState<ReporterView[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    httpClient.get<ReporterView[]>('/api/speak-up/mine')
      .then((r) => setMine(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your cases.')));
  }, []);
  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader
        title="Speak up"
        subtitle="Raise a grievance about how you are treated, or report wrongdoing. Only the assigned grievance officer reads your case; HR and your managers do not."
      />
      {error && <Alert severity="error" sx={{ mb: 2 }} onClose={() => setError(null)}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      <Tabs value={tab} onChange={(_, v: TabKey) => setTab(v)} sx={{ mb: 2 }} variant="scrollable">
        <Tab value="mine" label="My cases" />
        <Tab value="new" label="Raise a concern" />
        <Tab value="check" label="Check an anonymous report" />
      </Tabs>
      {tab === 'mine' && (
        mine === null ? <LoadingState variant="cards" /> : mine.length === 0 ? (
          <EmptyState title="No cases" description="Grievances and named reports you raise appear here." />
        ) : (
          <Stack spacing={2}>
            {mine.map((c) => (
              <CaseCard key={c.id} c={c} onSend={async (body) => {
                try {
                  await httpClient.post(`/api/speak-up/mine/${c.id}/messages`, { body });
                  load();
                  return true;
                } catch (e) {
                  setError(errorMessage(e, 'Could not send the message.'));
                  return false;
                }
              }} />
            ))}
          </Stack>
        )
      )}
      {tab === 'new' && (
        <NewConcernForm
          onNamed={(ref) => { setNotice(`Your case ${ref} was received. You can follow it under My cases.`); setTab('mine'); load(); }}
        />
      )}
      {tab === 'check' && <AnonymousCheck />}
    </Box>
  );
}

/** One case as the reporter sees it: never internal notes, never the handler's name. */
export function CaseCard({ c, onSend }: { c: ReporterView; onSend: (body: string) => Promise<boolean> }) {
  const closed = c.status === 'RESOLVED' || c.status === 'DISMISSED';
  return (
    <Card>
      <CardContent>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }} sx={{ mb: 1 }}>
          <Typography variant="h6" component="h2" sx={{ flex: 1 }}>{c.subject}</Typography>
          <Chip size="small" label={KIND[c.kind]} />
          <Chip size="small" color={STATUS[c.status].color} label={STATUS[c.status].label} />
        </Stack>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
          {c.reference} · {CATEGORY[c.category]} · sent {formatDate(c.submittedAt)}
          {!c.handlerAssigned && ' · waiting for a grievance officer'}
        </Typography>
        <Typography sx={{ whiteSpace: 'pre-wrap', mb: 2 }}>{c.description}</Typography>
        {c.outcome && (
          <Alert severity={c.status === 'RESOLVED' ? 'success' : 'info'} sx={{ mb: 2 }}>
            <strong>Outcome:</strong> {c.outcome}
          </Alert>
        )}
        <Typography variant="subtitle2" sx={{ mb: 1 }}>Messages with the case handler</Typography>
        <MessageThread messages={c.messages} onSend={onSend} disabled={closed} />
      </CardContent>
    </Card>
  );
}

function NewConcernForm({ onNamed }: { onNamed: (reference: string) => void }) {
  const [kind, setKind] = useState<CaseKind>('GRIEVANCE');
  const [anonymous, setAnonymous] = useState(false);
  const [category, setCategory] = useState<SpeakUpCategory>('WORKPLACE_TREATMENT');
  const [subject, setSubject] = useState('');
  const [description, setDescription] = useState('');
  const [named, setNamed] = useState<Colleague[]>([]);
  const [otherPeople, setOtherPeople] = useState('');
  const [colleagues, setColleagues] = useState<Colleague[]>([]);
  const [receipt, setReceipt] = useState<AnonymousReceipt | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    httpClient.get<Colleague[]>('/api/staff/colleagues').then((r) => setColleagues(r.data)).catch(() => undefined);
  }, []);

  const categories = kind === 'GRIEVANCE' ? GRIEVANCE_CATEGORIES : WHISTLEBLOWING_CATEGORIES;

  function changeKind(next: CaseKind | null) {
    if (!next) return;
    setKind(next);
    setCategory(next === 'GRIEVANCE' ? 'WORKPLACE_TREATMENT' : 'FRAUD');
    if (next === 'GRIEVANCE') setAnonymous(false);
  }

  async function submit() {
    setError(null);
    setSaving(true);
    const body = {
      kind, anonymous, category, subject: subject.trim(), description: description.trim(),
      otherPeople: otherPeople.trim() || null, namedUserIds: named.map((n) => n.userId),
    };
    try {
      if (anonymous) {
        const r = await httpClient.post<AnonymousReceipt>('/api/speak-up/anonymous', body);
        setReceipt(r.data);
      } else {
        const r = await httpClient.post<ReporterView>('/api/speak-up/mine', body);
        onNamed(r.data.reference);
      }
    } catch (e) {
      setError(errorMessage(e, 'Could not send your report.'));
    } finally {
      setSaving(false);
    }
  }

  if (receipt) {
    return (
      <Card>
        <CardContent>
          <Typography variant="h6" component="h2" sx={{ mb: 1 }}>Your anonymous report was received</Typography>
          <Alert severity="warning" sx={{ mb: 2 }}>
            Write these down now. They are shown only once and cannot be recovered: without them you cannot follow your
            report or read replies.
          </Alert>
          <Typography>Reference: <strong data-testid="receipt-reference">{receipt.reference}</strong></Typography>
          <Typography sx={{ mb: 2 }}>Access code: <strong data-testid="receipt-code">{receipt.accessCode}</strong></Typography>
          <Stack direction="row" spacing={1}>
            <Button variant="outlined" onClick={() => navigator.clipboard?.writeText(`${receipt.reference} ${receipt.accessCode}`)}>
              Copy both
            </Button>
            <Button onClick={() => { setReceipt(null); setSubject(''); setDescription(''); setNamed([]); setOtherPeople(''); }}>
              Done
            </Button>
          </Stack>
        </CardContent>
      </Card>
    );
  }

  return (
    <Card>
      <CardContent>
        <Stack spacing={2}>
          {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}
          <ToggleButtonGroup exclusive value={kind} onChange={(_, v) => changeKind(v)} size="small">
            <ToggleButton value="GRIEVANCE">Grievance</ToggleButton>
            <ToggleButton value="WHISTLEBLOWING">Whistleblowing</ToggleButton>
          </ToggleButtonGroup>
          <Typography variant="body2" color="text.secondary">
            {kind === 'GRIEVANCE'
              ? 'About how you have been treated: pay, promotion, workload, harassment and so on. Grievances carry your name, but only you and the assigned grievance officer can see them.'
              : 'About wrongdoing in the university, such as fraud, corruption or danger to others. You can report anonymously.'}
          </Typography>
          {kind === 'WHISTLEBLOWING' && (
            <FormControlLabel
              control={<Switch checked={anonymous} onChange={(e) => setAnonymous(e.target.checked)} />}
              label="Report anonymously"
            />
          )}
          {anonymous && (
            <Alert severity="info">
              Your account is not stored with an anonymous report and it is not written to the audit log. You will get a
              reference and access code to follow it. Avoid details in the text that would identify you.
            </Alert>
          )}
          <TextField select label="Category" value={category} onChange={(e) => setCategory(e.target.value as SpeakUpCategory)}>
            {categories.map((c) => <MenuItem key={c} value={c}>{CATEGORY[c]}</MenuItem>)}
          </TextField>
          <TextField label="Subject" value={subject} onChange={(e) => setSubject(e.target.value)} inputProps={{ maxLength: 200 }} required />
          <TextField label="What happened" value={description} onChange={(e) => setDescription(e.target.value)}
            multiline minRows={5} inputProps={{ maxLength: 8000 }} required
            helperText="When and where, who was involved, and anything that backs it up." />
          <Autocomplete
            multiple
            options={colleagues}
            value={named}
            onChange={(_, v) => setNamed(v.slice(0, 20))}
            getOptionLabel={(c) => `${c.firstName} ${c.lastName} (${c.staffNumber})`}
            isOptionEqualToValue={(a, b) => a.userId === b.userId}
            renderInput={(params) => (
              <TextField {...params} label="Colleagues this is about (optional)"
                helperText="People you name here can never be given your case to handle." />
            )}
          />
          <TextField label="Other people involved (optional)" value={otherPeople} onChange={(e) => setOtherPeople(e.target.value)}
            inputProps={{ maxLength: 1000 }} helperText="For example contractors or people without a staff account." />
          <Box>
            <Button variant="contained" onClick={submit} disabled={saving || !subject.trim() || !description.trim()}>
              {anonymous ? 'Send anonymously' : 'Send'}
            </Button>
          </Box>
        </Stack>
      </CardContent>
    </Card>
  );
}

function AnonymousCheck() {
  const [reference, setReference] = useState('');
  const [accessCode, setAccessCode] = useState('');
  const [report, setReport] = useState<ReporterView | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function open() {
    setError(null);
    try {
      const r = await httpClient.post<ReporterView>('/api/speak-up/anonymous/view', { reference, accessCode });
      setReport(r.data);
    } catch (e) {
      setReport(null);
      setError(errorMessage(e, 'Could not open the report.'));
    }
  }

  return (
    <Stack spacing={2}>
      <Card>
        <CardContent>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1}>
            <TextField label="Reference" value={reference} onChange={(e) => setReference(e.target.value)} placeholder="WB-…" />
            <TextField label="Access code" value={accessCode} onChange={(e) => setAccessCode(e.target.value)} type="password"
              autoComplete="off" />
            <Button variant="contained" onClick={open} disabled={!reference.trim() || !accessCode.trim()}>Open</Button>
          </Stack>
          {error && <Alert severity="error" sx={{ mt: 2 }}>{error}</Alert>}
        </CardContent>
      </Card>
      {report && (
        <CaseCard c={report} onSend={async (body) => {
          try {
            const r = await httpClient.post<ReporterView>('/api/speak-up/anonymous/messages', { reference, accessCode, body });
            setReport(r.data);
            return true;
          } catch (e) {
            setError(errorMessage(e, 'Could not send the message.'));
            return false;
          }
        }} />
      )}
    </Stack>
  );
}
