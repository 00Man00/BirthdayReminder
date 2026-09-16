/** Normalize a mainland-China mobile number to E.164. */
export function normalizePhone(value: unknown): string | null {
  if (typeof value !== "string") return null;
  const compact = value.trim().replace(/[\s()-]/g, "");
  const national = compact.replace(/^(\+86|0086|86)/, "");
  return /^1[3-9]\d{9}$/.test(national) ? `+86${national}` : null;
}
