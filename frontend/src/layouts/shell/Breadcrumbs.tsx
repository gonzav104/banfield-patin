import { Link, useLocation } from 'react-router-dom';
import { Icon } from '@/components/ui/icon';
import { breadcrumbTrail, type ShellConfig } from './nav';

/** Where you are: group › entry › detail. Only the last crumb is the current page; the entry links back to its section. */
export function Breadcrumbs({ config }: { config: ShellConfig }) {
  const { pathname, search } = useLocation();
  const trail = breadcrumbTrail(config, pathname, search);
  return (
    <nav aria-label="Dónde estás" className="min-w-0">
      <div className="flex min-w-0 items-center gap-2 overflow-hidden text-sm text-muted">
        {trail.map((crumb, index) => {
          const last = index === trail.length - 1;
          return (
            <span key={`${crumb.label}-${index}`} className={last ? 'flex min-w-0 items-center gap-2' : 'flex shrink-0 items-center gap-2'}>
              {index > 0 ? <Icon name="chevron-right" className="size-4 text-line-strong" /> : null}
              {last ? (
                <span aria-current="page" className="truncate font-extrabold text-ink">{crumb.label}</span>
              ) : crumb.to ? (
                <Link to={{ pathname: crumb.to, search: crumb.search }} className="inline-flex min-h-11 items-center whitespace-nowrap font-semibold hover:text-ink hover:underline">{crumb.label}</Link>
              ) : (
                <span className="whitespace-nowrap">{crumb.label}</span>
              )}
            </span>
          );
        })}
      </div>
    </nav>
  );
}
