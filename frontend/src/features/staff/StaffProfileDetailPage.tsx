import { LoadingState } from '../../components/PageStates';
import { usePageTitle } from '../../app/BrandingContext';
import { useCallback, useEffect, useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import {
  Alert,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  IconButton,
  List,
  ListItem,
  ListItemButton,
  ListItemSecondaryAction,
  ListItemText,
  Stack,
  Tab,
  Tabs,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/Delete';
import EditIcon from '@mui/icons-material/Edit';
import DescriptionIcon from '@mui/icons-material/Description';

import { httpClient } from '../../app/httpClient';
import { useAuth } from '../../app/AuthContext';
import { StaffProfileCard } from './StaffProfileCard';
import { EditStaffProfileDialog } from './EditStaffProfileDialog';
import { AddQualificationDialog } from './AddQualificationDialog';
import { AddEmploymentHistoryDialog } from './AddEmploymentHistoryDialog';
import { AcademicProgressSection } from './AcademicProgressSection';
import { NonAcademicProgressSection } from './NonAcademicProgressSection';
import { GenerateCvModal } from './GenerateCvModal';
import { BenefitsTab, ConductTab, DocumentsTab, TrainingTab } from './StaffRecordTabs';
import { TenureCard } from '../tenure/TenureCard';
import { RetirementCard } from '../retirement/RetirementCard';
import { ServiceBondCard } from '../sabbatical/ServiceBondCard';
import type { StaffProfile } from './types';
import type { AppraisalSummary } from '../appraisal/types';

export function StaffProfileDetailPage() {
  usePageTitle('Staff profile');
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { hasPermission } = useAuth();
  const canWrite = hasPermission('STAFF_WRITE');
  const canReadAppraisals = hasPermission('APPRAISAL_READ');

  const [profile, setProfile] = useState<StaffProfile | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [editOpen, setEditOpen] = useState(false);
  const [addQualificationOpen, setAddQualificationOpen] = useState(false);
  const [addHistoryOpen, setAddHistoryOpen] = useState(false);
  const [cvModalOpen, setCvModalOpen] = useState(false);
  const [appraisals, setAppraisals] = useState<AppraisalSummary[] | null>(null);
  const [tab, setTab] = useState('overview');

  // Each record tab appears only for people allowed to read it.
  const tabs = [
    { key: 'overview', label: 'Overview', show: true },
    { key: 'service', label: 'Appointment & Retirement', show: true },
    { key: 'training', label: 'Training', show: hasPermission('TRAINING_MANAGE') },
    { key: 'conduct', label: 'Conduct', show: hasPermission('DISCIPLINE_MANAGE') },
    { key: 'benefits', label: 'Pension & Benefits', show: hasPermission('BENEFITS_MANAGE') },
    { key: 'documents', label: 'Documents', show: hasPermission('DOCUMENT_MANAGE') },
  ].filter((t) => t.show);

  const load = useCallback(() => {
    httpClient
      .get<StaffProfile>(`/api/staff/${id}`)
      .then((res) => setProfile(res.data))
      .catch(() => setError('Could not load this staff profile.'));
  }, [id]);

  useEffect(() => {
    load();
  }, [load]);

  useEffect(() => {
    if (!canReadAppraisals || !id) return;
    httpClient
      .get<AppraisalSummary[]>(`/api/appraisals/staff/${id}`)
      .then((res) => setAppraisals(res.data))
      .catch(() => setAppraisals([]));
  }, [id, canReadAppraisals]);

  async function removeQualification(qualificationId: number) {
    await httpClient.delete(`/api/staff/${id}/qualifications/${qualificationId}`);
    load();
  }

  async function removeEmploymentHistory(historyId: number) {
    await httpClient.delete(`/api/staff/${id}/employment-history/${historyId}`);
    load();
  }

  if (error) {
    return <Alert severity="error">{error}</Alert>;
  }

  if (!profile) {
    return (
      <LoadingState variant="detail" />
    );
  }

  const isAcademic = profile.category === 'ACADEMIC';

  return (
    <Stack spacing={3}>
      <Stack direction="row" justifyContent="space-between" alignItems="center">
        <Typography variant="h4" component="h1">Staff profile</Typography>
        <Stack direction="row" spacing={1.5}>
          <Button
            variant="contained"
            color="primary"
            startIcon={<DescriptionIcon />}
            onClick={() => setCvModalOpen(true)}
            sx={{ fontWeight: 700, borderRadius: '10px' }}
          >
            Generate CV
          </Button>
          {canWrite && (
            <Button variant="outlined" startIcon={<EditIcon />} onClick={() => setEditOpen(true)}>
              Edit Profile
            </Button>
          )}
        </Stack>
      </Stack>

      <StaffProfileCard profile={profile} />

      {tabs.length > 1 && (
        <Tabs value={tab} onChange={(_, v: string) => setTab(v)} variant="scrollable" sx={{ borderBottom: 1, borderColor: 'divider' }}>
          {tabs.map((t) => <Tab key={t.key} value={t.key} label={t.label} />)}
        </Tabs>
      )}

      {tab === 'service' && (
        <TenureCard staffProfileId={profile.id} staffName={`${profile.firstName} ${profile.lastName}`} canDecide={canWrite} />
      )}
      {tab === 'service' && <ServiceBondCard staffProfileId={profile.id} />}
      {tab === 'service' && hasPermission('RETIREMENT_MANAGE') && <RetirementCard staffProfileId={profile.id} />}
      {tab === 'training' && <TrainingTab staffProfileId={profile.id} />}
      {tab === 'conduct' && <ConductTab staffProfileId={profile.id} />}
      {tab === 'benefits' && <BenefitsTab staffProfileId={profile.id} />}
      {tab === 'documents' && <DocumentsTab staffProfileId={profile.id} />}

      {tab === 'overview' && (<>
      {/* Progress & Activities Section (Academic vs Non-Academic) */}
      {isAcademic ? (
        <AcademicProgressSection staffProfileId={profile.id} isMine={false} />
      ) : (
        <NonAcademicProgressSection
          staffProfileId={profile.id}
          isMine={false}
          scheduleOfDuties={profile.scheduleOfDuties}
        />
      )}

      <Card>
        <CardContent>
          <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
            <Typography variant="h6" sx={{ fontWeight: 800 }}>Academic & Professional Qualifications</Typography>
            {canWrite && (
              <IconButton aria-label="Add qualification" onClick={() => setAddQualificationOpen(true)} size="small">
                <AddIcon fontSize="small" />
              </IconButton>
            )}
          </Stack>
          {profile.qualifications.length === 0 ? (
            <Typography color="text.secondary">No qualifications recorded.</Typography>
          ) : (
            <List disablePadding>
              {profile.qualifications.map((q) => (
                <ListItem key={q.id} divider>
                  <ListItemText
                    primary={`${q.degree}${q.fieldOfStudy ? ` — ${q.fieldOfStudy}` : ''}`}
                    secondary={`${q.institution}${q.yearObtained ? ` (${q.yearObtained})` : ''}`}
                  />
                  {canWrite && (
                    <ListItemSecondaryAction>
                      <IconButton
                        edge="end"
                        aria-label={`Remove qualification ${q.degree}`}
                        onClick={() => removeQualification(q.id)}
                      >
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </ListItemSecondaryAction>
                  )}
                </ListItem>
              ))}
            </List>
          )}
        </CardContent>
      </Card>

      <Card>
        <CardContent>
          <Stack direction="row" justifyContent="space-between" alignItems="center" sx={{ mb: 1 }}>
            <Typography variant="h6" sx={{ fontWeight: 800 }}>Employment & Cadre History</Typography>
            {canWrite && (
              <IconButton aria-label="Add employment history" onClick={() => setAddHistoryOpen(true)} size="small">
                <AddIcon fontSize="small" />
              </IconButton>
            )}
          </Stack>
          {profile.employmentHistory.length === 0 ? (
            <Typography color="text.secondary">No employment history recorded.</Typography>
          ) : (
            <List disablePadding>
              {profile.employmentHistory.map((h) => (
                <ListItem key={h.id} divider>
                  <ListItemText
                    primary={`${h.positionTitle} — ${h.organization}`}
                    secondary={`${h.startDate ?? 'Unknown'} – ${h.endDate ?? 'Present'}${h.description ? ` · ${h.description}` : ''}`}
                  />
                  {canWrite && (
                    <ListItemSecondaryAction>
                      <IconButton
                        edge="end"
                        aria-label={`Remove employment history at ${h.organization}`}
                        onClick={() => removeEmploymentHistory(h.id)}
                      >
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </ListItemSecondaryAction>
                  )}
                </ListItem>
              ))}
            </List>
          )}
        </CardContent>
      </Card>

      {canReadAppraisals && (
        <Card>
          <CardContent>
            <Typography variant="h6" sx={{ fontWeight: 800, mb: 1 }}>
              Appraisal History
            </Typography>
            {appraisals === null ? (
              <Typography color="text.secondary">Loading…</Typography>
            ) : appraisals.length === 0 ? (
              <Typography color="text.secondary">No appraisals recorded.</Typography>
            ) : (
              <List disablePadding>
                {appraisals.map((a) => (
                  <ListItem key={a.id} divider disablePadding>
                    <ListItemButton onClick={() => navigate(`/appraisals/${a.id}`)}>
                      <ListItemText primary={`${a.cycleYear} Appraisal`} />
                      <Chip label={a.status.replace(/_/g, ' ')} size="small" color={a.status === 'COMPLETED' ? 'success' : 'default'} />
                    </ListItemButton>
                  </ListItem>
                ))}
              </List>
            )}
          </CardContent>
        </Card>
      )}
      </>)}

      {editOpen && (
        <EditStaffProfileDialog
          open
          profile={profile}
          onClose={() => setEditOpen(false)}
          onSaved={() => {
            setEditOpen(false);
            load();
          }}
        />
      )}
      {addQualificationOpen && (
        <AddQualificationDialog
          open
          staffProfileId={profile.id}
          onClose={() => setAddQualificationOpen(false)}
          onAdded={() => {
            setAddQualificationOpen(false);
            load();
          }}
        />
      )}
      {addHistoryOpen && (
        <AddEmploymentHistoryDialog
          open
          staffProfileId={profile.id}
          onClose={() => setAddHistoryOpen(false)}
          onAdded={() => {
            setAddHistoryOpen(false);
            load();
          }}
        />
      )}
      {cvModalOpen && (
        <GenerateCvModal
          open
          profile={profile}
          onClose={() => setCvModalOpen(false)}
        />
      )}
    </Stack>
  );
}
