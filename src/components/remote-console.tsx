"use client";

import { useEffect, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { CameraStatus, SettingKey } from "@/lib/camera/types";
import { emptyStatus } from "@/lib/camera/types";
import { rememberedCameraHost } from "@/lib/camera/remember";
import type { LockDelay } from "@/lib/camera/interval";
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
import { parseTransferSize, TRANSFER_SIZE_KEY, type TransferSize } from "@/lib/camera/transfer-size";
import { TransferConsole } from "@/components/transfer-console";
import { ShootingScreen } from "@/components/shooting-screen";
import { Skeleton } from "@/components/skeleton";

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

export function RemoteConsole() {
  const [status, setStatus] = useState<CameraStatus>(emptyStatus());
  const [statusReady, setStatusReady] = useState(false);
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
  const [histogramOn, setHistogramOn] = useState(true);
  const [gridOn, setGridOn] = useState(false);
  const [highlightsOn, setHighlightsOn] = useState(false);
  const [presets, setPresets] = useState<CameraPreset[]>(() => {
    if (typeof window === "undefined") return [];
    return parseStoredPresets(window.localStorage.getItem(PRESET_STORE_KEY));
  });
  const [transferSize, setTransferSize] = useState<TransferSize>(() => {
    if (typeof window === "undefined") return "original";
    return parseTransferSize(window.localStorage.getItem(TRANSFER_SIZE_KEY));
  });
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
      } finally {
        if (!cancelled) setStatusReady(true);
      }
    };
    void pull();
    const timer = setInterval(() => void pull(), 600);
    return () => {
      cancelled = true;
      clearInterval(timer);
    };
  }, []);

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

  if (!statusReady) {
    return <ConnectSkeleton />;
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

  return (
    <ShootingScreen
      status={status}
      liveNonce={liveNonce}
      busy={busy}
      error={error}
      histogramOn={histogramOn}
      gridOn={gridOn}
      highlightsOn={highlightsOn}
      presets={presets}
      transferSize={transferSize}
      kelvinHoldRef={kelvinHold}
      onToggleHistogram={() => setHistogramOn((value) => !value)}
      onToggleGrid={() => setGridOn((value) => !value)}
      onToggleHighlights={() => setHighlightsOn((value) => !value)}
      onDisconnect={() => void run("disconnect", () => post("/api/disconnect"))}
      onSetting={(key, value) => void changeSetting(key, value)}
      onTouchFocus={(x, y) => void run("touch", () => post("/api/touch-af", { x, y }))}
      onZoomStart={(direction) =>
        void post("/api/zoom", { direction, movement: "start" }).then(setStatus).catch(() => undefined)
      }
      onZoomStop={(direction) =>
        void post("/api/zoom", { direction, movement: "stop" }).then(setStatus).catch(() => undefined)
      }
      onFocusHold={(active) => void post("/api/focus", { active }).then(setStatus).catch(() => undefined)}
      onCapture={async () => {
        const next = await run("capture", async () => {
          const captured = await post("/api/capture");
          const latestShot = captured.captures[0];
          if (latestShot) downloadStill(latestShot.id, latestShot.savedName);
          return captured;
        });
        if (!next) return;
      }}
      onBulb={(active) => {
        holdQueue.current = holdQueue.current.then(async () => {
          await run("hold", () => post("/api/bulb", { active }));
        });
      }}
      onBurst={(active) => {
        holdQueue.current = holdQueue.current.then(async () => {
          await run("hold", () => post("/api/burst", { active }));
        });
      }}
      onRecording={(recording) => void run("movie", () => post("/api/movie", { recording }))}
      onLock={(delay: LockDelay) => void run("lock", () => post("/api/interval", { lock: true, delay }))}
      onUnlock={() => void run("unlock", () => post("/api/interval", { active: false }))}
      onSavePreset={(name) => {
        try {
          const next = upsertPreset(presets, {
            name: normalizePresetName(name),
            settings: capturePresetSettings(status),
          });
          storePresets(next);
          setError(null);
        } catch (err) {
          setError(err instanceof Error ? err.message : "Could not save that preset.");
        }
      }}
      onApplyPreset={(preset) =>
        void run("preset", () => post("/api/preset", { name: preset.name, settings: preset.settings }))
      }
      onOverwritePreset={(preset) => {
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
      onDeletePreset={(id) => storePresets(deletePreset(presets, id))}
      onTransferSize={(size) => {
        setTransferSize(size);
        window.localStorage.setItem(TRANSFER_SIZE_KEY, size);
      }}
    />
  );
}

function ConnectSkeleton() {
  return (
    <main className="min-h-screen bg-background text-foreground" aria-busy="true" aria-label="Loading the remote">
      <div className="mx-auto grid min-h-screen max-w-6xl gap-10 px-5 py-10 lg:grid-cols-[1.1fr_0.9fr] lg:items-center lg:px-8">
        <section className="grid gap-4">
          <Skeleton className="h-3 w-32 rounded-full" />
          <Skeleton className="h-12 w-full max-w-xl" />
          <Skeleton className="h-12 w-4/5 max-w-lg" />
          <Skeleton className="mt-2 h-4 w-full max-w-xl" />
          <Skeleton className="h-4 w-11/12 max-w-lg" />
          <div className="mt-4 grid gap-3">
            <Skeleton className="h-4 w-3/4" />
            <Skeleton className="h-4 w-2/3" />
            <Skeleton className="h-4 w-4/5" />
          </div>
        </section>
        <section className="grid gap-4 rounded-2xl border border-border bg-card p-5">
          <Skeleton className="h-6 w-28" />
          <Skeleton className="h-4 w-full" />
          <Skeleton className="h-4 w-5/6" />
          <Skeleton className="mt-2 h-10 w-full rounded-lg" />
          <Skeleton className="h-10 w-full rounded-lg" />
          <Skeleton className="h-10 w-full rounded-lg" />
          <Skeleton className="h-10 w-full rounded-lg" />
        </section>
      </div>
    </main>
  );
}
