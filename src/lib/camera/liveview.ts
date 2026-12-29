const START = 0xff;
const IMAGE = 0x01;
const FRAME_INFO = 0x02;
const PAYLOAD_MAGIC = Buffer.from([0x24, 0x35, 0x68, 0x79]);

export type LiveviewPacket = {
  type: number;
  sequence: number;
  jpeg?: Buffer;
};

/** Pull complete Sony liveview packets out of a growing byte buffer. */
export function takeLiveviewPackets(buffer: Buffer): {
  packets: LiveviewPacket[];
  rest: Buffer;
} {
  const packets: LiveviewPacket[] = [];
  let offset = 0;

  while (offset + 8 <= buffer.length) {
    if (buffer[offset] !== START) {
      const next = buffer.indexOf(START, offset + 1);
      if (next === -1) {
        return { packets, rest: buffer.subarray(offset) };
      }
      offset = next;
      continue;
    }

    const type = buffer[offset + 1];
    if (type !== IMAGE && type !== FRAME_INFO) {
      offset += 1;
      continue;
    }

    if (offset + 136 > buffer.length) break;

    const payloadHeader = buffer.subarray(offset + 8, offset + 136);
    if (!payloadHeader.subarray(0, 4).equals(PAYLOAD_MAGIC)) {
      offset += 1;
      continue;
    }

    const dataSize = payloadHeader.readUIntBE(4, 3);
    const padding = payloadHeader[7];
    const packetSize = 136 + dataSize + padding;
    if (dataSize > 8_000_000 || packetSize > 8_000_136) {
      offset += 1;
      continue;
    }
    if (offset + packetSize > buffer.length) break;

    const sequence = buffer.readUInt16BE(offset + 2);
    if (type === IMAGE && dataSize > 0) {
      const jpeg = Buffer.from(buffer.subarray(offset + 136, offset + 136 + dataSize));
      if (jpeg[0] === 0xff && jpeg[1] === 0xd8) {
        packets.push({ type, sequence, jpeg });
      }
    } else {
      packets.push({ type, sequence });
    }
    offset += packetSize;
  }

  return { packets, rest: buffer.subarray(offset) };
}

export function encodeLiveviewPacket(jpeg: Buffer, sequence: number): Buffer {
  const padding = (4 - (jpeg.length % 4)) % 4;
  const packet = Buffer.alloc(136 + jpeg.length + padding);
  packet[0] = START;
  packet[1] = IMAGE;
  packet.writeUInt16BE(sequence & 0xffff, 2);
  packet.writeUInt32BE(Date.now() >>> 0, 4);
  PAYLOAD_MAGIC.copy(packet, 8);
  packet.writeUIntBE(jpeg.length, 12, 3);
  packet[15] = padding;
  jpeg.copy(packet, 136);
  return packet;
}

export function multipartFrame(jpeg: Buffer, boundary = "frame"): Buffer {
  const header = Buffer.from(
    `--${boundary}\r\nContent-Type: image/jpeg\r\nContent-Length: ${jpeg.length}\r\n\r\n`,
  );
  return Buffer.concat([header, jpeg, Buffer.from("\r\n")]);
}
