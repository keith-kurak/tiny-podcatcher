import { useEffect } from 'react';
import { Platform } from 'react-native';

import WearDataLayerModule from '../../modules/wear-data-layer/src';
import { logWatchEvent } from './observe';
import { getSeenWatchEventIds, setSeenWatchEventIds } from './storage';

/** The watch keeps 50 events. More than that here, so an id is never forgotten too soon. */
const MAX_SEEN_IDS = 200;

/** An event name becomes part of a telemetry event name, so it must be plain. */
const NAME_PATTERN = /^[a-z0-9_.]{1,64}$/;

type Attributes = Record<string, string | number | boolean>;

interface WatchEvent {
  id: string;
  name: string;
  at: number;
  attributes: Attributes;
}

/**
 * Read the watch's payload. Everything in it is from another app build, possibly a newer
 * one, so each field is checked and a bad entry is dropped, not thrown on.
 */
function parseWatchEvents(json: string): WatchEvent[] {
  let parsed: unknown;
  try {
    parsed = JSON.parse(json);
  } catch {
    return [];
  }
  if (!Array.isArray(parsed)) return [];
  const events: WatchEvent[] = [];
  for (const entry of parsed) {
    if (typeof entry !== 'object' || entry === null) continue;
    const { id, name, at, attributes } = entry as Record<string, unknown>;
    if (typeof id !== 'string' || id.length === 0) continue;
    if (typeof name !== 'string' || !NAME_PATTERN.test(name)) continue;
    const clean: Attributes = {};
    if (typeof attributes === 'object' && attributes !== null) {
      for (const [key, value] of Object.entries(attributes)) {
        if (typeof value === 'string' || typeof value === 'number' || typeof value === 'boolean') {
          clean[key] = value;
        }
      }
    }
    events.push({
      id,
      name,
      at: typeof at === 'number' && Number.isFinite(at) ? at : Date.now(),
      attributes: clean,
    });
  }
  return events;
}

/** Report each event this phone has not reported before. Returns how many it reported. */
export function reportWatchEvents(json: string): number {
  const events = parseWatchEvents(json);
  if (events.length === 0) return 0;
  const seen = getSeenWatchEventIds();
  const seenSet = new Set(seen);
  let reported = 0;
  for (const event of events) {
    if (seenSet.has(event.id)) continue;
    seenSet.add(event.id);
    seen.push(event.id);
    logWatchEvent(event);
    reported += 1;
  }
  if (reported > 0) setSeenWatchEventIds(seen.slice(-MAX_SEEN_IDS));
  return reported;
}

/**
 * Report watch events as telemetry, for as long as the app runs.
 *
 * Asks for the replicated log after it subscribes. The listener sees only a change made
 * while this app runs, and the usual case is an event the watch recorded while it was
 * closed.
 */
export function useWatchEventReporting(): void {
  useEffect(() => {
    if (Platform.OS !== 'android') return;
    const subscription = WearDataLayerModule.addListener('onWatchEvents', (event) => {
      reportWatchEvents(event.json);
    });
    // A build whose native module is older than this JS has no such function.
    WearDataLayerModule.requestWatchEvents?.().catch(() => {});
    return () => subscription.remove();
  }, []);
}
