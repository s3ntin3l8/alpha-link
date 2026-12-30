export const CAMERA_HOST_KEY = "alpha-remote-camera-host";

export function rememberedCameraHost(raw: string | null | undefined): string | null {
  const host = raw?.trim() ?? "";
  return host ? host : null;
}
