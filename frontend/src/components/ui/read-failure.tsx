import { commonErrorMessage } from '@/features/auth/messages';
import { ApiError } from '@/lib/api-error';
import { Alert } from './alert';
import { Button } from './button';

/**
 * A read that failed, told the same way everywhere: no connection, service down and server problem have one text each.
 * `fallback` is what the screen says for the rest, including a refusal it words itself. A retry is only offered when it can change the answer.
 */
export function ReadFailure({ error, fallback, message, retryLabel = 'Reintentar', onRetry }: {
  error: unknown;
  fallback?: string;
  /** The feature already worded this failure. */
  message?: string;
  retryLabel?: string;
  onRetry: () => void;
}) {
  const problem = ApiError.from(error);
  const refused = problem.kind === 'forbidden' || problem.status === 404;
  return (
    <div className="space-y-3">
      <Alert tone="error">{message ?? commonErrorMessage(problem) ?? fallback}</Alert>
      {refused ? null : (
        <Button variant="outline" onClick={onRetry}>
          {retryLabel}
        </Button>
      )}
    </div>
  );
}
