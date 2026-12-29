export type ConnectionMode = "simulator" | "camera";

export type CaptureSummary = {
  id: string;
  takenAt: string;
  kind: "still" | "movie-frame";
};

export type CameraStatus = {
  connected: boolean;
  mode: ConnectionMode | null;
  model: string | null;
  host: string | null;
  endpoint: string | null;
  apiVersion: string | null;
  cameraStatus: string;
  shootMode: string;
  exposureMode: string;
  iso: string;
  shutter: string;
  aperture: string;
  ev: number;
  evMin: number;
  evMax: number;
  evStep: number;
  whiteBalance: string;
  focusMode: string;
  focusStatus: string | null;
  battery: string | null;
  batteryPercent: number | null;
  recording: boolean;
  recordingSeconds: number;
  liveview: boolean;
  lastError: string | null;
  availableApis: string[];
  candidates: {
    shootMode: string[];
    exposureMode: string[];
    iso: string[];
    shutter: string[];
    aperture: string[];
    whiteBalance: string[];
    focusMode: string[];
  };
  captures: CaptureSummary[];
};

export const SETTING_KEYS = [
  "shootMode",
  "exposureMode",
  "iso",
  "shutter",
  "aperture",
  "ev",
  "whiteBalance",
  "focusMode",
] as const;

export type SettingKey = (typeof SETTING_KEYS)[number];

export function emptyStatus(): CameraStatus {
  return {
    connected: false,
    mode: null,
    model: null,
    host: null,
    endpoint: null,
    apiVersion: null,
    cameraStatus: "NotReady",
    shootMode: "still",
    exposureMode: "Manual",
    iso: "100",
    shutter: "1/125",
    aperture: "5.6",
    ev: 0,
    evMin: -9,
    evMax: 9,
    evStep: 1,
    whiteBalance: "Auto WB",
    focusMode: "AF-S",
    focusStatus: null,
    battery: null,
    batteryPercent: null,
    recording: false,
    recordingSeconds: 0,
    liveview: false,
    lastError: null,
    availableApis: [],
    candidates: {
      shootMode: ["still", "movie"],
      exposureMode: [],
      iso: [],
      shutter: [],
      aperture: [],
      whiteBalance: [],
      focusMode: [],
    },
    captures: [],
  };
}
