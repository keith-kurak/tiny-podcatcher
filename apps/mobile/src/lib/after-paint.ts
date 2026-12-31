/**
 * Run slow work after the UI has had a frame to show the state set just before this call.
 *
 * `setTimeout(work, 0)` alone is too early for a React Query update: `setQueryData`
 * notifies on its own zero timeout, and the render that follows is scheduled after `work`.
 */
export function afterNextPaint(work: () => void): void {
  requestAnimationFrame(() => setTimeout(work, 0));
}
