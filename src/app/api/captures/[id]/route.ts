import { connection } from "next/server";
import { getCapture } from "@/lib/camera/session";
import { remoteStillFileName } from "@/lib/camera/stills";

export async function GET(
  request: Request,
  context: { params: Promise<{ id: string }> },
) {
  await connection();
  const { id } = await context.params;
  const decoded = decodeURIComponent(id);
  const jpeg = getCapture(decoded);
  if (!jpeg) {
    return Response.json({ error: "That picture is no longer in this session." }, { status: 404 });
  }
  const download = new URL(request.url).searchParams.get("download") === "1";
  const name = remoteStillFileName(decoded);
  return new Response(new Uint8Array(jpeg), {
    headers: {
      "Content-Type": "image/jpeg",
      "Cache-Control": "no-store",
      ...(download ? { "Content-Disposition": `attachment; filename="${name}"` } : {}),
    },
  });
}
