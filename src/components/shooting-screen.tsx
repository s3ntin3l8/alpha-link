"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { Slider } from "@/components/ui/slider";
import { LiveViewStage, StillReview } from "@/components/live-view-stage";
import { LOCK_DELAYS, type LockDelay } from "@/lib/camera/interval";
import { movieFileFormatVisible } from "@/lib/camera/movie-format";
import { type CameraPreset } from "@/lib/camera/presets";
import { TRANSFER_SIZES, type TransferSize } from "@/lib/camera/transfer-size";
import type { CameraStatus, SettingKey } from "@/lib/camera/types";
import { colorTemperatureVisible } from "@/lib/camera/white-balance";
import { zoomControlVisible } from "@/lib/camera/zoom";
import { touchTick } from "@/lib/touch-feedback";

type LayoutMode = "portrait" | "landscape" | "wide";

function useShootingLayout(): LayoutMode {
  const [layout, setLayout] = useState<LayoutMode>("portrait");
  useEffect(() => {
    const update = () => {
      const width = window.innerWidth;
      const height = window.innerHeight;
      if (width >= 700 && height >= 600) setLayout("wide");
      else if (width > height) setLayout("landscape");
      else setLayout("portrait");
    };
    update();
    window.addEventListener("resize", update);
    return () => window.removeEventListener("resize", update);
  }, []);
  return layout;
}

export function ShootingScreen({
  status,
  liveNonce,
  busy,
  error,
  histogramOn,
  gridOn,
  highlightsOn,
  presets,
  transferSize,
  onToggleHistogram,
  onToggleGrid,
  onToggleHighlights,
  onDisconnect,
  onSetting,
  onTouchFocus,
  onZoomStart,
  onZoomStop,
  onFocusHold,
  onCapture,
  onBulb,
  onBurst,
  onRecording,
  onLock,
  onUnlock,
  onSavePreset,
  onApplyPreset,
  onOverwritePreset,
  onDeletePreset,
  onTransferSize,
  kelvinHoldRef,
}: {
  status: CameraStatus;
  liveNonce: number;
  busy: string | null;
  error: string | null;
  histogramOn: boolean;
  gridOn: boolean;
  highlightsOn: boolean;
  presets: CameraPreset[];
  transferSize: TransferSize;
  onToggleHistogram: () => void;
  onToggleGrid: () => void;
  onToggleHighlights: () => void;
  onDisconnect: () => void;
  onSetting: (key: SettingKey, value: string) => void;
  onTouchFocus: (x: number, y: number) => void;
  onZoomStart: (direction: "in" | "out") => void;
  onZoomStop: (direction: "in" | "out") => void;
  onFocusHold: (active: boolean) => void;
  onCapture: () => Promise<void>;
  onBulb: (active: boolean) => void;
  onBurst: (active: boolean) => void;
  onRecording: (recording: boolean) => void;
  onLock: (delay: LockDelay) => void;
  onUnlock: () => void;
  onSavePreset: (name: string) => void;
  onApplyPreset: (preset: CameraPreset) => void;
  onOverwritePreset: (preset: CameraPreset) => void;
  onDeletePreset: (id: string) => void;
  onTransferSize: (size: TransferSize) => void;
  kelvinHoldRef: { current: number | null };
}) {
  const layout = useShootingLayout();
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [reviewId, setReviewId] = useState<string | null>(null);
  const [lockDelay, setLockDelay] = useState<LockDelay>(5);
  const [holdHint, setHoldHint] = useState(false);
  const [presetName, setPresetName] = useState("");
  const [saveOpen, setSaveOpen] = useState(false);
  const [countdown, setCountdown] = useState<number | null>(null);
  const holdTimer = useRef<number | null>(null);
  const holding = useRef(false);
  const lockedFromHold = useRef(false);
  const lockDelayRef = useRef<LockDelay>(5);
  useEffect(() => {
    lockDelayRef.current = lockDelay;
  }, [lockDelay]);

  const latest = status.captures[0];
  const movie = status.shootMode === "movie";
  const canTouchAf = status.availableApis.includes("setTouchAFPosition") || status.mode === "simulator";
  const bulbReady =
    status.shutter.toUpperCase() === "BULB" &&
    (status.availableApis.includes("startBulbShooting") || status.mode === "simulator");
  const burstReady =
    /cont/i.test(status.driveMode) &&
    (status.availableApis.includes("startContShooting") || status.mode === "simulator");
  const showZoom = zoomControlVisible({
    simulator: status.mode === "simulator",
    availableApis: status.availableApis,
    zoomNumberBox: status.zoomNumberBox,
    zoomPosition: status.zoomPosition,
  });
  const showKelvin = colorTemperatureVisible({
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
  });
  const showMovieFormat = movieFileFormatVisible({
    simulator: status.mode === "simulator",
    availableApis: status.availableApis,
    candidates: status.candidates.movieFileFormat,
  });
  const showProgramShift =
    status.exposureMode.toLowerCase().includes("program") && status.programShiftMax > status.programShiftMin;
  const evLabel = `${status.ev > 0 ? "+" : ""}${status.ev}`;
  const locked = status.intervalRunning;
  const waiting = locked && status.intervalWaitSeconds > 0;

  const readout = useMemo(() => {
    const mode = status.exposureMode.slice(0, 1).toUpperCase() || "M";
    return movie
      ? `${mode}  ${status.shutter}  F${status.aperture}  ISO ${status.iso}`
      : `${mode}  ${status.shutter}  F${status.aperture}  ISO ${status.iso}  ${evLabel}`;
  }, [evLabel, movie, status.aperture, status.exposureMode, status.iso, status.shutter]);

  const statusChip = [
    status.model?.replace(" (simulator)", "") ?? "Camera",
    status.batteryPercent !== null ? `${status.batteryPercent}%` : null,
    status.mode === "simulator" ? "Simulator" : status.host,
  ]
    .filter(Boolean)
    .join(" · ");

  function clearHoldTimer() {
    if (holdTimer.current !== null) {
      window.clearTimeout(holdTimer.current);
      holdTimer.current = null;
    }
  }

  function shutterDown() {
    if (movie || locked || busy !== null) return;
    touchTick(12);
    if (bulbReady || burstReady) {
      holding.current = true;
      if (bulbReady) onBulb(true);
      else onBurst(true);
      return;
    }
    holding.current = true;
    lockedFromHold.current = false;
    setHoldHint(true);
    holdTimer.current = window.setTimeout(() => {
      lockedFromHold.current = true;
      touchTick([18, 36, 24]);
      onLock(lockDelayRef.current);
    }, 550);
  }

  function shutterUp() {
    if (movie) return;
    clearHoldTimer();
    const wasHolding = holding.current;
    holding.current = false;
    setHoldHint(false);
    if (bulbReady || burstReady) {
      if (wasHolding) {
        touchTick(16);
        if (bulbReady) onBulb(false);
        else onBurst(false);
      }
      return;
    }
    if (lockedFromHold.current || locked) return;
    if (!wasHolding || busy !== null) return;
    touchTick(18);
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
    void onCapture().finally(() => setCountdown(null));
  }

  const live = (
    <LiveViewStage
      key={liveNonce}
      src={`/api/liveview?session=${liveNonce}`}
      canTouchAf={canTouchAf}
      recording={status.recording}
      recordingSeconds={status.recordingSeconds}
      histogramOn={histogramOn}
      gridOn={gridOn}
      highlightsOn={highlightsOn}
      onToggleHistogram={onToggleHistogram}
      onToggleGrid={onToggleGrid}
      onToggleHighlights={onToggleHighlights}
      onTouchFocus={onTouchFocus}
      lastShotSrc={latest ? `/api/captures/${encodeURIComponent(latest.id)}` : null}
      onReview={() => {
        if (latest) setReviewId(latest.id);
      }}
      showZoom={showZoom}
      zoomLabel={status.zoomPosition !== null && status.zoomPosition >= 0 ? `${status.zoomPosition}%` : null}
      onZoomStart={onZoomStart}
      onZoomStop={onZoomStop}
      readout={readout}
      statusLabel={statusChip}
      readoutAtTop={layout === "landscape"}
    />
  );

  const shootingTiles = movie ? (
    <div className={`grid gap-2 ${layout === "portrait" ? "grid-cols-4" : "grid-cols-2"}`}>
      <ValueTile label="ISO" value={status.iso} options={status.candidates.iso} disabled={busy !== null} onChange={(value) => onSetting("iso", value)} />
      <ValueTile label="Shutter" value={status.shutter} options={status.candidates.shutter} disabled={busy !== null} onChange={(value) => onSetting("shutter", value)} />
      <ValueTile label="Aperture" value={status.aperture} options={status.candidates.aperture} disabled={busy !== null} onChange={(value) => onSetting("aperture", value)} />
      <ValueTile label="EV" value={evLabel} options={evOptions(status)} disabled={busy !== null} onChange={(value) => onSetting("ev", value)} />
      <ValueTile label="Focus" value={status.focusMode} options={status.candidates.focusMode} disabled={busy !== null} onChange={(value) => onSetting("focusMode", value)} />
      {status.candidates.movieQuality.length > 0 ? (
        <ValueTile label="Quality" value={status.movieQuality} options={status.candidates.movieQuality} disabled={busy !== null} onChange={(value) => onSetting("movieQuality", value)} />
      ) : null}
      {showMovieFormat ? (
        <ValueTile label="Format" value={status.movieFileFormat} options={status.candidates.movieFileFormat} disabled={busy !== null} onChange={(value) => onSetting("movieFileFormat", value)} />
      ) : null}
    </div>
      ) : (
        <div className={`grid ${layout === "landscape" ? "gap-1" : "gap-2"} ${layout === "portrait" ? "grid-cols-5" : "grid-cols-1"}`}>
          {layout === "portrait" ? (
        <>
          <ValueTile label="ISO" value={status.iso} options={status.candidates.iso} disabled={busy !== null || locked} onChange={(value) => onSetting("iso", value)} />
          <ValueTile label="Shutter" value={status.shutter} options={status.candidates.shutter} disabled={busy !== null || locked} onChange={(value) => onSetting("shutter", value)} />
          <ValueTile label="Aperture" value={status.aperture} options={status.candidates.aperture} disabled={busy !== null || locked} onChange={(value) => onSetting("aperture", value)} />
          <ValueTile label="EV" value={evLabel} options={evOptions(status)} disabled={busy !== null || locked} onChange={(value) => onSetting("ev", value)} />
          <ValueTile label="Focus" value={status.focusMode} options={status.candidates.focusMode} disabled={busy !== null || locked} onChange={(value) => onSetting("focusMode", value)} />
        </>
      ) : (
        <>
          <RailRow compact={layout === "landscape"} label="ISO" value={status.iso} options={status.candidates.iso} disabled={busy !== null || locked} onChange={(value) => onSetting("iso", value)} />
          <RailRow compact={layout === "landscape"} label="Shutter" value={status.shutter} options={status.candidates.shutter} disabled={busy !== null || locked} onChange={(value) => onSetting("shutter", value)} />
          <RailRow compact={layout === "landscape"} label="Aperture" value={status.aperture} options={status.candidates.aperture} disabled={busy !== null || locked} onChange={(value) => onSetting("aperture", value)} />
          <RailRow compact={layout === "landscape"} label="EV" value={evLabel} options={evOptions(status)} disabled={busy !== null || locked} onChange={(value) => onSetting("ev", value)} />
          <RailRow compact={layout === "landscape"} label="Focus" value={status.focusMode} options={status.candidates.focusMode} disabled={busy !== null || locked} onChange={(value) => onSetting("focusMode", value)} />
        </>
      )}
    </div>
  );

  const delayRow = !movie ? (
    <div className="grid gap-1.5">
      <p className="text-center text-[11px] text-subtle">
        {locked
          ? waiting
            ? `Locked · wait ${status.intervalWaitSeconds}s`
            : `Locked · waited ${lockDelay}s · ${status.intervalTaken} shots · tap Unlock to stop`
          : holdHint
            ? "Lock interval after delay"
            : layout === "portrait"
              ? "Hold shutter to lock interval · delay 3 / 5 / 10s"
              : `Hold to lock · delay ${lockDelay}s`}
      </p>
      {(layout === "wide" || holdHint || locked) && !movie ? (
        <div className="flex justify-center gap-2">
          {LOCK_DELAYS.map((seconds) => (
            <button
              key={seconds}
              type="button"
              disabled={locked}
              onClick={() => setLockDelay(seconds)}
              className={`pressable min-w-12 rounded-full px-3 py-1 text-xs ${
                lockDelay === seconds ? "bg-primary text-primary-foreground" : "border border-border text-foreground"
              }`}
            >
              {seconds}s
            </button>
          ))}
        </div>
      ) : null}
    </div>
  ) : null;

  const modeSwitch = (
    <div className="flex rounded-full border border-border p-0.5">
      <button
        type="button"
        className={`pressable rounded-full ${layout === "landscape" ? "px-2 py-1 text-xs" : "px-3 py-1.5 text-sm"} ${!movie ? "bg-primary text-primary-foreground" : "text-foreground"}`}
        disabled={busy !== null || locked || status.recording}
        onClick={() => {
          if (movie) onSetting("shootMode", "still");
        }}
      >
        Photo
      </button>
      <button
        type="button"
        className={`pressable rounded-full ${layout === "landscape" ? "px-2 py-1 text-xs" : "px-3 py-1.5 text-sm"} ${movie ? "bg-primary text-primary-foreground" : "text-foreground"}`}
        disabled={busy !== null || locked}
        onClick={() => {
          if (!movie) onSetting("shootMode", "movie");
        }}
      >
        Video
      </button>
    </div>
  );

  const shutterButton = (
    <button
      type="button"
      aria-label={locked ? "Unlock" : movie ? (status.recording ? "Stop" : "Record") : "Shoot"}
      className={`pressable shutter-press grid ${layout === "landscape" ? "size-12 border-[3px] text-xs" : "size-[4.5rem] border-[5px] text-sm"} place-items-center rounded-full font-medium disabled:opacity-50 ${
        movie
          ? "border-foreground bg-record text-white"
          : "border-foreground bg-primary text-primary-foreground"
      }`}
      disabled={busy !== null && busy !== "hold" && !locked}
      onClick={() => {
        if (locked) {
          touchTick(18);
          onUnlock();
          return;
        }
        if (movie) {
          touchTick(16);
          onRecording(!status.recording);
        }
      }}
      onPointerDown={movie || locked ? undefined : shutterDown}
      onPointerUp={movie || locked ? undefined : shutterUp}
      onPointerLeave={bulbReady || burstReady ? shutterUp : undefined}
      onPointerCancel={movie || locked ? undefined : shutterUp}
    >
      {locked
        ? "Unlock"
        : countdown !== null
          ? countdown
          : movie
            ? status.recording
              ? "Stop"
              : "Rec"
            : holdHint
              ? "Hold"
              : bulbReady
                ? "Hold"
                : burstReady
                  ? "Burst"
                  : status.selfTimer > 0
                    ? `${status.selfTimer}s`
                    : "Shoot"}
    </button>
  );

  const settingsButton = (
    <button
      type="button"
      aria-label="Settings"
      className={`pressable grid place-items-center rounded-full border border-border ${layout === "landscape" ? "size-9 text-base" : "size-11 text-lg"}`}
      onClick={() => setSettingsOpen(true)}
    >
      ⚙
    </button>
  );

  const shutterRow = layout === "landscape" ? (
    <div className="grid gap-2">
      <div className="flex justify-center">{modeSwitch}</div>
      <div className="flex items-center justify-center gap-3">
        {shutterButton}
        {settingsButton}
      </div>
    </div>
  ) : (
    <div className="flex items-center justify-between gap-3">
      {modeSwitch}
      {shutterButton}
      {settingsButton}
    </div>
  );

  const presetStrip = (
    <div className="flex items-center gap-2 self-start overflow-x-auto pb-1">
      {presets.map((preset) => (
        <button
          key={preset.id}
          type="button"
          className="pressable h-8 shrink-0 rounded-full border border-border px-3 text-xs text-foreground"
          disabled={busy !== null || locked}
          onClick={() => onApplyPreset(preset)}
          onContextMenu={(event) => {
            event.preventDefault();
            onOverwritePreset(preset);
          }}
        >
          {preset.name}
        </button>
      ))}
      <button
        type="button"
        className="pressable h-8 shrink-0 rounded-full border border-border px-3 text-xs text-foreground"
        disabled={busy !== null || locked}
        onClick={() => setSaveOpen((open) => !open)}
      >
        Save
      </button>
    </div>
  );

  const controls = (
    <div className={`flex h-full min-h-0 flex-col ${layout === "landscape" ? "gap-1 p-2" : layout === "portrait" ? "gap-3 px-3 py-3" : "gap-3 p-3"}`}>
      <div className={`grid min-h-0 flex-1 overflow-y-auto pt-2 ${layout === "landscape" ? "gap-1" : "gap-3"}`}>
        {layout === "wide" ? (
          <p className="text-[11px] tracking-[0.16em] text-primary uppercase">{movie ? "Video controls" : "Photo controls"}</p>
        ) : null}
        {presetStrip}
        {saveOpen ? (
          <div className="flex gap-2">
            <Input
              value={presetName}
              onChange={(event) => setPresetName(event.target.value)}
              placeholder="Photo or Video"
              className="h-9 border-border bg-card text-foreground"
            />
            <Button
              className="h-9"
              onClick={() => {
                onSavePreset(presetName);
                setPresetName("");
                setSaveOpen(false);
              }}
            >
              Save
            </Button>
          </div>
        ) : null}
        {shootingTiles}
        {showProgramShift ? (
          <div className="flex items-center justify-between gap-2">
            <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Program shift</span>
            <div className="flex gap-2">
              <Button variant="outline" className="h-8 border-border" disabled={busy !== null || status.programShift <= status.programShiftMin} onClick={() => onSetting("programShift", String(status.programShift - 1))}>
                −
              </Button>
              <span className="font-mono text-sm">{status.programShift}</span>
              <Button variant="outline" className="h-8 border-border" disabled={busy !== null || status.programShift >= status.programShiftMax} onClick={() => onSetting("programShift", String(status.programShift + 1))}>
                +
              </Button>
            </div>
          </div>
        ) : null}
        {delayRow}
      </div>
      <div className="shrink-0">{shutterRow}</div>
      {layout === "landscape" ? null : (
        <button
          type="button"
          className="pressable shrink-0 text-xs text-subtle"
          onPointerDown={() => onFocusHold(true)}
          onPointerUp={() => onFocusHold(false)}
          onPointerLeave={() => onFocusHold(false)}
        >
          Hold to focus
        </button>
      )}
    </div>
  );

  return (
    <main className="flex h-dvh flex-col bg-background text-foreground" data-layout={layout}>
      {status.mode === "simulator" ? (
        <p className="bg-warning px-3 py-1 text-xs text-warning-foreground">
          Simulator is running. The shutter does not fire a real camera.
        </p>
      ) : null}
      {error || status.lastError ? (
        <p className="bg-destructive/15 px-3 py-1 text-xs text-destructive">{error || status.lastError}</p>
      ) : null}
      {layout === "portrait" ? (
        <div className="flex min-h-0 flex-1 flex-col">
          <div className="relative min-h-0 flex-1">{live}</div>
          <div className="shrink-0">{controls}</div>
        </div>
      ) : (
        <div className={`grid min-h-0 flex-1 ${layout === "wide" ? "grid-cols-[minmax(0,1.15fr)_minmax(280px,0.85fr)]" : "grid-cols-[minmax(0,1fr)_200px]"}`}>
          <div className="relative min-h-0 overflow-hidden">{live}</div>
          <div className="min-h-0 border-l border-border">{controls}</div>
        </div>
      )}
      <Sheet open={settingsOpen} onOpenChange={setSettingsOpen}>
        <SheetContent side="bottom" className="max-h-[85dvh] overflow-y-auto border-border bg-card text-foreground">
          <SheetHeader>
            <SheetTitle>Settings</SheetTitle>
            <SheetDescription>Shown only when the camera lists the control.</SheetDescription>
          </SheetHeader>
          <div className="grid gap-4 px-4 pb-6">
            {status.candidates.exposureMode.length > 0 ? (
              <ChipRow label="Exposure mode" value={status.exposureMode} options={status.candidates.exposureMode} disabled={busy !== null} onChange={(value) => onSetting("exposureMode", value)} />
            ) : null}
            {status.candidates.whiteBalance.length > 0 ? (
              <ChipRow label="White balance" value={status.whiteBalance} options={status.candidates.whiteBalance} disabled={busy !== null} onChange={(value) => onSetting("whiteBalance", value)} />
            ) : null}
            {showKelvin ? (
              <div className="grid gap-2">
                <div className="flex items-center justify-between text-[11px] tracking-[0.14em] text-muted-foreground uppercase">
                  <span>Color temperature</span>
                  <span className="font-mono text-foreground normal-case">{status.colorTemperature ?? status.colorTemperatureMin}K</span>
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
                      const previous = kelvinHoldRef.current ?? status.colorTemperature ?? status.colorTemperatureMin;
                      if (previous !== next) touchTick(8);
                      kelvinHoldRef.current = next;
                    }
                  }}
                  onValueCommitted={(value) => {
                    const next = Array.isArray(value) ? value[0] : value;
                    if (typeof next === "number") {
                      kelvinHoldRef.current = next;
                      onSetting("colorTemperature", String(next));
                      kelvinHoldRef.current = null;
                    }
                  }}
                />
              </div>
            ) : null}
            {status.candidates.driveMode.length > 0 ? (
              <ChipRow label="Drive" value={status.driveMode} options={status.candidates.driveMode} disabled={busy !== null} onChange={(value) => onSetting("driveMode", value)} />
            ) : null}
            {status.candidates.selfTimer.length > 0 ? (
              <ChipRow
                label="Self-timer"
                value={String(status.selfTimer)}
                options={status.candidates.selfTimer}
                disabled={busy !== null}
                onChange={(value) => onSetting("selfTimer", value)}
                format={(value) => (value === "0" ? "Off" : `${value}s`)}
              />
            ) : null}
            {status.candidates.flashMode.length > 0 ? (
              <ChipRow label="Flash" value={status.flashMode} options={status.candidates.flashMode} disabled={busy !== null} onChange={(value) => onSetting("flashMode", value)} />
            ) : null}
            {status.candidates.wirelessFlash.length > 0 ? (
              <ChipRow label="Wireless flash" value={status.wirelessFlash} options={status.candidates.wirelessFlash} disabled={busy !== null} onChange={(value) => onSetting("wirelessFlash", value)} />
            ) : null}
            <ChipRow
              label="Picture transfer"
              value={transferSize}
              options={TRANSFER_SIZES.map((item) => item.value)}
              disabled={false}
              onChange={(value) => onTransferSize(value as TransferSize)}
              format={(value) => TRANSFER_SIZES.find((item) => item.value === value)?.label ?? value}
            />
            {presets.length > 0 ? (
              <div className="grid gap-2">
                <p className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Saved presets</p>
                {presets.map((preset) => (
                  <div key={preset.id} className="flex items-center justify-between gap-2 rounded-lg border border-border px-3 py-2">
                    <span className="text-sm">{preset.name}</span>
                    <div className="flex gap-2">
                      <Button className="h-8" disabled={busy !== null} onClick={() => onApplyPreset(preset)}>
                        Apply
                      </Button>
                      <Button variant="outline" className="h-8 border-border" disabled={busy !== null} onClick={() => onOverwritePreset(preset)}>
                        Overwrite
                      </Button>
                      <Button variant="outline" className="h-8 border-border" onClick={() => onDeletePreset(preset.id)}>
                        Delete
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            ) : null}
            <Button variant="outline" className="border-border" onClick={onDisconnect}>
              Disconnect
            </Button>
          </div>
        </SheetContent>
      </Sheet>
      {reviewId ? (
        <StillReview
          key={reviewId}
          src={`/api/captures/${encodeURIComponent(reviewId)}`}
          name={status.captures.find((item) => item.id === reviewId)?.savedName ?? "Saved still"}
          onClose={() => setReviewId(null)}
          onDownload={() => {
            const capture = status.captures.find((item) => item.id === reviewId);
            if (!capture) return;
            const link = document.createElement("a");
            link.href = `/api/captures/${encodeURIComponent(capture.id)}?download=1`;
            link.download = capture.savedName;
            document.body.append(link);
            link.click();
            link.remove();
          }}
        />
      ) : null}
    </main>
  );
}

function evOptions(status: CameraStatus) {
  const step = status.evStep || 1;
  const values: string[] = [];
  for (let value = status.evMin; value <= status.evMax; value += step) values.push(String(value));
  return values;
}

function ValueTile({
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
  if (items.length === 0) return null;
  return (
    <label className="grid gap-1 rounded-xl border border-border bg-card px-2 py-2 text-center">
      <span className="text-[10px] tracking-[0.14em] text-muted-foreground uppercase">{label}</span>
      <Select
        value={value}
        disabled={disabled || items.length === 0}
        onValueChange={(next) => {
          if (typeof next === "string") onChange(next);
        }}
      >
        <SelectTrigger className="h-8 w-full border-0 bg-transparent px-0 font-mono text-sm text-foreground shadow-none">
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

function RailRow({
  label,
  value,
  options,
  disabled,
  compact,
  onChange,
}: {
  label: string;
  value: string;
  options: string[];
  disabled?: boolean;
  compact?: boolean;
  onChange: (value: string) => void;
}) {
  const items = options.includes(value) || !value ? options : [value, ...options];
  if (items.length === 0) return null;
  return (
    <label className={`flex items-center justify-between gap-2 rounded-xl border border-border bg-card ${compact ? "px-2 py-1" : "px-3 py-2"}`}>
      <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">{label}</span>
      <Select
        value={value}
        disabled={disabled || items.length === 0}
        onValueChange={(next) => {
          if (typeof next === "string") onChange(next);
        }}
      >
        <SelectTrigger className={`${compact ? "h-6 w-20 text-xs" : "h-8 w-28 text-sm"} border-0 bg-transparent px-0 font-mono text-foreground shadow-none`}>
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

function ChipRow({
  label,
  value,
  options,
  disabled,
  onChange,
  format,
}: {
  label: string;
  value: string;
  options: string[];
  disabled?: boolean;
  onChange: (value: string) => void;
  format?: (value: string) => string;
}) {
  if (options.length === 0) return null;
  return (
    <div className="grid gap-2">
      <p className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">{label}</p>
      <div className="flex flex-wrap gap-2">
        {options.map((option) => (
          <button
            key={option}
            type="button"
            disabled={disabled}
            onClick={() => onChange(option)}
            className={`pressable rounded-full px-3 py-1 text-sm ${
              option === value ? "bg-primary text-primary-foreground" : "border border-border text-foreground"
            }`}
          >
            {format ? format(option) : option}
          </button>
        ))}
      </div>
    </div>
  );
}

