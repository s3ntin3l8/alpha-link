export type ZoomDirection = "in" | "out";
export type ZoomMovement = "start" | "stop" | "1shot";

export function zoomControlVisible(options: {
  simulator?: boolean;
  availableApis: string[];
  zoomNumberBox: number | null;
  zoomPosition: number | null;
}): boolean {
  if (options.simulator) return true;
  if (!options.availableApis.includes("actZoom")) return false;
  if (options.zoomNumberBox === null || options.zoomPosition === null) return false;
  return options.zoomNumberBox >= 1 && options.zoomPosition >= 0;
}

export function parseZoomDirection(value: unknown): ZoomDirection | null {
  return value === "in" || value === "out" ? value : null;
}

export function parseZoomMovement(value: unknown): ZoomMovement | null {
  return value === "start" || value === "stop" || value === "1shot" ? value : null;
}
