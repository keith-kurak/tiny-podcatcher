import { useState } from 'react';
import { Alert, Pressable, StyleSheet, View } from 'react-native';

import { BadgedIcon, type DestinationState } from '@/components/badged-icon';
import { RemoveDialog } from '@/components/remove-dialog';
import { afterNextPaint } from '@/lib/after-paint';
import { formatBytes } from '@/lib/format';
import { useIsOnWatchList, useWatchListMutations } from '@/lib/queries';
import { getWatchLimitState } from '@/lib/storage';
import { useWatchStatus } from '@/lib/watch-status-context';

interface WatchToggleProps {
  podcastId: string;
  episodeGuid: string;
}

export function WatchToggle({ podcastId, episodeGuid }: WatchToggleProps) {
  const { data: onWatchList = false } = useIsOnWatchList(episodeGuid);
  const { add, remove } = useWatchListMutations();
  const watchStatus = useWatchStatus(episodeGuid);
  const [showRemoveDialog, setShowRemoveDialog] = useState(false);
  // Set from the tap until the episode is on the list, or refused. Holds the guid, not a
  // boolean, because the episode list recycles rows: this state can outlive the episode.
  const [addingGuid, setAddingGuid] = useState<string | null>(null);
  const adding = addingGuid === episodeGuid;

  function handlePress() {
    if (adding) return;
    if (onWatchList) {
      setShowRemoveDialog(true);
      return;
    }
    // Show the queued state first. The limit check reads the feed of every queued episode.
    setAddingGuid(episodeGuid);
    afterNextPaint(addToQueue);
  }

  function doneAdding() {
    setAddingGuid((guid) => (guid === episodeGuid ? null : guid));
  }

  function addToQueue() {
    const limit = getWatchLimitState();
    if (!limit.allowed) {
      doneAdding();
      Alert.alert(
        'Watch storage limit reached',
        `Episodes queued for your watch use about ${formatBytes(limit.usedBytes)} of ` +
          `your ${formatBytes(limit.limitBytes)} limit. Remove one, or raise the limit ` +
          `in Settings, to queue another.`,
      );
      return;
    }
    add.mutate({ podcastId, episodeGuid }, { onSettled: doneAdding });
  }

  // Queued but the watch has not reported yet — treat as pending rather than idle,
  // so adding an episode gives immediate feedback even when the watch is away.
  let state: DestinationState = 'idle';
  if (onWatchList) {
    switch (watchStatus?.status) {
      case 'complete':
        state = 'complete';
        break;
      case 'error':
        state = 'error';
        break;
      case 'downloading':
        state = 'downloading';
        break;
      default:
        state = 'pending';
    }
  } else if (adding) {
    state = 'pending';
  }

  return (
    <>
      <Pressable onPress={handlePress} style={styles.button} hitSlop={8}>
        <View pointerEvents="none">
          <BadgedIcon
            name={{ ios: 'applewatch', android: 'watch', web: 'watch' }}
            state={state}
          />
        </View>
      </Pressable>
      <RemoveDialog
        visible={showRemoveDialog}
        title="Remove from watch?"
        message="This will remove the episode from your watch queue."
        onConfirm={() => {
          remove.mutate({ episodeGuid });
          setShowRemoveDialog(false);
        }}
        onDismiss={() => setShowRemoveDialog(false)}
      />
    </>
  );
}

const styles = StyleSheet.create({
  button: {
    padding: 4,
  },
});
