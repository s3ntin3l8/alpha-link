export type TransferResource = {
  url: string;
  protocolInfo: string;
  size: number | null;
  resolution: string | null;
};

export type TransferContainer = {
  id: string;
  title: string;
};

export type TransferObject = {
  id: string;
  title: string;
  takenAt: string | null;
  contentClass: string;
  kind: "still" | "movie";
  resources: TransferResource[];
};

export type DidlListing = {
  containers: TransferContainer[];
  items: TransferObject[];
};

export type BrowsePage = DidlListing & {
  numberReturned: number;
  totalMatches: number;
};

const ENTITY: Record<string, string> = {
  amp: "&",
  lt: "<",
  gt: ">",
  quot: '"',
  apos: "'",
};

export function decodeXml(text: string): string {
  return text.replace(/&(#x?[0-9a-fA-F]+|[a-zA-Z]+);/g, (match, body: string) => {
    if (body[0] === "#") {
      const hex = body[1] === "x" || body[1] === "X";
      const code = Number.parseInt(hex ? body.slice(2) : body.slice(1), hex ? 16 : 10);
      return Number.isFinite(code) ? String.fromCodePoint(code) : match;
    }
    return ENTITY[body] ?? match;
  });
}

function attr(source: string, name: string): string {
  const match = source.match(new RegExp(`(?:^|\\s)${name}\\s*=\\s*("([^"]*)"|'([^']*)')`, "i"));
  return decodeXml(match?.[2] ?? match?.[3] ?? "");
}

function innerText(xml: string, names: string[]): string {
  for (const name of names) {
    const pattern = new RegExp(
      `<(?:[\\w.-]+:)?${name}\\b[^>]*>([\\s\\S]*?)</(?:[\\w.-]+:)?${name}>`,
      "i",
    );
    const match = xml.match(pattern);
    if (match) return decodeXml(match[1].replace(/<[^>]+>/g, "").trim());
  }
  return "";
}

function blocks(xml: string, name: string): Array<{ attrs: string; body: string }> {
  const found: Array<{ attrs: string; body: string }> = [];
  const open = new RegExp(`<(?:[\\w.-]+:)?${name}\\b([^>]*)>`, "gi");
  let match: RegExpExecArray | null;
  while ((match = open.exec(xml))) {
    const attrs = match[1] ?? "";
    if (attrs.trim().endsWith("/")) {
      found.push({ attrs, body: "" });
      continue;
    }
    const close = new RegExp(`</(?:[\\w.-]+:)?${name}\\s*>`, "i");
    close.lastIndex = match.index + match[0].length;
    const rest = xml.slice(match.index + match[0].length);
    const end = rest.search(close);
    if (end < 0) continue;
    found.push({ attrs, body: rest.slice(0, end) });
    open.lastIndex = match.index + match[0].length + end;
  }
  return found;
}

function soapValue(xml: string, name: string): string {
  const block = blocks(xml, name)[0];
  return block ? decodeXml(block.body.trim()) : "";
}

export function soapFault(xml: string): string | null {
  if (!/<(?:[\w.-]+:)?Fault\b/i.test(xml) && !/<faultstring\b/i.test(xml)) return null;
  return innerText(xml, ["faultstring", "faultString"]) || "The camera rejected the transfer request.";
}

export function parseBrowseResponse(xml: string): BrowsePage {
  const fault = soapFault(xml);
  if (fault) throw new Error(fault);
  const result = soapValue(xml, "Result");
  const listing = parseDidl(result);
  const numberReturned = Number.parseInt(soapValue(xml, "NumberReturned") || "0", 10);
  const totalMatches = Number.parseInt(soapValue(xml, "TotalMatches") || String(numberReturned), 10);
  return {
    ...listing,
    numberReturned: Number.isFinite(numberReturned) ? numberReturned : listing.items.length + listing.containers.length,
    totalMatches: Number.isFinite(totalMatches) ? totalMatches : listing.items.length + listing.containers.length,
  };
}

export function parseDidl(xml: string): DidlListing {
  const containers = blocks(xml, "container").map((block) => ({
    id: attr(block.attrs, "id"),
    title: innerText(block.body, ["title"]) || attr(block.attrs, "id"),
  })).filter((container) => container.id);

  const items = blocks(xml, "item").flatMap((block) => {
    const id = attr(block.attrs, "id");
    const resources = blocks(block.body, "res").flatMap((resource) => {
      const url = decodeXml(resource.body.replace(/<[^>]+>/g, "").trim());
      if (!url.startsWith("http://")) return [];
      const sizeRaw = attr(resource.attrs, "size");
      const size = sizeRaw ? Number.parseInt(sizeRaw, 10) : NaN;
      return [{
        url,
        protocolInfo: attr(resource.attrs, "protocolInfo"),
        size: Number.isFinite(size) ? size : null,
        resolution: attr(resource.attrs, "resolution") || null,
      } satisfies TransferResource];
    });
    if (!id || resources.length === 0) return [];
    const contentClass = innerText(block.body, ["class"]);
    const kind = /video|movie/i.test(contentClass) || resources.some((resource) => /video\//i.test(resource.protocolInfo))
      ? "movie"
      : "still";
    return [{
      id,
      title: innerText(block.body, ["title"]) || id,
      takenAt: innerText(block.body, ["date"]) || null,
      contentClass,
      kind,
      resources,
    } satisfies TransferObject];
  });

  return { containers, items };
}

function profile(resource: TransferResource): string {
  return resource.protocolInfo.toUpperCase();
}

function area(resource: TransferResource): number {
  const match = resource.resolution?.match(/^(\d+)\s*x\s*(\d+)$/i);
  if (!match) return 0;
  return Number(match[1]) * Number(match[2]);
}

function originalScore(resource: TransferResource): number {
  const info = profile(resource);
  let score = 0;
  if (resource.size) score += resource.size;
  score += area(resource);
  if (info.includes("JPEG_TN")) score -= 50_000_000;
  else if (info.includes("JPEG_SM")) score -= 20_000_000;
  else if (info.includes("JPEG_LRG")) score += 2_000_000;
  else score += 4_000_000;
  if (/\/ORG[_-]/i.test(resource.url) || /:image\/jpeg:\*/i.test(resource.protocolInfo)) score += 3_000_000;
  if (/video\//i.test(resource.protocolInfo)) score += resource.size ?? 1_000_000;
  return score;
}

function thumbnailScore(resource: TransferResource): number {
  const info = profile(resource);
  if (info.includes("JPEG_TN")) return 4;
  if (info.includes("JPEG_SM")) return 3;
  if (info.includes("JPEG_LRG")) return 2;
  return 1;
}

export type TransferSize = "original" | "2m" | "vga";

export function isTransferSize(value: string | null): value is TransferSize {
  return value === "original" || value === "2m" || value === "vga";
}

function isThumbnail(resource: TransferResource): boolean {
  const info = profile(resource);
  return info.includes("JPEG_TN") || /\/TN[_-]/i.test(resource.url);
}

function isSmallCopy(resource: TransferResource): boolean {
  const info = profile(resource);
  return info.includes("JPEG_SM") || /\/SM[_-]/i.test(resource.url);
}

function stillCopies(item: TransferObject): TransferResource[] {
  return item.resources.filter((resource) => !/video\//i.test(resource.protocolInfo) && !isThumbnail(resource));
}

export function pickOriginal(item: TransferObject): TransferResource | null {
  if (item.resources.length === 0) return null;
  return [...item.resources].sort((a, b) => originalScore(b) - originalScore(a))[0] ?? null;
}

export function pickTransferSize(item: TransferObject, size: TransferSize): TransferResource | null {
  if (item.kind === "movie") return pickOriginal(item);
  if (size === "original") return pickOriginal(item);

  const copies = stillCopies(item);
  const measured = copies.filter((resource) => area(resource) > 0);
  if (size === "vga") {
    const vga = measured
      .filter((resource) => {
        const pixels = area(resource);
        return pixels >= 200 * 150 && pixels <= Math.round(640 * 480 * 1.35);
      })
      .sort((a, b) => Math.abs(area(a) - 640 * 480) - Math.abs(area(b) - 640 * 480))[0];
    if (vga) return vga;
    if (measured.length > 0) return null;
    return copies.find((resource) => isSmallCopy(resource)) ?? null;
  }

  const twoMeg = measured
    .filter((resource) => {
      const pixels = area(resource);
      return pixels >= 1_200_000 && pixels <= 2_800_000;
    })
    .sort((a, b) => Math.abs(area(a) - 1920 * 1080) - Math.abs(area(b) - 1920 * 1080))[0];
  return twoMeg ?? null;
}

export function pickThumbnail(item: TransferObject): TransferResource | null {
  if (item.resources.length === 0) return null;
  return [...item.resources].sort((a, b) => thumbnailScore(b) - thumbnailScore(a) || originalScore(a) - originalScore(b))[0] ?? null;
}

export function downloadName(item: TransferObject, resource: TransferResource | null): string {
  const title = item.title.trim() || item.id;
  const jpeg = !resource || /image\/jpeg/i.test(resource.protocolInfo) || /\.jpe?g(\?|$)/i.test(resource.url);
  if (jpeg && /\.(arw|raw|sr2|srf)$/i.test(title)) {
    return title.replace(/\.(arw|raw|sr2|srf)$/i, ".JPG");
  }
  return title;
}

export function contentDirectoryControlUrl(descriptionXml: string, fallback: string): string {
  const services = descriptionXml.split(/<service[\s>]/i);
  for (const service of services) {
    if (!/ContentDirectory:1/i.test(service)) continue;
    const match = service.match(/<controlURL>\s*([^<]+)\s*<\/controlURL>/i);
    if (match?.[1]) return match[1].trim();
  }
  return fallback;
}

export function absoluteCameraUrl(control: string, host: string, port: number): string {
  if (/^https?:\/\//i.test(control)) return control;
  const path = control.startsWith("/") ? control : `/${control}`;
  return `http://${host}:${port}${path}`;
}

export function browseEnvelope(objectId: string, startingIndex: number, requestedCount: number): string {
  return (
    `<?xml version="1.0"?>` +
    `<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">` +
    `<s:Body>` +
    `<u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">` +
    `<ObjectID>${escapeXml(objectId)}</ObjectID>` +
    `<BrowseFlag>BrowseDirectChildren</BrowseFlag>` +
    `<Filter>*</Filter>` +
    `<StartingIndex>${startingIndex}</StartingIndex>` +
    `<RequestedCount>${requestedCount}</RequestedCount>` +
    `<SortCriteria></SortCriteria>` +
    `</u:Browse>` +
    `</s:Body>` +
    `</s:Envelope>`
  );
}

export function transferStartEnvelope(): string {
  return (
    `<?xml version="1.0"?>` +
    `<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">` +
    `<s:Body>` +
    `<u:X_TransferStart xmlns:u="urn:schemas-sony-com:service:XPushList:1"></u:X_TransferStart>` +
    `</s:Body>` +
    `</s:Envelope>`
  );
}

export function transferEndEnvelope(): string {
  return (
    `<?xml version="1.0"?>` +
    `<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">` +
    `<s:Body>` +
    `<u:X_TransferEnd xmlns:u="urn:schemas-sony-com:service:XPushList:1">` +
    `<ErrCode>0</ErrCode>` +
    `</u:X_TransferEnd>` +
    `</s:Body>` +
    `</s:Envelope>`
  );
}

function escapeXml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}
