export type ColorTemperatureRange = {
  min: number;
  max: number;
  step: number;
};

export function parseColorTemperatureRange(value: unknown): ColorTemperatureRange | null {
  if (!Array.isArray(value) || value.length < 3) return null;
  const max = Number(value[0]);
  const min = Number(value[1]);
  const step = Number(value[2]);
  if (![min, max, step].every((n) => Number.isFinite(n))) return null;
  if (min <= 0 || max <= min || step <= 0) return null;
  return { min, max, step };
}

export function colorTemperatureVisible(options: {
  whiteBalance: string;
  candidates: string[];
  range: ColorTemperatureRange | null;
  simulator?: boolean;
  availableApis?: string[];
}): boolean {
  if (!options.range) return false;
  const listed =
    options.whiteBalance === "Color Temperature" || options.candidates.includes("Color Temperature");
  if (!listed) return false;
  if (options.simulator) return true;
  if (!options.availableApis || options.availableApis.length === 0) return true;
  return options.availableApis.includes("setWhiteBalance");
}

export function clampColorTemperature(value: number, range: ColorTemperatureRange): number {
  const stepped = Math.round((value - range.min) / range.step) * range.step + range.min;
  return Math.max(range.min, Math.min(range.max, stepped));
}

export function whiteBalanceFromAvailable(result: unknown): {
  mode: string;
  colorTemperature: number | null;
  candidates: string[];
  range: ColorTemperatureRange | null;
} {
  if (!Array.isArray(result)) {
    return { mode: "", colorTemperature: null, candidates: [], range: null };
  }
  const current = result[0] && typeof result[0] === "object" && !Array.isArray(result[0])
    ? (result[0] as Record<string, unknown>)
    : null;
  const mode = typeof current?.whiteBalanceMode === "string" ? current.whiteBalanceMode : "";
  const kelvin =
    typeof current?.colorTemperature === "number" && current.colorTemperature > 0
      ? current.colorTemperature
      : null;
  const candidates: string[] = [];
  let range: ColorTemperatureRange | null = null;
  if (Array.isArray(result[1])) {
    for (const item of result[1]) {
      if (!item || typeof item !== "object" || Array.isArray(item)) continue;
      const row = item as Record<string, unknown>;
      if (typeof row.whiteBalanceMode === "string") candidates.push(row.whiteBalanceMode);
      if (row.whiteBalanceMode === "Color Temperature") {
        range = parseColorTemperatureRange(row.colorTemperatureRange);
      }
    }
  }
  return { mode, colorTemperature: kelvin, candidates, range };
}
