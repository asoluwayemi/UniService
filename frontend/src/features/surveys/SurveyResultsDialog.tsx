import { useState } from 'react';
import {
  Alert, Box, Button, Card, Chip, Dialog, DialogActions, DialogContent, DialogTitle, LinearProgress, Stack, Table,
  TableBody, TableCell, TableHead, TableRow, Typography,
} from '@mui/material';
import DownloadIcon from '@mui/icons-material/DownloadOutlined';
import LockIcon from '@mui/icons-material/LockOutlined';
import { QUESTION_TYPE, downloadResultsCsv, errorMessage, formatDate, type QuestionResult, type Results } from './types';

/** Response rate and per-question results, with a spreadsheet export and, for named surveys, who has not answered. */
export function SurveyResultsDialog({ results, onClose }: { results: Results; onClose: () => void }) {
  const [error, setError] = useState<string | null>(null);

  async function download() {
    setError(null);
    try {
      await downloadResultsCsv({ id: results.surveyId, title: results.title });
    } catch (e) {
      setError(errorMessage(e, 'Could not download the results.'));
    }
  }

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="md">
      <DialogTitle>Results: {results.title}</DialogTitle>
      <DialogContent>
        {error && <Alert severity="error" sx={{ mb: 2 }}>{error}</Alert>}
        <Stack direction="row" spacing={1} alignItems="center" sx={{ mb: 1, flexWrap: 'wrap', rowGap: 1 }}>
          {results.anonymous ? (
            <Chip size="small" icon={<LockIcon />} label="Anonymous" />
          ) : (
            <Chip size="small" label="Named" variant="outlined" />
          )}
          <Typography variant="caption" color="text.secondary">
            {formatDate(results.opensOn)} to {formatDate(results.closesOn)}
          </Typography>
        </Stack>
        <Typography variant="body2" sx={{ mb: 1 }}>
          {results.responseCount} of {results.audienceSize} staff have answered ({results.responseRate}%).
        </Typography>
        <LinearProgress
          variant="determinate"
          value={Math.min(100, results.responseRate)}
          sx={{ height: 8, borderRadius: 4, mb: 2 }}
          aria-label="Response rate"
        />
        {results.anonymous && (
          <Alert severity="info" sx={{ mb: 2 }}>
            Answers are anonymous: only totals are shown, and a question’s breakdown stays hidden until at least{' '}
            {results.minimumForBreakdown} people have answered it.
          </Alert>
        )}
        <Stack spacing={2}>
          {results.questions.map((q, i) => (
            <QuestionCard key={q.questionId} number={i + 1} result={q} minimum={results.minimumForBreakdown} />
          ))}
        </Stack>
        {results.nonRespondents && (
          <Box sx={{ mt: 3 }}>
            <Typography variant="subtitle1" fontWeight={600} gutterBottom>
              Not answered yet ({results.nonRespondents.length})
            </Typography>
            {results.nonRespondents.length === 0 ? (
              <Typography variant="body2" color="text.secondary">
                Everyone has answered.
              </Typography>
            ) : (
              <Box sx={{ overflowX: 'auto' }}>
                <Table size="small">
                  <TableHead>
                    <TableRow>
                      <TableCell>Staff</TableCell>
                      <TableCell>Staff number</TableCell>
                      <TableCell>Unit</TableCell>
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {results.nonRespondents.map((p) => (
                      <TableRow key={p.staffNumber}>
                        <TableCell>{p.staffName}</TableCell>
                        <TableCell>{p.staffNumber}</TableCell>
                        <TableCell>{p.unitName ?? '—'}</TableCell>
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            )}
          </Box>
        )}
      </DialogContent>
      <DialogActions>
        <Button startIcon={<DownloadIcon />} onClick={download}>
          Download CSV
        </Button>
        <Button onClick={onClose}>Close</Button>
      </DialogActions>
    </Dialog>
  );
}

function QuestionCard({ number, result: q, minimum }: { number: number; result: QuestionResult; minimum: number }) {
  return (
    <Card variant="outlined" sx={{ p: 2 }}>
      <Typography variant="subtitle2" component="h3">
        {number}. {q.prompt}
      </Typography>
      <Typography variant="caption" color="text.secondary" display="block" sx={{ mb: 1 }}>
        {QUESTION_TYPE[q.type]} · {q.answered === 1 ? '1 answer' : `${q.answered} answers`}
        {q.average !== null ? ` · average ${q.average.toFixed(2)}` : ''}
      </Typography>
      {q.hidden ? (
        <Typography variant="body2" color="text.secondary">
          Hidden to protect anonymity until at least {minimum} people have answered.
        </Typography>
      ) : q.type === 'TEXT' ? (
        q.texts.length === 0 ? (
          <Typography variant="body2" color="text.secondary">
            No answers yet.
          </Typography>
        ) : (
          <Stack component="ul" spacing={1} sx={{ m: 0, pl: 2.5, maxHeight: 300, overflowY: 'auto' }}>
            {q.texts.map((t, i) => (
              <Typography component="li" variant="body2" key={i} sx={{ whiteSpace: 'pre-wrap' }}>
                {t}
              </Typography>
            ))}
          </Stack>
        )
      ) : (
        <Stack spacing={1}>
          {q.options.map((o) => (
            <Box key={o.label}>
              <Stack direction="row" justifyContent="space-between" spacing={2}>
                <Typography variant="body2">{o.label}</Typography>
                <Typography variant="body2" color="text.secondary" sx={{ whiteSpace: 'nowrap' }}>
                  {o.count} · {o.percent}%
                </Typography>
              </Stack>
              <LinearProgress
                variant="determinate"
                value={Math.min(100, o.percent)}
                sx={{ height: 10, borderRadius: 5 }}
                aria-label={`${o.label}: ${o.percent}%`}
              />
            </Box>
          ))}
        </Stack>
      )}
    </Card>
  );
}
