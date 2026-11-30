import { QueryClientProvider } from '@tanstack/react-query';
import { Observe, ObserveRoot } from 'expo-observe';
import { DarkTheme, DefaultTheme, Stack, ThemeProvider } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useLayoutEffect, useState } from 'react';
import { StyleSheet, useColorScheme } from 'react-native';
import { GestureHandlerRootView } from 'react-native-gesture-handler';

import { AnimatedSplashOverlay } from '@/components/animated-icon';
import { AppOnboarding } from '@/components/onboarding';
import { UpdateBanner } from '@/components/update-banner';
import { useAutoUpdate } from '@/hooks/use-auto-update';
import { useFeedAutoRefresh } from '@/hooks/use-feed-auto-refresh';
import { getConnectedNodes } from '@/hooks/useWearDataLayer';
import { AudioProvider } from '@/lib/audio-context';
import { useAutoDownload } from '@/lib/auto-download';
import { syncBackgroundRefreshRegistration } from '@/lib/background-task-registration';
import { DownloadProvider } from '@/lib/download-context';
import {
  configureObserve,
  logAppStarted,
  logWatchConnectionChecked,
} from '@/lib/observe';
import { queryClient } from '@/lib/query-client';
import { useWatchEventReporting } from '@/lib/watch-events';
import { publishSubscriptionOrder } from '@/lib/watch-subscription-order';
import { getOnboardingSeen, setOnboardingSeen } from '@/lib/storage';
import { WatchStatusProvider } from '@/lib/watch-status-context';

// Before the first render, so startup metrics are collected under this config.
configureObserve();


/** Runs auto-download. A component of its own because it needs the download context. */
function AutoDownloadRunner() {
  useAutoDownload();
  return null;
}


function RootLayout() {
  const colorScheme = useColorScheme();
  // Read once, on mount. A lazy initialiser rather than an effect so the first render
  // already knows the answer — flashing the app for a frame before covering it with the
  // onboarding would defeat the point of a first-run introduction.
  const [showOnboarding, setShowOnboarding] = useState(() => !getOnboardingSeen());

  const finishOnboarding = () => {
    setOnboardingSeen();
    setShowOnboarding(false);
  };

  // App-wide rather than in the Settings footer that shows the result: an app resumed
  // for days on end should still pick up updates, whether or not anyone opens Settings.
  useAutoUpdate();
  useFeedAutoRefresh(queryClient);
  useWatchEventReporting();

  // Time to first render. `ObserveRoot` also marks it, but from a passive effect, and
  // React runs the passive effects of children first. The landing screen's
  // <ObserveInteractiveMarker /> therefore marked the app interactive before the root
  // marked the first render, and the native side drops a first render that arrives after
  // that: the metric never reached the dashboard. A layout effect runs before every
  // passive effect of the same commit, so this call is first. The later call from
  // `ObserveRoot` is then ignored.
  useLayoutEffect(() => {
    Observe.markFirstRender();
  }, []);

  useEffect(() => {
    logAppStarted();
    // Registration lives in the OS, and an install restored from backup, or a podcast
    // whose auto-download was set by an older build, can leave it out of step.
    void syncBackgroundRefreshRegistration();
    // The watch sorts by this order. Sent each launch so that a watch paired after the
    // last change still gets it.
    publishSubscriptionOrder();
    // Once per launch, as asked. Reported whether or not a watch answers: "no watch
    // paired" is the interesting half of this signal, and an event that only exists on
    // success cannot tell the difference between absent and broken.
    getConnectedNodes()
      .then((nodes) => logWatchConnectionChecked(nodes.length))
      .catch(() => logWatchConnectionChecked(0));
  }, []);

  // Time to Interactive is marked per screen, not here. The router integration reads the
  // current route to attribute the metric, and a layout above the navigator has no route
  // — calling it here is silently dropped. Every screen renders its own
  // <ObserveInteractiveMarker /> once it is genuinely usable.

  return (
    // Drag to reorder on the subscriptions tab needs this above every gesture.
    <GestureHandlerRootView style={styles.root}>
    <QueryClientProvider client={queryClient}>
      <DownloadProvider>
      <AutoDownloadRunner />
      <WatchStatusProvider>
      <AudioProvider>
        <ThemeProvider value={colorScheme === 'dark' ? DarkTheme : DefaultTheme}>
          <StatusBar style="auto" />
          <AnimatedSplashOverlay />
          {/*
            Rendered over the app rather than as a route: it is a one-time overlay, not a
            place you can navigate to, and keeping it out of the router means no onboarding
            entry appears in the navigation metrics or back stack.
          */}
          {showOnboarding && <AppOnboarding onDone={finishOnboarding} />}
          <Stack screenOptions={{ headerShown: false }}>
            <Stack.Screen name="(tabs)" />
            {/* Lives outside the tabs so it covers the tab bar while open. */}
            <Stack.Screen
              name="add-podcast"
              options={{
                presentation: 'modal',
                headerShown: true,
                title: 'Add Podcast',
              }}
            />
            {/*
              Pushed on top of the add-podcast modal, and a sibling of it rather than a
              screen nested inside it.

              Nesting a second Stack inside the modal route also works and arguably reads
              better in the file tree. Two flat screens win on the dismiss: subscribing
              has to close the modal *and* the search screen under it, and `router.dismiss`
              counts within the nearest stack — from a nested stack it pops to the search
              screen and stops, needing the parent navigator to finish the job. Here both
              screens are in the same stack, so `dismiss(2)` says exactly what it does.
            */}
            <Stack.Screen
              name="podcast-preview"
              options={{
                headerShown: true,
                title: 'Podcast',
              }}
            />
          </Stack>
          {/* After the navigator, so it floats above every screen. */}
          <UpdateBanner />
        </ThemeProvider>
      </AudioProvider>
      </WatchStatusProvider>
      </DownloadProvider>
    </QueryClientProvider>
    </GestureHandlerRootView>
  );
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
  },
});

// Wrapping the root is what records Time to First Render.
export default ObserveRoot.wrap(RootLayout);
