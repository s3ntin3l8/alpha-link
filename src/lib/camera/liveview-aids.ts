/** App-side live-view aids computed from the remote JPEG, not from a camera overlay command. */

export const HIGHLIGHT_LEVEL = 250;
export const HISTOGRAM_BINS = 64;

export function luma(r: number, g: number, b: number): number {
  return Math.round(0.2126 * r + 0.7152 * g + 0.0722 * b);
}

export function isHighlight(r: number, g: number, b: number, level = HIGHLIGHT_LEVEL): boolean {
  return r >= level || g >= level || b >= level;
}

export function histogramFromRgba(
  pixels: ArrayLike<number>,
  width: number,
  height: number,
  options?: { stride?: number; bins?: number },
): number[] {
  const bins = options?.bins ?? HISTOGRAM_BINS;
  const stride = Math.max(1, options?.stride ?? 1);
  const counts = new Array<number>(bins).fill(0);
  if (width <= 0 || height <= 0 || bins <= 0) return counts;
  for (let y = 0; y < height; y += stride) {
    for (let x = 0; x < width; x += stride) {
      const i = (y * width + x) * 4;
      const value = luma(pixels[i] ?? 0, pixels[i + 1] ?? 0, pixels[i + 2] ?? 0);
      const bin = Math.min(bins - 1, Math.floor((value * bins) / 256));
      counts[bin] += 1;
    }
  }
  return counts;
}

export function highlightCount(
  pixels: ArrayLike<number>,
  width: number,
  height: number,
  options?: { stride?: number; level?: number },
): number {
  const stride = Math.max(1, options?.stride ?? 1);
  const level = options?.level ?? HIGHLIGHT_LEVEL;
  let count = 0;
  if (width <= 0 || height <= 0) return 0;
  for (let y = 0; y < height; y += stride) {
    for (let x = 0; x < width; x += stride) {
      const i = (y * width + x) * 4;
      if (isHighlight(pixels[i] ?? 0, pixels[i + 1] ?? 0, pixels[i + 2] ?? 0, level)) count += 1;
    }
  }
  return count;
}

/** Rule-of-thirds positions as fractions of the live-view frame. */
export function gridFractions(): number[] {
  return [1 / 3, 2 / 3];
}

export function histogramPeak(counts: number[]): number {
  let peak = 1;
  for (const count of counts) if (count > peak) peak = count;
  return peak;
}
