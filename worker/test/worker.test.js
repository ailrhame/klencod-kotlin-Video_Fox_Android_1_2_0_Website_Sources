import test from "node:test";
import assert from "node:assert/strict";
import gateway from "../src/index.js";

const originalFetch = globalThis.fetch;

test.afterEach(() => {
  globalThis.fetch = originalFetch;
});

test("search forwards only allowed query fields and keeps the upstream key server-side", async () => {
  let requestedUrl = "";
  globalThis.fetch = async (url) => {
    requestedUrl = String(url);
    return new Response(JSON.stringify({ ok: true, data: [], meta: { total: 0 } }), {
      status: 200,
      headers: { "content-type": "application/json" },
    });
  };

  const response = await gateway.fetch(
    new Request("https://gateway.test/api/search?q=batman&type=movie&page=2&ignored=x"),
    { ARABY_KEY: "server-only-test-secret" }
  );

  assert.equal(response.status, 200);
  assert.match(requestedUrl, /\/server-only-test-secret\/api\/search\?/);
  assert.match(requestedUrl, /q=batman/);
  assert.match(requestedUrl, /type=movie/);
  assert.match(requestedUrl, /page=2/);
  assert.doesNotMatch(await response.text(), /server-only-test-secret/);
});

test("rejects unsupported routes", async () => {
  const response = await gateway.fetch(
    new Request("https://gateway.test/api/admin"),
    { ARABY_KEY: "server-only-test-secret" }
  );
  assert.equal(response.status, 404);
});

test("rejects invalid search types before contacting upstream", async () => {
  let called = false;
  globalThis.fetch = async () => { called = true; throw new Error("should not be called"); };
  const response = await gateway.fetch(
    new Request("https://gateway.test/api/search?q=test&type=invalid"),
    { ARABY_KEY: "server-only-test-secret" }
  );
  assert.equal(response.status, 400);
  assert.equal(called, false);
});

test("returns a setup error when the secret is missing", async () => {
  const response = await gateway.fetch(
    new Request("https://gateway.test/api/search?q=test"),
    {}
  );
  assert.equal(response.status, 503);
});
