import { HistoryGuard } from '@/features/admin-familias/useUnsavedChangesGuard';
import { ConnectionNotice } from './ConnectionNotice';
import { AppRoutes } from './routes';
import { ScreenTitle } from './screen-titles';
import { useSubmitFeedback } from './submit-feedback';

export function App() {
  useSubmitFeedback();
  return (
    <>
      <HistoryGuard />
      <ScreenTitle />
      <ConnectionNotice />
      <AppRoutes />
    </>
  );
}
