import { guardWrite } from "@/lib/camera/http";
import { disconnect, getStatus } from "@/lib/camera/session";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  await disconnect();
  return Response.json(getStatus());
}
