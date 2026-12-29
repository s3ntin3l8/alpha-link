import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { setBulb } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  if (typeof body.active !== "boolean") return jsonError("Say whether the bulb exposure should start or stop.");
  try {
    return Response.json(await setBulb(body.active));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Bulb exposure did not change.", 502);
  }
}
