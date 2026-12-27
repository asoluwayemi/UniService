import { useEffect, useState } from 'react';
import { Card, CardContent, Typography } from '@mui/material';
import { httpClient } from '../../app/httpClient';
import { GoalPlanView } from './GoalPlanView';
import type { AppraisalGoals } from './types';

/** The agreed goals and their final progress, shown read-only inside an appraisal form. */
export function AppraisalGoalsSection({ formId }: { formId: number }) {
  const [data, setData] = useState<AppraisalGoals | null>(null);

  useEffect(() => {
    let live = true;
    Promise.resolve(httpClient.get<AppraisalGoals>(`/api/goals/appraisal/${formId}`))
      .then((r) => { if (live && r?.data && 'plan' in r.data) setData(r.data); })
      .catch(() => undefined);
    return () => { live = false; };
  }, [formId]);

  if (!data) return null;
  return (
    <Card>
      <CardContent>
        <Typography variant="h6" gutterBottom>Performance Goals</Typography>
        {data.plan === null ? (
          <Typography color="text.secondary">No goals were agreed for this year.</Typography>
        ) : (
          <GoalPlanView plan={data.plan} readOnly />
        )}
        {data.appraisalGoalScore !== null && (
          <Typography sx={{ mt: 2 }}>
            Goal score carried into this appraisal: <strong>{Number(data.appraisalGoalScore).toFixed(2)}</strong> out of 5
          </Typography>
        )}
      </CardContent>
    </Card>
  );
}
