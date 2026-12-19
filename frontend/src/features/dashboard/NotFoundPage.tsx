import { Link as RouterLink } from 'react-router-dom';
import { Button } from '@mui/material';
import TravelExploreIcon from '@mui/icons-material/TravelExplore';
import { usePageTitle } from '../../app/BrandingContext';
import { EmptyState } from '../../components/PageStates';

export function NotFoundPage() {
  usePageTitle('Page not found');
  return (
    <EmptyState
      icon={<TravelExploreIcon />}
      title="This page doesn't exist"
      description="The link may be out of date, or the page may have moved. Use the menu, or go back to your dashboard."
      action={
        <Button variant="contained" component={RouterLink} to="/dashboard">
          Go to dashboard
        </Button>
      }
    />
  );
}
