import { guardWrite, jsonError } from "@/lib/camera/http";
import { captureStill } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  try {
    return Response.json(await captureStill());
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "The shutter did not fire.", 502);
  }
}
