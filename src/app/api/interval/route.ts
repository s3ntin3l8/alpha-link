import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { startInterval, startShutterLock, stopInterval } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  try {
    if (body.active === false) return Response.json(await stopInterval());
    if (body.lock === true) return Response.json(await startShutterLock(body.delay));
    return Response.json(await startInterval(body.seconds, body.count));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "The interval timer could not start.", 502);
  }
}
