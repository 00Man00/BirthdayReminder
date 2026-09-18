export async function constantTimePasswordMatch(
  candidate: string,
  expected: string,
  key: string,
): Promise<boolean> {
  const [candidateDigest, expectedDigest] = await Promise.all([
    hmacBytes(key, candidate),
    hmacBytes(key, expected),
  ]);
  let difference = candidateDigest.length ^ expectedDigest.length;
  for (let index = 0; index < candidateDigest.length; index += 1) {
    difference |= candidateDigest[index] ^ expectedDigest[index];
  }
  return difference === 0;
}

export async function hmacHex(key: string, value: string): Promise<string> {
  return Array.from(await hmacBytes(key, value), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

async function hmacBytes(key: string, value: string): Promise<Uint8Array> {
  const encoder = new TextEncoder();
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    encoder.encode(key),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  return new Uint8Array(await crypto.subtle.sign("HMAC", cryptoKey, encoder.encode(value)));
}
