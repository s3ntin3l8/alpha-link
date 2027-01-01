export function touchTick(pattern: number | number[] = 12) {
  try {
    if (typeof navigator === "undefined") return;
    navigator.vibrate?.(pattern);
  } catch {
    // Some browsers expose vibrate and still refuse the call.
  }
}
