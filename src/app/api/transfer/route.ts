import { connection } from "next/server";
import { guardWrite, jsonError } from "@/lib/camera/http";
import { getStatus, reloadCard } from "@/lib/camera/session";

export async function GET() {
  await connection();
  const status = getStatus();
  if (!status.connected || status.role !== "transfer") {
    return jsonError("Connect to picture transfer first.", 409);
  }
  return Response.json(status, { headers: { "Cache-Control": "no-store" } });
}

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  try {
    return Response.json(await reloadCard());
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "Could not refresh the card.", 502);
  }
}
