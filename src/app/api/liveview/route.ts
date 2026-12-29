import { connection } from "next/server";
import { getStatus, subscribeFrames } from "@/lib/camera/session";
import { multipartFrame } from "@/lib/camera/liveview";

export async function GET(request: Request) {
  await connection();
  if (!getStatus().connected) {
    return Response.json({ error: "Connect to a camera first." }, { status: 409 });
  }

  let unsubscribe = () => {};
  const stream = new ReadableStream<Uint8Array>({
    start(controller) {
      unsubscribe = subscribeFrames((frame) => {
        try {
          controller.enqueue(multipartFrame(frame));
        } catch {
          unsubscribe();
        }
      });
      request.signal.addEventListener("abort", () => {
        unsubscribe();
        try {
          controller.close();
        } catch {
          // The browser already closed the live view.
        }
      });
    },
    cancel() {
      unsubscribe();
    },
  });

  return new Response(stream, {
    headers: {
      "Content-Type": "multipart/x-mixed-replace; boundary=frame",
      "Cache-Control": "no-store, no-cache",
      Connection: "keep-alive",
    },
  });
}
