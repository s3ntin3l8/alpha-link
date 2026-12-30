export function remoteStillFileName(id: string): string {
  const stamp = id.replace(/[^0-9A-Za-z]+/g, "-").replace(/^-|-$/g, "") || "still";
  return `alpha-remote-${stamp}.jpg`;
}

export function canSetPostviewImageSize(availableApis: string[]): boolean {
  return availableApis.includes("setPostviewImageSize");
}

export function preferredPostviewSize(available: string[]): string | null {
  if (available.includes("Original")) return "Original";
  if (available.includes("2M")) return "2M";
  return available[0] ?? null;
}
