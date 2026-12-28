import { useCallback, useEffect, useState } from 'react';
import {
  Alert, Box, Button, Card, CardContent, Checkbox, Chip, Dialog, DialogActions, DialogContent, DialogTitle,
  FormControlLabel, Stack, Typography,
} from '@mui/material';
import GavelIcon from '@mui/icons-material/BalanceOutlined';
import { httpClient } from '../../app/httpClient';
import { PageHeader } from '../../components/PageHeader';
import { EmptyState, LoadingState } from '../../components/PageStates';
import { useConfirm } from '../../components/ConfirmDialog';
import { DeclarationContentView, DeclarationEditor } from './DeclarationForm';
import {
  STATUS_LABEL, contentProblems, errorMessage, formatDate, type DeclarationContent, type MyDeclaration, type MyPeriod,
} from './types';

const STATUS_COLOR: Record<MyPeriod['status'], 'default' | 'warning' | 'success' | 'info'> = {
  NOT_STARTED: 'warning', DRAFT: 'info', SUBMITTED: 'success', AMENDING: 'info',
};

/** The staff member's own asset and interest declarations. Nobody else sees these except compliance reviewers. */
export function MyDeclarationsPage() {
  const [items, setItems] = useState<MyPeriod[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [opened, setOpened] = useState<number | null>(null);

  const load = useCallback(() => {
    httpClient
      .get<MyPeriod[]>('/api/declarations/mine')
      .then((r) => setItems(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your declarations.')));
  }, []);

  useEffect(load, [load]);

  return (
    <Box>
      <PageHeader title="Asset declarations" subtitle="Declare your assets, liabilities and interests. Only you and compliance reviewers can see them." />
      {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
      {notice && <Alert severity="success" sx={{ mb: 2 }} onClose={() => setNotice(null)}>{notice}</Alert>}
      {items === null && !error && <LoadingState variant="cards" rows={1} />}
      {items?.length === 0 && (
        <Card>
          <EmptyState icon={<GavelIcon />} title="No declaration open"
            description="When compliance opens a declaration period for you, it will appear here." />
        </Card>
      )}
      <Stack spacing={2}>
        {items?.map((m) => {
          const todo = m.open && m.status !== 'SUBMITTED';
          return (
            <Card key={m.id} variant="outlined" sx={todo ? { borderColor: 'primary.main' } : undefined}>
              <CardContent>
                <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1, flexWrap: 'wrap', rowGap: 1 }}>
                  <Chip size="small" label={STATUS_LABEL[m.status]} color={STATUS_COLOR[m.status]} />
                  {m.late && <Chip size="small" label="Submitted late" color="error" variant="outlined" />}
                  <Typography variant="caption" color="text.secondary">
                    {!m.open ? 'Closed' : m.pastDeadline ? `Deadline was ${formatDate(m.deadline)}: late declarations accepted`
                      : `Due by ${formatDate(m.deadline)}`}
                  </Typography>
                </Stack>
                <Typography variant="h6" component="h2" gutterBottom>{m.title}</Typography>
                {m.instructions && <Typography variant="body2" sx={{ whiteSpace: 'pre-wrap', mb: 2 }}>{m.instructions}</Typography>}
                {m.submittedAt && (
                  <Typography variant="body2" color="text.secondary" sx={{ mb: 1 }}>
                    Submitted on {formatDate(m.submittedAt)}{m.submittedVersions > 1 ? ` (version ${m.submittedVersions})` : ''}.
                  </Typography>
                )}
                <Button variant={todo ? 'contained' : 'outlined'} onClick={() => setOpened(m.id)}>
                  {m.status === 'NOT_STARTED' ? 'Start my declaration' : todo ? 'Continue' : 'View my declaration'}
                </Button>
              </CardContent>
            </Card>
          );
        })}
      </Stack>
      {opened !== null && (
        <MyDeclarationDialog
          periodId={opened}
          onClose={() => { setOpened(null); load(); }}
          onSubmitted={(d) => { setOpened(null); setNotice(`Your declaration for "${d.period.title}" has been submitted.`); load(); }}
        />
      )}
    </Box>
  );
}

function MyDeclarationDialog({ periodId, onClose, onSubmitted }: {
  periodId: number;
  onClose: () => void;
  onSubmitted: (d: MyDeclaration) => void;
}) {
  const confirm = useConfirm();
  const [data, setData] = useState<MyDeclaration | null>(null);
  const [content, setContent] = useState<DeclarationContent | null>(null);
  const [confirmed, setConfirmed] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  function show(d: MyDeclaration) {
    setData(d);
    setContent(d.content);
    setConfirmed(false);
  }

  useEffect(() => {
    httpClient.get<MyDeclaration>(`/api/declarations/mine/${periodId}`).then((r) => show(r.data))
      .catch((e) => setError(errorMessage(e, 'Could not load your declaration.')));
  }, [periodId]);

  async function run(action: () => Promise<{ data: MyDeclaration }>, done?: (d: MyDeclaration) => void) {
    setBusy(true);
    setError(null);
    setSaved(null);
    try {
      const r = await action();
      show(r.data);
      done?.(r.data);
    } catch (e) {
      setError(errorMessage(e, 'Could not save your declaration.'));
    } finally {
      setBusy(false);
    }
  }

  const problems = content ? contentProblems(content) : [];
  const base = `/api/declarations/mine/${periodId}`;

  async function discard() {
    const amending = (data?.versions.filter((v) => v.status !== 'DRAFT').length ?? 0) > 0;
    const ok = await confirm({
      title: amending ? 'Discard this amendment?' : 'Discard this draft?',
      message: amending ? 'Your submitted declaration stays as it is.' : 'What you have entered will be removed.',
      confirmText: 'Discard', tone: 'danger',
    });
    if (ok) await run(() => httpClient.delete<MyDeclaration>(`${base}/draft`), () => setSaved('Draft discarded.'));
  }

  const submittedVersions = data?.versions.filter((v) => v.status !== 'DRAFT') ?? [];

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="lg">
      <DialogTitle>
        {data?.period.title ?? 'Declaration'}
        {data && <Typography variant="body2" color="text.secondary">Version {data.version}{data.editable ? ' (not yet submitted)' : ''}</Typography>}
      </DialogTitle>
      <DialogContent dividers>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        {saved && <Alert severity="success" sx={{ mb: 2 }}>{saved}</Alert>}
        {!data && !error && <LoadingState />}
        {data && content && data.editable && (
          <>
            <Alert severity="info" sx={{ mb: 2 }}>
              Declarations are confidential. Give bank accounts by type and bank only: never enter an account number.
            </Alert>
            <DeclarationEditor content={content} onChange={setContent} giftThreshold={data.period.giftThreshold} />
            <FormControlLabel
              sx={{ mt: 2 }}
              control={<Checkbox checked={confirmed} onChange={(e) => setConfirmed(e.target.checked)} />}
              label="I confirm that this declaration is true and complete to the best of my knowledge."
            />
            {problems.length > 0 && (
              <Alert severity="warning" sx={{ mt: 1 }}>
                {problems.slice(0, 5).map((p) => <div key={p}>{p}</div>)}
              </Alert>
            )}
          </>
        )}
        {data && content && !data.editable && (
          <>
            {data.status === 'SUBMITTED' && (
              <Alert severity="success" sx={{ mb: 2 }}>
                Submitted on {formatDate(submittedVersions[0]?.submittedAt)}. It can no longer be changed
                {data.period.open ? '; to correct it, start an amendment, which becomes a new version.' : '.'}
              </Alert>
            )}
            {submittedVersions.length > 1 && (
              <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
                Showing your latest version. Earlier versions stay on record:{' '}
                {submittedVersions.slice(1).map((v) => `version ${v.version} (${formatDate(v.submittedAt)})`).join(', ')}.
              </Typography>
            )}
            <DeclarationContentView content={content} giftThreshold={data.period.giftThreshold} />
          </>
        )}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Close</Button>
        {data?.editable && data.declarationId !== null && (
          <Button color="error" disabled={busy} onClick={discard}>Discard</Button>
        )}
        {data?.editable && content && (
          <>
            <Button disabled={busy || problems.length > 0}
              onClick={() => run(() => httpClient.put<MyDeclaration>(`${base}/draft`, { content }), () => setSaved('Draft saved.'))}>
              Save draft
            </Button>
            <Button variant="contained" disabled={busy || !confirmed || problems.length > 0}
              onClick={() => run(() => httpClient.post<MyDeclaration>(`${base}/submit`, { content, confirmed }), onSubmitted)}>
              Submit declaration
            </Button>
          </>
        )}
        {data && !data.editable && data.status === 'SUBMITTED' && data.period.open && (
          <Button variant="contained" disabled={busy}
            onClick={() => run(() => httpClient.post<MyDeclaration>(`${base}/amend`), () => setSaved('Amendment started. Submit it to replace your earlier declaration.'))}>
            Amend declaration
          </Button>
        )}
      </DialogActions>
    </Dialog>
  );
}
