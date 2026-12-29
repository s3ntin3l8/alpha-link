import { connection } from "next/server";
import { getStatus } from "@/lib/camera/session";

export async function GET() {
  await connection();
  return Response.json(getStatus(), {
    headers: { "Cache-Control": "no-store" },
  });
}
