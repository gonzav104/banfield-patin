import { useEffect } from 'react';

const REASONS = '[role="alert"], [aria-invalid="true"]';
/** Time for a validation or a request state to reach the screen when it changes nothing the observer can see. */
const SETTLE_MS = 50;

function reveal(target: HTMLElement) {
  if (!target.matches('input, select, textarea, button, a[href], [tabindex]')) target.tabIndex = -1;
  target.focus({ preventScroll: true });
  target.scrollIntoView?.({ block: 'center' });
}

/**
 * After a form is sent, follows what it shows until the person does something else: the notice or the invalid field that
 * explains a rejection is brought into view and focused, and a button that was disabled while sending gets the focus back.
 * The notice is followed even when that button stays disabled, as after a conflict or a result that could not be confirmed.
 * One listener for the whole application, so every form behaves the same.
 */
export function useSubmitFeedback() {
  useEffect(() => {
    let stop = () => {};

    function follow(event: SubmitEvent) {
      stop();
      const form = event.target as HTMLFormElement;
      // A form that moves the focus by itself after a rejection says so, and is left alone.
      if (form.dataset.ownFocus !== undefined) return;
      const sender = event.submitter ?? (document.activeElement as HTMLElement | null);
      // A form whose notice lives next to it marks the area with `data-feedback-scope`.
      const scope = form.closest<HTMLElement>('[data-feedback-scope]') ?? form;
      // What was already on screen around the form is not the answer to this submit.
      const standing = new Set([...scope.querySelectorAll(REASONS)].filter((element) => !form.contains(element)));
      // A notice the form was already showing belongs to an earlier attempt: an invalid field or a new notice comes first.
      const earlier = new Set(form.querySelectorAll('[role="alert"]'));
      let shown: HTMLElement | null = null;

      const check = () => {
        if (!form.isConnected) return stop();
        if (form.querySelector('[aria-busy="true"]')) return;
        const active = document.activeElement;
        const lost = !active || active === document.body;
        if (!lost && !form.contains(active)) return stop();
        const reasons = [...scope.querySelectorAll<HTMLElement>(REASONS)].filter((element) => !standing.has(element));
        const reason = reasons.find((element) => !earlier.has(element)) ?? reasons[0] ?? null;
        if (reason && (reason !== shown || lost || active === sender)) {
          shown = reason;
          reveal(reason);
        } else if (!reason && lost && sender?.isConnected && !sender.matches(':disabled')) {
          sender.focus();
        }
      };

      const observer = new MutationObserver(check);
      observer.observe(scope, { childList: true, subtree: true, attributes: true, attributeFilter: ['disabled', 'aria-busy', 'aria-invalid'] });
      const timer = window.setTimeout(check, SETTLE_MS);
      const moveOn = () => stop();
      document.addEventListener('pointerdown', moveOn, true);
      document.addEventListener('keydown', moveOn, true);
      stop = () => {
        stop = () => {};
        observer.disconnect();
        window.clearTimeout(timer);
        document.removeEventListener('pointerdown', moveOn, true);
        document.removeEventListener('keydown', moveOn, true);
      };
    }

    document.addEventListener('submit', follow, true);
    return () => {
      stop();
      document.removeEventListener('submit', follow, true);
    };
  }, []);
}
