import { sameOriginWrite } from "./network";

export function jsonError(message: string, status = 400) {
  return Response.json({ error: message }, { status });
}

export function guardWrite(request: Request): Response | null {
  if (!sameOriginWrite(request)) {
    return jsonError("Cross-site requests are not allowed.", 403);
  }
  return null;
}

export async function readJson(request: Request): Promise<Record<string, unknown>> {
  try {
    const body = (await request.json()) as unknown;
    if (!body || typeof body !== "object" || Array.isArray(body)) return {};
    return body as Record<string, unknown>;
  } catch {
    return {};
  }
}
