import { connection } from "next/server";
import { isTransferSize } from "@/lib/camera/didl";
import { getCardFile } from "@/lib/camera/session";

export async function GET(
  request: Request,
  context: { params: Promise<{ id: string }> },
) {
  await connection();
  const { id } = await context.params;
  const requested = new URL(request.url).searchParams.get("size");
  const size = requested === "thumb" ? "thumb" : isTransferSize(requested) ? requested : "original";
  try {
    const file = await getCardFile(decodeURIComponent(id), size);
    if (!file) {
      return Response.json({ error: "That picture is not on the open card listing." }, { status: 404 });
    }
    const download = size !== "thumb";
    return new Response(new Uint8Array(file.bytes), {
      headers: {
        "Content-Type": file.contentType,
        "Cache-Control": "no-store",
        ...(download ? { "Content-Disposition": `attachment; filename="${file.name.replace(/"/g, "")}"` } : {}),
      },
    });
  } catch (error) {
    return Response.json(
      { error: error instanceof Error ? error.message : "Could not download that picture." },
      { status: 502 },
    );
  }
}
