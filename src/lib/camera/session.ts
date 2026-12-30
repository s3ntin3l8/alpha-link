import { takeLiveviewPackets } from "./liveview";
import { discoverCamera, SonyCameraError, type SonyClient } from "./sony";
import { createSimulator, createTransferSimulator, type Simulator, type TransferSimulator } from "./simulator";
import type { TransferSize } from "./didl";
import {
  endPush,
  fetchTransferFile,
  openTransfer,
  publicCardItems,
  refreshTransfer,
  TRANSFER_NOTE,
  transferUrl,
  type TransferSession,
} from "./transfer";
import { movieFileFormatsFromResult } from "./movie-format";
import { clampColorTemperature, whiteBalanceFromAvailable } from "./white-balance";
import { intervalVisible, LOCK_GAP_MS, parseIntervalRequest, parseLockDelay } from "./interval";
import {
  applyPresetSettings,
  parsePresetSettings,
  presetSkipMessage,
  type PresetSkip,
} from "./presets";
import {
  canSetPostviewImageSize,
  preferredPostviewSize,
  remoteStillFileName,
} from "./stills";
import {
  emptyStatus,
  type CameraStatus,
  type ConnectionMode,
  type SettingKey,
} from "./types";

type CaptureBlob = { id: string; takenAt: string; kind: "still"; jpeg: Buffer; savedName: string };

type Session = {
  mode: ConnectionMode | null;
  client: SonyClient | null;
  simulator: Simulator | null;
  transfer: TransferSession | null;
  transferSimulator: TransferSimulator | null;
  status: CameraStatus;
  captures: CaptureBlob[];
  latestFrame: Buffer | null;
  frameWaiters: Array<(frame: Buffer | null) => void>;
  liveviewAbort: AbortController | null;
  eventTimer: ReturnType<typeof setInterval> | null;
  connecting: boolean;
  intervalAbort: AbortController | null;
};

const globalKey = "__a7rRemoteSession";

function session(): Session {
  const g = globalThis as typeof globalThis & { [globalKey]?: Session };
  if (!g[globalKey]) {
    g[globalKey] = {
      mode: null,
      client: null,
      simulator: null,
      transfer: null,
      transferSimulator: null,
      status: emptyStatus(),
      captures: [],
      latestFrame: null,
      frameWaiters: [],
      liveviewAbort: null,
      eventTimer: null,
      connecting: false,
      intervalAbort: null,
    };
  }
  return g[globalKey];
}

function publishFrame(frame: Buffer) {
  const s = session();
  s.latestFrame = frame;
  const waiters = s.frameWaiters.splice(0);
  for (const waiter of waiters) waiter(frame);
}

function stopIntervalLoop() {
  const s = session();
  s.intervalAbort?.abort();
  s.intervalAbort = null;
  s.status.intervalRunning = false;
  s.status.intervalWaitSeconds = 0;
}

function stopLoops() {
  const s = session();
  stopIntervalLoop();
  s.liveviewAbort?.abort();
  s.liveviewAbort = null;
  if (s.eventTimer) clearInterval(s.eventTimer);
  s.eventTimer = null;
  const waiters = s.frameWaiters.splice(0);
  for (const waiter of waiters) waiter(null);
}

function asRecord(value: unknown): Record<string, unknown> | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) return null;
  return value as Record<string, unknown>;
}

function applyEvent(status: CameraStatus, event: unknown) {
  if (!Array.isArray(event)) return;
  for (const item of event) {
    const row = asRecord(item);
    if (!row || typeof row.type !== "string") continue;
    switch (row.type) {
      case "availableApiList":
        if (Array.isArray(row.names)) status.availableApis = row.names.filter((n) => typeof n === "string");
        else if (Array.isArray(row.availableApiList)) {
          status.availableApis = row.availableApiList.filter((n) => typeof n === "string");
        }
        break;
      case "cameraStatus":
        if (typeof row.cameraStatus === "string") {
          status.cameraStatus = row.cameraStatus;
          status.recording = row.cameraStatus === "MovieRecording";
        }
        break;
      case "shootMode":
        if (typeof row.currentShootMode === "string") status.shootMode = row.currentShootMode;
        if (Array.isArray(row.shootModeCandidates)) {
          status.candidates.shootMode = row.shootModeCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "exposureMode":
        if (typeof row.currentExposureMode === "string") status.exposureMode = row.currentExposureMode;
        if (Array.isArray(row.exposureModeCandidates)) {
          status.candidates.exposureMode = row.exposureModeCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "isoSpeedRate":
        if (typeof row.currentIsoSpeedRate === "string") status.iso = row.currentIsoSpeedRate;
        if (Array.isArray(row.isoSpeedRateCandidates)) {
          status.candidates.iso = row.isoSpeedRateCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "shutterSpeed":
        if (typeof row.currentShutterSpeed === "string") status.shutter = row.currentShutterSpeed;
        if (Array.isArray(row.shutterSpeedCandidates)) {
          status.candidates.shutter = row.shutterSpeedCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "fNumber":
        if (typeof row.currentFNumber === "string") status.aperture = row.currentFNumber;
        if (Array.isArray(row.fNumberCandidates)) {
          status.candidates.aperture = row.fNumberCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "exposureCompensation":
        if (typeof row.currentExposureCompensation === "number") status.ev = row.currentExposureCompensation;
        if (typeof row.minExposureCompensation === "number") status.evMin = row.minExposureCompensation;
        if (typeof row.maxExposureCompensation === "number") status.evMax = row.maxExposureCompensation;
        if (typeof row.stepIndexOfExposureCompensation === "number") {
          status.evStep = row.stepIndexOfExposureCompensation;
        }
        break;
      case "whiteBalance":
        if (typeof row.currentWhiteBalanceMode === "string") status.whiteBalance = row.currentWhiteBalanceMode;
        if (typeof row.currentColorTemperature === "number") {
          status.colorTemperature = row.currentColorTemperature > 0 ? row.currentColorTemperature : null;
        }
        break;
      case "focusMode":
        if (typeof row.currentFocusMode === "string") status.focusMode = row.currentFocusMode;
        if (Array.isArray(row.focusModeCandidates)) {
          status.candidates.focusMode = row.focusModeCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "selfTimer":
        if (typeof row.currentSelfTimer === "number") status.selfTimer = row.currentSelfTimer;
        if (Array.isArray(row.selfTimerCandidates)) {
          status.candidates.selfTimer = row.selfTimerCandidates.map((v) => String(v));
        }
        break;
      case "flashMode":
        if (typeof row.currentFlashMode === "string") status.flashMode = row.currentFlashMode;
        if (Array.isArray(row.flashModeCandidates)) {
          status.candidates.flashMode = row.flashModeCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "contShootingMode":
        if (typeof row.currentContShootingMode === "string") status.driveMode = row.currentContShootingMode;
        if (Array.isArray(row.contShootingModeCandidates)) {
          status.candidates.driveMode = row.contShootingModeCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "movieQuality":
        if (typeof row.currentMovieQuality === "string") status.movieQuality = row.currentMovieQuality;
        if (Array.isArray(row.movieQualityCandidates)) {
          status.candidates.movieQuality = row.movieQualityCandidates.filter((v) => typeof v === "string");
        }
        break;
      case "movieFileFormat":
        if (typeof row.movieFileFormat === "string") status.movieFileFormat = row.movieFileFormat;
        if (typeof row.currentMovieFileFormat === "string") status.movieFileFormat = row.currentMovieFileFormat;
        if (Array.isArray(row.candidate)) {
          status.candidates.movieFileFormat = row.candidate.filter((v) => typeof v === "string");
        }
        break;
      case "focusStatus":
        if (typeof row.focusStatus === "string") status.focusStatus = row.focusStatus;
        break;
      case "liveviewStatus":
        status.liveview = row.liveviewStatus === true;
        break;
      case "batteryInfo": {
        const info = Array.isArray(row.batteryInfo) ? asRecord(row.batteryInfo[0]) : row;
        if (!info) break;
        if (typeof info.status === "string") status.battery = info.status;
        if (typeof info.description === "string" && info.description) status.battery = info.description;
        const numer = typeof info.levelNumer === "number" ? info.levelNumer : null;
        const denom = typeof info.levelDenom === "number" ? info.levelDenom : null;
        if (numer !== null && denom && denom > 0 && numer >= 0) {
          status.batteryPercent = Math.round((numer / denom) * 100);
        }
        break;
      }
      case "recordingTime":
        if (typeof row.recordingTime === "number" && row.recordingTime >= 0) {
          status.recordingSeconds = row.recordingTime;
        }
        break;
      case "zoomInformation":
        status.zoomPosition = typeof row.zoomPosition === "number" ? row.zoomPosition : status.zoomPosition;
        status.zoomNumberBox = typeof row.zoomNumberBox === "number" ? row.zoomNumberBox : status.zoomNumberBox;
        break;
      default:
        break;
    }
  }
}

async function refreshSettings(client: SonyClient, status: CameraStatus) {
  const reads: Array<[string, (result: unknown) => void]> = [
    [
      "getAvailableShootMode",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.shootMode = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.shootMode = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableExposureMode",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.exposureMode = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.exposureMode = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableIsoSpeedRate",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.iso = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.iso = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableShutterSpeed",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.shutter = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.shutter = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableFNumber",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.aperture = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.aperture = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableExposureCompensation",
      (result) => {
        if (!Array.isArray(result)) return;
        if (typeof result[0] === "number") status.ev = result[0];
        if (typeof result[1] === "number") status.evMax = result[1];
        if (typeof result[2] === "number") status.evMin = result[2];
        if (typeof result[3] === "number") status.evStep = result[3];
      },
    ],
    [
      "getAvailableWhiteBalance",
      (result) => {
        const parsed = whiteBalanceFromAvailable(result);
        if (parsed.mode) status.whiteBalance = parsed.mode;
        if (parsed.candidates.length > 0) status.candidates.whiteBalance = parsed.candidates;
        status.colorTemperature = parsed.colorTemperature;
        if (parsed.range) {
          status.colorTemperatureMin = parsed.range.min;
          status.colorTemperatureMax = parsed.range.max;
          status.colorTemperatureStep = parsed.range.step;
        } else {
          status.colorTemperatureMin = 0;
          status.colorTemperatureMax = 0;
        }
      },
    ],
    [
      "getAvailableFocusMode",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.focusMode = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.focusMode = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableSelfTimer",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "number") status.selfTimer = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.selfTimer = result[1].map((v) => String(v));
        }
      },
    ],
    [
      "getAvailableFlashMode",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.flashMode = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.flashMode = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableContShootingMode",
      (result) => {
        const row = Array.isArray(result) ? asRecord(result[0]) : asRecord(result);
        if (!row) return;
        if (typeof row.contShootingMode === "string") status.driveMode = row.contShootingMode;
        if (Array.isArray(row.candidate)) {
          status.candidates.driveMode = row.candidate.filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableMovieFileFormat",
      (result) => {
        const parsed = movieFileFormatsFromResult(result);
        if (parsed.current) status.movieFileFormat = parsed.current;
        if (parsed.candidates.length > 0) status.candidates.movieFileFormat = parsed.candidates;
      },
    ],
    [
      "getAvailableMovieQuality",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.movieQuality = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.movieQuality = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getAvailableWirelessFlashSetting",
      (result) => {
        if (Array.isArray(result) && typeof result[0] === "string") status.wirelessFlash = result[0];
        if (Array.isArray(result) && Array.isArray(result[1])) {
          status.candidates.wirelessFlash = result[1].filter((v) => typeof v === "string");
        }
      },
    ],
    [
      "getSupportedProgramShift",
      (result) => {
        if (!Array.isArray(result)) return;
        if (typeof result[0] === "number") status.programShiftMax = result[0];
        if (typeof result[1] === "number") status.programShiftMin = result[1];
      },
    ],
  ];

  for (const [method, apply] of reads) {
    try {
      apply(await client.call("camera", method));
    } catch {
      // A7R III firmware exposes different subsets depending on the dial and mode.
    }
  }

  if (status.candidates.movieFileFormat.length === 0) {
    try {
      const supported = movieFileFormatsFromResult(await client.call("camera", "getSupportedMovieFileFormat"));
      if (supported.candidates.length > 0) status.candidates.movieFileFormat = supported.candidates;
      const current = movieFileFormatsFromResult(await client.call("camera", "getMovieFileFormat"));
      if (current.current) status.movieFileFormat = current.current;
    } catch {
      // Leave movie file format hidden when the body does not list it.
    }
  }

  try {
    const available = await client.call("camera", "getAvailableApiList");
    if (Array.isArray(available) && Array.isArray(available[0])) {
      status.availableApis = available[0].filter((name): name is string => typeof name === "string");
    }
  } catch {
    // Keep the previous list if the camera skips this poll.
  }
}

async function pumpLiveview(client: SonyClient, url: string, signal: AbortSignal) {
  const body = await client.openLiveview(url, signal);
  const reader = body.getReader();
  let buffer = Buffer.alloc(0);
  try {
    while (!signal.aborted) {
      const { done, value } = await reader.read();
      if (done) break;
      buffer = Buffer.concat([buffer, Buffer.from(value)]);
      const parsed = takeLiveviewPackets(buffer);
      buffer = Buffer.from(parsed.rest);
      for (const packet of parsed.packets) {
        if (packet.jpeg) publishFrame(packet.jpeg);
      }
      if (buffer.length > 2_000_000) buffer = Buffer.alloc(0);
    }
  } finally {
    reader.releaseLock();
  }
}

async function startCameraLiveview(client: SonyClient) {
  const s = session();
  s.liveviewAbort?.abort();
  const abort = new AbortController();
  s.liveviewAbort = abort;
  const result = await client.call("camera", "startLiveview");
  const url = Array.isArray(result) && typeof result[0] === "string" ? result[0] : null;
  if (!url) throw new SonyCameraError("The camera did not return a live view address.");
  s.status.liveview = true;
  void pumpLiveview(client, url, abort.signal).catch((error: unknown) => {
    if (abort.signal.aborted) return;
    s.status.liveview = false;
    s.status.lastError = error instanceof Error ? error.message : "Live view stopped.";
  });
}

function rememberCapture(jpeg: Buffer, persistName = false) {
  const s = session();
  const id = `${Date.now()}-${s.captures.length + 1}`;
  const savedName = remoteStillFileName(id);
  s.captures.unshift({ id, takenAt: new Date().toISOString(), kind: "still", jpeg, savedName });
  s.captures = s.captures.slice(0, 24);
  if (persistName) s.status.savedStill = savedName;
  return savedName;
}

function postviewSizes(result: unknown): string[] {
  if (!Array.isArray(result)) return [];
  if (Array.isArray(result[1])) return result[1].filter((value): value is string => typeof value === "string");
  const row = asRecord(result[0]);
  if (row && Array.isArray(row.candidate)) {
    return row.candidate.filter((value): value is string => typeof value === "string");
  }
  return [];
}

async function preferOriginalPostview(client: SonyClient, status: CameraStatus) {
  if (!canSetPostviewImageSize(status.availableApis)) return;
  let wanted = "Original";
  try {
    if (status.availableApis.includes("getAvailablePostviewImageSize")) {
      const available = postviewSizes(await client.call("camera", "getAvailablePostviewImageSize"));
      wanted = preferredPostviewSize(available) ?? wanted;
    }
    await client.call("camera", "setPostviewImageSize", [wanted]);
  } catch {
    // Keep the camera's current postview size if that command is refused.
  }
}

function publicStatus(): CameraStatus {
  const s = session();
  if (s.transferSimulator) {
    return s.transferSimulator.status();
  }
  if (s.simulator) {
    const status = s.simulator.status();
    return {
      ...status,
      savedStill: s.status.savedStill ?? status.savedStill,
      captures: status.captures.map((capture) => ({
        ...capture,
        savedName: capture.savedName || remoteStillFileName(capture.id),
      })),
      intervalRunning: s.status.intervalRunning,
      intervalTaken: s.status.intervalTaken,
      intervalRemaining: s.status.intervalRemaining,
      intervalWaitSeconds: s.status.intervalWaitSeconds,
      lastError: s.status.lastError ?? status.lastError,
    };
  }
  if (s.transfer) {
    return {
      ...s.status,
      cardItems: publicCardItems(s.transfer.items),
      captures: [],
    };
  }
  return {
    ...s.status,
    captures: s.captures.map(({ id, takenAt, kind, savedName }) => ({ id, takenAt, kind, savedName })),
  };
}

export function getStatus(): CameraStatus {
  return publicStatus();
}

export async function connectSimulator() {
  await disconnect();
  const s = session();
  s.mode = "simulator";
  s.simulator = createSimulator();
  s.status = s.simulator.status();
  s.eventTimer = setInterval(() => {
    if (!s.simulator) return;
    publishFrame(s.simulator.nextFrame());
  }, 120);
  publishFrame(s.simulator.nextFrame());
  return publicStatus();
}

export function cameraConnectAllowed() {
  if (process.env.ALLOW_CAMERA_CONNECT === "1") return true;
  if (process.env.ALLOW_CAMERA_CONNECT === "0") return false;
  return process.env.NODE_ENV !== "production";
}

export async function connectCamera(host: string) {
  if (!cameraConnectAllowed()) {
    throw new Error(
      "Camera control only works when this app is running on a computer joined to the A7R III Wi-Fi. Use the simulator here, or start the app locally.",
    );
  }
  const s = session();
  if (s.connecting) throw new Error("A connection is already in progress.");
  s.connecting = true;
  try {
    await disconnect();
    const client = await discoverCamera(host);
    const info = await client.call("camera", "getApplicationInfo");
    const available = await client.call("camera", "getAvailableApiList");
    const names =
      Array.isArray(available) && Array.isArray(available[0])
        ? available[0].filter((n): n is string => typeof n === "string")
        : [];
    let statusRefresh = names;

    if (names.includes("startRecMode") || names.length === 0) {
      try {
        await client.call("camera", "startRecMode");
      } catch (error) {
        if (!(error instanceof SonyCameraError)) throw error;
      }
    }

    try {
      const refreshed = await client.call("camera", "getAvailableApiList");
      if (Array.isArray(refreshed) && Array.isArray(refreshed[0])) {
        statusRefresh = refreshed[0].filter((n): n is string => typeof n === "string");
      }
    } catch {
      statusRefresh = names;
    }

    const status = emptyStatus();
    status.connected = true;
    status.mode = "camera";
    status.role = "shooting";
    status.host = client.host;
    status.endpoint = client.endpoint;
    status.model = "ILCE-7RM3";
    if (Array.isArray(info) && typeof info[0] === "string") status.model = info[0];
    if (Array.isArray(info) && typeof info[1] === "string") status.apiVersion = info[1];
    status.availableApis = statusRefresh;
    status.cameraStatus = "IDLE";

    await refreshSettings(client, status);
    try {
      const event = await client.call("camera", "getEvent", [false], "1.2", 5000);
      applyEvent(status, event);
    } catch {
      try {
        const event = await client.call("camera", "getEvent", [false], "1.0", 5000);
        applyEvent(status, event);
      } catch {
        // Settings reads above are enough to show a usable panel.
      }
    }

    s.mode = "camera";
    s.client = client;
    s.status = status;
    await startCameraLiveview(client);

    s.eventTimer = setInterval(() => {
      void (async () => {
        if (!s.client) return;
        try {
          let event: unknown;
          try {
            event = await s.client.call("camera", "getEvent", [false], "1.2", 4000);
          } catch {
            event = await s.client.call("camera", "getEvent", [false], "1.0", 4000);
          }
          applyEvent(s.status, event);
          s.status.lastError = null;
        } catch {
          // Keep the last good snapshot if a poll misses.
        }
      })();
    }, 700);

    return publicStatus();
  } finally {
    s.connecting = false;
  }
}

export async function disconnect() {
  const s = session();
  stopLoops();
  if (s.client) {
    try {
      await s.client.call("camera", "stopLiveview");
    } catch {
      // The camera may already have dropped the session.
    }
    try {
      await s.client.call("camera", "stopRecMode");
    } catch {
      // Leaving remote mode is best-effort.
    }
  }
  if (s.transfer) {
    await endPush(s.transfer);
  }
  s.mode = null;
  s.client = null;
  s.simulator = null;
  s.transfer = null;
  s.transferSimulator = null;
  s.captures = [];
  s.latestFrame = null;
  s.status = emptyStatus();
}

export async function applyPreset(rawSettings: unknown, name = "preset") {
  const s = session();
  if (!s.status.connected && !s.simulator) throw new Error("Connect to the camera first.");
  if (s.status.role === "transfer") throw new Error("Presets apply while remote shooting is open.");
  if (s.status.intervalRunning) throw new Error("Stop the interval timer first.");
  const settings = parsePresetSettings(rawSettings);
  if (Object.keys(settings).length === 0) throw new Error("That preset has no camera settings to apply.");
  const result = await applyPresetSettings(
    settings,
    () => publicStatus(),
    async (key, value) => {
      await setSetting(key, value);
    },
  );
  const message = presetSkipMessage(name, result.skipped);
  s.status.lastError = message;
  return {
    ...publicStatus(),
    lastError: message,
    presetSkipped: result.skipped as PresetSkip[],
  };
}

export async function setSetting(key: SettingKey, value: string) {
  const s = session();
  if (s.simulator) {
    s.simulator.setSetting(key, value);
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");

  const client = s.client;
  if (key === "shootMode") await client.call("camera", "setShootMode", [value]);
  if (key === "exposureMode") await client.call("camera", "setExposureMode", [value]);
  if (key === "iso") await client.call("camera", "setIsoSpeedRate", [value]);
  if (key === "shutter") await client.call("camera", "setShutterSpeed", [value]);
  if (key === "aperture") await client.call("camera", "setFNumber", [value]);
  if (key === "ev") await client.call("camera", "setExposureCompensation", [Number(value)]);
  if (key === "whiteBalance") await client.call("camera", "setWhiteBalance", [value, false, 0]);
  if (key === "colorTemperature") {
    if (s.status.availableApis.length > 0 && !s.status.availableApis.includes("setWhiteBalance")) {
      throw new Error("This camera does not list color temperature.");
    }
    const range = {
      min: s.status.colorTemperatureMin,
      max: s.status.colorTemperatureMax,
      step: s.status.colorTemperatureStep || 100,
    };
    if (range.max <= range.min) throw new Error("This camera does not list color temperature.");
    if (!s.status.candidates.whiteBalance.includes("Color Temperature") && s.status.whiteBalance !== "Color Temperature") {
      throw new Error("This camera does not list color temperature.");
    }
    const kelvin = clampColorTemperature(Number(value), range);
    await client.call("camera", "setWhiteBalance", ["Color Temperature", true, kelvin]);
    s.status.whiteBalance = "Color Temperature";
    s.status.colorTemperature = kelvin;
  }
  if (key === "focusMode") await client.call("camera", "setFocusMode", [value]);
  if (key === "selfTimer") await client.call("camera", "setSelfTimer", [Number(value)]);
  if (key === "flashMode") await client.call("camera", "setFlashMode", [value]);
  if (key === "driveMode") await client.call("camera", "setContShootingMode", [{ contShootingMode: value }]);
  if (key === "movieQuality") await client.call("camera", "setMovieQuality", [value]);
  if (key === "movieFileFormat") {
    if (!s.status.availableApis.includes("setMovieFileFormat")) {
      throw new Error("This camera does not list movie file format.");
    }
    await client.call("camera", "setMovieFileFormat", [{ movieFileFormat: value }]);
  }
  if (key === "wirelessFlash") await client.call("camera", "setWirelessFlashSetting", [value]);
  if (key === "programShift") await client.call("camera", "setProgramShift", [Number(value)]);
  if (key === "programShift") s.status.programShift = Number(value);

  await refreshSettings(client, s.status);
  return publicStatus();
}

export async function halfPress(active: boolean) {
  const s = session();
  if (s.simulator) {
    if (active) s.simulator.halfPress();
    else s.simulator.cancelHalfPress();
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");
  if (active) await s.client.call("camera", "actHalfPressShutter");
  else await s.client.call("camera", "cancelHalfPressShutter");
  return publicStatus();
}

export async function captureStill() {
  const s = session();
  if (s.status.intervalRunning) throw new Error("Stop the interval timer first.");
  return takeStill();
}

async function takeStill() {
  const s = session();
  if (s.simulator) {
    const id = await s.simulator.capture();
    const jpeg = s.simulator?.getCapture(id);
    if (jpeg) publishFrame(jpeg);
    s.status.savedStill = remoteStillFileName(id);
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");
  const client = s.client;
  if (s.status.shootMode !== "still") {
    await client.call("camera", "setShootMode", ["still"]);
    s.status.shootMode = "still";
  }

  try {
    await client.call("camera", "actHalfPressShutter");
    await new Promise((resolve) => setTimeout(resolve, 350));
  } catch {
    // Some bodies fire without a separate half-press.
  }

  await preferOriginalPostview(client, s.status);

  const timeoutMs = 45000 + Math.max(0, s.status.selfTimer) * 1000;
  let result: unknown;
  try {
    result = await client.call("camera", "actTakePicture", [], "1.0", timeoutMs);
  } catch (error) {
    if (error instanceof SonyCameraError && error.code === 40403) {
      result = await client.call("camera", "awaitTakePicture", [], "1.0", timeoutMs);
    } else {
      throw error;
    }
  }

  try {
    await client.call("camera", "cancelHalfPressShutter");
  } catch {
    // Ignore if the body already released the half-press.
  }

  const urls = Array.isArray(result) && Array.isArray(result[0]) ? result[0] : [];
  const url = urls.find((item) => typeof item === "string");
  if (typeof url === "string") {
    const jpeg = await client.fetchCameraFile(url);
    rememberCapture(jpeg, true);
    publishFrame(jpeg);
  } else {
    s.status.savedStill = null;
  }
  return publicStatus();
}

function waitForInterval(ms: number, signal: AbortSignal) {
  return new Promise<void>((resolve) => {
    if (signal.aborted) {
      resolve();
      return;
    }
    const timer = setTimeout(() => {
      signal.removeEventListener("abort", onAbort);
      resolve();
    }, ms);
    const onAbort = () => {
      clearTimeout(timer);
      resolve();
    };
    signal.addEventListener("abort", onAbort, { once: true });
  });
}

async function waitSeconds(seconds: number, signal: AbortSignal) {
  const s = session();
  for (let left = seconds; left > 0; left -= 1) {
    if (signal.aborted) break;
    s.status.intervalWaitSeconds = left;
    await waitForInterval(1000, signal);
  }
  s.status.intervalWaitSeconds = 0;
}

async function runInterval(seconds: number, count: number, signal: AbortSignal) {
  const s = session();
  try {
    for (let taken = 0; taken < count; taken += 1) {
      if (signal.aborted || !s.status.connected) break;
      await takeStill();
      s.status.intervalTaken = taken + 1;
      s.status.intervalRemaining = count - taken - 1;
      if (taken + 1 >= count || signal.aborted) break;
      await waitSeconds(seconds, signal);
    }
  } catch (error) {
    if (s.status.connected) {
      s.status.lastError = error instanceof Error ? error.message : "The interval timer stopped.";
    }
  } finally {
    if (s.intervalAbort?.signal === signal) s.intervalAbort = null;
    s.status.intervalRunning = false;
    s.status.intervalWaitSeconds = 0;
  }
}

async function runShutterLock(delay: number, signal: AbortSignal) {
  const s = session();
  try {
    await waitSeconds(delay, signal);
    while (!signal.aborted && s.status.connected) {
      await takeStill();
      s.status.intervalTaken += 1;
      s.status.intervalRemaining = 0;
      if (signal.aborted || !s.status.connected) break;
      await waitForInterval(LOCK_GAP_MS, signal);
    }
  } catch (error) {
    if (s.status.connected) {
      s.status.lastError = error instanceof Error ? error.message : "The shutter lock stopped.";
    }
  } finally {
    if (s.intervalAbort?.signal === signal) s.intervalAbort = null;
    s.status.intervalRunning = false;
    s.status.intervalWaitSeconds = 0;
  }
}

export async function startInterval(seconds: unknown, count: unknown) {
  const s = session();
  if (!s.status.connected || s.status.role !== "shooting") {
    throw new Error("Connect to the camera first.");
  }
  if (s.status.intervalRunning) throw new Error("The interval timer is already running.");
  const request = parseIntervalRequest(seconds, count);
  const shootMode = s.simulator ? s.simulator.status().shootMode : s.status.shootMode;
  const availableApis = s.simulator ? s.simulator.status().availableApis : s.status.availableApis;
  if (
    !intervalVisible({
      simulator: s.mode === "simulator",
      shootMode,
      availableApis,
    })
  ) {
    throw new Error("This camera does not list remote still capture.");
  }
  const abort = new AbortController();
  s.intervalAbort = abort;
  s.status.intervalRunning = true;
  s.status.intervalTaken = 0;
  s.status.intervalRemaining = request.count;
  s.status.intervalWaitSeconds = 0;
  s.status.lastError = null;
  void runInterval(request.seconds, request.count, abort.signal);
  return publicStatus();
}

export async function startShutterLock(delay: unknown) {
  const s = session();
  if (!s.status.connected || s.status.role !== "shooting") {
    throw new Error("Connect to the camera first.");
  }
  if (s.status.intervalRunning) throw new Error("The interval timer is already running.");
  const seconds = parseLockDelay(delay);
  const shootMode = s.simulator ? s.simulator.status().shootMode : s.status.shootMode;
  const availableApis = s.simulator ? s.simulator.status().availableApis : s.status.availableApis;
  if (
    !intervalVisible({
      simulator: s.mode === "simulator",
      shootMode,
      availableApis,
    })
  ) {
    throw new Error("This camera does not list remote still capture.");
  }
  const abort = new AbortController();
  s.intervalAbort = abort;
  s.status.intervalRunning = true;
  s.status.intervalTaken = 0;
  s.status.intervalRemaining = 0;
  s.status.intervalWaitSeconds = seconds;
  s.status.lastError = null;
  void runShutterLock(seconds, abort.signal);
  return publicStatus();
}

export async function stopInterval() {
  stopIntervalLoop();
  return publicStatus();
}

export async function setRecording(recording: boolean) {
  const s = session();
  if (s.simulator) {
    if (recording) s.simulator.startMovie();
    else s.simulator.stopMovie();
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");
  if (recording) {
    if (s.status.shootMode !== "movie") {
      await s.client.call("camera", "setShootMode", ["movie"]);
      s.status.shootMode = "movie";
    }
    await s.client.call("camera", "startMovieRec");
    s.status.recording = true;
    s.status.cameraStatus = "MovieRecording";
  } else {
    await s.client.call("camera", "stopMovieRec");
    s.status.recording = false;
    s.status.cameraStatus = "IDLE";
  }
  return publicStatus();
}

function urlsFromResult(result: unknown): string[] {
  if (!Array.isArray(result)) return [];
  const first = result[0];
  if (typeof first === "string") return [first];
  if (Array.isArray(first)) return first.filter((item): item is string => typeof item === "string");
  return [];
}

async function storePostviews(client: SonyClient, result: unknown) {
  for (const url of urlsFromResult(result)) {
    const jpeg = await client.fetchCameraFile(url);
    rememberCapture(jpeg);
    publishFrame(jpeg);
  }
}

export async function setBulb(active: boolean) {
  const s = session();
  if (s.simulator) {
    if (active) s.simulator.startBulb();
    else await s.simulator.stopBulb();
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");
  if (active) {
    await s.client.call("camera", "startBulbShooting", [], "1.0", 15000);
    s.status.cameraStatus = "StillCapturing";
  } else {
    const result = await s.client.call("camera", "stopBulbShooting", [], "1.0", 45000);
    await storePostviews(s.client, result);
    s.status.cameraStatus = "IDLE";
  }
  return publicStatus();
}

export async function setBurst(active: boolean) {
  const s = session();
  if (s.simulator) {
    if (!active) await s.simulator.capture();
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");
  if (active) {
    await s.client.call("camera", "startContShooting", [], "1.0", 15000);
    s.status.cameraStatus = "StillCapturing";
  } else {
    const result = await s.client.call("camera", "stopContShooting", [], "1.0", 45000);
    await storePostviews(s.client, result);
    s.status.cameraStatus = "IDLE";
  }
  return publicStatus();
}

export async function actZoom(direction: "in" | "out", movement: "start" | "stop" | "1shot") {
  const s = session();
  if (s.simulator) {
    s.simulator.zoom(direction, movement);
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");
  if (!s.status.availableApis.includes("actZoom")) {
    throw new Error("This camera does not list zoom.");
  }
  await s.client.call("camera", "actZoom", [direction, movement]);
  return publicStatus();
}

export async function touchFocus(x: number, y: number) {
  const s = session();
  if (!Number.isFinite(x) || !Number.isFinite(y)) throw new Error("Touch focus needs a point on the live view.");
  const px = Math.max(0, Math.min(100, x));
  const py = Math.max(0, Math.min(100, y));
  if (s.simulator) {
    s.simulator.touchFocus();
    return publicStatus();
  }
  if (!s.client) throw new Error("Connect to the camera first.");
  await s.client.call("camera", "setTouchAFPosition", [px, py], "1.0", 15000);
  s.status.focusStatus = "Focused";
  return publicStatus();
}

export async function connectTransferSimulator() {
  await disconnect();
  const s = session();
  s.mode = "simulator";
  s.transferSimulator = createTransferSimulator();
  s.status = s.transferSimulator.status();
  return publicStatus();
}

export async function connectTransfer(host: string) {
  if (!cameraConnectAllowed()) {
    throw new Error(
      "Picture transfer only works when this app is running on a computer joined to the A7R III Wi-Fi. Use the transfer simulator here, or start the app locally.",
    );
  }
  const s = session();
  if (s.connecting) throw new Error("A connection is already in progress.");
  s.connecting = true;
  try {
    await disconnect();
    const transfer = await openTransfer(host);
    const status = emptyStatus();
    status.connected = true;
    status.mode = "camera";
    status.role = "transfer";
    status.host = transfer.host;
    status.endpoint = transfer.contentUrl;
    status.model = "ILCE-7RM3";
    status.cameraStatus = "Transfer";
    status.liveview = false;
    status.transferRoot = transfer.root;
    status.transferNote = TRANSFER_NOTE;
    status.cardItems = publicCardItems(transfer.items);
    s.mode = "camera";
    s.transfer = transfer;
    s.status = status;
    return publicStatus();
  } finally {
    s.connecting = false;
  }
}

export async function reloadCard() {
  const s = session();
  if (s.transferSimulator) return publicStatus();
  if (!s.transfer) throw new Error("Connect to picture transfer first.");
  await refreshTransfer(s.transfer);
  s.status.cardItems = publicCardItems(s.transfer.items);
  return publicStatus();
}

export async function getCardFile(id: string, size: "thumb" | TransferSize) {
  const s = session();
  if (s.transferSimulator) {
    const file = s.transferSimulator.getFile(id, size);
    if (!file) return null;
    return file;
  }
  if (!s.transfer) return null;
  const item = s.transfer.items.find((entry) => entry.id === id);
  if (!item) return null;
  const url = size === "thumb" ? item.thumbnailUrl || item.originalUrl : transferUrl(item, size);
  if (!url) {
    const label = size === "2m" ? "2M" : size === "vga" ? "VGA" : "Original";
    throw new Error(`The camera did not list a ${label} copy of ${item.savedName}. This transfer service cannot ask the camera to make that size.`);
  }
  const file = await fetchTransferFile(s.transfer, url);
  if (size !== "thumb") s.transfer.saved += 1;
  return { ...file, name: item.savedName };
}

export function getCapture(id: string): Buffer | null {
  const s = session();
  if (s.simulator) return s.simulator.getCapture(id);
  return s.captures.find((capture) => capture.id === id)?.jpeg ?? null;
}

export function latestFrame(): Buffer | null {
  const s = session();
  if (s.simulator && !s.latestFrame) return s.simulator.nextFrame();
  return s.latestFrame;
}

export function waitForFrame(timeoutMs: number): Promise<Buffer | null> {
  const s = session();
  const current = latestFrame();
  if (current) return Promise.resolve(current);
  return new Promise((resolve) => {
    const timer = setTimeout(() => resolve(latestFrame()), timeoutMs);
    s.frameWaiters.push((frame) => {
      clearTimeout(timer);
      resolve(frame);
    });
  });
}

export function subscribeFrames(onFrame: (frame: Buffer) => void): () => void {
  const s = session();
  let closed = false;
  const tick = () => {
    if (closed) return;
    s.frameWaiters.push((frame) => {
      if (closed || !frame) return;
      onFrame(frame);
      tick();
    });
  };
  const first = latestFrame();
  if (first) onFrame(first);
  tick();
  return () => {
    closed = true;
  };
}
