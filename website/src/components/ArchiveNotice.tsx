import { REPO_URL } from '../data/content';

export function ArchiveNotice() {
  return (
    <aside
      aria-label="Project status"
      className="border-b border-amber-600/30 bg-amber-100 px-4 py-3 text-center text-sm leading-relaxed text-amber-950 dark:border-amber-400/25 dark:bg-amber-950 dark:text-amber-100"
    >
      <strong className="font-semibold">UniTask is archived.</strong> As of December 2026 it is
      no longer maintained: no new releases, fixes or support. Study groups may stop working.{' '}
      <a href={REPO_URL} target="_blank" rel="noopener noreferrer" className="font-semibold underline">
        View the repository
      </a>
    </aside>
  );
}
