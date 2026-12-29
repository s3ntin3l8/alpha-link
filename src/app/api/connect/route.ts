import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { connectCamera, connectSimulator } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  try {
    if (body.mode === "simulator") {
      return Response.json(await connectSimulator());
    }
    const host = typeof body.host === "string" && body.host.trim() ? body.host.trim() : "192.168.122.1";
    return Response.json(await connectCamera(host));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Could not connect.", 502);
  }
}
