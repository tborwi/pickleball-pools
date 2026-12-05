// Test stand-in for a club's private rating service (bound to the server as RATINGS in test/wrangler.test.toml).
const sent = new Set();
export default {
  async fetch(req) {
    const p = new URL(req.url).pathname;
    const j = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "Content-Type": "application/json" } });
    if (p === "/status") return j({ available: true, name: "Test Ratings" });
    const b = await req.json();
    if (p === "/lookup") return j({ ratings: Object.fromEntries(b.ids.filter((i) => i !== "NOPE").map((i) => [i, { doubles: 4.25, singles: null }])), unknown: b.ids.filter((i) => i === "NOPE") });
    if (p === "/submit") {
      const out = { sent: [], already: [], refused: [] };
      for (const m of b.matches) {
        const k = b.tournament.id + ":" + m.key;
        if (sent.has(k)) out.already.push(m.key); else { sent.add(k); out.sent.push(m.key); }
      }
      return j(out);
    }
    return j({ error: "Not found" }, 404);
  },
};
