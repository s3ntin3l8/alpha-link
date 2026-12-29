import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { setRecording } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  if (typeof body.recording !== "boolean") {
    return jsonError("Say whether recording should start or stop.");
  }
  try {
    return Response.json(await setRecording(body.recording));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Recording did not change.", 502);
  }
}
