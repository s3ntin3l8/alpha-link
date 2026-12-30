export function movieFileFormatVisible(options: {
  simulator?: boolean;
  availableApis: string[];
  candidates: string[];
}): boolean {
  if (options.candidates.length === 0) return false;
  if (options.simulator) return true;
  return options.availableApis.includes("setMovieFileFormat");
}

export function movieFileFormatsFromResult(result: unknown): { current: string; candidates: string[] } {
  if (!Array.isArray(result)) return { current: "", candidates: [] };
  const first = result[0];
  if (typeof first === "string") {
    const candidates = Array.isArray(result[1])
      ? result[1].filter((value): value is string => typeof value === "string")
      : [];
    return { current: first, candidates };
  }
  if (first && typeof first === "object" && !Array.isArray(first)) {
    const row = first as Record<string, unknown>;
    const current = typeof row.movieFileFormat === "string" ? row.movieFileFormat : "";
    const candidates = Array.isArray(row.candidate)
      ? row.candidate.filter((value): value is string => typeof value === "string")
      : [];
    return { current, candidates };
  }
  return { current: "", candidates: [] };
}
