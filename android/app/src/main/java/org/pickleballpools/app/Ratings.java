package org.pickleballpools.app;

import android.app.AlertDialog;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.pickleballpools.core.Match;
import org.pickleballpools.core.Player;
import org.pickleballpools.core.Pool;
import org.pickleballpools.core.Team;
import org.pickleballpools.core.Tournament;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The club's optional rating service (DUPR for HOWPA): look up players' current ratings by DUPR ID, and send
 * finished matches so they count toward ratings. The server only offers it when the club has connected one;
 * the service's keys never reach the phone.
 */
final class Ratings {
    private final MainActivity a;
    private final Api api;
    private final SharedPreferences prefs;

    Ratings(MainActivity a, Api api) {
        this.a = a;
        this.api = api;
        prefs = a.getSharedPreferences("account", 0);
    }

    /** Asks the server whether a rating service is connected (remembered for the buttons). */
    void refresh() {
        if (!api.signedIn()) return;
        api.call("GET", "/ratings", null, r -> {
            String name = r.optBoolean("available") ? r.optString("name", "DUPR") : "";
            if (!name.equals(name())) { prefs.edit().putString("ratings", name).apply(); a.refresh(); }
        }, (net, msg) -> {});
    }

    /** The service's name ("DUPR"), or "" when none is connected. */
    String name() { return prefs.getString("ratings", ""); }

    boolean canUse() { return !name().isEmpty() && api.signedIn() && (api.has("admin") || api.has("director")); }

    static String today() { return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date()); }

    private void lookup(Set<String> ids, Done done) {
        if (ids.isEmpty()) { a.toast("No DUPR IDs to look up. Add the players' DUPR IDs first."); return; }
        try {
            a.toast("Looking up " + ids.size() + " rating" + (ids.size() == 1 ? "" : "s") + "…");
            api.call("POST", "/ratings/lookup", new JSONObject().put("ids", new JSONArray(ids)), r -> done.ok(
                    r.optJSONObject("ratings") == null ? new JSONObject() : r.optJSONObject("ratings"), r.optJSONArray("unknown")));
        } catch (Exception e) { a.toast("Couldn't look up ratings: " + e.getMessage()); }
    }

    private interface Done { void ok(JSONObject ratings, JSONArray unknown); }

    private double pick(JSONObject ratings, String id) {
        JSONObject r = ratings.optJSONObject(Player.normId(id));
        if (r == null) return 0;
        double d = r.optDouble(a.t.singles ? "singles" : "doubles", 0);
        return Double.isNaN(d) ? 0 : d;
    }

    private void report(int changed, JSONArray unknown) {
        a.save();
        a.refresh();
        String msg = changed + " rating" + (changed == 1 ? "" : "s") + " filled in from " + name() + ".";
        if (unknown != null && unknown.length() > 0) {
            List<String> u = new ArrayList<>();
            for (int i = 0; i < unknown.length(); i++) u.add(unknown.optString(i));
            msg += "\n\n" + name() + " doesn't know these DUPR IDs (check them): " + String.join(", ", u);
        }
        new AlertDialog.Builder(a).setTitle("Ratings").setMessage(msg).setPositiveButton("OK", null).show();
    }

    /** Registrations: fills every registered player's rating from their DUPR ID. */
    void lookupPlayers() {
        Set<String> ids = new LinkedHashSet<>();
        for (Player p : a.t.players) if (!Player.normId(p.duprId).isEmpty()) ids.add(Player.normId(p.duprId));
        lookup(ids, (ratings, unknown) -> {
            int n = 0;
            for (Player p : a.t.players) {
                double d = pick(ratings, p.duprId);
                if (d > 0) { p.rating = d; p.ratingDate = today(); n++; }
            }
            report(n, unknown);
        });
    }

    /** Teams (before the pools are made): fills each player's DUPR from their DUPR ID. */
    void lookupTeams() {
        Set<String> ids = new LinkedHashSet<>();
        for (Team x : a.t.teams) ids.addAll(x.duprIds());
        lookup(ids, (ratings, unknown) -> {
            int n = 0;
            for (Team x : a.t.teams) {
                double d1 = pick(ratings, x.duprId1), d2 = pick(ratings, x.duprId2);
                if (d1 > 0) { x.dupr1 = d1; n++; }
                if (d2 > 0) { x.dupr2 = d2; n++; }
            }
            report(n, unknown);
        });
    }

    /** Finished matches whose players all have DUPR IDs, ready to send; counts the rest in missing[0]. */
    JSONArray finishedMatches(int[] missing) throws Exception {
        Tournament t = a.t;
        JSONArray out = new JSONArray();
        int size = t.singles ? 1 : 2;
        for (List<Pool> round : List.of(t.round1, t.round2))
            for (Pool p : round) for (Match m : p.matches) {
                if (!m.done() || p.voided.contains(m.a) || p.voided.contains(m.b)) continue;
                java.util.Map<String, Team> ids = t.byId(); Team x = ids.get(m.a), y = ids.get(m.b);
                if (x == null || y == null || x.duprIds().size() < size || y.duprIds().size() < size) { missing[0]++; continue; }
                JSONArray g = new JSONArray();
                for (int[] s : m.games) g.put(new JSONArray().put(s[0]).put(s[1]));
                out.put(new JSONObject().put("key", t.matchKey(p, m)).put("team1", new JSONArray(x.duprIds()))
                        .put("team2", new JSONArray(y.duprIds())).put("games", g));
            }
        return out;
    }

    /** Sends every finished match to the rating service, after the director confirms. Safe to repeat. */
    void send() {
        Tournament t = a.t;
        if (t.serverId.isEmpty()) { a.toast("Turn on live scoring for this tournament first (it links it to the club server)."); return; }
        try {
            int[] missing = {0};
            JSONArray matches = finishedMatches(missing);
            if (matches.length() == 0) {
                a.toast(missing[0] > 0 ? "Finished matches are missing players' DUPR IDs." : "No finished matches yet.");
                return;
            }
            a.confirm("Send results to " + name() + "?",
                    matches.length() + " finished match" + (matches.length() == 1 ? "" : "es") + " will count toward the players' "
                            + name() + " ratings. Check the scores first: once sent, a match can only be corrected with " + name() + "."
                            + (missing[0] > 0 ? "\n\n" + missing[0] + " match(es) can't be sent: a player has no DUPR ID." : "")
                            + "\n\nMatches already sent are skipped, so you can send again after more matches finish.", () -> {
                        try {
                            JSONObject body = new JSONObject().put("matches", matches).put("tournament", new JSONObject()
                                    .put("name", t.name).put("date", isoDate(t.date)).put("venue", t.venue).put("singles", t.singles)
                                    .put("pointsToWin", t.pointsToWin).put("winBy", t.winBy));
                            api.call("POST", "/tournaments/" + t.serverId + "/ratings/submit", body, this::sent);
                        } catch (Exception e) { a.toast("Couldn't send: " + e.getMessage()); }
                    });
        } catch (Exception e) { a.toast("Couldn't send: " + e.getMessage()); }
    }

    private void sent(JSONObject r) {
        JSONArray s = r.optJSONArray("sent"), al = r.optJSONArray("already"), rf = r.optJSONArray("refused");
        StringBuilder sb = new StringBuilder();
        sb.append(n(s)).append(" sent to ").append(name()).append(".");
        if (n(al) > 0) sb.append("\n").append(n(al)).append(" already sent before (skipped).");
        if (n(rf) > 0) {
            sb.append("\n\nNot sent:");
            for (int i = 0; i < rf.length(); i++) {
                JSONObject x = rf.optJSONObject(i);
                sb.append("\n• ").append(label(x.optString("key"))).append(": ").append(x.optString("reason"));
            }
        }
        new AlertDialog.Builder(a).setTitle(name() + " results").setMessage(sb).setPositiveButton("OK", null).show();
    }

    private static int n(JSONArray x) { return x == null ? 0 : x.length(); }

    /** "r1:A:t3:t7" -> "Pool A: Pat Smith / Lee Jones vs …" */
    private String label(String key) {
        String[] k = key.split(":");
        if (k.length != 4) return key;
        Team x = a.t.byId().get(k[2]), y = a.t.byId().get(k[3]);
        return (k[0].equals("r2") ? "Round 2 " : "") + "Pool " + k[1] + ": " + (x == null ? k[2] : x.label()) + " vs " + (y == null ? k[3] : y.label());
    }

    /** "Sat Nov 14, 2026" or "2026-11-14" -> "2026-11-14"; "" if it can't tell. */
    static String isoDate(String s) {
        if (s == null) return "";
        if (s.matches("\\d{4}-\\d{2}-\\d{2}")) return s;
        for (String f : new String[]{"EEE MMM d, yyyy", "MMM d, yyyy", "EEEE, MMMM d, yyyy", "MMMM d, yyyy", "M/d/yyyy"}) {
            try {
                java.text.SimpleDateFormat in = new java.text.SimpleDateFormat(f, Locale.US);
                in.setLenient(false);
                return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(in.parse(s.trim()));
            } catch (Exception ignored) {}
        }
        return "";
    }
}
