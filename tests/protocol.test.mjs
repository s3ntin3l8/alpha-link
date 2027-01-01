import assert from "node:assert/strict";
import { createServer } from "node:http";
import test from "node:test";
import { encodeLiveviewPacket, takeLiveviewPackets } from "../src/lib/camera/liveview.ts";
import { isPrivateCameraHost, sameOriginWrite } from "../src/lib/camera/network.ts";
import {
  downloadName,
  parseBrowseResponse,
  pickOriginal,
  pickThumbnail,
  pickTransferSize,
} from "../src/lib/camera/didl.ts";
import { fetchTransferFile, openTransfer } from "../src/lib/camera/transfer.ts";
import { canSetPostviewImageSize, preferredPostviewSize, remoteStillFileName } from "../src/lib/camera/stills.ts";
import { zoomControlVisible } from "../src/lib/camera/zoom.ts";
import { movieFileFormatVisible, movieFileFormatsFromResult } from "../src/lib/camera/movie-format.ts";
import { rememberedCameraHost } from "../src/lib/camera/remember.ts";
import { touchTick } from "../src/lib/touch-feedback.ts";
import {
  colorTemperatureVisible,
  parseColorTemperatureRange,
  whiteBalanceFromAvailable,
} from "../src/lib/camera/white-balance.ts";
import { intervalVisible, parseIntervalRequest, parseLockDelay } from "../src/lib/camera/interval.ts";
import {
  applyPresetSettings,
  capturePresetSettings,
  parseStoredPresets,
  serializePresets,
  upsertPreset,
} from "../src/lib/camera/presets.ts";
import { createSimulator } from "../src/lib/camera/simulator.ts";
import { emptyStatus } from "../src/lib/camera/types.ts";
import {
  gridFractions,
  highlightCount,
  histogramFromRgba,
  histogramPeak,
  isHighlight,
} from "../src/lib/camera/liveview-aids.ts";

const jpeg = Buffer.from([0xff, 0xd8, 0xff, 0xd9, 0x00, 0x01, 0x02]);

const browseXml = `<?xml version="1.0"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
  <s:Body>
    <u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
      <Result>&lt;DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"&gt;&lt;container id="PhotoRoot/2024" parentID="PhotoRoot"&gt;&lt;dc:title&gt;2024-06-12&lt;/dc:title&gt;&lt;/container&gt;&lt;item id="still-1" parentID="PhotoRoot"&gt;&lt;dc:title&gt;DSC00043.ARW&lt;/dc:title&gt;&lt;dc:date&gt;2024-06-12T09:02:00&lt;/dc:date&gt;&lt;upnp:class&gt;object.item.imageItem.photo&lt;/upnp:class&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_TN"&gt;http://127.0.0.1:9/TN_DSC00043.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_LRG" size="180000"&gt;http://127.0.0.1:9/LRG_DSC00043.JPG&lt;/res&gt;&lt;/item&gt;&lt;item id="movie-1" parentID="PhotoRoot"&gt;&lt;dc:title&gt;C0006.MP4&lt;/dc:title&gt;&lt;upnp:class&gt;object.item.videoItem&lt;/upnp:class&gt;&lt;res protocolInfo="http-get:*:video/mp4:*" size="9000000"&gt;http://127.0.0.1:9/C0006.MP4&lt;/res&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;</Result>
      <NumberReturned>3</NumberReturned>
      <TotalMatches>3</TotalMatches>
    </u:BrowseResponse>
  </s:Body>
</s:Envelope>`;

test("liveview parser extracts a JPEG and keeps a partial packet", () => {
  const packet = encodeLiveviewPacket(jpeg, 7);
  const partial = packet.subarray(0, 40);
  const first = takeLiveviewPackets(partial);
  assert.equal(first.packets.length, 0);
  assert.equal(first.rest.length, 40);

  const second = takeLiveviewPackets(Buffer.concat([first.rest, packet.subarray(40), packet]));
  assert.equal(second.packets.length, 2);
  assert.equal(second.packets[0].sequence, 7);
  assert.deepEqual(second.packets[0].jpeg, jpeg);
  assert.equal(second.rest.length, 0);
});

test("live view histogram, grid, and highlights are computed from JPEG pixels", () => {
  const pixels = Uint8ClampedArray.from([
    0, 0, 0, 255,
    255, 255, 255, 255,
    255, 0, 0, 255,
    0, 249, 0, 255,
  ]);
  const counts = histogramFromRgba(pixels, 2, 2);
  assert.equal(counts.reduce((sum, count) => sum + count, 0), 4);
  assert.equal(counts[0], 1);
  assert.ok(counts[counts.length - 1] >= 1);
  assert.equal(histogramPeak([0, 0]), 1);
  assert.equal(isHighlight(255, 12, 12), true);
  assert.equal(isHighlight(249, 249, 249), false);
  assert.equal(highlightCount(pixels, 2, 2), 2);
  assert.deepEqual(gridFractions(), [1 / 3, 2 / 3]);
});

test("remote still names stay safe for a download", () => {
  assert.equal(remoteStillFileName("2026-12-30T15:33:00.000Z"), "alpha-remote-2026-12-30T15-33-00-000Z.jpg");
  assert.equal(canSetPostviewImageSize(["actTakePicture"]), false);
  assert.equal(canSetPostviewImageSize(["actTakePicture", "setPostviewImageSize"]), true);
  assert.equal(preferredPostviewSize(["2M", "Original"]), "Original");
  assert.equal(preferredPostviewSize(["2M"]), "2M");
});

test("zoom stays hidden until the body lists it and a power-zoom lens reports", () => {
  assert.equal(
    zoomControlVisible({ availableApis: ["actTakePicture"], zoomNumberBox: 1, zoomPosition: 20 }),
    false,
  );
  assert.equal(
    zoomControlVisible({ availableApis: ["actZoom"], zoomNumberBox: null, zoomPosition: null }),
    false,
  );
  assert.equal(
    zoomControlVisible({ availableApis: ["actZoom"], zoomNumberBox: 1, zoomPosition: -1 }),
    false,
  );
  assert.equal(
    zoomControlVisible({ availableApis: ["actZoom"], zoomNumberBox: 1, zoomPosition: 20 }),
    true,
  );
  assert.equal(
    zoomControlVisible({ simulator: true, availableApis: [], zoomNumberBox: null, zoomPosition: null }),
    true,
  );
});

test("movie file format stays hidden unless the body lists the setter", () => {
  assert.deepEqual(
    movieFileFormatsFromResult([{ movieFileFormat: "XAVC S", candidate: ["MP4", "XAVC S"] }]),
    { current: "XAVC S", candidates: ["MP4", "XAVC S"] },
  );
  assert.equal(
    movieFileFormatVisible({ availableApis: ["getSupportedMovieFileFormat"], candidates: ["XAVC S"] }),
    false,
  );
  assert.equal(
    movieFileFormatVisible({ availableApis: ["setMovieFileFormat"], candidates: ["XAVC S"] }),
    true,
  );
  assert.equal(
    movieFileFormatVisible({ simulator: true, availableApis: [], candidates: ["XAVC S"] }),
    true,
  );
});

test("a remembered camera host ignores blank values", () => {
  assert.equal(rememberedCameraHost(" 192.168.122.1 "), "192.168.122.1");
  assert.equal(rememberedCameraHost(" "), null);
  assert.equal(rememberedCameraHost(null), null);
});

test("color temperature appears only when the body lists a Kelvin range", () => {
  assert.deepEqual(parseColorTemperatureRange([9900, 2500, 100]), { min: 2500, max: 9900, step: 100 });
  assert.equal(parseColorTemperatureRange([]), null);
  const parsed = whiteBalanceFromAvailable([
    { whiteBalanceMode: "Color Temperature", colorTemperature: 5500 },
    [
      { whiteBalanceMode: "Auto WB", colorTemperatureRange: [] },
      { whiteBalanceMode: "Color Temperature", colorTemperatureRange: [9900, 2500, 100] },
    ],
  ]);
  assert.equal(parsed.mode, "Color Temperature");
  assert.equal(parsed.colorTemperature, 5500);
  assert.deepEqual(parsed.range, { min: 2500, max: 9900, step: 100 });
  assert.equal(
    colorTemperatureVisible({ whiteBalance: "Auto WB", candidates: ["Auto WB"], range: parsed.range }),
    false,
  );
  assert.equal(
    colorTemperatureVisible({
      whiteBalance: "Auto WB",
      candidates: ["Auto WB", "Color Temperature"],
      range: parsed.range,
    }),
    true,
  );
  assert.equal(
    colorTemperatureVisible({
      whiteBalance: "Auto WB",
      candidates: ["Auto WB", "Color Temperature"],
      range: parsed.range,
      availableApis: ["getAvailableWhiteBalance"],
    }),
    false,
  );
  assert.equal(
    colorTemperatureVisible({
      whiteBalance: "Color Temperature",
      candidates: ["Color Temperature"],
      range: parsed.range,
      availableApis: ["setWhiteBalance"],
    }),
    true,
  );
  assert.equal(
    whiteBalanceFromAvailable([
      { whiteBalanceMode: "Auto WB", colorTemperature: -1 },
      [{ whiteBalanceMode: "Auto WB", colorTemperatureRange: [] }],
    ]).colorTemperature,
    null,
  );
});

test("interval timer accepts a bounded shot plan and stays hidden without still capture", () => {
  assert.deepEqual(parseIntervalRequest(5, 4), { seconds: 5, count: 4 });
  assert.throws(() => parseIntervalRequest(1, 4), /Interval must be/);
  assert.throws(() => parseIntervalRequest(5, 0), /Shot count must be/);
  assert.equal(intervalVisible({ simulator: true, shootMode: "still", availableApis: [] }), true);
  assert.equal(intervalVisible({ simulator: false, shootMode: "movie", availableApis: ["actTakePicture"] }), false);
  assert.equal(intervalVisible({ simulator: false, shootMode: "still", availableApis: ["startMovieRec"] }), false);
  assert.equal(intervalVisible({ simulator: false, shootMode: "still", availableApis: ["actTakePicture"] }), true);
});

test("shutter lock delay accepts 3, 5, or 10 seconds", () => {
  assert.equal(parseLockDelay(3), 3);
  assert.equal(parseLockDelay(5), 5);
  assert.equal(parseLockDelay("10"), 10);
  assert.throws(() => parseLockDelay(4), /Lock delay must be/);
  assert.throws(() => parseLockDelay(2), /Lock delay must be/);
});

test("a preset saves listed setters and skips missing or read-only settings", () => {
  const simulator = createSimulator();
  const saved = capturePresetSettings(simulator.status());
  assert.equal(saved.shootMode, "still");
  assert.equal(saved.iso, "100");
  assert.equal(saved.movieFileFormat, "XAVC S");
  assert.equal(saved.whiteBalance, "Auto WB");
  assert.equal(saved.colorTemperature, undefined);

  const locked = emptyStatus();
  locked.connected = true;
  locked.mode = "camera";
  locked.availableApis = ["setIsoSpeedRate", "setWhiteBalance"];
  locked.iso = "400";
  locked.candidates.iso = ["100", "400"];
  locked.shutter = "1/125";
  locked.candidates.shutter = ["1/125"];
  locked.whiteBalance = "Daylight";
  locked.candidates.whiteBalance = ["Auto WB", "Daylight"];
  locked.flashMode = "off";
  locked.candidates.flashMode = [];
  const partial = capturePresetSettings(locked);
  assert.deepEqual(Object.keys(partial).sort(), ["iso", "whiteBalance"]);
  assert.equal(partial.shutter, undefined);
  assert.equal(partial.flashMode, undefined);

  const stored = upsertPreset([], { name: "  Photo  ", settings: saved, savedAt: "2026-12-30T00:00:00.000Z" });
  assert.equal(stored[0]?.name, "Photo");
  const roundTrip = parseStoredPresets(serializePresets(stored));
  assert.equal(roundTrip[0]?.settings.iso, "100");
  const overwritten = upsertPreset(stored, {
    id: stored[0].id,
    name: "Photo",
    settings: { ...saved, iso: "800" },
  });
  assert.equal(overwritten.length, 1);
  assert.equal(overwritten[0]?.settings.iso, "800");
});

test("applying a preset restores listed values and reports the rest", async () => {
  const simulator = createSimulator();
  const photo = capturePresetSettings(simulator.status());
  simulator.setSetting("iso", "800");
  simulator.setSetting("whiteBalance", "Daylight");
  simulator.setSetting("shootMode", "movie");
  const applied = await applyPresetSettings(
    photo,
    () => simulator.status(),
    (key, value) => simulator.setSetting(key, value),
  );
  assert.equal(simulator.status().iso, "100");
  assert.equal(simulator.status().whiteBalance, "Auto WB");
  assert.equal(simulator.status().shootMode, "still");
  assert.equal(applied.skipped.length, 0);

  simulator.setSetting("iso", "1600");
  const partial = await applyPresetSettings(
    { iso: "400", movieFileFormat: "AVCHD", flashMode: "rearSync" },
    () => simulator.status(),
    (key, value) => simulator.setSetting(key, value),
  );
  assert.equal(simulator.status().iso, "400");
  assert.equal(partial.skipped.some((item) => item.key === "movieFileFormat"), true);
  assert.equal(simulator.status().movieFileFormat, "XAVC S");

  const unsupported = emptyStatus();
  unsupported.connected = true;
  unsupported.mode = "camera";
  unsupported.availableApis = ["setIsoSpeedRate"];
  unsupported.iso = "200";
  unsupported.candidates.iso = ["200", "400"];
  unsupported.candidates.driveMode = ["Single"];
  unsupported.driveMode = "Single";
  const skippedUnsupported = await applyPresetSettings(
    { iso: "400", driveMode: "Continuous" },
    () => unsupported,
    (key, value) => {
      if (key === "iso") unsupported.iso = value;
    },
  );
  assert.equal(unsupported.iso, "400");
  assert.equal(skippedUnsupported.applied.includes("iso"), true);
  assert.equal(skippedUnsupported.skipped[0]?.key, "driveMode");

  const lockedApply = emptyStatus();
  lockedApply.connected = true;
  lockedApply.mode = "camera";
  lockedApply.availableApis = ["setIsoSpeedRate", "setShutterSpeed"];
  lockedApply.iso = "100";
  lockedApply.shutter = "1/60";
  lockedApply.candidates.iso = ["100", "400"];
  lockedApply.candidates.shutter = ["1/60", "1/125"];
  const lockedResult = await applyPresetSettings(
    { iso: "400", shutter: "1/125" },
    () => lockedApply,
    (key, value) => {
      if (key === "shutter") throw new Error("The camera is busy or not ready for that command.");
      if (key === "iso") lockedApply.iso = value;
    },
  );
  assert.equal(lockedApply.iso, "400");
  assert.equal(lockedResult.skipped[0]?.key, "shutter");
  assert.match(lockedResult.skipped[0]?.reason ?? "", /busy|rejected|Shutter/i);
});

test("camera hosts must stay on a local network", () => {
  assert.equal(isPrivateCameraHost("192.168.122.1"), true);
  assert.equal(isPrivateCameraHost("10.0.0.8"), true);
  assert.equal(isPrivateCameraHost("127.0.0.1"), true);
  assert.equal(isPrivateCameraHost("8.8.8.8"), false);
  assert.equal(isPrivateCameraHost("example.com"), false);
});

test("cross-site writes are refused when the browser labels them", () => {
  const blocked = new Request("http://127.0.0.1/api/capture", {
    method: "POST",
    headers: { "sec-fetch-site": "cross-site" },
  });
  const allowed = new Request("http://127.0.0.1/api/capture", {
    method: "POST",
    headers: { "sec-fetch-site": "same-origin" },
  });
  const unlabeled = new Request("http://127.0.0.1/api/capture", { method: "POST" });
  assert.equal(sameOriginWrite(blocked), false);
  assert.equal(sameOriginWrite(allowed), true);
  assert.equal(sameOriginWrite(unlabeled), true);
});

test("DIDL browse keeps folders, stills, and movies, and saves RAW as JPEG", () => {
  const page = parseBrowseResponse(browseXml);
  assert.equal(page.containers[0]?.id, "PhotoRoot/2024");
  assert.equal(page.items.length, 2);
  const raw = page.items[0];
  const movie = page.items[1];
  assert.equal(raw.title, "DSC00043.ARW");
  assert.equal(raw.kind, "still");
  assert.equal(pickThumbnail(raw)?.url, "http://127.0.0.1:9/TN_DSC00043.JPG");
  assert.equal(pickOriginal(raw)?.url, "http://127.0.0.1:9/LRG_DSC00043.JPG");
  assert.equal(downloadName(raw, pickOriginal(raw)), "DSC00043.JPG");
  assert.equal(movie.kind, "movie");
  assert.equal(pickOriginal(movie)?.url, "http://127.0.0.1:9/C0006.MP4");
  assert.equal(pickTransferSize(raw, "original")?.url, "http://127.0.0.1:9/LRG_DSC00043.JPG");
  assert.equal(pickTransferSize(raw, "2m"), null);
  assert.equal(pickTransferSize(raw, "vga"), null);
  assert.equal(downloadName(raw, pickTransferSize(raw, "original")), "DSC00043.JPG");
});

test("transfer size picks the listed original, 2M, and VGA copies", () => {
  const xml = `<?xml version="1.0"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
  <s:Body>
    <u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1">
      <Result>&lt;DIDL-Lite xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"&gt;&lt;item id="still-2" parentID="PhotoRoot"&gt;&lt;dc:title&gt;DSC00044.ARW&lt;/dc:title&gt;&lt;upnp:class&gt;object.item.imageItem.photo&lt;/upnp:class&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_TN" resolution="160x107"&gt;http://127.0.0.1:9/TN_DSC00044.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_SM" resolution="640x427"&gt;http://127.0.0.1:9/SM_DSC00044.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_LRG" resolution="1920x1280"&gt;http://127.0.0.1:9/LRG_DSC00044.JPG&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:*" size="8000000" resolution="7952x5304"&gt;http://127.0.0.1:9/ORG_DSC00044.JPG&lt;/res&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;</Result>
      <NumberReturned>1</NumberReturned>
      <TotalMatches>1</TotalMatches>
    </u:BrowseResponse>
  </s:Body>
</s:Envelope>`;
  const item = parseBrowseResponse(xml).items[0];
  assert.equal(pickTransferSize(item, "original")?.url, "http://127.0.0.1:9/ORG_DSC00044.JPG");
  assert.equal(pickTransferSize(item, "2m")?.url, "http://127.0.0.1:9/LRG_DSC00044.JPG");
  assert.equal(pickTransferSize(item, "vga")?.url, "http://127.0.0.1:9/SM_DSC00044.JPG");
  assert.equal(downloadName(item, pickTransferSize(item, "2m")), "DSC00044.JPG");
});

test("transfer client lists PhotoRoot and refuses a foreign download host", async () => {
  const jpegBody = Buffer.from([0xff, 0xd8, 0xff, 0xd9]);
  const server = createServer((request, response) => {
    const url = request.url || "/";
    if (request.method === "GET" && url === "/DmsDescPush.xml") {
      response.writeHead(200, { "Content-Type": "text/xml" });
      response.end(`<root><service><serviceType>urn:schemas-upnp-org:service:ContentDirectory:1</serviceType><controlURL>/upnp/control/ContentDirectory</controlURL></service></root>`);
      return;
    }
    if (request.method === "POST" && url === "/upnp/control/XPushList") {
      response.writeHead(200, { "Content-Type": "text/xml" });
      response.end(`<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body></s:Body></s:Envelope>`);
      return;
    }
    if (request.method === "POST" && url === "/upnp/control/ContentDirectory") {
      let body = "";
      request.on("data", (chunk) => {
        body += chunk;
      });
      request.on("end", () => {
        const objectId = body.match(/<ObjectID>([^<]*)<\/ObjectID>/)?.[1] ?? "";
        response.writeHead(200, { "Content-Type": "text/xml" });
        if (objectId === "PushRoot") {
          response.end(`<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><Result>&lt;DIDL-Lite xmlns:dc="http://purl.org/dc/elements/1.1/"&gt;&lt;/DIDL-Lite&gt;</Result><NumberReturned>0</NumberReturned><TotalMatches>0</TotalMatches></u:BrowseResponse></s:Body></s:Envelope>`);
          return;
        }
        const port = server.address() && typeof server.address() === "object" ? server.address().port : 0;
        response.end(`<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"><s:Body><u:BrowseResponse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><Result>&lt;DIDL-Lite xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"&gt;&lt;item id="still-1" parentID="PhotoRoot"&gt;&lt;dc:title&gt;DSC00041.JPG&lt;/dc:title&gt;&lt;upnp:class&gt;object.item.imageItem.photo&lt;/upnp:class&gt;&lt;res protocolInfo="http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_TN"&gt;http://127.0.0.1:${port}/thumb.jpg&lt;/res&gt;&lt;res protocolInfo="http-get:*:image/jpeg:*" size="4"&gt;http://127.0.0.1:${port}/orig.jpg&lt;/res&gt;&lt;/item&gt;&lt;/DIDL-Lite&gt;</Result><NumberReturned>1</NumberReturned><TotalMatches>1</TotalMatches></u:BrowseResponse></s:Body></s:Envelope>`);
      });
      return;
    }
    if (request.method === "GET" && (url === "/thumb.jpg" || url === "/orig.jpg")) {
      response.writeHead(200, { "Content-Type": "image/jpeg" });
      response.end(jpegBody);
      return;
    }
    response.writeHead(404);
    response.end();
  });

  await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
  const address = server.address();
  assert.ok(address && typeof address === "object");
  try {
    const session = await openTransfer("127.0.0.1", address.port);
    assert.equal(session.root, "PhotoRoot");
    assert.equal(session.items.length, 1);
    assert.equal(session.items[0]?.savedName, "DSC00041.JPG");
    const file = await fetchTransferFile(session, session.items[0].originalUrl);
    assert.deepEqual(file.bytes, jpegBody);
    await assert.rejects(
      () => fetchTransferFile(session, "http://8.8.8.8/orig.jpg"),
      /local|camera|address/i,
    );
  } finally {
    await new Promise((resolve, reject) => server.close((error) => (error ? reject(error) : resolve())));
  }
});

test("touch feedback stays quiet when the browser cannot vibrate", () => {
  assert.doesNotThrow(() => touchTick(12));
  assert.doesNotThrow(() => touchTick([18, 36, 24]));
});

test("the simulator lists the newest still first", async () => {
  const simulator = createSimulator();
  const first = await simulator.capture();
  const second = await simulator.capture();
  assert.deepEqual(
    simulator.status().captures.map((capture) => capture.id),
    [second, first],
  );
});
