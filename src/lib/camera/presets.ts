import { movieFileFormatVisible } from "./movie-format";
import { SETTING_KEYS, type CameraStatus, type SettingKey } from "./types";
import { colorTemperatureVisible } from "./white-balance";

export const PRESET_STORE_KEY = "alpha-remote-camera-presets";

export const PRESET_APPLY_ORDER: SettingKey[] = [
  "shootMode",
  "exposureMode",
  "movieFileFormat",
  "movieQuality",
  "whiteBalance",
  "colorTemperature",
  "iso",
  "shutter",
  "aperture",
  "ev",
  "focusMode",
  "driveMode",
  "selfTimer",
  "flashMode",
  "wirelessFlash",
  "programShift",
];

export const PRESET_LABELS: Record<SettingKey, string> = {
  shootMode: "Shoot mode",
  exposureMode: "Exposure mode",
  iso: "ISO",
  shutter: "Shutter",
  aperture: "Aperture",
  ev: "Compensation",
  whiteBalance: "White balance",
  colorTemperature: "Color temperature",
  focusMode: "Focus mode",
  selfTimer: "Self-timer",
  flashMode: "Flash",
  driveMode: "Drive mode",
  movieQuality: "Movie quality",
  movieFileFormat: "Movie file format",
  wirelessFlash: "Wireless flash",
  programShift: "Program shift",
};

const SETTERS: Record<SettingKey, string> = {
  shootMode: "setShootMode",
  exposureMode: "setExposureMode",
  iso: "setIsoSpeedRate",
  shutter: "setShutterSpeed",
  aperture: "setFNumber",
  ev: "setExposureCompensation",
  whiteBalance: "setWhiteBalance",
  colorTemperature: "setWhiteBalance",
  focusMode: "setFocusMode",
  selfTimer: "setSelfTimer",
  flashMode: "setFlashMode",
  driveMode: "setContShootingMode",
  movieQuality: "setMovieQuality",
  movieFileFormat: "setMovieFileFormat",
  wirelessFlash: "setWirelessFlashSetting",
  programShift: "setProgramShift",
};

export type CameraPreset = {
  id: string;
  name: string;
  savedAt: string;
  settings: Partial<Record<SettingKey, string>>;
};

export type PresetSkip = {
  key: SettingKey;
  value: string;
  reason: string;
};

export type PresetApplyResult = {
  applied: SettingKey[];
  skipped: PresetSkip[];
};

function isSimulator(status: CameraStatus): boolean {
  return status.mode === "simulator";
}

function setterListed(status: CameraStatus, key: SettingKey): boolean {
  if (isSimulator(status)) return true;
  if (status.availableApis.length === 0) return true;
  return status.availableApis.includes(SETTERS[key]);
}

function candidatesFor(status: CameraStatus, key: SettingKey): string[] | null {
  switch (key) {
    case "shootMode":
      return status.candidates.shootMode;
    case "exposureMode":
      return status.candidates.exposureMode;
    case "iso":
      return status.candidates.iso;
    case "shutter":
      return status.candidates.shutter;
    case "aperture":
      return status.candidates.aperture;
    case "whiteBalance":
      return status.candidates.whiteBalance;
    case "focusMode":
      return status.candidates.focusMode;
    case "selfTimer":
      return status.candidates.selfTimer;
    case "flashMode":
      return status.candidates.flashMode;
    case "driveMode":
      return status.candidates.driveMode;
    case "movieQuality":
      return status.candidates.movieQuality;
    case "movieFileFormat":
      return status.candidates.movieFileFormat;
    case "wirelessFlash":
      return status.candidates.wirelessFlash;
    default:
      return null;
  }
}

function currentValue(status: CameraStatus, key: SettingKey): string {
  switch (key) {
    case "shootMode":
      return status.shootMode;
    case "exposureMode":
      return status.exposureMode;
    case "iso":
      return status.iso;
    case "shutter":
      return status.shutter;
    case "aperture":
      return status.aperture;
    case "ev":
      return String(status.ev);
    case "whiteBalance":
      return status.whiteBalance;
    case "colorTemperature":
      return status.colorTemperature == null ? "" : String(status.colorTemperature);
    case "focusMode":
      return status.focusMode;
    case "selfTimer":
      return String(status.selfTimer);
    case "flashMode":
      return status.flashMode;
    case "driveMode":
      return status.driveMode;
    case "movieQuality":
      return status.movieQuality;
    case "movieFileFormat":
      return status.movieFileFormat;
    case "wirelessFlash":
      return status.wirelessFlash;
    case "programShift":
      return String(status.programShift);
  }
}

function kelvinRange(status: CameraStatus) {
  if (status.colorTemperatureMax <= status.colorTemperatureMin) return null;
  return {
    min: status.colorTemperatureMin,
    max: status.colorTemperatureMax,
    step: status.colorTemperatureStep || 100,
  };
}

export function settingListedForPreset(status: CameraStatus, key: SettingKey): boolean {
  if (!setterListed(status, key)) return false;
  if (key === "ev") return status.evMax > status.evMin;
  if (key === "programShift") {
    return (
      status.programShiftMax > status.programShiftMin &&
      status.exposureMode.toLowerCase().includes("program") &&
      setterListed(status, "programShift")
    );
  }
  if (key === "colorTemperature") {
    return (
      status.whiteBalance === "Color Temperature" &&
      status.colorTemperature != null &&
      colorTemperatureVisible({
        whiteBalance: status.whiteBalance,
        candidates: status.candidates.whiteBalance,
        range: kelvinRange(status),
        simulator: isSimulator(status),
        availableApis: status.availableApis,
      })
    );
  }
  if (key === "movieFileFormat") {
    return movieFileFormatVisible({
      simulator: isSimulator(status),
      availableApis: status.availableApis,
      candidates: status.candidates.movieFileFormat,
    });
  }
  const candidates = candidatesFor(status, key);
  return Boolean(candidates && candidates.length > 0 && currentValue(status, key));
}

export function capturePresetSettings(status: CameraStatus): Partial<Record<SettingKey, string>> {
  const settings: Partial<Record<SettingKey, string>> = {};
  for (const key of SETTING_KEYS) {
    if (!settingListedForPreset(status, key)) continue;
    const value = currentValue(status, key);
    if (!value) continue;
    settings[key] = value;
  }
  return settings;
}

export function skipReasonForValue(status: CameraStatus, key: SettingKey, value: string): string | null {
  const label = PRESET_LABELS[key];
  if (!settingListedForPreset(status, key) && key !== "colorTemperature" && key !== "programShift") {
    return `${label} is not listed on the camera now.`;
  }
  if (key === "colorTemperature") {
    const visible = colorTemperatureVisible({
      whiteBalance: status.whiteBalance,
      candidates: status.candidates.whiteBalance,
      range: kelvinRange(status),
      simulator: isSimulator(status),
      availableApis: status.availableApis,
    });
    if (!visible || !setterListed(status, key)) {
      return `${label} is not listed on the camera now.`;
    }
    const kelvin = Number(value);
    const range = kelvinRange(status);
    if (!Number.isFinite(kelvin) || !range || kelvin < range.min || kelvin > range.max) {
      return `${label} ${value} is not available now.`;
    }
    return null;
  }
  if (key === "programShift") {
    if (!settingListedForPreset(status, key)) {
      return `${label} is not listed on the camera now.`;
    }
    const shift = Number(value);
    if (!Number.isFinite(shift) || shift < status.programShiftMin || shift > status.programShiftMax) {
      return `${label} ${value} is not available now.`;
    }
    return null;
  }
  if (key === "ev") {
    const ev = Number(value);
    if (!Number.isFinite(ev) || ev < status.evMin || ev > status.evMax) {
      return `${label} ${value} is not available now.`;
    }
    return null;
  }
  const candidates = candidatesFor(status, key);
  if (!candidates || candidates.length === 0) {
    return `${label} is not listed on the camera now.`;
  }
  if (!candidates.includes(value)) {
    return `${label} ${value} is not available now.`;
  }
  return null;
}

export function normalizePresetName(raw: string): string {
  return raw.trim().replace(/\s+/g, " ").slice(0, 40);
}

export function parsePresetSettings(raw: unknown): Partial<Record<SettingKey, string>> {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return {};
  const row = raw as Record<string, unknown>;
  const settings: Partial<Record<SettingKey, string>> = {};
  for (const key of SETTING_KEYS) {
    const value = row[key];
    if (typeof value === "string" && value.trim()) settings[key] = value;
    else if (typeof value === "number" && Number.isFinite(value)) settings[key] = String(value);
  }
  return settings;
}

export function parseStoredPresets(raw: string | null | undefined): CameraPreset[] {
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw) as unknown;
    const list = Array.isArray(parsed)
      ? parsed
      : parsed && typeof parsed === "object" && Array.isArray((parsed as { presets?: unknown }).presets)
        ? (parsed as { presets: unknown[] }).presets
        : [];
    const presets: CameraPreset[] = [];
    for (const item of list) {
      if (!item || typeof item !== "object" || Array.isArray(item)) continue;
      const row = item as Record<string, unknown>;
      const name = typeof row.name === "string" ? normalizePresetName(row.name) : "";
      const id = typeof row.id === "string" && row.id.trim() ? row.id.trim() : "";
      const settings = parsePresetSettings(row.settings);
      if (!name || !id || Object.keys(settings).length === 0) continue;
      presets.push({
        id,
        name,
        savedAt: typeof row.savedAt === "string" ? row.savedAt : "",
        settings,
      });
    }
    return presets;
  } catch {
    return [];
  }
}

export function serializePresets(presets: CameraPreset[]): string {
  return JSON.stringify({ version: 1, presets });
}

export function upsertPreset(
  presets: CameraPreset[],
  input: { id?: string; name: string; settings: Partial<Record<SettingKey, string>>; savedAt?: string },
): CameraPreset[] {
  const name = normalizePresetName(input.name);
  if (!name) throw new Error("Name this preset.");
  if (Object.keys(input.settings).length === 0) {
    throw new Error("The camera is not listing any settings this app can save.");
  }
  const savedAt = input.savedAt ?? new Date().toISOString();
  const existing =
    (input.id ? presets.find((preset) => preset.id === input.id) : undefined) ??
    presets.find((preset) => preset.name.toLowerCase() === name.toLowerCase());
  const next: CameraPreset = {
    id: existing?.id ?? input.id ?? `preset-${Date.now()}`,
    name,
    savedAt,
    settings: input.settings,
  };
  if (existing) return presets.map((preset) => (preset.id === existing.id ? next : preset));
  return [...presets, next];
}

export function deletePreset(presets: CameraPreset[], id: string): CameraPreset[] {
  return presets.filter((preset) => preset.id !== id);
}

export function presetSkipMessage(name: string, skipped: PresetSkip[]): string | null {
  if (skipped.length === 0) return null;
  const detail = skipped.map((item) => item.reason.replace(/\.$/, "")).join("; ");
  return `Applied ${name}. Did not apply: ${detail}.`;
}

export async function applyPresetSettings(
  settings: Partial<Record<SettingKey, string>>,
  readStatus: () => CameraStatus,
  setOne: (key: SettingKey, value: string) => Promise<void> | void,
): Promise<PresetApplyResult> {
  const applied: SettingKey[] = [];
  const skipped: PresetSkip[] = [];
  for (const key of PRESET_APPLY_ORDER) {
    const value = settings[key];
    if (typeof value !== "string" || !value) continue;
    const status = readStatus();
    const blocked = skipReasonForValue(status, key, value);
    if (blocked) {
      skipped.push({ key, value, reason: blocked });
      continue;
    }
    if (currentValue(status, key) === value && key !== "colorTemperature") {
      applied.push(key);
      continue;
    }
    if (key === "colorTemperature" && status.whiteBalance === "Color Temperature" && currentValue(status, key) === value) {
      applied.push(key);
      continue;
    }
    try {
      await setOne(key, value);
      applied.push(key);
    } catch (error) {
      const detail = error instanceof Error ? error.message : "The camera rejected that setting.";
      skipped.push({
        key,
        value,
        reason: `${PRESET_LABELS[key]} ${value}: ${detail.replace(/\.$/, "")}.`,
      });
    }
  }
  return { applied, skipped };
}
