import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter, RouterProvider } from 'react-router-dom';
import { App } from './app/App';
import { AppErrorBoundary } from './app/AppErrorBoundary';
import { AppProviders } from './app/providers';
import './styles.css';

const container = document.getElementById('root');
if (!container) throw new Error('Root element not found');

// A data router with a single catch-all route: the <Routes> tree stays as it is, and unsaved forms can hold the Back button.
// The error boundary sits inside the route, otherwise the router's own error screen would answer first.
const router = createBrowserRouter([
  {
    path: '*',
    element: (
      <AppErrorBoundary>
        <App />
      </AppErrorBoundary>
    ),
  },
]);

createRoot(container).render(
  <StrictMode>
    <AppErrorBoundary>
      <AppProviders>
        <RouterProvider router={router} />
      </AppProviders>
    </AppErrorBoundary>
  </StrictMode>,
);
