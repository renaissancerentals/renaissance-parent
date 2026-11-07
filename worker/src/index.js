const enc = new TextEncoder();

// Hash both sides first so the comparison is constant-time even when lengths differ.
async function safeEqual(a, b) {
  const [ha, hb] = await Promise.all([
    crypto.subtle.digest("SHA-256", enc.encode(a)),
    crypto.subtle.digest("SHA-256", enc.encode(b)),
  ]);
  return crypto.subtle.timingSafeEqual(ha, hb);
}

async function authorized(request, env) {
  // No secret set (or a weak one) means nobody gets in: an empty header must never match an empty credential.
  if (typeof env.MAVEN_CREDENTIAL !== "string" || env.MAVEN_CREDENTIAL.length < 32) return false;
  const header = request.headers.get("Authorization") || "";
  if (!header.startsWith("Basic ")) return false;
  let given;
  try {
    given = atob(header.slice(6));
  } catch {
    return false;
  }
  return safeEqual(given, env.MAVEN_CREDENTIAL);
}

export default {
  async fetch(request, env) {
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("Method not allowed", { status: 405 });
    }
    if (!(await authorized(request, env))) {
      return new Response("Unauthorized", {
        status: 401,
        headers: { "WWW-Authenticate": 'Basic realm="renaissance-maven"' },
      });
    }

    const key = decodeURIComponent(new URL(request.url).pathname.slice(1));
    if (!key || key.endsWith("/") || key.includes("..")) {
      return new Response("Not found", { status: 404 });
    }

    const object =
      request.method === "HEAD" ? await env.BUCKET.head(key) : await env.BUCKET.get(key);
    if (!object) return new Response("Not found", { status: 404 });

    const headers = new Headers();
    object.writeHttpMetadata(headers);
    headers.set("etag", object.httpEtag);
    headers.set("cache-control", "private, no-cache");
    return new Response(request.method === "HEAD" ? null : object.body, { headers });
  },
};
