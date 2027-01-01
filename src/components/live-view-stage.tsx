"use client";

import { useEffect, useRef, useState, type MouseEvent, type PointerEvent } from "react";
import { HistogramSkeleton, Skeleton } from "@/components/skeleton";
import {
  gridFractions,
  histogramFromRgba,
  histogramPeak,
  isHighlight,
} from "@/lib/camera/liveview-aids";

function frameRect(
  boxWidth: number,
  boxHeight: number,
  imageWidth: number,
  imageHeight: number,
) {
  if (boxWidth <= 0 || boxHeight <= 0 || imageWidth <= 0 || imageHeight <= 0) {
    return { x: 0, y: 0, width: boxWidth, height: boxHeight };
  }
  const scale = Math.min(boxWidth / imageWidth, boxHeight / imageHeight);
  const width = imageWidth * scale;
  const height = imageHeight * scale;
  return {
    x: (boxWidth - width) / 2,
    y: (boxHeight - height) / 2,
    width,
    height,
  };
}

export function LiveViewStage({
  src,
  canTouchAf,
  recording,
  recordingSeconds,
  histogramOn,
  gridOn,
  highlightsOn,
  onToggleHistogram,
  onToggleGrid,
  onToggleHighlights,
  onTouchFocus,
  lastShotSrc,
  onReview,
  showZoom,
  zoomLabel,
  onZoomStart,
  onZoomStop,
  readout,
  statusLabel,
  readoutAtTop = false,
}: {
  src: string;
  canTouchAf: boolean;
  recording: boolean;
  recordingSeconds: number;
  histogramOn: boolean;
  gridOn: boolean;
  highlightsOn: boolean;
  onToggleHistogram: () => void;
  onToggleGrid: () => void;
  onToggleHighlights: () => void;
  onTouchFocus: (x: number, y: number) => void;
  lastShotSrc: string | null;
  onReview: () => void;
  showZoom: boolean;
  zoomLabel: string | null;
  onZoomStart: (direction: "in" | "out") => void;
  onZoomStop: (direction: "in" | "out") => void;
  readout: string;
  statusLabel: string;
  readoutAtTop?: boolean;
}) {
  const stageRef = useRef<HTMLDivElement | null>(null);
  const imageRef = useRef<HTMLImageElement | null>(null);
  const overlayRef = useRef<HTMLCanvasElement | null>(null);
  const histogramRef = useRef<HTMLCanvasElement | null>(null);
  const sampleRef = useRef<HTMLCanvasElement | null>(null);
  const [frameReady, setFrameReady] = useState(false);
  const [shotFlash, setShotFlash] = useState(false);
  const [picture, setPicture] = useState<{ x: number; y: number; width: number; height: number } | null>(null);
  const seenShot = useRef<string | null>(null);
  const shotPrimed = useRef(false);

  useEffect(() => {
    const stage = stageRef.current;
    const image = imageRef.current;
    if (!stage || !image) return;
    const measure = () => {
      const box = stage.getBoundingClientRect();
      const imageBox = image.getBoundingClientRect();
      if (imageBox.width < 1 || imageBox.height < 1) return;
      const next = {
        x: imageBox.left - box.left,
        y: imageBox.top - box.top,
        width: imageBox.width,
        height: imageBox.height,
      };
      setPicture((current) =>
        current &&
        current.x === next.x &&
        current.y === next.y &&
        current.width === next.width &&
        current.height === next.height
          ? current
          : next,
      );
    };
    const observer = new ResizeObserver(measure);
    observer.observe(stage);
    observer.observe(image);
    image.addEventListener("load", measure);
    return () => {
      observer.disconnect();
      image.removeEventListener("load", measure);
    };
  }, [src, readoutAtTop]);

  useEffect(() => {
    if (!shotPrimed.current) {
      shotPrimed.current = true;
      seenShot.current = lastShotSrc;
      return;
    }
    if (lastShotSrc === seenShot.current) return;
    seenShot.current = lastShotSrc;
    if (!lastShotSrc) return;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const start = window.setTimeout(() => setShotFlash(true), 0);
    const stop = window.setTimeout(() => setShotFlash(false), 240);
    return () => {
      window.clearTimeout(start);
      window.clearTimeout(stop);
      setShotFlash(false);
    };
  }, [lastShotSrc]);

  useEffect(() => {
    let timer = 0;
    const paint = () => {
      const image = imageRef.current;
      const overlay = overlayRef.current;
      const histogram = histogramRef.current;
      if (!image || !overlay || !histogram) return;
      if (!image.naturalWidth || !image.naturalHeight) return;

      const box = overlay.getBoundingClientRect();
      const imageBox = image.getBoundingClientRect();
      const width = Math.max(1, Math.round(box.width));
      const height = Math.max(1, Math.round(box.height));
      if (overlay.width !== width || overlay.height !== height) {
        overlay.width = width;
        overlay.height = height;
      }
      const ctx = overlay.getContext("2d");
      if (!ctx) return;
      ctx.clearRect(0, 0, width, height);

      const frame = {
        x: imageBox.left - box.left,
        y: imageBox.top - box.top,
        width: imageBox.width,
        height: imageBox.height,
      };
      const sample = sampleRef.current ?? document.createElement("canvas");
      sampleRef.current = sample;
      const sampleWidth = Math.min(image.naturalWidth, 320);
      const sampleHeight = Math.max(1, Math.round((image.naturalHeight / image.naturalWidth) * sampleWidth));
      sample.width = sampleWidth;
      sample.height = sampleHeight;
      const sampleCtx = sample.getContext("2d", { willReadFrequently: true });
      if (!sampleCtx) return;
      try {
        sampleCtx.drawImage(image, 0, 0, sampleWidth, sampleHeight);
      } catch {
        return;
      }
      const pixels = sampleCtx.getImageData(0, 0, sampleWidth, sampleHeight).data;
      const counts = histogramFromRgba(pixels, sampleWidth, sampleHeight, { stride: 1 });
      drawHistogram(histogram, counts);

      if (gridOn) {
        strokeGrid(ctx, frame);
      }

      if (highlightsOn) {
        const overlayData = ctx.createImageData(width, height);
        const scaleX = sampleWidth / frame.width;
        const scaleY = sampleHeight / frame.height;
        for (let y = 0; y < height; y++) {
          if (y < frame.y || y >= frame.y + frame.height) continue;
          for (let x = 0; x < width; x++) {
            if (x < frame.x || x >= frame.x + frame.width) continue;
            const sx = Math.min(sampleWidth - 1, Math.floor((x - frame.x) * scaleX));
            const sy = Math.min(sampleHeight - 1, Math.floor((y - frame.y) * scaleY));
            const i = (sy * sampleWidth + sx) * 4;
            if (!isHighlight(pixels[i] ?? 0, pixels[i + 1] ?? 0, pixels[i + 2] ?? 0)) continue;
            const o = (y * width + x) * 4;
            overlayData.data[o] = 196;
            overlayData.data[o + 1] = 71;
            overlayData.data[o + 2] = 58;
            overlayData.data[o + 3] = 210;
          }
        }
        ctx.putImageData(overlayData, 0, 0);
        if (gridOn) strokeGrid(ctx, frame);
      }
      setFrameReady(true);
    };

    const tick = () => {
      paint();
      timer = window.setTimeout(tick, 180);
    };
    tick();
    return () => window.clearTimeout(timer);
  }, [gridOn, highlightsOn, src]);

  function handleClick(event: MouseEvent<HTMLImageElement>) {
    if (!canTouchAf) return;
    const box = event.currentTarget.getBoundingClientRect();
    const image = event.currentTarget;
    const frame = frameRect(box.width, box.height, image.naturalWidth || box.width, image.naturalHeight || box.height);
    const x = ((event.clientX - box.left - frame.x) / frame.width) * 100;
    const y = ((event.clientY - box.top - frame.y) / frame.height) * 100;
    if (x < 0 || y < 0 || x > 100 || y > 100) return;
    onTouchFocus(x, y);
  }

  function zoomHandlers(direction: "in" | "out") {
    return {
      onPointerDown: (event: PointerEvent<HTMLButtonElement>) => {
        event.preventDefault();
        onZoomStart(direction);
      },
      onPointerUp: () => onZoomStop(direction),
      onPointerLeave: () => onZoomStop(direction),
      onPointerCancel: () => onZoomStop(direction),
    };
  }

  return (
    <div ref={stageRef} className="relative h-full min-h-0 w-full overflow-hidden bg-background">
      <div className={`absolute flex items-center justify-center ${readoutAtTop ? "inset-3" : "inset-0"}`}>
        {/* Live view is a same-origin MJPEG stream from the local camera session. */}
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img
          ref={imageRef}
          src={src}
          alt="Camera live view"
          className={`max-h-full max-w-full object-contain ${frameReady ? "" : "opacity-0"}`}
          onClick={handleClick}
        />
      </div>
      {!frameReady ? (
        <div className="absolute inset-0" aria-busy="true">
          <Skeleton className="h-full w-full rounded-none" />
          <span className="sr-only">Waiting for live view</span>
        </div>
      ) : null}
      {shotFlash && picture ? (
        <div
          className="shot-flash pointer-events-none absolute"
          style={{ left: picture.x, top: picture.y, width: picture.width, height: picture.height }}
          aria-hidden="true"
        />
      ) : null}
      <canvas
        ref={overlayRef}
        aria-hidden="true"
        className="pointer-events-none absolute inset-0 h-full w-full"
      />
      <div className="pointer-events-none absolute inset-x-0 top-0 flex items-start justify-between gap-2 p-3">
        <div className="rounded-full bg-black/55 px-3 py-1 text-xs text-foreground">{statusLabel}</div>
        <div className="pointer-events-auto flex gap-1.5">
          <AidToggle label="Hist" pressed={histogramOn} onClick={onToggleHistogram} />
          <AidToggle label="Grid" pressed={gridOn} onClick={onToggleGrid} />
          <AidToggle label="High" pressed={highlightsOn} onClick={onToggleHighlights} />
        </div>
      </div>
      <div
        className={`pointer-events-none absolute top-12 left-3 h-14 w-40 overflow-hidden rounded-md border border-white/15 bg-black/70 ${histogramOn ? "" : "hidden"}`}
      >
        <canvas
          ref={histogramRef}
          width={160}
          height={56}
          aria-label="Live view histogram"
          className={`h-full w-full ${frameReady ? "" : "opacity-0"}`}
        />
        {!frameReady ? <HistogramSkeleton className="absolute inset-0" /> : null}
      </div>
      {recording ? (
        <div className="absolute top-12 right-3 rounded-full bg-record px-3 py-1 text-xs tracking-wide">
          REC {formatRecording(recordingSeconds)}
        </div>
      ) : null}
      {showZoom ? (
        <div className="absolute top-1/2 right-3 flex -translate-y-1/2 flex-col items-center gap-1.5">
          <button
            type="button"
            aria-label="Zoom in"
            className="pressable grid size-9 place-items-center rounded-full bg-black/60 text-lg text-foreground"
            {...zoomHandlers("in")}
          >
            +
          </button>
          {zoomLabel ? (
            <span className="rounded-full bg-black/60 px-2 py-0.5 font-mono text-[11px] text-foreground">{zoomLabel}</span>
          ) : (
            <>
              <Skeleton className="h-4 w-10 rounded-full" />
              <span className="sr-only">Loading zoom</span>
            </>
          )}
          <button
            type="button"
            aria-label="Zoom out"
            className="pressable grid size-9 place-items-center rounded-full bg-black/60 text-lg text-foreground"
            {...zoomHandlers("out")}
          >
            −
          </button>
        </div>
      ) : null}
      {lastShotSrc ? <LastShotThumb key={lastShotSrc} src={lastShotSrc} onReview={onReview} /> : null}
      <div className={`pointer-events-none absolute inset-x-16 flex justify-center ${readoutAtTop ? "top-12" : "bottom-3"}`}>
        <div className="rounded-full bg-black/60 px-3 py-1 font-mono text-xs text-foreground">{readout}</div>
      </div>
      {!frameReady && histogramOn ? <span className="sr-only">Waiting for the live view histogram</span> : null}
    </div>
  );
}

function markLoaded(image: HTMLImageElement | null, onReady: () => void) {
  if (image?.complete && image.naturalWidth > 0) onReady();
}

function LastShotThumb({ src, onReview }: { src: string; onReview: () => void }) {
  const [ready, setReady] = useState(false);
  const [failed, setFailed] = useState(false);
  return (
    <button
      type="button"
      aria-label="Review last still"
      className="pressable absolute bottom-3 left-3 h-14 w-14 overflow-hidden rounded-md border border-white/70"
      onClick={onReview}
    >
      {/* eslint-disable-next-line @next/next/no-img-element */}
      <img
        ref={(node) => markLoaded(node, () => setReady(true))}
        src={src}
        alt="Last shot"
        className={`h-14 w-14 object-cover ${ready ? "" : "opacity-0"}`}
        onLoad={() => setReady(true)}
        onError={() => setFailed(true)}
      />
      {!ready && !failed ? <Skeleton className="absolute inset-0 rounded-none" /> : null}
      {failed ? <span className="grid h-full place-items-center px-1 text-center text-[10px] text-foreground">Still</span> : null}
    </button>
  );
}

function AidToggle({
  label,
  pressed,
  onClick,
}: {
  label: string;
  pressed: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      aria-pressed={pressed}
      onClick={onClick}
      className={`pressable rounded-full px-2.5 py-1 text-[11px] tracking-[0.12em] uppercase ${
        pressed ? "bg-primary text-primary-foreground" : "bg-black/55 text-foreground"
      }`}
    >
      {label}
    </button>
  );
}

function strokeGrid(
  ctx: CanvasRenderingContext2D,
  frame: { x: number; y: number; width: number; height: number },
) {
  ctx.strokeStyle = "rgba(243, 239, 230, 0.55)";
  ctx.lineWidth = 1;
  for (const fraction of gridFractions()) {
    const x = frame.x + frame.width * fraction;
    const y = frame.y + frame.height * fraction;
    ctx.beginPath();
    ctx.moveTo(x, frame.y);
    ctx.lineTo(x, frame.y + frame.height);
    ctx.stroke();
    ctx.beginPath();
    ctx.moveTo(frame.x, y);
    ctx.lineTo(frame.x + frame.width, y);
    ctx.stroke();
  }
}

function drawHistogram(canvas: HTMLCanvasElement, counts: number[]) {
  const ctx = canvas.getContext("2d");
  if (!ctx) return;
  const cssWidth = Math.max(1, Math.round(canvas.clientWidth || canvas.width));
  const cssHeight = Math.max(1, Math.round(canvas.clientHeight || canvas.height));
  if (canvas.width !== cssWidth || canvas.height !== cssHeight) {
    canvas.width = cssWidth;
    canvas.height = cssHeight;
  }
  const width = canvas.width;
  const height = canvas.height;
  ctx.fillStyle = "#10110f";
  ctx.fillRect(0, 0, width, height);
  const peak = histogramPeak(counts);
  const chartTop = 4;
  const chartBottom = height - 4;
  const chartHeight = Math.max(1, chartBottom - chartTop);
  const barWidth = width / counts.length;
  counts.forEach((count, index) => {
    if (count <= 0) return;
    const barHeight = Math.max(2, Math.round((count / peak) * chartHeight));
    ctx.fillStyle = "#d7a15a";
    ctx.fillRect(index * barWidth + 0.5, chartBottom - barHeight, Math.max(1.5, barWidth - 1), barHeight);
  });
}

function formatRecording(seconds: number) {
  const mins = Math.floor(seconds / 60);
  const rest = seconds % 60;
  return `${String(mins).padStart(2, "0")}:${String(rest).padStart(2, "0")}`;
}

export function StillReview({
  src,
  name,
  onClose,
  onDownload,
}: {
  src: string;
  name: string;
  onClose: () => void;
  onDownload?: () => void;
}) {
  const [ready, setReady] = useState(false);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onClose]);

  return (
    <div
      className="fixed inset-0 z-50 flex flex-col bg-black"
      role="dialog"
      aria-modal="true"
      aria-label="Last saved still"
    >
      <div className="flex items-center justify-between gap-3 border-b border-border bg-background px-4 py-3">
        <div>
          <p className="text-[11px] tracking-[0.14em] text-primary uppercase">Saved still</p>
          <p className="text-sm text-foreground">{name}</p>
        </div>
        <div className="flex gap-2">
          {onDownload ? (
            <button
              type="button"
              className="pressable rounded-lg border border-border bg-card px-3 py-1.5 text-sm text-foreground"
              onClick={onDownload}
            >
              Download this still
            </button>
          ) : null}
          <button
            type="button"
            className="pressable rounded-lg bg-primary px-3 py-1.5 text-sm text-primary-foreground"
            onClick={onClose}
          >
            Close review
          </button>
        </div>
      </div>
      <div className="relative flex min-h-0 flex-1 items-center justify-center bg-black p-4" aria-busy={!ready && !failed}>
        {!ready && !failed ? (
          <>
            <Skeleton className="h-full w-full max-w-5xl rounded-xl" />
            <span className="sr-only">Loading the saved still</span>
          </>
        ) : null}
        {failed ? <p className="text-sm text-foreground">The saved still could not be opened.</p> : null}
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img
          ref={(node) => markLoaded(node, () => setReady(true))}
          src={src}
          alt="Last saved remote still"
          className={`h-full w-full object-contain ${ready ? "" : "absolute opacity-0"}`}
          onLoad={() => setReady(true)}
          onError={() => setFailed(true)}
        />
      </div>
    </div>
  );
}
