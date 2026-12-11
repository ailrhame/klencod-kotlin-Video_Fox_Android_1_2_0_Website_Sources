const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "x-content-type-options": "nosniff",
};

function json(body, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: JSON_HEADERS });
}

function allowedPath(pathname) {
  return pathname === "/api/search" ||
    /^\/api\/(movies|series|episodes)\/[1-9][0-9]{0,14}$/.test(pathname);
}

export default {
  async fetch(request, env) {
    if (request.method !== "GET") {
      return json({ ok: false, message: "Method not allowed" }, 405);
    }

    const incoming = new URL(request.url);
    if (!allowedPath(incoming.pathname)) {
      return json({ ok: false, message: "Not found" }, 404);
    }

    const apiKey = env.ARABY_KEY;
    if (!apiKey || apiKey.trim().length < 20) {
      return json({ ok: false, message: "Gateway is not configured" }, 503);
    }

    const isSearch = incoming.pathname === "/api/search";
    const params = new URLSearchParams();
    if (isSearch) {
      const q = (incoming.searchParams.get("q") || "").trim();
      const type = incoming.searchParams.get("type");
      const page = Number(incoming.searchParams.get("page") || "1");
      if (!q || q.length > 120) {
        return json({ ok: false, message: "Search query is required and must be under 120 characters" }, 400);
      }
      if (type !== null && type !== "movie" && type !== "series") {
        return json({ ok: false, message: "Invalid search type" }, 400);
      }
      if (!Number.isInteger(page) || page < 1 || page > 100) {
        return json({ ok: false, message: "Invalid page" }, 400);
      }
      params.set("q", q);
      params.set("page", String(page));
      if (type) params.set("type", type);
    }

    const upstreamPath = incoming.pathname.slice("/api".length);
    const origin = (env.UPSTREAM_ORIGIN || "https://arabypros.dfkz.site").replace(/\/$/, "");
    const queryString = params.toString();
    const upstreamUrl = `${origin}/${encodeURIComponent(apiKey.trim())}/api${upstreamPath}${queryString ? `?${queryString}` : ""}`;

    try {
      const upstream = await fetch(upstreamUrl, {
        method: "GET",
        headers: {
          "accept": "application/json",
          "user-agent": "VideoFox-Gateway/1.1",
        },
        signal: AbortSignal.timeout(20000),
      });
      const contentType = upstream.headers.get("content-type") || "";
      if (!contentType.toLowerCase().includes("application/json")) {
        return json({ ok: false, message: "Upstream returned a non-JSON response" }, 502);
      }
      const body = await upstream.text();
      if (body.length > 2_000_000) {
        return json({ ok: false, message: "Upstream response is too large" }, 502);
      }
      return new Response(body, {
        status: upstream.status,
        headers: JSON_HEADERS,
      });
    } catch (_error) {
      return json({ ok: false, message: "Upstream service is temporarily unavailable" }, 502);
    }
  },
};
