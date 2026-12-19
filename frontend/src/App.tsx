import { BrowserRouter } from 'react-router-dom';
import { BrandingProvider } from './app/BrandingContext';
import { AuthProvider } from './app/AuthContext';
import { AppRouter } from './app/router';
import { ConfirmProvider } from './components/ConfirmDialog';

export default function App() {
  return (
    <BrandingProvider>
      <ConfirmProvider>
        <BrowserRouter>
          <AuthProvider>
            <AppRouter />
          </AuthProvider>
        </BrowserRouter>
      </ConfirmProvider>
    </BrandingProvider>
  );
}
