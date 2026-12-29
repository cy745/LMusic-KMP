import React, { useEffect, useRef, useState } from "react";
import Head from "next/head";
import { startLake } from "../lib/lake.mjs";
import { loadRelease } from "../lib/feed.mjs";

export async function getServerSideProps({ req, res, resolvedUrl }) {
  const path = resolvedUrl.split("?")[0];
  const legacy =
    req.headers.host?.split(":")[0].toLowerCase() === "snapshot.lalilu.cn";
  const snap = path === "/snapshot" || (path === "/" && legacy);
  const { release, error } = await loadRelease(snap);
  res.setHeader(
    "Cache-Control",
    release ? "public, s-maxage=60, stale-while-revalidate=120" : "no-store",
  );
  return {
    props: {
      snap, release, error, stablePath: legacy ? "/release" : "/",
      policyRevision: process.env.POLICY_REVISION || "main",
    },
  };
}

const repo = "https://github.com/cy745/LMusic-KMP";
const shapes = {
  Windows:
    "M1 3l9.7-1.3V11H1zm11-1.5L23 0v11H12zM1 12.3h9.7V22L1 20.7zm11 0h11V24l-11-1.7z",
  macOS:
    "M16.8 1Q17 5 12 6Q12 2 16.8 1M12 7C16 5 19 6 20.5 8Q15.7 13 21.6 16.3Q19 24 15.6 22.8Q12.5 21.5 10 22.8C4 25 0 11 5 7.6Q7.4 5.3 12 7",
  Android: "M2 17a10 10 0 0 1 20 0zM6.5 9 4 5M17.5 9 20 5M7.5 13h.1M16.5 13h.1",
  Linux: "M3 4h18v16H3zM7 9l3 3-3 3m6 0h4",
  iOS: "M16.8 1Q17 5 12 6Q12 2 16.8 1M12 7C16 5 19 6 20.5 8Q15.7 13 21.6 16.3Q19 24 15.6 22.8Q12.5 21.5 10 22.8C4 25 0 11 5 7.6Q7.4 5.3 12 7",
  download: "M12 2V15M6.5 10l5.5 5.5 5.5-5.5M3 15v4q0 2 2 2h14q2 0 2-2v-4",
  out: "M5 19L19 5M5 5H19V19",
  down: "M4 8l8 8 8-8",
  right: "M4 12h16M14 6l6 6-6 6",
};
function Icon({ name }) {
  const solid = ["Windows", "macOS", "iOS"].includes(name);
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      fill={solid ? "currentColor" : "none"}
      stroke={solid ? "none" : "currentColor"}
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d={shapes[name]} />
    </svg>
  );
}
const logo = <img className="logo" alt="" src="/logo.png" />;
const brand = (
  <a className="brand" href="#home">
    {logo}LMusic
  </a>
);
function Packages({ items, snap }) {
  const [mobile, setMobile] = useState(false);
  useEffect(() => {
    const query = matchMedia("(max-width:820px)");
    const update = () => setMobile(query.matches);
    update();
    query.addEventListener("change", update);
    return () => query.removeEventListener("change", update);
  }, []);
  const ordered = mobile
    ? [...items].sort(
        (a, b) => Number(b.os === "Android") - Number(a.os === "Android"),
      )
    : items;
  return (
    <div className="packages">
      {ordered.map(({ os, name, format, size, url }) => (
        <a
          key={name}
          className="card"
          href={url}
          title={name}
          aria-label={`下载 ${os} ${format}，${size}`}
        >
          <Icon name={os} />
          <div>
            <strong>{os}</strong>
            {snap && <p className="filename">{name}</p>}
            <p>
              {format}
              <span className="size"> · {size}</span>
            </p>
            {name.endsWith(".zip") && <p>全部解压后运行 Player.exe</p>}
          </div>
          <i>
            <Icon name="download" />
            {snap && <span>下载</span>}
          </i>
        </a>
      ))}
    </div>
  );
}
function Changes({ release }) {
  return (
    <section className="changes" id="changes">
      <div>
        <h2>本次更新</h2>
        <div className="version">
          <div className="art">{logo}</div>
          <div>
            <h3>LMusic {release.version}</h3>
            <p>{release.date}发布</p>
          </div>
        </div>
        <a className="all flex" href={repo + "/releases"}>
          全部发布记录 <Icon name="out" />
        </a>
      </div>
      <div className="logs">
        {release.summary && <p>{release.summary}</p>}
        {release.groups.map(({ title, entries }) => {
          const common = entries.every(
            (item) => item.label === entries[0].label,
          );
          return (
            <React.Fragment key={title}>
              <h3>
                {title}
                {common && <span>{entries[0].label}</span>}
              </h3>
              <ul>
                {entries.map(({ text, label }, i) => (
                  <li key={i}>
                    {!common && <span>{label}</span>}
                    {text}
                  </li>
                ))}
              </ul>
            </React.Fragment>
          );
        })}
      </div>
    </section>
  );
}
export default function ReleasePage({ snap, release, error, stablePath, policyRevision }) {
  const sky = useRef(null);
  useEffect(() => startLake(sky.current), []);
  const heading = snap ? "下载测试包" : "下载 LMusic";
  const github =
    repo +
    "/releases" +
    (snap ? "/tag/snapshot" : release ? "/tag/v" + release.version : "");
  const other = snap ? stablePath : "/snapshot";
  const hasNotes = !!release?.groups?.length;
  const versionLabel = snap
    ? (release ? "开发预览版" : "暂无测试包")
    : (release ? "LMusic " + release.version : "正式版尚未发布");
  return (
    <div className={snap ? "snap" : "stable"}>
      <Head>
        <title>{snap ? "LMusic · Snapshot" : "LMusic · 正式版"}</title>
        <link rel="icon" href="/logo.png" />
        <meta
          name="description"
          content={
            snap
              ? "LMusic 开发预览版与最新构建信息"
              : "下载 LMusic 跨平台本地音乐播放器，查看正式版更新日志。"
          }
        />
      </Head>
      <header className="hero" id="home">
        <canvas id="sky" aria-hidden="true" ref={sky}></canvas>
        <nav className="wrap">
          {brand}
          <div className="links">
            <a href={stablePath} aria-current={!snap ? "page" : undefined}>
              正式版
            </a>
            <a href="/snapshot" aria-current={snap ? "page" : undefined}>
              Snapshot
            </a>
            <a
              className="git flex"
              href={repo}
              target="_blank"
              rel="noopener"
              aria-label="GitHub"
            >
              <svg viewBox="0 0 24 24" fill="currentColor">
                <path d="M12 1A11.3 11.3 0 0 0 8.4 23c.56.1.77-.25.77-.54v-2.1c-3.15.69-3.81-1.34-3.81-1.34-.52-1.32-1.27-1.67-1.27-1.67-1.03-.71.08-.7.08-.7 1.14.09 1.74 1.17 1.74 1.17 1.01 1.73 2.66 1.23 3.31.94.11-.73.4-1.23.72-1.52-2.51-.28-5.16-1.26-5.16-5.6 0-1.24.45-2.26 1.17-3.05-.12-.29-.5-1.44.12-3 0 0 .95-.31 3.11 1.16 1.8-.5 3.87-.5 5.66 0 2.16-1.47 3.11-1.16 3.11-1.16.62 1.56.24 2.71.12 3 .72.79 1.17 1.81 1.17 3.05 0 4.35-2.65 5.31-5.17 5.59.41.35.77 1.04.77 2.1v3.13c0 .3.21.65.78.54A11.3 11.3 0 0 0 12 1Z" />
              </svg>
              <span>GitHub</span>
            </a>
          </div>
        </nav>
        <div className="wrap">
          <div className="intro">
            <div className="tag">
              <svg
                viewBox="0 0 27 24"
                fill="none"
                stroke="currentColor"
                strokeWidth="2.7"
                strokeLinecap="round"
              >
                <path d="M2 9v6m4.5-9v12M11 2v20m4.5-15v10M20 4.5v15M24.5 9v6" />
              </svg>
              <span>{error ? "暂时无法获取版本信息" : versionLabel}</span>
            </div>
            <h1>
              {snap ? (
                "Snapshot"
              ) : (
                <>
                  你的音乐，<em>随身听</em>
                </>
              )}
            </h1>
            <p>
              {snap
                ? "开发版可能崩溃或丢失数据，请先备份"
                : "开源的跨平台本地音乐播放器"}
            </p>
            <div className="actions">
              {release ? (
                <a href="#download" className="btn main">
                  <Icon name="download" />
                  {heading}
                </a>
              ) : (
                <a
                  className="btn main"
                  href={repo + "/releases"}
                  target="_blank"
                  rel="noopener"
                >
                  查看 GitHub <Icon name="out" />
                </a>
              )}
              {hasNotes ? (
                <a className="btn" href="#changes">
                  本次更新 <Icon name="down" />
                </a>
              ) : (
                <a className="btn" href={other}>
                  {snap ? "返回正式版" : "Snapshot"} <Icon name="right" />
                </a>
              )}
            </div>
          </div>
        </div>
      </header>
      <main className="wrap">
        {snap && release && (
          <div className="build">
            <div className="flex">
              {release.sha ? (
                <a href={repo + "/commit/" + release.sha}>
                  {release.sha.slice(0, 7)} <Icon name="out" />
                </a>
              ) : (
                "Snapshot"
              )}
              <time dateTime={release.date}>发布于 {release.time}</time>
            </div>
            {release.subject && <p>{release.subject}</p>}
          </div>
        )}
        <section className="downloads" id="download">
          <div className="top">
            <h2>{heading}</h2>
            <a
              className="flex"
              target="_blank"
              rel="noopener"
              href={release ? github : repo + "/releases"}
            >
              GitHub Releases <Icon name="out" />
            </a>
          </div>
          {release ? (
            <Packages items={release.items} snap={snap} />
          ) : (
            <p className="empty">
              {error
                ? "暂时无法获取版本信息，请稍后重试或前往 GitHub Releases。"
                : snap
                  ? "暂无可下载的测试包。"
                  : "正式版尚未发布。"}
            </p>
          )}
        </section>
        {hasNotes && <Changes release={release} />}
      </main>
      <footer className="flex wrap">
        {brand}
        <a className="policy" href={`${repo}/blob/${policyRevision}/CODE_SIGNING.md`}>
          Code signing policy
        </a>
        <div className="flex">
          <a href={other}>{snap ? "正式版" : "Snapshot"}</a>
          <a href="#home">回到顶部 ↑</a>
        </div>
      </footer>
    </div>
  );
}
