import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { actZoom } from "@/lib/camera/session";
import { parseZoomDirection, parseZoomMovement } from "@/lib/camera/zoom";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  const direction = parseZoomDirection(body.direction);
  const movement = parseZoomMovement(body.movement);
  if (!direction || !movement) {
    return jsonError("Choose zoom in or out, and start, stop, or 1shot.");
  }
  try {
    return Response.json(await actZoom(direction, movement));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "The camera did not zoom.", 502);
  }
}
