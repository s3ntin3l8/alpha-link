import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { touchFocus } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  if (typeof body.x !== "number" || typeof body.y !== "number") {
    return jsonError("Touch focus needs a point on the live view.");
  }
  try {
    return Response.json(await touchFocus(body.x, body.y));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Touch focus did not start.", 502);
  }
}
