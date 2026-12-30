"use client";

import { useEffect, useRef, useState, type MouseEvent } from "react";
import { Button } from "@/components/ui/button";
import {
  gridFractions,
  histogramFromRgba,
  histogramPeak,
  isHighlight,
} from "@/lib/camera/liveview-aids";

function containRect(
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
  gridOn,
  highlightsOn,
  onToggleGrid,
  onToggleHighlights,
  onTouchFocus,
  canReview,
  onReview,
}: {
  src: string;
  canTouchAf: boolean;
  recording: boolean;
  recordingSeconds: number;
  gridOn: boolean;
  highlightsOn: boolean;
  onToggleGrid: () => void;
  onToggleHighlights: () => void;
  onTouchFocus: (x: number, y: number) => void;
  canReview: boolean;
  onReview: () => void;
}) {
  const imageRef = useRef<HTMLImageElement | null>(null);
  const overlayRef = useRef<HTMLCanvasElement | null>(null);
  const histogramRef = useRef<HTMLCanvasElement | null>(null);
  const sampleRef = useRef<HTMLCanvasElement | null>(null);
  const [frameReady, setFrameReady] = useState(false);

  useEffect(() => {
    let timer = 0;
    const paint = () => {
      const image = imageRef.current;
      const overlay = overlayRef.current;
      const histogram = histogramRef.current;
      if (!image || !overlay || !histogram) return;
      if (!image.naturalWidth || !image.naturalHeight) return;

      const box = overlay.getBoundingClientRect();
      const width = Math.max(1, Math.round(box.width));
      const height = Math.max(1, Math.round(box.height));
      if (overlay.width !== width || overlay.height !== height) {
        overlay.width = width;
        overlay.height = height;
      }
      const ctx = overlay.getContext("2d");
      if (!ctx) return;
      ctx.clearRect(0, 0, width, height);

      const frame = containRect(width, height, image.naturalWidth, image.naturalHeight);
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
        if (gridOn) {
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
    const frame = containRect(box.width, box.height, image.naturalWidth || box.width, image.naturalHeight || box.height);
    const x = ((event.clientX - box.left - frame.x) / frame.width) * 100;
    const y = ((event.clientY - box.top - frame.y) / frame.height) * 100;
    if (x < 0 || y < 0 || x > 100 || y > 100) return;
    onTouchFocus(x, y);
  }

  return (
    <div>
      <div className="relative bg-black">
        {/* Live view is a same-origin MJPEG stream from the local camera session. */}
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img
          ref={imageRef}
          src={src}
          alt="Camera live view"
          className="aspect-[16/9] w-full object-contain"
          onClick={handleClick}
        />
        <canvas
          ref={overlayRef}
          aria-hidden="true"
          className="pointer-events-none absolute inset-0 h-full w-full"
        />
        {canTouchAf ? (
          <div className="absolute right-3 bottom-3 rounded-full bg-black/55 px-3 py-1 text-xs text-foreground">
            Tap to focus
          </div>
        ) : null}
        {recording ? (
          <div className="absolute top-3 right-3 rounded-full bg-record px-3 py-1 text-xs tracking-wide">
            REC {recordingSeconds}s
          </div>
        ) : null}
        {!frameReady ? <span className="sr-only">Waiting for the live view histogram</span> : null}
      </div>
      <div className="border-t border-border bg-card px-4 py-3">
        <div className="mb-2 flex items-center justify-between gap-3">
          <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Luminance histogram</span>
          <span className="text-[11px] tracking-[0.14em] text-subtle uppercase">Shadows to highlights</span>
        </div>
        <canvas
          ref={histogramRef}
          width={640}
          height={88}
          aria-label="Live view histogram"
          className="h-[88px] w-full rounded-md border border-border bg-background"
        />
      </div>
      <div className="flex flex-wrap items-center gap-2 border-t border-border px-4 py-3">
        <span className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Live view aids</span>
        <Button
          type="button"
          variant={gridOn ? "default" : "outline"}
          className={gridOn ? "h-9" : "h-9 border-border bg-card text-foreground"}
          aria-pressed={gridOn}
          onClick={onToggleGrid}
        >
          Grid {gridOn ? "on" : "off"}
        </Button>
        <Button
          type="button"
          variant={highlightsOn ? "default" : "outline"}
          className={highlightsOn ? "h-9" : "h-9 border-border bg-card text-foreground"}
          aria-pressed={highlightsOn}
          onClick={onToggleHighlights}
        >
          Highlights {highlightsOn ? "on" : "off"}
        </Button>
        {canReview ? (
          <Button
            type="button"
            variant="outline"
            className="h-9 border-border bg-card text-foreground"
            onClick={onReview}
          >
            Review last still
          </Button>
        ) : null}
        <span className="text-xs text-subtle">
          Histogram, grid, and highlights are drawn from the live-view JPEG.
        </span>
      </div>
    </div>
  );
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
  const chartTop = 6;
  const chartBottom = height - 16;
  const chartHeight = Math.max(1, chartBottom - chartTop);
  const barWidth = width / counts.length;
  counts.forEach((count, index) => {
    if (count <= 0) return;
    const barHeight = Math.max(2, Math.round((count / peak) * chartHeight));
    ctx.fillStyle = "#d7a15a";
    ctx.fillRect(index * barWidth + 0.5, chartBottom - barHeight, Math.max(1.5, barWidth - 1), barHeight);
  });
  ctx.fillStyle = "#f3efe6";
  ctx.fillRect(0, chartBottom, width, 1);
  ctx.font = "11px IBM Plex Sans, sans-serif";
  ctx.fillStyle = "#e4ddd0";
  ctx.fillText("Shadows", 6, height - 4);
  const highlightLabel = "Highlights";
  ctx.fillText(highlightLabel, width - ctx.measureText(highlightLabel).width - 6, height - 4);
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
            <Button
              type="button"
              variant="outline"
              className="border-border bg-card text-foreground"
              onClick={onDownload}
            >
              Download this still
            </Button>
          ) : null}
          <Button type="button" className="bg-primary text-primary-foreground" onClick={onClose}>
            Close review
          </Button>
        </div>
      </div>
      <div className="flex min-h-0 flex-1 items-center justify-center bg-black p-4">
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img src={src} alt="Last saved remote still" className="h-full w-full object-contain" />
      </div>
    </div>
  );
}
