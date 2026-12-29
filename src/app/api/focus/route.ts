import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { halfPress } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  try {
    return Response.json(await halfPress(body.active !== false));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Focus did not start.", 502);
  }
}
