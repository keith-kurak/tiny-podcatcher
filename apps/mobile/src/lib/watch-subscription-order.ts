import { syncSubscriptions } from '@/hooks/useWearDataLayer';

import { getSubscriptions } from './storage';

/** The last payload handed to the Data Layer by this runtime. */
let lastPublished: string | null = null;

/**
 * Publish the subscriptions, in their stored order, to the watch.
 *
 * The watch uses the order of the ids for its "Manual (from phone)" list sort. The stored
 * order is the "Manual" order on the Subscriptions tab. See docs/watch-sync.md.
 *
 * Safe to call often: an unchanged list is not sent again. Each send replicates over
 * Bluetooth, so the callers do not need their own check.
 */
export function publishSubscriptionOrder(): void {
  const items = getSubscriptions().map((p) => ({ id: p.id, title: p.title }));
  const json = JSON.stringify(items);
  if (json === lastPublished) return;
  lastPublished = json;
  syncSubscriptions(items).catch(() => {
    // No Wearable API, or the write failed. Let the next call try again.
    lastPublished = null;
  });
}
