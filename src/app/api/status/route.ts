import { connection } from "next/server";
import { cameraConnectAllowed, getStatus } from "@/lib/camera/session";

export async function GET() {
  await connection();
  return Response.json(
    { ...getStatus(), cameraConnectAllowed: cameraConnectAllowed() },
    {
      headers: { "Cache-Control": "no-store" },
    },
  );
}
