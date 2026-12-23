import { useId, useState } from 'react';
import { Icon, type IconName } from '@/components/ui/icon';
import { cn } from '@/lib/utils';
import type { FamilyMember, FamilyWithMembers } from './schemas';

/** Names of each kind that a row shows before «Ver más». */
export const VISIBLE_MEMBERS = 3;

/** The same rule as the backend (Busqueda.patronLikeSinAcentos): no case, no accents, single spaces. */
const plain = (text: string) => text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim().replace(/\s+/g, ' ');

/** Whether the search found the family through this person, in either order of name and surname. */
export function memberMatches({ nombre, apellido }: FamilyMember, search: string): boolean {
  const term = plain(search);
  return term !== '' && plain(`${nombre} ${apellido} ${nombre}`).includes(term);
}

function MemberGroup({ label, icon, accent = false, members, empty, open, search }: { label: string; icon: IconName; accent?: boolean; members: FamilyMember[]; empty: string; open: boolean; search: string }) {
  const visible = open ? members : members.slice(0, VISIBLE_MEMBERS);
  return (
    <div className="relative min-w-0 pl-6">
      {/* From `md` the column heading says it, and here it stays for screen readers; the icon stays for everyone. */}
      <dt>
        <Icon name={icon} className={cn('absolute left-0 top-0.5 size-4', accent ? 'text-accent-fg' : 'text-muted')} />
        <span className="text-xs font-semibold text-muted md:sr-only">{label}</span>
      </dt>
      {visible.length === 0 ? <dd className="text-muted">{empty}</dd> : null}
      {visible.map((member, index) => {
        const name = `${member.nombre} ${member.apellido}`;
        // Two people may share a name and the contract sends no id: the position, in a list that is never reordered, is the key.
        return (
          <dd key={index} className="mt-1 break-words leading-snug first-of-type:mt-0">
            {memberMatches(member, search) ? <mark className="-mx-1 rounded bg-accent-soft box-decoration-clone px-1 font-bold text-accent-strong">{name}</mark> : name}
          </dd>
        );
      })}
    </div>
  );
}

/**
 * Who belongs to the family, told apart by a heading and an icon. A large family unfolds in place; it starts unfolded when the
 * person that was searched for would otherwise stay hidden. Its boxes are cells of the row grid from `md` on.
 */
export function FamilyMembers({ family, search }: { family: FamilyWithMembers; search: string }) {
  const id = useId();
  // What was chosen holds for the search it was chosen in: another one may be looking for somebody who is folded.
  const [chosen, setChosen] = useState<{ open: boolean; search: string } | null>(null);
  const hidden = [...family.tutores.slice(VISIBLE_MEMBERS), ...family.deportistas.slice(VISIBLE_MEMBERS)];
  const open = chosen?.search === search ? chosen.open : hidden.some((member) => memberMatches(member, search));
  return (
    <>
      <dl id={id} className="order-last col-span-2 grid gap-x-4 gap-y-3 text-sm sm:grid-cols-2 md:order-none md:contents">
        <MemberGroup label="Tutores" icon="users" members={family.tutores} empty="Sin tutores activos" open={open} search={search} />
        <MemberGroup label="Deportistas" icon="user-round" accent members={family.deportistas} empty="Sin deportistas activos" open={open} search={search} />
      </dl>
      {hidden.length > 0 ? (
        <div className="order-last col-span-2 -my-2 md:col-start-2">
          {/* Above the link that stretches over the row. */}
          <button type="button" aria-expanded={open} aria-controls={id} onClick={() => setChosen({ open: !open, search })}
            className="relative z-10 inline-flex min-h-11 items-center gap-1 rounded-md pl-6 pr-2 text-sm font-semibold text-accent-fg underline-offset-4 hover:underline">
            {open ? 'Ver menos' : `Ver más (${hidden.length})`}{' '}
            <span className="sr-only">integrantes de {family.nombreReferencia}</span>
            <Icon name="chevron-down" className={open ? 'size-4 rotate-180' : 'size-4'} />
          </button>
        </div>
      ) : null}
    </>
  );
}
