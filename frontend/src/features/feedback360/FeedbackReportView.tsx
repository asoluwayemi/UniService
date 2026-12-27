import { Alert, Box, Rating, Stack, Table, TableBody, TableCell, TableHead, TableRow, Typography } from '@mui/material';
import type { Report } from './types';

function score(v: number | null): string {
  return v === null ? '—' : v.toFixed(2);
}

/** A 360 report: averages and anonymous comments once enough raters have answered, with the self-rating alongside. */
export function FeedbackReportView({ report }: { report: Report }) {
  return (
    <Stack spacing={2}>
      <Typography variant="body2" color="text.secondary">
        {report.roundTitle} · {report.answered} of {report.invited} raters have answered
        {report.selfAnswered ? ' · self-rating done' : ' · no self-rating yet'}
      </Typography>
      {!report.shown && (
        <Alert severity="info">
          Results appear once at least {report.threshold} raters have answered, so that nobody's answers can be singled out.
        </Alert>
      )}
      <Box sx={{ overflowX: 'auto' }}>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Question</TableCell>
              <TableCell align="right">Colleagues' average</TableCell>
              <TableCell align="right">Self-rating</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {report.questions.map((q) => (
              <TableRow key={q.questionId}>
                <TableCell>{q.text}</TableCell>
                <TableCell align="right">
                  {q.average !== null ? (
                    <Stack direction="row" spacing={1} justifyContent="flex-end" alignItems="center">
                      <Rating value={q.average} precision={0.1} readOnly size="small" />
                      <span>{score(q.average)}</span>
                    </Stack>
                  ) : '—'}
                </TableCell>
                <TableCell align="right">{q.selfScore ?? '—'}</TableCell>
              </TableRow>
            ))}
            <TableRow>
              <TableCell><strong>Overall</strong></TableCell>
              <TableCell align="right"><strong>{score(report.overallAverage)}</strong></TableCell>
              <TableCell align="right"><strong>{score(report.selfAverage)}</strong></TableCell>
            </TableRow>
          </TableBody>
        </Table>
      </Box>
      {report.questions.some((q) => q.comments.length > 0 || q.selfComment) && (
        <Stack spacing={1.5}>
          <Typography variant="subtitle2">Comments (in random order, without names)</Typography>
          {report.questions.filter((q) => q.comments.length > 0 || q.selfComment).map((q) => (
            <Box key={q.questionId}>
              <Typography variant="body2" fontWeight={600}>{q.text}</Typography>
              {q.comments.map((c, i) => <Typography key={i} variant="body2">• {c}</Typography>)}
              {q.selfComment && <Typography variant="body2" color="text.secondary">Self: {q.selfComment}</Typography>}
            </Box>
          ))}
        </Stack>
      )}
    </Stack>
  );
}
