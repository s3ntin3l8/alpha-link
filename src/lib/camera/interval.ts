export const INTERVAL_SECONDS_MIN = 2;
export const INTERVAL_SECONDS_MAX = 300;
export const INTERVAL_COUNT_MIN = 1;
export const INTERVAL_COUNT_MAX = 200;

export type IntervalRequest = {
  seconds: number;
  count: number;
};

export function parseIntervalRequest(seconds: unknown, count: unknown): IntervalRequest {
  const interval = Number(seconds);
  const shots = Number(count);
  if (!Number.isInteger(interval) || interval < INTERVAL_SECONDS_MIN || interval > INTERVAL_SECONDS_MAX) {
    throw new Error(`Interval must be a whole number of seconds from ${INTERVAL_SECONDS_MIN} to ${INTERVAL_SECONDS_MAX}.`);
  }
  if (!Number.isInteger(shots) || shots < INTERVAL_COUNT_MIN || shots > INTERVAL_COUNT_MAX) {
    throw new Error(`Shot count must be a whole number from ${INTERVAL_COUNT_MIN} to ${INTERVAL_COUNT_MAX}.`);
  }
  return { seconds: interval, count: shots };
}

export function intervalVisible(options: {
  simulator: boolean;
  shootMode: string;
  availableApis: string[];
}): boolean {
  if (options.shootMode === "movie") return false;
  if (options.simulator) return true;
  if (options.availableApis.length === 0) return true;
  return options.availableApis.includes("actTakePicture");
}

export const LOCK_DELAYS = [3, 5, 10] as const;
export type LockDelay = (typeof LOCK_DELAYS)[number];
export const LOCK_GAP_MS = 400;

export function parseLockDelay(delay: unknown): LockDelay {
  const seconds = Number(delay);
  if (seconds === 3 || seconds === 5 || seconds === 10) return seconds;
  throw new Error("Lock delay must be 3, 5, or 10 seconds.");
}
