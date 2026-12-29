const PRIVATE_V4 =
  /^(?:127(?:\.\d{1,3}){3}|10(?:\.\d{1,3}){3}|192\.168(?:\.\d{1,3}){2}|172\.(?:1[6-9]|2\d|3[0-1])(?:\.\d{1,3}){2})$/;

export function isPrivateCameraHost(host: string): boolean {
  const trimmed = host.trim().toLowerCase();
  if (trimmed === "localhost") return true;
  if (!PRIVATE_V4.test(trimmed)) return false;
  return trimmed.split(".").every((part) => {
    const n = Number(part);
    return Number.isInteger(n) && n >= 0 && n <= 255;
  });
}

export function assertCameraUrl(raw: string, expectedHost: string): URL {
  let url: URL;
  try {
    url = new URL(raw);
  } catch {
    throw new Error("The camera returned an address that could not be read.");
  }
  if (url.protocol !== "http:") {
    throw new Error("Camera transfers must stay on the camera's local HTTP service.");
  }
  const host = url.hostname.toLowerCase();
  if (host !== expectedHost.toLowerCase() && !(expectedHost === "localhost" && host === "127.0.0.1")) {
    throw new Error("Refusing to fetch a file from an address other than the connected camera.");
  }
  if (!isPrivateCameraHost(host) && host !== "localhost") {
    throw new Error("Camera address is not on a local network.");
  }
  return url;
}

export function sameOriginWrite(request: Request): boolean {
  const site = request.headers.get("sec-fetch-site");
  if (!site) return true;
  return site === "same-origin" || site === "none";
}
