import { useEffect } from 'react';

const CHECK_INTERVAL_MS = 60_000;
// GitHub Pages can serve a cached page for a while after a deploy.
const RETRY_AFTER_MS = 10 * 60_000;
const STORAGE_KEY = 'unitask-site-reload';

/** Reloads the page once a newer build has been deployed. */
export function useAutoRefresh() {
  useEffect(() => {
    if (!import.meta.env.PROD) return;

    async function check() {
      try {
        const response = await fetch(`${import.meta.env.BASE_URL}version.json?t=${Date.now()}`, {
          cache: 'no-store',
        });
        if (!response.ok) return;
        const { buildId } = (await response.json()) as { buildId?: unknown };
        if (typeof buildId !== 'string' || buildId === __BUILD_ID__) return;

        // Guard against a reload loop while stale HTML is still being served.
        const [lastId, lastAt] = (window.sessionStorage.getItem(STORAGE_KEY) ?? '').split(':');
        if (lastId === buildId && Date.now() - Number(lastAt) < RETRY_AFTER_MS) return;
        window.sessionStorage.setItem(STORAGE_KEY, `${buildId}:${Date.now()}`);
        window.location.reload();
      } catch {
        // Offline or storage blocked: keep the current page.
      }
    }

    const onVisible = () => {
      if (document.visibilityState === 'visible') void check();
    };
    void check();
    const timer = window.setInterval(onVisible, CHECK_INTERVAL_MS);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, []);
}
