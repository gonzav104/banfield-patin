import { ConnectionNotice } from './ConnectionNotice';
import { AppRoutes } from './routes';
import { ScreenTitle } from './screen-titles';
import { useSubmitFeedback } from './submit-feedback';

export function App() {
  useSubmitFeedback();
  return (
    <>
      <ScreenTitle />
      <ConnectionNotice />
      <AppRoutes />
    </>
  );
}
