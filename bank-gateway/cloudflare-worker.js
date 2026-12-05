const ORIGIN = "https://bpkddmxpyeyxvjyebull.supabase.co";
const PATHS = new Set(["/functions/v1/iftin-bank-login", "/functions/v1/iftin-bank-push"]);

function error(message, status) {
  return new Response(JSON.stringify({ message, status: false }), {
    status, headers: { "Content-Type": "application/json", "Cache-Control": "no-store" }
  });
}

export default {
  async fetch(request) {
    const url = new URL(request.url);
    if (!PATHS.has(url.pathname) || url.search) return error("Not found", 404);
    if (request.method !== "POST") return error("Method not allowed", 405);
    if (!/^application\/json(?:\s*;|$)/i.test(request.headers.get("Content-Type") || "")) {
      return error("Content-Type must be application/json", 415);
    }
    const headers = new Headers({ "Content-Type": "application/json" });
    const authorization = request.headers.get("Authorization");
    if (authorization) headers.set("Authorization", authorization);
    try {
      const response = await fetch(ORIGIN + url.pathname, {
        method: "POST", headers, body: request.body, redirect: "error",
        cache: "no-store"
      });
      return new Response(response.body, {
        status: response.status,
        headers: { "Content-Type": response.headers.get("Content-Type") || "application/json", "Cache-Control": "no-store" }
      });
    } catch {
      return error("Upstream unavailable; reconcile before retry", 502);
    }
  }
};
