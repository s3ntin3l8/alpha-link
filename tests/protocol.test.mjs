import assert from "node:assert/strict";
import test from "node:test";
import { encodeLiveviewPacket, takeLiveviewPackets } from "../src/lib/camera/liveview.ts";
import { isPrivateCameraHost, sameOriginWrite } from "../src/lib/camera/network.ts";

const jpeg = Buffer.from([0xff, 0xd8, 0xff, 0xd9, 0x00, 0x01, 0x02]);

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
