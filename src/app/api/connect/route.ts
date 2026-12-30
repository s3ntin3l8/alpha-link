import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { connectCamera, connectSimulator, connectTransfer, connectTransferSimulator } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  try {
    if (body.mode === "simulator") {
      return Response.json(await connectSimulator());
    }
    if (body.mode === "transfer-simulator") {
      return Response.json(await connectTransferSimulator());
    }
    const host = typeof body.host === "string" && body.host.trim() ? body.host.trim() : "192.168.122.1";
    if (body.mode === "transfer") {
      return Response.json(await connectTransfer(host));
    }
    return Response.json(await connectCamera(host));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Could not connect.", 502);
  }
}
