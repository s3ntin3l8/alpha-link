"use client";

import { useMemo, useState } from "react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { CameraStatus } from "@/lib/camera/types";
import { parseTransferSize, TRANSFER_SIZE_KEY, type TransferSize } from "@/lib/camera/transfer-size";

async function saveFile(id: string, name: string, size: TransferSize) {
  const response = await fetch(`/api/transfer/${encodeURIComponent(id)}?size=${size}`, { cache: "no-store" });
  if (!response.ok) {
    const payload = (await response.json().catch(() => null)) as { error?: string } | null;
    throw new Error(payload?.error || `Could not download ${name}.`);
  }
  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = name;
  link.click();
  URL.revokeObjectURL(url);
}

export function TransferConsole({
  status,
  onDisconnect,
  onRefresh,
}: {
  status: CameraStatus;
  onDisconnect: () => void;
  onRefresh: () => Promise<void>;
}) {
  const [selected, setSelected] = useState<string[]>([]);
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState<string[]>([]);
  const [size, setSize] = useState<TransferSize>(() => {
    if (typeof window === "undefined") return "original";
    return parseTransferSize(window.localStorage.getItem(TRANSFER_SIZE_KEY));
  });
  const chosen = useMemo(
    () => status.cardItems.filter((item) => selected.includes(item.id)),
    [selected, status.cardItems],
  );

  function toggle(id: string) {
    setSelected((current) => (current.includes(id) ? current.filter((item) => item !== id) : [...current, id]));
  }

  async function download(ids: string[]) {
    const items = status.cardItems.filter((item) => ids.includes(item.id));
    if (items.length === 0) return;
    setBusy("download");
    setError(null);
    try {
      for (const item of items) {
        await saveFile(item.id, item.savedName, size);
        setSaved((current) => (current.includes(item.id) ? current : [...current, item.id]));
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "The download stopped.");
    } finally {
      setBusy(null);
    }
  }

  return (
    <main className="min-h-screen bg-background text-foreground">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-border px-4 py-3">
        <div>
          <p className="text-[11px] tracking-[0.18em] text-primary uppercase">Picture transfer</p>
          <h1 className="text-lg font-medium">{status.model ?? "Camera"}</h1>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {status.mode === "simulator" ? (
            <Badge className="bg-warning text-warning-foreground">Simulator</Badge>
          ) : (
            <Badge className="bg-live text-live-foreground">{status.host}</Badge>
          )}
          <Badge variant="outline" className="border-border text-foreground">
            {status.cardItems.length} on the card
          </Badge>
          <Button
            variant="outline"
            className="border-border bg-transparent text-foreground hover:bg-muted"
            onClick={onDisconnect}
          >
            Disconnect
          </Button>
        </div>
      </header>

      {status.mode === "simulator" ? (
        <p className="border-b border-warning bg-warning px-4 py-2 text-sm text-warning-foreground">
          Transfer simulator is running. These pictures are generated here and do not come from a camera card.
        </p>
      ) : null}
      {error ? (
        <p className="border-b border-destructive/40 bg-destructive/15 px-4 py-2 text-sm text-destructive">{error}</p>
      ) : null}

      <div className="mx-auto grid max-w-6xl gap-5 px-4 py-5">
        <p className="max-w-3xl text-sm leading-6 text-muted-foreground">
          {status.transferNote ||
            "Pictures come from the camera over Send to Smartphone. RAW files are converted to JPEG by the body."}
        </p>
        <div className="grid gap-2">
          <p className="text-[11px] tracking-[0.14em] text-muted-foreground uppercase">Transfer size</p>
          <div className="flex flex-wrap gap-2">
            {([
              ["original", "Original"],
              ["2m", "2M"],
              ["vga", "VGA"],
            ] as const).map(([value, label]) => (
              <Button
                key={value}
                variant={size === value ? "default" : "outline"}
                className={size === value ? "bg-primary text-primary-foreground hover:bg-primary/90" : "border-border bg-transparent text-foreground hover:bg-muted"}
                onClick={() => {
                  setSize(value);
                  window.localStorage.setItem(TRANSFER_SIZE_KEY, value);
                }}
              >
                {label}
              </Button>
            ))}
          </div>
          <p className="max-w-3xl text-xs leading-5 text-subtle">
            Original keeps the largest JPEG the camera lists. 2M is a listed copy of about 2 megapixels. VGA is a listed copy of about 640×480. Movies ignore this choice. The app saves the camera file and does not resize it.
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Button
            className="bg-primary text-primary-foreground hover:bg-primary/90"
            disabled={busy !== null || chosen.length === 0}
            onClick={() => void download(chosen.map((item) => item.id))}
          >
            {busy === "download" ? "Saving…" : `Save selected (${chosen.length})`}
          </Button>
          <Button
            variant="outline"
            className="border-border bg-transparent text-foreground hover:bg-muted"
            disabled={busy !== null || status.cardItems.length === 0}
            onClick={() => void download(status.cardItems.map((item) => item.id))}
          >
            Save all
          </Button>
          <Button
            variant="outline"
            className="border-border bg-transparent text-foreground hover:bg-muted"
            disabled={busy !== null}
            onClick={() => {
              setBusy("refresh");
              void onRefresh()
                .catch((err: unknown) => setError(err instanceof Error ? err.message : "Could not refresh the card."))
                .finally(() => setBusy(null));
            }}
          >
            Refresh card
          </Button>
        </div>

        {status.cardItems.length === 0 ? (
          <p className="rounded-2xl border border-border bg-card p-5 text-sm leading-6 text-muted-foreground">
            The camera answered, and this listing is empty. If you chose pictures on the body, keep that send
            screen open. If you chose Select on Smartphone, wait until the camera is ready, then refresh.
          </p>
        ) : (
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4">
            {status.cardItems.map((item) => {
              const on = selected.includes(item.id);
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => toggle(item.id)}
                  className={`overflow-hidden rounded-xl border text-left ${
                    on ? "border-primary bg-card" : "border-border bg-card"
                  }`}
                >
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img
                    src={`/api/transfer/${encodeURIComponent(item.id)}?size=thumb`}
                    alt={item.title}
                    className="aspect-[3/2] w-full bg-black object-cover"
                  />
                  <div className="grid gap-1 p-3">
                    <div className="truncate text-sm">{item.savedName}</div>
                    <div className="text-xs text-subtle">
                      {item.kind === "movie" ? "Movie" : "Still"}
                      {saved.includes(item.id) ? " · saved" : ""}
                      {item.title !== item.savedName ? " · RAW as JPEG" : ""}
                    </div>
                  </div>
                </button>
              );
            })}
          </div>
        )}
      </div>
    </main>
  );
}
