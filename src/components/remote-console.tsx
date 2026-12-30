"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Slider } from "@/components/ui/slider";
import type { CameraStatus, SettingKey } from "@/lib/camera/types";
import { emptyStatus } from "@/lib/camera/types";
import { zoomControlVisible } from "@/lib/camera/zoom";
import { movieFileFormatVisible } from "@/lib/camera/movie-format";
import { rememberedCameraHost } from "@/lib/camera/remember";
import { colorTemperatureVisible } from "@/lib/camera/white-balance";
import { intervalVisible } from "@/lib/camera/interval";
import {
  capturePresetSettings,
  deletePreset,
  normalizePresetName,
  parseStoredPresets,
  PRESET_STORE_KEY,
  serializePresets,
  upsertPreset,
  type CameraPreset,
} from "@/lib/camera/presets";
import { TransferConsole } from "@/components/transfer-console";
import { LiveViewStage, StillReview } from "@/components/live-view-stage";

async function post(path: string, body?: unknown) {
  const response = await fetch(path, {
    method: "POST",
    headers: body ? { "Content-Type": "application/json" } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  });
  const payload = (await response.json()) as CameraStatus & { error?: string };
  if (!response.ok) throw new Error(payload.error || "The camera request failed.");
  return payload;
}

function downloadStill(id: string, name: string) {
  const link = document.createElement("a");
  link.href = `/api/captures/${encodeURIComponent(id)}?download=1`;
  link.download = name;
  document.body.append(link);
  link.click();
  link.remove();
}

function SettingSelect({
  label,
  value,
  options,
  disabled,
  onChange,
}: {
  label: string;
  value: string;
  options: string[];
  disabled?: boolean;
  onChange: (value: string) => void;
}) {
  const items = options.includes(value) || !value ? options : [value, ...options];
  return (
    <label className="grid gap-1.5">
      <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">{label}</span>
      <Select
        value={value}
        disabled={disabled || items.length === 0}
        onValueChange={(next) => {
          if (typeof next === "string") onChange(next);
        }}
      >
        <SelectTrigger className="h-9 w-full border-border bg-card text-foreground">
          <SelectValue />
        </SelectTrigger>
        <SelectContent className="border-border bg-card text-foreground">
          {items.map((item) => (
            <SelectItem key={item} value={item}>
              {item}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </label>
  );
}

export function RemoteConsole() {
  const [status, setStatus] = useState<CameraStatus>(emptyStatus());
  const [cameraConnectAllowed, setCameraConnectAllowed] = useState(true);
  const [host, setHost] = useState(() => {
    if (typeof window === "undefined") return "192.168.122.1";
    return rememberedCameraHost(window.localStorage.getItem("alpha-remote-camera-host")) ?? "192.168.122.1";
  });
  const [rememberedHost, setRememberedHost] = useState<string | null>(() => {
    if (typeof window === "undefined") return null;
    return rememberedCameraHost(window.localStorage.getItem("alpha-remote-camera-host"));
  });
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [liveNonce, setLiveNonce] = useState(0);
  const [selected, setSelected] = useState<string | null>(null);
  const [gridOn, setGridOn] = useState(false);
  const [highlightsOn, setHighlightsOn] = useState(false);
  const [reviewId, setReviewId] = useState<string | null>(null);
  const [countdown, setCountdown] = useState<number | null>(null);
  const [intervalSeconds, setIntervalSeconds] = useState("5");
  const [intervalCount, setIntervalCount] = useState("4");
  const [presets, setPresets] = useState<CameraPreset[]>(() => {
    if (typeof window === "undefined") return [];
    return parseStoredPresets(window.localStorage.getItem(PRESET_STORE_KEY));
  });
  const [presetName, setPresetName] = useState("");
  const holdQueue = useRef(Promise.resolve());
  const kelvinHold = useRef<number | null>(null);

  function storePresets(next: CameraPreset[]) {
    setPresets(next);
    window.localStorage.setItem(PRESET_STORE_KEY, serializePresets(next));
  }

  useEffect(() => {
    let cancelled = false;
    const pull = async () => {
      try {
        const response = await fetch("/api/status", { cache: "no-store" });
        if (!response.ok || cancelled) return;
        const next = (await response.json()) as CameraStatus & { cameraConnectAllowed?: boolean };
        if (!cancelled) {
          setStatus(kelvinHold.current == null ? next : { ...next, colorTemperature: kelvinHold.current });
          if (typeof next.cameraConnectAllowed === "boolean") {
            setCameraConnectAllowed(next.cameraConnectAllowed);
          }
        }
      } catch {
        // The next poll will retry.
      }
    };
    void pull();
    const timer = setInterval(() => void pull(), 600);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, []);

  const evLabel = useMemo(() => {
    const sign = status.ev > 0 ? "+" : "";
    return `${sign}${status.ev}`;
  }, [status.ev]);

  async function run(label: string, action: () => Promise<CameraStatus>) {
    setBusy(label);
    setError(null);
    try {
      const next = await action();
      setStatus(next);
      return next;
    } catch (err) {
      setError(err instanceof Error ? err.message : "Something went wrong.");
      return null;
    } finally {
      setBusy(null);
    }
  }

  async function changeSetting(key: SettingKey, value: string) {
    await run(key, () => post("/api/setting", { key, value }));
  }

  if (!status.connected) {
    return (
      <main className="min-h-screen bg-background text-foreground">
        <div className="mx-auto grid min-h-screen max-w-6xl gap-10 px-5 py-10 lg:grid-cols-[1.1fr_0.9fr] lg:items-center lg:px-8">
          <section>
            <p className="text-xs tracking-[0.22em] text-primary uppercase">A7R III remote</p>
            <h1 className="mt-3 max-w-xl text-4xl leading-tight font-medium tracking-tight sm:text-5xl">
              Frame, focus, and fire the shutter from this screen.
            </h1>
            <p className="mt-4 max-w-xl text-base leading-7 text-muted-foreground">
              This is a local stand-in for Imaging Edge Mobile. Remote shooting uses the camera
              Wi-Fi control session. Picture transfer uses the separate Send to Smartphone session
              the A7R III already offers.
            </p>
            <ol className="mt-8 grid gap-3 text-sm leading-6 text-foreground">
              <li>1. On the camera, set Airplane Mode to Off.</li>
              <li>2. Open MENU, then Network, then Ctrl w/ Smartphone, and turn it On.</li>
              <li>3. Choose Connection. Press the Delete button if you need the SSID and password.</li>
              <li>4. Join the DIRECT-xxxx network from this computer.</li>
              <li>5. Come back here and connect. The camera is usually at 192.168.122.1.</li>
              <li>6. To copy pictures already on the card, disconnect, then on the camera open MENU, Network, Send to Smartphone. Choose Select on Smartphone, join that Wi-Fi, and use Transfer pictures.</li>
            </ol>
          </section>

          <section className="rounded-2xl border border-border bg-card p-5 shadow-2xl">
            <h2 className="text-lg font-medium">Connect</h2>
            <p className="mt-2 text-sm leading-6 text-muted-foreground">
              Run this app on the computer that joined the camera Wi-Fi. A hosted page cannot
              reach the camera on your desk.
            </p>
            <div className="mt-5 grid gap-2">
              <Label htmlFor="host" className="text-foreground">
                Camera address
              </Label>
              <Input
                id="host"
                value={host}
                onChange={(event) => setHost(event.target.value)}
                className="h-10 border-border bg-background text-foreground"
                autoComplete="off"
              />
            </div>
            {error ? <p className="mt-3 text-sm text-destructive">{error}</p> : null}
            <div className="mt-5 grid gap-2">
              <Button
                className="h-10 bg-primary text-primary-foreground hover:bg-primary/90"
                disabled={busy !== null || !cameraConnectAllowed}
                onClick={() =>
                  void run("connect", async () => {
                    const next = await post("/api/connect", { mode: "camera", host });
                    window.localStorage.setItem("alpha-remote-camera-host", host);
                    setRememberedHost(host);
                    setLiveNonce((n) => n + 1);
                    return next;
                  })
                }
              >
                {busy === "connect"
                  ? "Looking for the camera…"
                  : cameraConnectAllowed
                    ? "Connect to A7R III"
                    : "Camera connect needs the local app"}
              </Button>
              {rememberedHost ? (
                <Button
                  variant="outline"
                  className="h-10 border-border bg-transparent text-foreground hover:bg-muted"
                  disabled={busy !== null || !cameraConnectAllowed}
                  onClick={() =>
                    void run("reconnect", async () => {
                      const next = await post("/api/connect", { mode: "camera", host: rememberedHost });
                      setHost(rememberedHost);
                      setLiveNonce((n) => n + 1);
                      return next;
                    })
                  }
                >
                  {busy === "reconnect" ? "Reconnecting…" : `Reconnect to ${rememberedHost}`}
                </Button>
              ) : null}
              <Button
                variant="outline"
                className="h-10 border-border bg-transparent text-foreground hover:bg-muted"
                disabled={busy !== null || !cameraConnectAllowed}
                onClick={() =>
                  void run("transfer", async () => {
                    return post("/api/connect", { mode: "transfer", host });
                  })
                }
              >
                {busy === "transfer" ? "Looking for pictures…" : "Transfer pictures from the card"}
              </Button>
              <Button
                variant="outline"
                className="h-10 border-border bg-transparent text-foreground hover:bg-muted"
                disabled={busy !== null}
                onClick={() =>
                  void run("sim", async () => {
                    const next = await post("/api/connect", { mode: "simulator" });
                    setLiveNonce((n) => n + 1);
                    return next;
                  })
                }
              >
                Open the simulator
              </Button>
              <Button
                variant="outline"
                className="h-10 border-border bg-transparent text-foreground hover:bg-muted"
                disabled={busy !== null}
                onClick={() =>
                  void run("transfer-sim", async () => {
                    return post("/api/connect", { mode: "transfer-simulator" });
                  })
                }
              >
                Open the transfer simulator
              </Button>
            </div>
            <p className="mt-4 text-xs leading-5 text-subtle">
              The simulators are stand-in bodies for trying the screens. They are labeled and do
              not talk to your camera. Card transfer is not available while Ctrl w/ Smartphone is
              the active camera mode.
            </p>
          </section>
        </div>
      </main>
    );
  }

  if (status.role === "transfer") {
    return (
      <TransferConsole
        status={status}
        onDisconnect={() => void run("disconnect", () => post("/api/disconnect"))}
        onRefresh={async () => {
          const next = await post("/api/transfer");
          setStatus(next);
        }}
      />
    );
  }

  const latest = status.captures[0];
  const canTouchAf = status.availableApis.includes("setTouchAFPosition") || status.mode === "simulator";
  const bulbReady =
    status.shutter.toUpperCase() === "BULB" &&
    (status.availableApis.includes("startBulbShooting") || status.mode === "simulator");
  const burstReady =
    /cont/i.test(status.driveMode) &&
    (status.availableApis.includes("startContShooting") || status.mode === "simulator");
  const showProgramShift =
    status.exposureMode.toLowerCase().includes("program") && status.programShiftMax > status.programShiftMin;
  const showZoom = zoomControlVisible({
    simulator: status.mode === "simulator",
    availableApis: status.availableApis,
    zoomNumberBox: status.zoomNumberBox,
    zoomPosition: status.zoomPosition,
  });

  return (
    <main className="min-h-screen bg-background text-foreground">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-border px-4 py-3">
        <div>
          <p className="text-[11px] tracking-[0.18em] text-primary uppercase">Remote shooting</p>
          <h1 className="text-lg font-medium">{status.model ?? "Camera"}</h1>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {status.mode === "simulator" ? (
            <Badge className="bg-warning text-warning-foreground">Simulator</Badge>
          ) : (
            <Badge className="bg-live text-live-foreground">{status.host}</Badge>
          )}
          <Badge variant="outline" className="border-border text-foreground">
            {statusLabel(status.cameraStatus)}
          </Badge>
          {status.batteryPercent !== null ? (
            <Badge variant="outline" className="border-border text-foreground">
              {status.batteryPercent}%
            </Badge>
          ) : null}
          {status.focusStatus ? (
            <Badge variant="outline" className="border-border text-foreground">
              {status.focusStatus}
            </Badge>
          ) : null}
          <Button
            variant="outline"
            className="border-border bg-transparent text-foreground hover:bg-muted"
            onClick={() => void run("disconnect", () => post("/api/disconnect"))}
          >
            Disconnect
          </Button>
        </div>
      </header>

      {status.mode === "simulator" ? (
        <p className="border-b border-warning bg-warning px-4 py-2 text-sm text-warning-foreground">
          Simulator is running. Connect to the real A7R III from a computer on the camera Wi-Fi
          when you want the shutter to fire.
        </p>
      ) : null}
      {error || status.lastError ? (
        <p className="border-b border-destructive/40 bg-destructive/15 px-4 py-2 text-sm text-destructive">
          {error || status.lastError}
        </p>
      ) : null}

      <div className="grid lg:grid-cols-[minmax(0,1fr)_320px]">
        <section className="flex flex-col">
          <LiveViewStage
            key={liveNonce}
            src={`/api/liveview?session=${liveNonce}`}
            canTouchAf={canTouchAf}
            recording={status.recording}
            recordingSeconds={status.recordingSeconds}
            gridOn={gridOn}
            highlightsOn={highlightsOn}
            onToggleGrid={() => setGridOn((value) => !value)}
            onToggleHighlights={() => setHighlightsOn((value) => !value)}
            onTouchFocus={(x, y) => void run("touch", () => post("/api/touch-af", { x, y }))}
            canReview={Boolean(latest)}
            onReview={() => {
              if (latest) setReviewId(latest.id);
            }}
          />

          <div className="grid grid-cols-3 gap-2 border-t border-border px-4 py-3 text-center font-mono text-sm sm:grid-cols-6">
            <Readout label="Mode" value={status.exposureMode} />
            <Readout label="Shutter" value={status.shutter} />
            <Readout label="Aperture" value={`f/${status.aperture}`} />
            <Readout label="ISO" value={status.iso} />
            <Readout label="Comp" value={evLabel} />
            <Readout label="WB" value={status.whiteBalance} />
          </div>

          <div className="flex flex-wrap items-center justify-center gap-3 px-4 py-5">
            <Button
              variant="outline"
              className="h-12 min-w-28 border-border bg-card text-foreground"
              disabled={busy !== null}
              onPointerDown={() => void post("/api/focus", { active: true }).then(setStatus).catch(() => undefined)}
              onPointerUp={() => void post("/api/focus", { active: false }).then(setStatus).catch(() => undefined)}
              onPointerLeave={() => void post("/api/focus", { active: false }).catch(() => undefined)}
            >
              Hold to focus
            </Button>
            {status.shootMode === "movie" ? (
              <Button
                className="h-16 min-w-40 rounded-full bg-record text-base text-white hover:bg-record/90"
                disabled={busy !== null}
                onClick={() =>
                  void run("movie", () => post("/api/movie", { recording: !status.recording }))
                }
              >
                {status.recording ? "Stop recording" : "Start recording"}
              </Button>
            ) : bulbReady || burstReady ? (
              <button
                type="button"
                className="grid size-20 place-items-center rounded-full border-[6px] border-foreground bg-primary text-sm font-medium text-primary-foreground disabled:opacity-50"
                disabled={busy !== null && busy !== "hold"}
                onPointerDown={() => {
                  const path = bulbReady ? "/api/bulb" : "/api/burst";
                  holdQueue.current = holdQueue.current.then(async () => {
                    await run("hold", () => post(path, { active: true }));
                  });
                }}
                onPointerUp={() => {
                  const path = bulbReady ? "/api/bulb" : "/api/burst";
                  holdQueue.current = holdQueue.current.then(async () => {
                    await run("hold", () => post(path, { active: false }));
                  });
                }}
              >
                {bulbReady ? "Hold" : "Burst"}
              </button>
            ) : (
              <button
                type="button"
                className="grid size-20 place-items-center rounded-full border-[6px] border-foreground bg-primary text-sm font-medium text-primary-foreground disabled:opacity-50"
                disabled={busy !== null || status.intervalRunning}
                onClick={() => {
                  if (status.selfTimer > 0) {
                    setCountdown(status.selfTimer);
                    const started = Date.now();
                    const timer = window.setInterval(() => {
                      const left = status.selfTimer - Math.floor((Date.now() - started) / 1000);
                      if (left <= 0) {
                        window.clearInterval(timer);
                        setCountdown(null);
                      } else {
                        setCountdown(left);
                      }
                    }, 200);
                  }
                  void run("capture", async () => {
                    const next = await post("/api/capture");
                    const latestShot = next.captures[0];
                    if (latestShot) {
                      downloadStill(latestShot.id, latestShot.savedName);
                      setSelected(latestShot.id);
                      setReviewId(latestShot.id);
                    }
                    return next;
                  }).finally(() => setCountdown(null));
                }}
              >
                {countdown !== null ? countdown : busy === "capture" ? "…" : status.selfTimer > 0 ? `${status.selfTimer}s` : "Shoot"}
              </button>
            )}
            <Button
              variant="outline"
              className="h-12 min-w-28 border-border bg-card text-foreground"
              disabled={busy !== null}
              onClick={() =>
                void changeSetting("shootMode", status.shootMode === "movie" ? "still" : "movie")
              }
            >
              {status.shootMode === "movie" ? "Still mode" : "Movie mode"}
            </Button>
          </div>

          {showZoom ? (
            <div className="flex flex-wrap items-center justify-center gap-3 px-4 pb-4">
              <Button
                variant="outline"
                className="h-12 min-w-28 border-border bg-card text-foreground"
                disabled={busy !== null && busy !== "zoom"}
                onPointerDown={() => void post("/api/zoom", { direction: "out", movement: "start" }).then(setStatus).catch(() => undefined)}
                onPointerUp={() => void post("/api/zoom", { direction: "out", movement: "stop" }).then(setStatus).catch(() => undefined)}
                onPointerLeave={() => void post("/api/zoom", { direction: "out", movement: "stop" }).catch(() => undefined)}
              >
                Zoom out
              </Button>
              <span className="font-mono text-sm text-muted-foreground">
                {status.zoomPosition !== null && status.zoomPosition >= 0 ? `${status.zoomPosition}%` : "Zoom"}
              </span>
              <Button
                variant="outline"
                className="h-12 min-w-28 border-border bg-card text-foreground"
                disabled={busy !== null && busy !== "zoom"}
                onPointerDown={() => void post("/api/zoom", { direction: "in", movement: "start" }).then(setStatus).catch(() => undefined)}
                onPointerUp={() => void post("/api/zoom", { direction: "in", movement: "stop" }).then(setStatus).catch(() => undefined)}
                onPointerLeave={() => void post("/api/zoom", { direction: "in", movement: "stop" }).catch(() => undefined)}
              >
                Zoom in
              </Button>
            </div>
          ) : null}

          {intervalVisible({
            simulator: status.mode === "simulator",
            shootMode: status.shootMode,
            availableApis: status.availableApis,
          }) ? (
            <div className="grid gap-3 border-t border-border px-4 py-4">
              <div className="grid gap-1">
                <h2 className="text-sm tracking-[0.14em] text-muted-foreground uppercase">Interval</h2>
                <span className="text-xs text-subtle">
                  {status.intervalRunning
                    ? status.intervalWaitSeconds > 0
                      ? `Next shot in ${status.intervalWaitSeconds}s`
                      : `Shot ${status.intervalTaken + (status.intervalRemaining > 0 ? 1 : 0)} of ${status.intervalTaken + status.intervalRemaining}`
                    : "Repeats the shutter while this remote session stays up"}
                </span>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <label className="grid gap-1.5">
                  <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Seconds</span>
                  <Input
                    value={intervalSeconds}
                    inputMode="numeric"
                    disabled={status.intervalRunning || busy !== null}
                    onChange={(event) => setIntervalSeconds(event.target.value)}
                    className="h-9 border-border bg-card text-foreground"
                  />
                </label>
                <label className="grid gap-1.5">
                  <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Shots</span>
                  <Input
                    value={intervalCount}
                    inputMode="numeric"
                    disabled={status.intervalRunning || busy !== null}
                    onChange={(event) => setIntervalCount(event.target.value)}
                    className="h-9 border-border bg-card text-foreground"
                  />
                </label>
              </div>
              <Button
                variant={status.intervalRunning ? "outline" : "default"}
                className="h-10"
                disabled={busy !== null && !status.intervalRunning}
                onClick={() =>
                  void run("interval", () =>
                    status.intervalRunning
                      ? post("/api/interval", { active: false })
                      : post("/api/interval", { seconds: Number(intervalSeconds), count: Number(intervalCount) }),
                  )
                }
              >
                {status.intervalRunning ? "Stop interval" : "Start interval"}
              </Button>
            </div>
          ) : null}

          {latest ? (
            <div className="border-t border-border px-4 py-4">
              <div className="mb-3 flex items-center justify-between">
                <h2 className="text-sm tracking-[0.14em] text-muted-foreground uppercase">This session</h2>
                <span className="text-xs text-subtle">{status.captures.length} saved here</span>
              </div>
              <div className="flex gap-2 overflow-x-auto pb-1">
                {status.captures.map((capture) => (
                  <button
                    key={capture.id}
                    type="button"
                    className="shrink-0 overflow-hidden rounded-md border border-border"
                    onClick={() => setSelected(capture.id)}
                  >
                    {/* eslint-disable-next-line @next/next/no-img-element */}
                    <img
                      src={`/api/captures/${encodeURIComponent(capture.id)}`}
                      alt="Captured frame"
                      className="h-16 w-24 object-cover"
                    />
                  </button>
                ))}
              </div>
              {selected ? (
                <div className="mt-3 overflow-hidden rounded-lg border border-border">
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img
                    src={`/api/captures/${encodeURIComponent(selected)}`}
                    alt="Selected capture"
                    className="max-h-80 w-full object-contain bg-black"
                  />
                  <div className="flex justify-end border-t border-border p-2">
                    <Button
                      variant="outline"
                      className="border-border bg-card text-foreground"
                      onClick={() => {
                        const capture = status.captures.find((item) => item.id === selected);
                        if (capture) downloadStill(capture.id, capture.savedName);
                      }}
                    >
                      Download this still
                    </Button>
                  </div>
                </div>
              ) : null}
            </div>
          ) : (
            <p className="border-t border-border px-4 py-4 text-sm text-subtle">
              A single remote still is saved here and downloaded when the camera returns its postview.
              The card file stays on the camera.
            </p>
          )}
          {status.savedStill ? (
            <p className="px-4 pb-4 text-sm text-muted-foreground">Saved {status.savedStill}.</p>
          ) : null}
        </section>

        <aside className="grid content-start gap-4 border-t border-border p-4 lg:border-t-0 lg:border-l">
          <div className="grid gap-3 rounded-xl border border-border bg-card p-3">
            <div className="grid gap-1">
              <h2 className="text-sm tracking-[0.14em] text-muted-foreground uppercase">Presets</h2>
              <span className="text-xs text-subtle">
                Save the listed camera settings under a name such as Photo or Video, then apply the set with one click.
                Presets stay on this device.
              </span>
            </div>
            <label className="grid gap-1.5">
              <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Name</span>
              <Input
                value={presetName}
                onChange={(event) => setPresetName(event.target.value)}
                placeholder="Photo or Video"
                disabled={busy !== null}
                className="h-9 border-border bg-background text-foreground"
              />
            </label>
            <Button
              className="h-9"
              disabled={busy !== null}
              onClick={() => {
                try {
                  const name = normalizePresetName(presetName);
                  const next = upsertPreset(presets, {
                    name,
                    settings: capturePresetSettings(status),
                  });
                  storePresets(next);
                  setPresetName("");
                  setError(null);
                } catch (err) {
                  setError(err instanceof Error ? err.message : "Could not save that preset.");
                }
              }}
            >
              Save current settings
            </Button>
            {presets.length === 0 ? (
              <p className="text-xs text-subtle">No presets saved yet.</p>
            ) : (
              <div className="grid gap-2">
                {presets.map((preset) => (
                  <div key={preset.id} className="grid gap-2 rounded-lg border border-border p-2">
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-sm font-medium">{preset.name}</span>
                      <span className="text-[11px] text-subtle">{Object.keys(preset.settings).length} settings</span>
                    </div>
                    <div className="grid grid-cols-3 gap-2">
                      <Button
                        className="h-8"
                        disabled={busy !== null}
                        onClick={() =>
                          void run("preset", () =>
                            post("/api/preset", { name: preset.name, settings: preset.settings }),
                          )
                        }
                      >
                        Apply
                      </Button>
                      <Button
                        variant="outline"
                        className="h-8 border-border bg-transparent text-foreground hover:bg-muted"
                        disabled={busy !== null}
                        onClick={() => {
                          try {
                            storePresets(
                              upsertPreset(presets, {
                                id: preset.id,
                                name: preset.name,
                                settings: capturePresetSettings(status),
                              }),
                            );
                            setError(null);
                          } catch (err) {
                            setError(err instanceof Error ? err.message : "Could not overwrite that preset.");
                          }
                        }}
                      >
                        Overwrite
                      </Button>
                      <Button
                        variant="outline"
                        className="h-8 border-border bg-transparent text-foreground hover:bg-muted"
                        disabled={busy !== null}
                        onClick={() => storePresets(deletePreset(presets, preset.id))}
                      >
                        Delete
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>
          <SettingSelect
            label="Exposure mode"
            value={status.exposureMode}
            options={status.candidates.exposureMode}
            disabled={busy !== null}
            onChange={(value) => void changeSetting("exposureMode", value)}
          />
          <SettingSelect
            label="Shutter speed"
            value={status.shutter}
            options={status.candidates.shutter}
            disabled={busy !== null}
            onChange={(value) => void changeSetting("shutter", value)}
          />
          <SettingSelect
            label="Aperture"
            value={status.aperture}
            options={status.candidates.aperture}
            disabled={busy !== null}
            onChange={(value) => void changeSetting("aperture", value)}
          />
          <SettingSelect
            label="ISO"
            value={status.iso}
            options={status.candidates.iso}
            disabled={busy !== null}
            onChange={(value) => void changeSetting("iso", value)}
          />
          <SettingSelect
            label="White balance"
            value={status.whiteBalance}
            options={status.candidates.whiteBalance}
            disabled={busy !== null}
            onChange={(value) => void changeSetting("whiteBalance", value)}
          />
          {colorTemperatureVisible({
            whiteBalance: status.whiteBalance,
            candidates: status.candidates.whiteBalance,
            simulator: status.mode === "simulator",
            availableApis: status.availableApis,
            range:
              status.colorTemperatureMax > status.colorTemperatureMin
                ? {
                    min: status.colorTemperatureMin,
                    max: status.colorTemperatureMax,
                    step: status.colorTemperatureStep || 100,
                  }
                : null,
          }) ? (
            <div className="grid gap-2">
              <div className="flex items-center justify-between text-[11px] tracking-[0.14em] text-muted-foreground uppercase">
                <span>Color temperature</span>
                <span className="font-mono tracking-normal text-foreground normal-case">
                  {status.colorTemperature ?? status.colorTemperatureMin}K
                </span>
              </div>
              <Slider
                min={status.colorTemperatureMin}
                max={status.colorTemperatureMax}
                step={status.colorTemperatureStep || 100}
                value={[status.colorTemperature ?? status.colorTemperatureMin]}
                disabled={busy !== null}
                onValueChange={(value) => {
                  const next = Array.isArray(value) ? value[0] : value;
                  if (typeof next === "number") {
                    kelvinHold.current = next;
                    setStatus((current) => ({ ...current, colorTemperature: next }));
                  }
                }}
                onValueCommitted={(value) => {
                  const next = Array.isArray(value) ? value[0] : value;
                  if (typeof next === "number") {
                    kelvinHold.current = next;
                    void changeSetting("colorTemperature", String(next)).finally(() => {
                      kelvinHold.current = null;
                    });
                  }
                }}
              />
            </div>
          ) : null}
          <SettingSelect
            label="Focus mode"
            value={status.focusMode}
            options={status.candidates.focusMode}
            disabled={busy !== null}
            onChange={(value) => void changeSetting("focusMode", value)}
          />
          {status.candidates.driveMode.length > 0 ? (
            <SettingSelect
              label="Drive mode"
              value={status.driveMode}
              options={status.candidates.driveMode}
              disabled={busy !== null}
              onChange={(value) => void changeSetting("driveMode", value)}
            />
          ) : null}
          {status.candidates.selfTimer.length > 0 ? (
            <SettingSelect
              label="Self-timer"
              value={String(status.selfTimer)}
              options={status.candidates.selfTimer}
              disabled={busy !== null}
              onChange={(value) => void changeSetting("selfTimer", value)}
            />
          ) : null}
          {status.candidates.flashMode.length > 0 ? (
            <SettingSelect
              label="Flash mode"
              value={status.flashMode}
              options={status.candidates.flashMode}
              disabled={busy !== null}
              onChange={(value) => void changeSetting("flashMode", value)}
            />
          ) : null}
          {status.candidates.wirelessFlash.length > 0 ? (
            <SettingSelect
              label="Wireless flash"
              value={status.wirelessFlash}
              options={status.candidates.wirelessFlash}
              disabled={busy !== null}
              onChange={(value) => void changeSetting("wirelessFlash", value)}
            />
          ) : null}
          {status.candidates.movieQuality.length > 0 ? (
            <SettingSelect
              label="Movie quality"
              value={status.movieQuality}
              options={status.candidates.movieQuality}
              disabled={busy !== null}
              onChange={(value) => void changeSetting("movieQuality", value)}
            />
          ) : null}
          {movieFileFormatVisible({
            simulator: status.mode === "simulator",
            availableApis: status.availableApis,
            candidates: status.candidates.movieFileFormat,
          }) ? (
            <SettingSelect
              label="Movie file format"
              value={status.movieFileFormat}
              options={status.candidates.movieFileFormat}
              disabled={busy !== null}
              onChange={(value) => void changeSetting("movieFileFormat", value)}
            />
          ) : null}
          {showProgramShift ? (
            <div className="grid gap-2">
              <div className="flex items-center justify-between text-[11px] tracking-[0.14em] text-muted-foreground uppercase">
                <span>Program shift</span>
                <span className="font-mono tracking-normal text-foreground normal-case">{status.programShift}</span>
              </div>
              <div className="flex gap-2">
                <Button
                  variant="outline"
                  className="flex-1 border-border bg-card text-foreground"
                  disabled={busy !== null || status.programShift <= status.programShiftMin}
                  onClick={() => void changeSetting("programShift", String(status.programShift - 1))}
                >
                  Shift −
                </Button>
                <Button
                  variant="outline"
                  className="flex-1 border-border bg-card text-foreground"
                  disabled={busy !== null || status.programShift >= status.programShiftMax}
                  onClick={() => void changeSetting("programShift", String(status.programShift + 1))}
                >
                  Shift +
                </Button>
              </div>
            </div>
          ) : null}
          <div className="grid gap-2">
            <div className="flex items-center justify-between text-[11px] tracking-[0.14em] text-muted-foreground uppercase">
              <span>Compensation index</span>
              <span className="font-mono tracking-normal text-foreground normal-case">{evLabel}</span>
            </div>
            <Slider
              min={status.evMin}
              max={status.evMax}
              step={status.evStep || 1}
              value={[status.ev]}
              disabled={busy !== null}
              onValueChange={(value) => {
                const next = Array.isArray(value) ? value[0] : value;
                if (typeof next === "number") setStatus((current) => ({ ...current, ev: next }));
              }}
              onValueCommitted={(value) => {
                const next = Array.isArray(value) ? value[0] : value;
                if (typeof next === "number") void changeSetting("ev", String(next));
              }}
            />
          </div>
          <p className="text-xs leading-5 text-subtle">
            Available choices come from the camera. A control stays hidden until the body lists it.
            Set the shutter to BULB for a held exposure, or choose a continuous drive mode and hold
            the shutter for a burst.
          </p>
          {status.availableApis.length > 0 ? (
            <details className="text-xs leading-5 text-subtle">
              <summary className="cursor-pointer text-muted-foreground">
                {status.availableApis.length} camera commands available now
              </summary>
              <p className="mt-2 break-words">{status.availableApis.join(", ")}</p>
            </details>
          ) : null}
        </aside>
      </div>
      {reviewId ? (
        <StillReview
          src={`/api/captures/${encodeURIComponent(reviewId)}`}
          name={status.captures.find((item) => item.id === reviewId)?.savedName ?? "Saved still"}
          onClose={() => setReviewId(null)}
          onDownload={() => {
            const capture = status.captures.find((item) => item.id === reviewId);
            if (capture) downloadStill(capture.id, capture.savedName);
          }}
        />
      ) : null}
    </main>
  );
}

function statusLabel(status: string) {
  if (status === "StillCapturing") return "Capturing";
  if (status === "StillSaving") return "Saving";
  if (status === "MovieRecording") return "Recording";
  if (status === "IDLE") return "Ready";
  return status;
}

function Readout({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <div className="text-[10px] tracking-[0.16em] text-subtle uppercase">{label}</div>
      <div className="mt-1 truncate text-foreground">{value}</div>
    </div>
  );
}
