const repo = "https://github.com/cy745/LMusic-KMP";
const cdn = "https://lmusic.lalilu.cn";
const packagesByPlatform = [
  ["windows-x64", "Windows", "Windows-x64-Setup.exe", "x64 · EXE"],
  ["windows-x64-update", "Windows", "Windows-x64.zip", "x64 · 便携 ZIP"],
  ["macos-arm64", "macOS", "macOS-arm64.dmg", "Apple 芯片 · DMG"],
  ["android", "Android", "Android.apk", "Android 7+ · APK"],
  ["linux-x64", "Linux", "Linux-x64.deb", "x64 · DEB"],
];
const names = {
  windows: "Windows",
  macos: "macOS",
  linux: "Linux",
  ios: "iOS",
  android: "Android",
  web: "Web",
};
function sizeOf(bytes) {
  if (!Number.isSafeInteger(bytes) || bytes <= 0)
    throw new Error("Invalid asset size");
  return (bytes / 1e6).toFixed(2) + " MB";
}
export function stableRelease(data, mirror = true) {
  const { version, date, assets, changelog } = data;
  if (
    typeof version !== "string" ||
    typeof date !== "string" ||
    data.schema !== 1 ||
    data.channel !== "stable" ||
    !/^\d+\.\d+\.\d+$/.test(version) ||
    !/^\d{4}-\d\d-\d\d$/.test(date)
  )
    throw new Error("Invalid release");
  const items = packagesByPlatform.flatMap(([key, os, suffix, format]) => {
    const asset = assets[key];
    if (!asset) return [];
    if (key === "windows-x64-update" && asset.portable !== true) return [];
    const name = "LMusic-" + version + "-" + suffix;
    if (asset.name !== name) throw new Error("Unexpected release file");
    const url = mirror
      ? cdn + "/releases/" + version + "/" + name
      : repo + "/releases/download/v" + version + "/" + name;
    return [{ os, name, format, size: sizeOf(asset.size), url }];
  });
  if (!items.length) throw new Error("Missing packages");
  const groups = [
    ["features", "新功能"],
    ["changes", "调整"],
    ["fixes", "问题修复"],
  ]
    .map(([key, title]) => ({
      title,
      entries: changelog[key].map(({ text, platforms }) => {
        if (
          typeof text !== "string" ||
          !text.trim() ||
          !Array.isArray(platforms) ||
          !platforms.length ||
          platforms.some(
            (p) => typeof p !== "string" || !Object.hasOwn(names, p),
          )
        )
          throw new Error("Invalid changelog");
        const all = Object.keys(names).every((key) => platforms.includes(key));
        return {
          text,
          label: all ? "全平台" : platforms.map((p) => names[p]).join("、"),
        };
      }),
    }))
    .filter((group) => group.entries.length);
  return {
    items,
    groups,
    summary:
      typeof data.summary === "string" && /^[^\r\n]{1,160}$/.test(data.summary)
        ? data.summary.trim()
        : "",
    version,
    date: date.replace(/-/, " 年 ").replace(/-/, " 月 ") + " 日",
  };
}
const snapshots = {
  msi: ["Windows", "x64 · MSI"],
  exe: ["Windows", "x64 · EXE"],
  zip: ["Windows", "x64 · 便携 ZIP"],
  dmg: ["macOS", "DMG"],
  apk: ["Android", "APK"],
  deb: ["Linux", "x64 · DEB"],
  ipa: ["iOS", "需自行签名 · IPA"],
};
export function snapshotRelease(data) {
  if (data.tag_name !== "snapshot" || data.draft)
    throw new Error("Invalid snapshot");
  const items = [];
  for (const [ext, [os, format]] of Object.entries(snapshots)) {
    for (const { name, size, state } of data.assets) {
      if (
        (state && state !== "uploaded") ||
        typeof name !== "string" ||
        !/^[\w.-]+$/.test(name) ||
        (ext === "zip" && !/^LMusic-snapshot-[0-9a-f]{7}-Windows-x64-Portable\.zip$/.test(name)) ||
        !name.toLowerCase().endsWith("." + ext)
      )
        continue;
      items.push({
        os,
        name,
        format,
        size: sizeOf(size),
        url: repo + "/releases/download/snapshot/" + name,
      });
    }
  }
  if (!items.length) return null;
  const [first, ...rest] = (data.body || "").trim().split(/\r?\n/);
  const sha = first.match(/^Auto-built from ([a-f0-9]{40})$/i)?.[1] || "";
  const date = data.published_at;
  if (typeof date !== "string" || Number.isNaN(Date.parse(date)))
    throw new Error("Invalid publish date");
  const time = new Intl.DateTimeFormat("zh-CN", {
    timeZone: "Asia/Shanghai",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hourCycle: "h23",
  })
    .format(new Date(date))
    .replaceAll("/", ".");
  return {
    items,
    date,
    time,
    sha,
    subject: sha ? rest.find((s) => s.trim()) || "" : "",
  };
}
export async function loadRelease(snap, request = fetch) {
  const sources = snap
    ? ["https://api.github.com/repos/cy745/LMusic-KMP/releases/tags/snapshot"]
    : [
        cdn + "/stable/latest.json",
        repo + "/releases/latest/download/latest.json",
      ];
  for (const url of sources) {
    try {
      const res = await request(url, {
        headers: { "User-Agent": "LMusic-Releases" },
        signal: AbortSignal.timeout(4000),
      });
      if (res.status === 404 && url === sources.at(-1))
        return { release: null, error: false };
      if (!res.ok) continue;
      const data = await res.json();
      const release = snap
        ? snapshotRelease(data)
        : stableRelease(data, url === sources[0]);
      return { release, error: false };
    } catch {
      // Invalid or unreachable Cloudflare feeds fall through to GitHub.
    }
  }
  return { release: null, error: true };
}
