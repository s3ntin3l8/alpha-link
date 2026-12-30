import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { applyPreset } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  const name = typeof body.name === "string" && body.name.trim() ? body.name.trim() : "preset";
  try {
    return Response.json(await applyPreset(body.settings, name));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "The camera rejected that preset.", 502);
  }
}
