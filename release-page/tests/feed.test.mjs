import test from "node:test";
import assert from "node:assert/strict";
import { loadRelease, stableRelease, snapshotRelease } from "../lib/feed.mjs";

const repo = "https://github.com/cy745/LMusic-KMP/releases";
const stable = {
  schema: 1,
  channel: "stable",
  version: "1.2.3",
  date: "2026-12-24",
  assets: {
    "windows-x64": {
      name: "LMusic-1.2.3-Windows-x64-Setup.exe",
      size: 49345536,
    },
    "windows-x64-update": { name: "LMusic-1.2.3-Windows-x64.zip", size: 200 },
    "linux-x64": { name: "LMusic-1.2.3-Linux-x64.deb", size: 83430388 },
  },
  changelog: {
    features: [{ text: "新功能说明", platforms: ["windows", "linux"] }],
    changes: [],
    fixes: [],
  },
};
const sha = "abcdef01".repeat(5);
const snapshot = {
  tag_name: "snapshot",
  published_at: "2026-10-29T07:45:22Z",
  body: "Auto-built from " + sha + "\r\nFix artwork",
  assets: [
    { name: "test.ipa", size: 28001234 },
    { name: "test.dmg", size: 54552222 },
    { name: "debug.log", size: 800 },
    { name: "../wrong.apk", size: 123 },
    { name: "partial.exe", size: 0, state: "starter" },
  ],
};
test("release summary is optional and independent of note groups", () => {
  const summary = "播放时可查看歌词。";
  const legacy = stableRelease(stable);
  assert.equal(legacy.summary, "");
  assert.deepEqual(stableRelease({ ...stable, summary }), { ...legacy, summary });
  for (const invalid of [123, "a\nb", "字".repeat(161)]) {
    assert.deepEqual(stableRelease({ ...stable, summary: invalid }), legacy);
  }
});

test("stable shows only available installers and populated note groups", async () => {
  const { release } = await loadRelease(false, async (url) => {
    assert.equal(url, "https://lmusic.lalilu.cn/stable/latest.json");
    return Response.json(stable);
  });
  assert.deepEqual(
    release.items.map((i) => i.os),
    ["Windows", "Linux"],
  );
  assert.equal(release.items[0].size, "49.35 MB");
  assert.equal(
    release.items[1].url,
    "https://lmusic.lalilu.cn/releases/1.2.3/LMusic-1.2.3-Linux-x64.deb",
  );
  assert.deepEqual(release.groups, [
    {
      title: "新功能",
      entries: [{ text: "新功能说明", label: "Windows、Linux" }],
    },
  ]);
});
test("invalid, missing or unreachable mirrors fall back to direct GitHub packages", async () => {
  for (const mirror of [
    () => {
      throw new Error("timeout");
    },
    () => new Response(null, { status: 404 }),
    () => Response.json({ ...stable, channel: "beta" }),
    () => new Response("invalid"),
  ]) {
    const { release } = await loadRelease(false, async (url) =>
      url === repo + "/latest/download/latest.json"
        ? Response.json(stable)
        : mirror(),
    );
    assert.equal(
      release.items[0].url,
      repo + "/download/v1.2.3/LMusic-1.2.3-Windows-x64-Setup.exe",
    );
  }
});
test("reject mismatched filenames, versions and malformed notes", () => {
  for (const patch of [
    { version: "1.2.3-beta.1" },
    { version: "1.2.4" },
    { assets: {} },
    {
      changelog: {
        ...stable.changelog,
        features: [{ text: {}, platforms: [] }],
      },
    },
  ]) {
    assert.throws(() => stableRelease({ ...stable, ...patch }));
  }
});
test("missing release and unavailable service have separate states", async () => {
  for (const snap of [true, false]) {
    for (const status of [404, 503]) {
      assert.deepEqual(
        await loadRelease(snap, async () => new Response(null, { status })),
        { release: null, error: status === 503 },
      );
    }
  }
});
test("Windows ZIP is offered only when explicitly marked portable", () => {
  const data = structuredClone(stable);
  const asset = data.assets["windows-x64-update"];
  assert.ok(!stableRelease(data).items.some((item) => item.name === asset.name));
  asset.portable = true;
  const items = stableRelease(data).items.filter((item) => item.name.endsWith(".zip"));
  assert.equal(items.length, 1);
  assert.match(items[0].format, /便携/);
  assert.equal(items[0].url, "https://lmusic.lalilu.cn/releases/1.2.3/" + asset.name);
});
test("Snapshot links keep the exact CI filenames for all five platforms", () => {
  const names = [
    "Windows-x64-Setup.exe",
    "Windows-x64-Portable.zip",
    "macOS-arm64.dmg",
    "Android.apk",
    "Linux-x64.deb",
    "iOS.ipa",
  ].map((suffix) => `LMusic-snapshot-${sha.slice(0, 7)}-${suffix}`);
  const assets = names.map((name) => ({ name, size: 123 }));
  assets.push({ name: "update.zip", size: 456 });
  const { items } = snapshotRelease({ ...snapshot, assets: assets.reverse() });
  assert.deepEqual(items.map((item) => item.name), names);
  assert.deepEqual(
    items.map((item) => item.url),
    names.map((name) => repo + "/download/snapshot/" + name),
  );
});
test("snapshot uses its own tag, actual commit, published time and completed packages", async () => {
  const { release } = await loadRelease(true, async (url) => {
    assert.equal(
      url,
      "https://api.github.com/repos/cy745/LMusic-KMP/releases/tags/snapshot",
    );
    return Response.json(snapshot);
  });
  assert.equal(release.sha, sha);
  assert.equal(release.subject, "Fix artwork");
  assert.equal(release.time, "2026.10.29 15:45");
  assert.deepEqual(
    release.items.map((i) => i.os),
    ["macOS", "iOS"],
  );
  assert.equal(release.items[0].url, repo + "/download/snapshot/test.dmg");
  assert.match(release.items[1].format, /自行签名/);
  assert.equal(snapshotRelease({ ...snapshot, assets: [] }), null);
  assert.throws(() => snapshotRelease({ ...snapshot, draft: true }));
});
