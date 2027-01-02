import { createContext, useContext } from 'react';
import type { Outcome } from './Notice';

/** What survives the screen being taken down by a lost connection. */
export interface Kept {
  /** The answer to the last thing done, and where it was done: account, season and type. */
  said: { where: string; outcome: Outcome } | null;
  say: (said: Kept['said']) => void;
  /** The connection was lost while something was being written or downloaded, and it has not ended yet. */
  interrupted: boolean;
}

export const KeptContext = createContext<Kept>({ said: null, say: () => {}, interrupted: false });

export const useKept = () => useContext(KeptContext);
