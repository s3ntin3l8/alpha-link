import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { setBurst } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  if (typeof body.active !== "boolean") return jsonError("Say whether continuous shooting should start or stop.");
  try {
    return Response.json(await setBurst(body.active));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Continuous shooting did not change.", 502);
  }
}
