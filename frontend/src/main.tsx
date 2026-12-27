import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import { setUpInstallableApp } from './app/pwa';
import '@fontsource-variable/inter';

setUpInstallableApp();

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
