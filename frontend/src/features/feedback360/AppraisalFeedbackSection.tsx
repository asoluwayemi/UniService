import { useEffect, useState } from 'react';
import { Card, CardContent, Stack, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { FeedbackReportView } from './FeedbackReportView';
import type { Report } from './types';

/** 360 feedback reports attached to an appraisal form. Shows nothing when none are attached. */
export function AppraisalFeedbackSection({ formId }: { formId: number }) {
  const [reports, setReports] = useState<Report[]>([]);

  useEffect(() => {
    let live = true;
    Promise.resolve(httpClient.get<Report[]>(`/api/feedback360/appraisal/${formId}`))
      .then((r) => { if (live && Array.isArray(r?.data)) setReports(r.data); })
      .catch(() => undefined);
    return () => { live = false; };
  }, [formId]);

  if (reports.length === 0) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h6" gutterBottom>360 Feedback</Typography>
        <Stack spacing={3}>
          {reports.map((r) => <FeedbackReportView key={r.participantId} report={r} />)}
        </Stack>
      </CardContent>
    </Card>
  );
}
