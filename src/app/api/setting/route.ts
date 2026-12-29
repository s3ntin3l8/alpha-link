import { guardWrite, jsonError, readJson } from "@/lib/camera/http";
import { setSetting } from "@/lib/camera/session";
import { SETTING_KEYS, type SettingKey } from "@/lib/camera/types";

export async function POST(request: Request) {
  const blocked = guardWrite(request);
  if (blocked) return blocked;
  const body = await readJson(request);
  const key = body.key;
  const value = body.value;
  if (typeof key !== "string" || !SETTING_KEYS.includes(key as SettingKey) || typeof value !== "string") {
    return jsonError("Choose a camera setting and a value.");
  }
  try {
    return Response.json(await setSetting(key as SettingKey, value));
  } catch (error) {
    return jsonError(error instanceof Error ? error.message : "The camera rejected that setting.", 502);
  }
}
