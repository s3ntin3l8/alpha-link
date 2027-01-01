import { encode } from "jpeg-js";
import { remoteStillFileName } from "./stills";
import { emptyStatus, type CameraStatus, type SettingKey } from "./types";

const WIDTH = 640;
const HEIGHT = 360;

const ISO = ["AUTO", "100", "200", "400", "800", "1600", "3200", "6400", "12800", "25600"];
const SHUTTER = ["BULB", '30"', '15"', '8"', '4"', '2"', '1"', "1/2", "1/4", "1/8", "1/15", "1/30", "1/60", "1/125", "1/250", "1/500", "1/1000", "1/2000", "1/4000", "1/8000"];
const APERTURE = ["2.8", "4.0", "5.6", "8.0", "11", "16", "22"];
const EXPOSURE = ["Program Auto", "Aperture", "Shutter", "Manual"];
const WB = ["Auto WB", "Daylight", "Shade", "Cloudy", "Incandescent", "Fluor.: Day White", "Flash", "Color Temperature"];
const FOCUS = ["AF-S", "AF-C", "AF-A", "DMF", "MF"];

const FONT: Record<string, number[]> = {
  " ": [0, 0, 0, 0, 0],
  "0": [0x3e, 0x51, 0x49, 0x45, 0x3e],
  "1": [0x00, 0x42, 0x7f, 0x40, 0x00],
  "2": [0x42, 0x61, 0x51, 0x49, 0x46],
  "3": [0x21, 0x41, 0x45, 0x4b, 0x31],
  "4": [0x18, 0x14, 0x12, 0x7f, 0x10],
  "5": [0x27, 0x45, 0x45, 0x45, 0x39],
  "6": [0x3c, 0x4a, 0x49, 0x49, 0x30],
  "7": [0x01, 0x71, 0x09, 0x05, 0x03],
  "8": [0x36, 0x49, 0x49, 0x49, 0x36],
  "9": [0x06, 0x49, 0x49, 0x29, 0x1e],
  A: [0x7e, 0x11, 0x11, 0x11, 0x7e],
  B: [0x7f, 0x49, 0x49, 0x49, 0x36],
  C: [0x3e, 0x41, 0x41, 0x41, 0x22],
  D: [0x7f, 0x41, 0x41, 0x22, 0x1c],
  E: [0x7f, 0x49, 0x49, 0x49, 0x41],
  F: [0x7f, 0x09, 0x09, 0x09, 0x01],
  G: [0x3e, 0x41, 0x49, 0x49, 0x7a],
  H: [0x7f, 0x08, 0x08, 0x08, 0x7f],
  I: [0x00, 0x41, 0x7f, 0x41, 0x00],
  L: [0x7f, 0x40, 0x40, 0x40, 0x40],
  M: [0x7f, 0x02, 0x0c, 0x02, 0x7f],
  N: [0x7f, 0x04, 0x08, 0x10, 0x7f],
  O: [0x3e, 0x41, 0x41, 0x41, 0x3e],
  P: [0x7f, 0x09, 0x09, 0x09, 0x06],
  R: [0x7f, 0x09, 0x19, 0x29, 0x46],
  S: [0x46, 0x49, 0x49, 0x49, 0x31],
  T: [0x01, 0x01, 0x7f, 0x01, 0x01],
  U: [0x3f, 0x40, 0x40, 0x40, 0x3f],
  V: [0x1f, 0x20, 0x40, 0x20, 0x1f],
  W: [0x3f, 0x40, 0x38, 0x40, 0x3f],
  Y: [0x07, 0x08, 0x70, 0x08, 0x07],
  "/": [0x20, 0x10, 0x08, 0x04, 0x02],
  "-": [0x08, 0x08, 0x08, 0x08, 0x08],
  ".": [0x00, 0x60, 0x60, 0x00, 0x00],
  ":": [0x00, 0x36, 0x36, 0x00, 0x00],
  '"': [0x00, 0x07, 0x00, 0x07, 0x00],
};

type SimState = {
  status: CameraStatus;
  startedAt: number;
  focusUntil: number;
  captures: Map<string, Buffer>;
  seq: number;
};

function put(data: Buffer, x: number, y: number, r: number, g: number, b: number) {
  if (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT) return;
  const i = (y * WIDTH + x) * 4;
  data[i] = r;
  data[i + 1] = g;
  data[i + 2] = b;
  data[i + 3] = 255;
}

function drawText(data: Buffer, text: string, x: number, y: number, scale: number, color: [number, number, number]) {
  let cursor = x;
  for (const raw of text.toUpperCase()) {
    const glyph = FONT[raw] ?? FONT[" "];
    for (let col = 0; col < 5; col++) {
      for (let row = 0; row < 7; row++) {
        if ((glyph[col] >> row) & 1) {
          for (let sy = 0; sy < scale; sy++) {
            for (let sx = 0; sx < scale; sx++) {
              put(data, cursor + col * scale + sx, y + row * scale + sy, color[0], color[1], color[2]);
            }
          }
        }
      }
    }
    cursor += 6 * scale;
  }
}

function renderFrame(state: SimState, captured = false): Buffer {
  const data = Buffer.alloc(WIDTH * HEIGHT * 4);
  const t = (Date.now() - state.startedAt) / 1000;
  const isoBoost = state.status.iso === "AUTO" ? 1 : Math.min(2.2, Number(state.status.iso) / 800 || 1);
  const ev = 1 + state.status.ev * 0.08;

  for (let y = 0; y < HEIGHT; y++) {
    for (let x = 0; x < WIDTH; x++) {
      const sky = y < 210;
      let r: number;
      let g: number;
      let b: number;
      if (sky) {
        const haze = y / 210;
        r = 28 + haze * 70;
        g = 42 + haze * 48;
        b = 78 + haze * 20;
        const sunX = 470 + Math.sin(t * 0.15) * 18;
        const sunY = 78;
        const d = Math.hypot(x - sunX, y - sunY);
        if (d < 28) {
          r = 255;
          g = 255;
          b = 250;
        } else if (d < 70) {
          const glow = 1 - (d - 28) / 42;
          r += glow * 90;
          g += glow * 50;
          b += glow * 10;
        }
      } else {
        const ridge = 210 + Math.sin(x * 0.02 + t * 0.2) * 10 + Math.sin(x * 0.007) * 16;
        if (y < ridge) {
          r = 36;
          g = 48;
          b = 42;
        } else {
          const water = Math.sin(x * 0.08 + t * 1.4 + y * 0.04) * 8;
          r = 18 + water;
          g = 46 + water;
          b = 58 + water * 0.4;
        }
      }
      r = Math.max(0, Math.min(255, r * ev * (0.85 + isoBoost * 0.08)));
      g = Math.max(0, Math.min(255, g * ev));
      b = Math.max(0, Math.min(255, b * ev));
      if (captured) {
        r = Math.min(255, r + 40);
        g = Math.min(255, g + 40);
        b = Math.min(255, b + 40);
      }
      put(data, x, y, r, g, b);
    }
  }

  const focused = state.status.focusStatus === "Focused";
  const box = focused ? [120, 220, 120] : [230, 210, 90];
  const cx = 320;
  const cy = 168;
  for (let i = -28; i <= 28; i++) {
    put(data, cx + i, cy - 20, box[0], box[1], box[2]);
    put(data, cx + i, cy + 20, box[0], box[1], box[2]);
    put(data, cx - 28, cy + i * 0.7, box[0], box[1], box[2]);
    put(data, cx + 28, cy + i * 0.7, box[0], box[1], box[2]);
  }

  drawText(data, "A7R III SIM", 16, 16, 2, [236, 232, 220]);
  drawText(
    data,
    `${state.status.exposureMode.slice(0, 1)}  ${state.status.shutter}  F${state.status.aperture}  ISO ${state.status.iso}`,
    16,
    HEIGHT - 28,
    2,
    [244, 236, 210],
  );
  if (state.status.recording) {
    drawText(data, `REC ${state.status.recordingSeconds}`, 16, 40, 2, [240, 70, 70]);
  }

  return encode({ data, width: WIDTH, height: HEIGHT }, 72).data;
}

function simulatorJpeg(width: number, height: number, label: string): Buffer {
  const data = Buffer.alloc(width * height * 4);
  const tone = label === "VGA" ? 70 : label === "2M" ? 110 : label === "TN" ? 40 : 150;
  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const i = (y * width + x) * 4;
      data[i] = 36;
      data[i + 1] = tone;
      data[i + 2] = 92;
      data[i + 3] = 255;
    }
  }
  return Buffer.from(encode({ data, width, height }, 72).data);
}

export function createSimulator() {
  const status = emptyStatus();
  status.connected = true;
  status.mode = "simulator";
  status.model = "ILCE-7RM3 (simulator)";
  status.host = "simulator";
  status.endpoint = "simulator";
  status.apiVersion = "simulator";
  status.cameraStatus = "IDLE";
  status.exposureMode = "Manual";
  status.liveview = true;
  status.battery = "Battery charged";
  status.batteryPercent = 86;
  status.candidates = {
    shootMode: ["still", "movie"],
    exposureMode: EXPOSURE,
    iso: ISO,
    shutter: SHUTTER,
    aperture: APERTURE,
    whiteBalance: WB,
    focusMode: FOCUS,
    selfTimer: ["0", "2", "5", "10"],
    flashMode: ["off", "auto", "on", "slowSync", "rearSync"],
    driveMode: ["Single", "Continuous", "Spd Priority Cont.", "Self-timer"],
    movieQuality: ["60p 50M", "30p 50M", "24p 50M", "120p 100M"],
    movieFileFormat: ["XAVC S 4K", "XAVC S", "MP4"],
    wirelessFlash: ["off", "on"],
  };
  status.selfTimer = 0;
  status.flashMode = "off";
  status.driveMode = "Single";
  status.movieQuality = "30p 50M";
  status.movieFileFormat = "XAVC S";
  status.wirelessFlash = "off";
  status.colorTemperature = 5500;
  status.colorTemperatureMin = 2500;
  status.colorTemperatureMax = 9900;
  status.colorTemperatureStep = 100;
  status.programShift = 0;
  status.programShiftMin = -3;
  status.programShiftMax = 3;
  status.availableApis = [
    "actTakePicture",
    "startLiveview",
    "startMovieRec",
    "setIsoSpeedRate",
    "setWhiteBalance",
    "setSelfTimer",
    "setFlashMode",
    "setContShootingMode",
    "setMovieQuality",
    "setMovieFileFormat",
    "setWirelessFlashSetting",
    "setProgramShift",
    "setTouchAFPosition",
    "startBulbShooting",
    "startContShooting",
    "actZoom",
  ];
  status.zoomPosition = 42;
  status.zoomNumberBox = 1;

  const state: SimState = {
    status,
    startedAt: Date.now(),
    focusUntil: 0,
    captures: new Map(),
    seq: 0,
  };

  return {
    status: () => {
      if (state.status.recording) {
        state.status.recordingSeconds = Math.floor((Date.now() - state.startedAt) / 1000) % 3600;
      }
      if (state.focusUntil && Date.now() > state.focusUntil && state.status.focusStatus === "Focusing") {
        state.status.focusStatus = "Focused";
      }
      state.status.captures = [...state.captures.keys()].reverse().map((id) => ({
        id,
        takenAt: id,
        kind: "still" as const,
        savedName: remoteStillFileName(id),
      }));
      return state.status;
    },
    nextFrame: () => {
      state.seq += 1;
      return renderFrame(state);
    },
    setSetting: (key: SettingKey, value: string) => {
      const current = state.status;
      if (key === "ev") {
        const n = Number(value);
        if (!Number.isFinite(n)) throw new Error("Exposure compensation must be a number.");
        current.ev = Math.max(current.evMin, Math.min(current.evMax, Math.round(n)));
        return;
      }
      if (key === "programShift") {
        const n = Number(value);
        if (!Number.isFinite(n)) throw new Error("Program shift must be a number.");
        current.programShift = Math.max(current.programShiftMin, Math.min(current.programShiftMax, Math.round(n)));
        return;
      }
      if (key === "selfTimer") {
        const allowedTimers = current.candidates.selfTimer;
        if (!allowedTimers.includes(value)) throw new Error(`${value} is not available for selfTimer.`);
        current.selfTimer = Number(value);
        return;
      }
      const allowed = key in current.candidates ? current.candidates[key as keyof typeof current.candidates] : undefined;
      if (allowed && !allowed.includes(value)) {
        throw new Error(`${value} is not available for ${key}.`);
      }
      if (key === "shootMode") current.shootMode = value;
      if (key === "exposureMode") current.exposureMode = value;
      if (key === "iso") current.iso = value;
      if (key === "shutter") current.shutter = value;
      if (key === "aperture") current.aperture = value;
      if (key === "whiteBalance") current.whiteBalance = value;
      if (key === "colorTemperature") {
        const kelvin = Number(value);
        if (!Number.isFinite(kelvin)) throw new Error("Color temperature must be a number.");
        current.whiteBalance = "Color Temperature";
        current.colorTemperature = Math.max(
          current.colorTemperatureMin,
          Math.min(current.colorTemperatureMax, Math.round(kelvin / current.colorTemperatureStep) * current.colorTemperatureStep),
        );
        return;
      }
      if (key === "focusMode") current.focusMode = value;
      if (key === "flashMode") current.flashMode = value;
      if (key === "driveMode") current.driveMode = value;
      if (key === "movieQuality") current.movieQuality = value;
      if (key === "movieFileFormat") current.movieFileFormat = value;
      if (key === "wirelessFlash") current.wirelessFlash = value;
      if (key === "shootMode" && value === "still" && current.recording) {
        current.recording = false;
        current.cameraStatus = "IDLE";
      }
    },
    halfPress: () => {
      state.status.focusStatus = "Focusing";
      state.focusUntil = Date.now() + 450;
      state.status.cameraStatus = "IDLE";
    },
    cancelHalfPress: () => {
      if (state.status.focusStatus === "Focusing") state.status.focusStatus = null;
    },
    capture: async () => {
      if (state.status.shootMode !== "still") {
        throw new Error("Switch to still mode before taking a picture.");
      }
      state.status.cameraStatus = "StillCapturing";
      state.status.focusStatus = "Focused";
      const delayMs = Math.max(280, state.status.selfTimer * 1000);
      await new Promise((resolve) => setTimeout(resolve, delayMs));
      const jpeg = renderFrame(state, true);
      const id = new Date().toISOString();
      state.captures.set(id, jpeg);
      if (state.captures.size > 24) {
        const oldest = state.captures.keys().next().value;
        if (oldest) state.captures.delete(oldest);
      }
      state.status.cameraStatus = "IDLE";
      state.status.savedStill = remoteStillFileName(id);
      state.status.batteryPercent = Math.max(1, (state.status.batteryPercent ?? 86) - 1);
      return id;
    },
    startMovie: () => {
      state.status.shootMode = "movie";
      state.status.recording = true;
      state.status.cameraStatus = "MovieRecording";
      state.startedAt = Date.now();
      state.status.recordingSeconds = 0;
    },
    stopMovie: () => {
      state.status.recording = false;
      state.status.cameraStatus = "IDLE";
      state.status.recordingSeconds = 0;
    },
    touchFocus: () => {
      state.status.focusStatus = "Focusing";
      state.focusUntil = Date.now() + 400;
    },
    zoom: (direction: "in" | "out", movement: "start" | "stop" | "1shot") => {
      if (movement === "stop") return;
      const step = movement === "1shot" ? 8 : 4;
      const current = state.status.zoomPosition ?? 42;
      state.status.zoomPosition = Math.max(0, Math.min(100, current + (direction === "in" ? step : -step)));
      state.status.zoomNumberBox = 1;
    },
    startBulb: () => {
      state.status.cameraStatus = "StillCapturing";
      state.status.focusStatus = "Focused";
    },
    stopBulb: async () => {
      const jpeg = renderFrame(state, true);
      const id = new Date().toISOString();
      state.captures.set(id, jpeg);
      state.status.cameraStatus = "IDLE";
      return id;
    },
    getCapture: (id: string) => state.captures.get(id) ?? null,
  };
}

export type Simulator = ReturnType<typeof createSimulator>;

export type TransferSimulatorItem = {
  id: string;
  title: string;
  takenAt: string;
  kind: "still" | "movie";
  savedName: string;
};

export function createTransferSimulator() {
  const status = emptyStatus();
  status.connected = true;
  status.mode = "simulator";
  status.role = "transfer";
  status.model = "ILCE-7RM3 (simulator)";
  status.host = "simulator";
  status.endpoint = "simulator";
  status.apiVersion = "simulator";
  status.cameraStatus = "Transfer";
  status.liveview = false;
  status.transferRoot = "PhotoRoot";
  status.transferNote =
    "Simulator card. Original, 2M, and VGA here are generated files of different sizes. The real A7R III lists pictures only after Send to Smartphone is open on the body.";

  const paint = createSimulator();
  const files = new Map<string, { thumb: Buffer; original: Buffer; twoMeg: Buffer; vga: Buffer; mime: string }>();
  const items: TransferSimulatorItem[] = [
    "DSC00041.JPG",
    "DSC00042.JPG",
    "DSC00043.ARW",
    "DSC00044.JPG",
    "DSC00045.JPG",
    "C0006.MP4",
  ].map((title, index) => {
    const id = `sim-${index + 1}`;
    const movie = title.endsWith(".MP4");
    const original = movie ? paint.nextFrame() : simulatorJpeg(2400, 1600, "ORIGINAL");
    files.set(id, {
      thumb: movie ? original : simulatorJpeg(160, 107, "TN"),
      original,
      twoMeg: movie ? original : simulatorJpeg(1732, 1155, "2M"),
      vga: movie ? original : simulatorJpeg(640, 427, "VGA"),
      mime: movie ? "video/mp4" : "image/jpeg",
    });
    return {
      id,
      title,
      takenAt: new Date(Date.UTC(2024, 5, 12, 9, index, 0)).toISOString(),
      kind: title.endsWith(".MP4") ? "movie" : "still",
      savedName: title.replace(/\.ARW$/i, ".JPG"),
    };
  });
  status.cardItems = items;

  return {
    status: () => status,
    items: () => items,
    getFile: (id: string, size: "thumb" | "original" | "2m" | "vga") => {
      const file = files.get(id);
      if (!file) return null;
      const bytes = size === "thumb" ? file.thumb : size === "2m" ? file.twoMeg : size === "vga" ? file.vga : file.original;
      return {
        bytes,
        contentType: size === "thumb" ? "image/jpeg" : file.mime,
        name: items.find((item) => item.id === id)?.savedName ?? id,
      };
    },
  };
}

export type TransferSimulator = ReturnType<typeof createTransferSimulator>;
