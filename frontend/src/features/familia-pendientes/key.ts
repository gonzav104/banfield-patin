import { identityKey, type FamilyIdentity } from '@/features/familia/identity';

/** Identity-scoped like every family read, so the home panel and the menu counter share one entry and no other identity can see it. */
export const familyPendingKey = (identity: FamilyIdentity) => ['familia', identityKey(identity), 'pending'] as const;
