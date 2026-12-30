export type ConnectionMode = "simulator" | "camera";

export type ConnectionRole = "shooting" | "transfer";

export type CaptureSummary = {
  id: string;
  takenAt: string;
  kind: "still" | "movie-frame";
  savedName: string;
};

export type CardSummary = {
  id: string;
  title: string;
  takenAt: string | null;
  kind: "still" | "movie";
  savedName: string;
};

export type CameraStatus = {
  connected: boolean;
  mode: ConnectionMode | null;
  role: ConnectionRole;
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
  colorTemperature: number | null;
  colorTemperatureMin: number;
  colorTemperatureMax: number;
  colorTemperatureStep: number;
  focusMode: string;
  selfTimer: number;
  flashMode: string;
  driveMode: string;
  movieQuality: string;
  movieFileFormat: string;
  wirelessFlash: string;
  programShift: number;
  programShiftMin: number;
  programShiftMax: number;
  focusStatus: string | null;
  battery: string | null;
  batteryPercent: number | null;
  recording: boolean;
  recordingSeconds: number;
  zoomPosition: number | null;
  zoomNumberBox: number | null;
  liveview: boolean;
  lastError: string | null;
  intervalRunning: boolean;
  intervalTaken: number;
  intervalRemaining: number;
  intervalWaitSeconds: number;
  availableApis: string[];
  candidates: {
    shootMode: string[];
    exposureMode: string[];
    iso: string[];
    shutter: string[];
    aperture: string[];
    whiteBalance: string[];
    focusMode: string[];
    selfTimer: string[];
    flashMode: string[];
    driveMode: string[];
    movieQuality: string[];
    movieFileFormat: string[];
    wirelessFlash: string[];
  };
  captures: CaptureSummary[];
  savedStill: string | null;
  cardItems: CardSummary[];
  transferRoot: string | null;
  transferNote: string | null;
};

export const SETTING_KEYS = [
  "shootMode",
  "exposureMode",
  "iso",
  "shutter",
  "aperture",
  "ev",
  "whiteBalance",
  "colorTemperature",
  "focusMode",
  "selfTimer",
  "flashMode",
  "driveMode",
  "movieQuality",
  "movieFileFormat",
  "wirelessFlash",
  "programShift",
] as const;

export type SettingKey = (typeof SETTING_KEYS)[number];

export function emptyStatus(): CameraStatus {
  return {
    connected: false,
    mode: null,
    role: "shooting",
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
    colorTemperature: null,
    colorTemperatureMin: 0,
    colorTemperatureMax: 0,
    colorTemperatureStep: 100,
    focusMode: "AF-S",
    selfTimer: 0,
    flashMode: "",
    driveMode: "",
    movieQuality: "",
    movieFileFormat: "",
    wirelessFlash: "",
    programShift: 0,
    programShiftMin: 0,
    programShiftMax: 0,
    focusStatus: null,
    battery: null,
    batteryPercent: null,
    recording: false,
    recordingSeconds: 0,
    zoomPosition: null,
    zoomNumberBox: null,
    liveview: false,
    lastError: null,
    intervalRunning: false,
    intervalTaken: 0,
    intervalRemaining: 0,
    intervalWaitSeconds: 0,
    availableApis: [],
    candidates: {
      shootMode: ["still", "movie"],
      exposureMode: [],
      iso: [],
      shutter: [],
      aperture: [],
      whiteBalance: [],
      focusMode: [],
      selfTimer: [],
      flashMode: [],
      driveMode: [],
      movieQuality: [],
      movieFileFormat: [],
      wirelessFlash: [],
    },
    captures: [],
    savedStill: null,
    cardItems: [],
    transferRoot: null,
    transferNote: null,
  };
}
