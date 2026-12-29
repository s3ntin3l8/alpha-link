import { connection } from "next/server";
import { getCapture } from "@/lib/camera/session";

export async function GET(
  _request: Request,
  context: { params: Promise<{ id: string }> },
) {
  await connection();
  const { id } = await context.params;
  const jpeg = getCapture(decodeURIComponent(id));
  if (!jpeg) {
    return Response.json({ error: "That picture is no longer in this session." }, { status: 404 });
  }
  return new Response(new Uint8Array(jpeg), {
    headers: {
      "Content-Type": "image/jpeg",
      "Cache-Control": "no-store",
    },
  });
}
