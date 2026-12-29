import { assertCameraUrl, isPrivateCameraHost } from "./network";

export type SonyResult = {
  id?: number;
  result?: unknown;
  error?: [number, string] | unknown;
};

const ERROR_TEXT: Record<number, string> = {
  1: "The camera does not recognize that command.",
  2: "The camera rejected a parameter.",
  3: "The camera is busy or not ready for that command.",
  5: "The camera rejected the request format.",
  40400: "That command is not available right now.",
  40401: "The camera is not ready.",
  40402: "The camera ran out of a required resource.",
  40403: "The exposure is still running.",
};

export class SonyCameraError extends Error {
  code: number | null;
  constructor(message: string, code: number | null = null) {
    super(message);
    this.code = code;
  }
}

function parseSonyJson(text: string): SonyResult {
  try {
    return JSON.parse(text) as SonyResult;
  } catch {
    const repaired = text.replace(/,\s*([}\]])/g, "$1");
    return JSON.parse(repaired) as SonyResult;
  }
}

function errorMessage(error: unknown): { code: number | null; message: string } {
  if (Array.isArray(error) && typeof error[0] === "number") {
    const code = error[0];
    const detail = typeof error[1] === "string" ? error[1] : "";
    return {
      code,
      message: ERROR_TEXT[code] ?? (detail || `Camera error ${code}`),
    };
  }
  return { code: null, message: "The camera returned an error." };
}

export class SonyClient {
  host: string;
  endpoint: string;
  private nextId = 1;

  constructor(host: string, endpoint: string) {
    this.host = host;
    this.endpoint = endpoint.replace(/\/$/, "");
  }

  async call(
    service: "camera" | "system" | "avContent",
    method: string,
    params: unknown[] = [],
    version = "1.0",
    timeoutMs = 8000,
  ): Promise<unknown> {
    const id = this.nextId++;
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const response = await fetch(`${this.endpoint}/${service}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ method, params, id, version }),
        signal: controller.signal,
        cache: "no-store",
      });
      const text = await response.text();
      if (!response.ok) {
        throw new SonyCameraError(`Camera HTTP ${response.status} while calling ${method}.`);
      }
      const payload = parseSonyJson(text);
      if (payload.error) {
        const parsed = errorMessage(payload.error);
        throw new SonyCameraError(parsed.message, parsed.code);
      }
      return payload.result;
    } catch (error) {
      if (error instanceof SonyCameraError) throw error;
      if (error instanceof Error && error.name === "AbortError") {
        throw new SonyCameraError(`The camera did not answer ${method} in time.`);
      }
      throw new SonyCameraError(
        error instanceof Error ? error.message : `Could not reach the camera for ${method}.`,
      );
    } finally {
      clearTimeout(timer);
    }
  }

  async fetchCameraFile(rawUrl: string, timeoutMs = 15000): Promise<Buffer> {
    const url = assertCameraUrl(rawUrl, this.host);
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), timeoutMs);
    try {
      const response = await fetch(url, { signal: controller.signal, cache: "no-store" });
      if (!response.ok) {
        throw new SonyCameraError(`Could not download the image (${response.status}).`);
      }
      return Buffer.from(await response.arrayBuffer());
    } finally {
      clearTimeout(timer);
    }
  }

  async openLiveview(rawUrl: string, signal: AbortSignal): Promise<ReadableStream<Uint8Array>> {
    const url = assertCameraUrl(rawUrl, this.host);
    const response = await fetch(url, { signal, cache: "no-store" });
    if (!response.ok || !response.body) {
      throw new SonyCameraError("The camera live view stream did not start.");
    }
    return response.body;
  }
}

function cameraEndpointFromDdXml(xml: string, host: string): string | null {
  const blocks = xml.split(/<av:X_ScalarWebAPI_Service>/i);
  for (const block of blocks) {
    if (!/ScalarWebAPI_ServiceType>\s*camera\s*</i.test(block)) continue;
    const match = block.match(/X_ScalarWebAPI_ActionList_URL>([^<]+)</i);
    if (!match) continue;
    const url = assertCameraUrl(match[1].trim(), host);
    return url.toString().replace(/\/$/, "");
  }
  const fallback = xml.match(/https?:\/\/[^<\s]+\/sony/i);
  if (fallback) {
    const url = assertCameraUrl(fallback[0], host);
    return url.toString().replace(/\/$/, "");
  }
  return null;
}

async function probeEndpoint(endpoint: string): Promise<boolean> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 2500);
  try {
    const response = await fetch(`${endpoint}/camera`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ method: "getAvailableApiList", params: [], id: 1, version: "1.0" }),
      signal: controller.signal,
      cache: "no-store",
    });
    if (!response.ok) return false;
    const payload = parseSonyJson(await response.text());
    return Array.isArray(payload.result);
  } catch {
    return false;
  } finally {
    clearTimeout(timer);
  }
}

export async function discoverCamera(hostInput: string): Promise<SonyClient> {
  const host = hostInput.trim().toLowerCase() === "localhost" ? "127.0.0.1" : hostInput.trim();
  if (!isPrivateCameraHost(host) && host !== "127.0.0.1") {
    throw new SonyCameraError("Enter the camera's local address, usually 192.168.122.1.");
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 2500);
  try {
    const response = await fetch(`http://${host}:64321/dd.xml`, {
      signal: controller.signal,
      cache: "no-store",
    });
    if (response.ok) {
      const endpoint = cameraEndpointFromDdXml(await response.text(), host);
      if (endpoint && (await probeEndpoint(endpoint))) {
        return new SonyClient(host, endpoint);
      }
    }
  } catch {
    // Fall through to the well-known ports used by Alpha bodies.
  } finally {
    clearTimeout(timer);
  }

  for (const port of [8080, 10000]) {
    const endpoint = `http://${host}:${port}/sony`;
    if (await probeEndpoint(endpoint)) {
      return new SonyClient(host, endpoint);
    }
  }

  throw new SonyCameraError(
    `No camera answered at ${host}. Join the A7R III Wi-Fi network, then try again.`,
  );
}
