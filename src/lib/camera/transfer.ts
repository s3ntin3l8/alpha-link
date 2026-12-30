import {
  absoluteCameraUrl,
  browseEnvelope,
  contentDirectoryControlUrl,
  downloadName,
  parseBrowseResponse,
  pickOriginal,
  pickThumbnail,
  pickTransferSize,
  type TransferSize,
  transferEndEnvelope,
  transferStartEnvelope,
  type TransferObject,
} from "./didl";
import { assertCameraUrl, isPrivateCameraHost } from "./network";

export const TRANSFER_PORT = 64321;
export const TRANSFER_NOTE =
  "The A7R III does not list card images on the remote shooting API. Put the camera in Send to Smartphone, then connect again. RAW files arrive as JPEG. This transfer service has no command that sets Original, 2M, or VGA. The size choice downloads the matching JPEG the camera lists, and the app does not resize it.";

const DESCRIPTION_PATHS = ["/DmsDescPush.xml", "/DmsDesc.xml", "/dms/ddd.xml", "/DDD.xml"];
const ROOTS = ["PushRoot", "PhotoRoot", "0"];
const PAGE_SIZE = 64;
const MAX_DEPTH = 6;
const MAX_ITEMS = 2000;

export type CardItem = {
  id: string;
  title: string;
  takenAt: string | null;
  kind: "still" | "movie";
  savedName: string;
  thumbnailUrl: string | null;
  originalUrl: string;
  twoMegUrl: string | null;
  vgaUrl: string | null;
};

export function transferUrl(item: CardItem, size: TransferSize): string | null {
  if (size === "2m") return item.twoMegUrl;
  if (size === "vga") return item.vgaUrl;
  return item.originalUrl;
}

export type TransferSession = {
  host: string;
  port: number;
  contentUrl: string;
  pushUrl: string | null;
  root: string;
  items: CardItem[];
  started: boolean;
  saved: number;
};

function normalizeHost(hostInput: string): string {
  const host = hostInput.trim().toLowerCase() === "localhost" ? "127.0.0.1" : hostInput.trim();
  if (!isPrivateCameraHost(host) && host !== "127.0.0.1") {
    throw new Error("Enter the camera's local address, usually 192.168.122.1.");
  }
  return host;
}

async function fetchText(url: string, timeoutMs: number): Promise<string | null> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, { signal: controller.signal, cache: "no-store" });
    if (!response.ok) return null;
    return await response.text();
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function soap(
  url: string,
  action: string,
  body: string,
  timeoutMs: number,
): Promise<string> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      method: "POST",
      headers: {
        "Content-Type": 'text/xml; charset="utf-8"',
        SOAPACTION: `"${action}"`,
      },
      body,
      signal: controller.signal,
      cache: "no-store",
    });
    const text = await response.text();
    if (!response.ok) {
      throw new Error(`The camera transfer service returned HTTP ${response.status}.`);
    }
    return text;
  } catch (error) {
    if (error instanceof Error && error.name === "AbortError") {
      throw new Error("The camera did not answer the transfer request in time.");
    }
    throw error instanceof Error ? error : new Error("Could not reach the camera transfer service.");
  } finally {
    clearTimeout(timer);
  }
}

function toCardItem(item: TransferObject): CardItem | null {
  const original = pickOriginal(item);
  if (!original) return null;
  const thumbnail = pickThumbnail(item);
  const twoMeg = item.kind === "movie" ? original : pickTransferSize(item, "2m");
  const vga = item.kind === "movie" ? original : pickTransferSize(item, "vga");
  return {
    id: item.id,
    title: item.title,
    takenAt: item.takenAt,
    kind: item.kind,
    savedName: downloadName(item, original),
    thumbnailUrl: thumbnail?.url ?? original.url,
    originalUrl: original.url,
    twoMegUrl: twoMeg?.url ?? null,
    vgaUrl: vga?.url ?? null,
  };
}

async function browsePage(
  contentUrl: string,
  objectId: string,
  startingIndex: number,
): Promise<ReturnType<typeof parseBrowseResponse>> {
  const xml = await soap(
    contentUrl,
    "urn:schemas-upnp-org:service:ContentDirectory:1#Browse",
    browseEnvelope(objectId, startingIndex, PAGE_SIZE),
    12000,
  );
  return parseBrowseResponse(xml);
}

async function browseObject(contentUrl: string, objectId: string): Promise<TransferObject[]> {
  const items: TransferObject[] = [];
  let start = 0;
  while (start < MAX_ITEMS) {
    const page = await browsePage(contentUrl, objectId, start);
    items.push(...page.items);
    const returned = page.numberReturned || page.items.length + page.containers.length;
    if (returned <= 0) break;
    start += returned;
    if (start >= page.totalMatches) break;
  }
  return items;
}

async function walk(
  contentUrl: string,
  objectId: string,
  visited: Set<string>,
  depth: number,
  into: TransferObject[],
): Promise<void> {
  if (depth > MAX_DEPTH || visited.has(objectId) || into.length >= MAX_ITEMS) return;
  visited.add(objectId);
  let start = 0;
  while (start < MAX_ITEMS && into.length < MAX_ITEMS) {
    const page = await browsePage(contentUrl, objectId, start);
    into.push(...page.items);
    for (const container of page.containers) {
      await walk(contentUrl, container.id, visited, depth + 1, into);
    }
    const returned = page.numberReturned || page.items.length + page.containers.length;
    if (returned <= 0) break;
    start += returned;
    if (start >= page.totalMatches) break;
  }
}

async function discoverEndpoints(host: string, port: number): Promise<{ contentUrl: string; pushUrl: string | null }> {
  const fallbackContent = `http://${host}:${port}/upnp/control/ContentDirectory`;
  const fallbackPush = `http://${host}:${port}/upnp/control/XPushList`;
  for (const path of DESCRIPTION_PATHS) {
    const xml = await fetchText(`http://${host}:${port}${path}`, 2500);
    if (!xml) continue;
    const control = contentDirectoryControlUrl(xml, "/upnp/control/ContentDirectory");
    const contentUrl = absoluteCameraUrl(control, host, port);
    assertCameraUrl(contentUrl, host);
    const pushMatch = xml.match(/XPushList:1[\s\S]*?<controlURL>\s*([^<]+)\s*<\/controlURL>/i);
    const pushUrl = pushMatch?.[1] ? absoluteCameraUrl(pushMatch[1].trim(), host, port) : fallbackPush;
    try {
      assertCameraUrl(pushUrl, host);
      return { contentUrl, pushUrl };
    } catch {
      return { contentUrl, pushUrl: fallbackPush };
    }
  }
  return { contentUrl: fallbackContent, pushUrl: fallbackPush };
}

async function startPush(pushUrl: string | null): Promise<boolean> {
  if (!pushUrl) return false;
  try {
    await soap(pushUrl, "urn:schemas-sony-com:service:XPushList:1#X_TransferStart", transferStartEnvelope(), 5000);
    return true;
  } catch {
    return false;
  }
}

export async function endPush(session: TransferSession): Promise<void> {
  if (!session.pushUrl || !session.started) return;
  try {
    await soap(session.pushUrl, "urn:schemas-sony-com:service:XPushList:1#X_TransferEnd", transferEndEnvelope(), 5000);
  } catch {
    // The camera may already have left transfer mode.
  }
  session.started = false;
}

export async function openTransfer(hostInput: string, port = TRANSFER_PORT): Promise<TransferSession> {
  const host = normalizeHost(hostInput);
  const { contentUrl, pushUrl } = await discoverEndpoints(host, port);
  assertCameraUrl(contentUrl, host);
  const started = await startPush(pushUrl);

  const errors: string[] = [];
  for (const root of ROOTS) {
    try {
      const collected: TransferObject[] = [];
      await walk(contentUrl, root, new Set(), 0, collected);
      const items = collected.map(toCardItem).filter((item): item is CardItem => item !== null);
      if (items.length === 0 && root !== "0") {
        const direct = (await browseObject(contentUrl, root)).map(toCardItem).filter((item): item is CardItem => item !== null);
        if (direct.length === 0) continue;
        return { host, port, contentUrl, pushUrl, root, items: direct, started, saved: 0 };
      }
      if (items.length === 0) continue;
      return { host, port, contentUrl, pushUrl, root, items, started, saved: 0 };
    } catch (error) {
      errors.push(error instanceof Error ? error.message : `Could not browse ${root}.`);
    }
  }

  // An empty card is still a successful transfer session if the service answered.
  try {
    await browsePage(contentUrl, "PhotoRoot", 0);
    return { host, port, contentUrl, pushUrl, root: "PhotoRoot", items: [], started, saved: 0 };
  } catch (error) {
    errors.push(error instanceof Error ? error.message : "PhotoRoot browse failed.");
  }

  throw new Error(
    errors[0] ||
      `No picture transfer service answered at ${host}. On the A7R III, open MENU, Network, Send to Smartphone, then join that Wi-Fi.`,
  );
}

export async function refreshTransfer(session: TransferSession): Promise<CardItem[]> {
  const collected: TransferObject[] = [];
  await walk(session.contentUrl, session.root, new Set(), 0, collected);
  session.items = collected.map(toCardItem).filter((item): item is CardItem => item !== null);
  return session.items;
}

export async function fetchTransferFile(
  session: TransferSession,
  rawUrl: string,
  timeoutMs = 60000,
): Promise<{ bytes: Buffer; contentType: string }> {
  const url = assertCameraUrl(rawUrl, session.host);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, { signal: controller.signal, cache: "no-store", redirect: "manual" });
    if (response.status >= 300 && response.status < 400) {
      throw new Error("The camera tried to redirect the picture download.");
    }
    if (!response.ok) {
      throw new Error(`Could not download the picture (${response.status}).`);
    }
    return {
      bytes: Buffer.from(await response.arrayBuffer()),
      contentType: response.headers.get("content-type") || "application/octet-stream",
    };
  } catch (error) {
    if (error instanceof Error && error.name === "AbortError") {
      throw new Error("The picture download timed out.");
    }
    throw error;
  } finally {
    clearTimeout(timer);
  }
}

export function publicCardItems(items: CardItem[]) {
  return items.map(({ id, title, takenAt, kind, savedName }) => ({ id, title, takenAt, kind, savedName }));
}
