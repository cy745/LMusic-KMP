const palettes = [
  {
    n: "晨曦",
    sky: ["#0d222a", "#25535c", "#78b5ad", "#ffdeac", "#fff3c9"],
    sun: ["#fffde8", "#ffe7a9"],
    mount: ["#adb8a2", "#69988e", "#437677", "#255259", "#183d47"],
    lake: ["#ffedc7", "#88bdb4", "#2b6466", "#102226"],
    bg: "#0d191c",
    ac: "#92e4cc",
    hi: "#ebf9f6",
    sub: "#c0d9d5",
    mut: "#94b2ad",
    card: "#192c2e",
    line: "#2c4243",
    btn: "#24413e",
    ink: "#11312c",
    s2: "#FFD99C",
  },
  {
    n: "盛夏",
    sky: ["#081c36", "#175498", "#399dda", "#98e4f6", "#edfaf9"],
    sun: ["#fffefa", "#ffefbc"],
    mount: ["#a4dbe7", "#63b0bd", "#277e98", "#175774", "#133756"],
    lake: ["#d4fafa", "#40c8d9", "#0f6a93", "#081d31"],
    bg: "#0b1523",
    ac: "#89dffa",
    hi: "#eef8ff",
    sub: "#bfd6e6",
    mut: "#9fb6cd",
    card: "#16283d",
    line: "#293c51",
    btn: "#223e58",
    ink: "#0f2b41",
    s2: "#9af2de",
  },
  {
    n: "暮色",
    sky: ["#201420", "#503048", "#bb5363", "#ff9d68", "#ffdaa0"],
    sun: ["#fffad3", "#ffcc82"],
    mount: ["#df7764", "#b65358", "#803e51", "#553045", "#342031"],
    lake: ["#ffd296", "#ee7a60", "#a54854", "#341c27"],
    bg: "#1b1215",
    ac: "#ffb39c",
    hi: "#fff0e9",
    sub: "#e4ccc7",
    mut: "#bda6a3",
    card: "#302125",
    line: "#483035",
    btn: "#503034",
    ink: "#4a1e1a",
    s2: "#ffcf88",
  },
  {
    n: "夜航",
    sky: ["#0b0e22", "#1b2251", "#3b4d9e", "#786cca", "#e7a0be"],
    sun: ["#fffdf8", "#c0ddff"],
    mount: ["#a37ac3", "#705aaa", "#48468b", "#272f64", "#192247"],
    lake: ["#e4caff", "#7275d3", "#343f85", "#12182f"],
    bg: "#0f1120",
    ac: "#b1bdff",
    hi: "#eff1ff",
    sub: "#cdd1ed",
    mut: "#a1a7c5",
    card: "#1b2037",
    line: "#313753",
    btn: "#2a345a",
    ink: "#182046",
    s2: "#e3b8fb",
  },
];
export function startLake(sky) {
  const c = sky.getContext("2d", { alpha: false }),
    { sin, cos, PI, round, min, max, pow } = Math,
    tau = 2 * PI,
    clamp = (v) => min(1, max(0, v)),
    cycle = (t) => ((t % 600) + 600) % 600,
    lerp = (a, b, f) => a + (b - a) * f;
  function blend(a, b, f) {
    if (Array.isArray(a)) return a.map((v, i) => blend(v, b[i], f));
    return (
      "#" +
      [1, 3, 5]
        .map((i) =>
          round(
            lerp(
              parseInt(a.slice(i, i + 2), 16),
              parseInt(b.slice(i, i + 2), 16),
              f,
            ),
          )
            .toString(16)
            .padStart(2, "0"),
        )
        .join("")
    );
  }
  let prev = -1,
    colors;
  function tint(t) {
    let tick = round(t * 5) % 3000;
    if (prev === tick) return colors;
    prev = tick;
    let k = Math.floor(tick / 750),
      f = 0.5 - 0.5 * cos((PI * (tick % 750)) / 750),
      a = palettes[k],
      b = palettes[(k + 1) % 4];
    colors = {};
    for (let key in a)
      if (key !== "n") {
        let v = (colors[key] = blend(a[key], b[key], f));
        if (!Array.isArray(v))
          document.documentElement.style.setProperty("--" + key, v);
      }
    return colors;
  }
  let w,
    h,
    s,
    H,
    X,
    m,
    mountains,
    woods,
    stars,
    clouds,
    ripples,
    galaxy,
    mirror;
  function layout() {
    w = max(1, sky.clientWidth);
    h = sky.clientHeight;
    m = matchMedia("(max-width:820px)").matches;
    const d = min(1.75, devicePixelRatio || 1);
    sky.width = round(w * d);
    sky.height = round(h * d);
    c.setTransform(sky.width / w, 0, 0, sky.height / h, 0, 0);
    s = m ? min(w / 700, 0.75) : min(1.16, w / 1440 + 0.02);
    H = round(h * (m ? 0.736 : 0.645));
    X = w * (m ? 0.51 : 0.714);
    let seed = 258901,
      r = () => (seed = (seed * 16807) % 2147483647) / 2147483647;
    mountains = Array.from({ length: 5 }, (_, j) => {
      const mid = X + (j % 2 ? 1 : -1) * (30 + r() * 64) * s,
        p = new Path2D();
      p.moveTo(0, H + 1);
      for (let i = 0; i <= Math.ceil(w / (5 * s)); i++) {
        let x = min(w, i * 5 * s),
          t = (x - mid) / s,
          d = min(1, Math.abs(t) / (m ? 397 : 505));
        let y =
          H -
          s *
            ((4 - j) * 15 +
              4 +
              152 *
                d *
                (0.58 +
                  0.2 * cos(t / 60 + j * 4) +
                  0.13 * cos(t / 24 + j) +
                  0.05 * sin(t / 9 + j * 7)) *
                (1 - j * 0.096) +
              5 * sin(t / 21) +
              3 * sin(t / 7) +
              r() * 4);
        p.lineTo(x, min(H, y));
      }
      p.lineTo(w, H + 1);
      p.closePath();
      return p;
    });
    woods = Array.from({ length: 3 }, (_, j) => {
      let p = new Path2D();
      for (let side of [0, 1]) {
        const L =
            (side ? w - X : X) * (side ? 0.71 : 0.79) * [0.62, 0.75, 1.03][j],
          edge = (t) =>
            H +
            s *
              (6 +
                j * 35 +
                t * (j === 2 ? 155 : 48) +
                t ** 4 * 124 +
                6 * sin(t * 17 + j * 3) +
                2 * sin(t * 57)),
          at = (t) => (side ? w - t * L : t * L);
        p.moveTo(at(side), h);
        for (let z = 0; z <= 80; z++) {
          let f = side ? 1 - z / 80 : z / 80;
          p.lineTo(at(f), edge(f));
        }
        p.lineTo(at(1 - side), h);
        p.closePath();
        for (let z = 0; z < 69; z++) {
          let t = r(),
            a =
              ((0.23 + r() ** 2) * (1 - t) ** 1.2 * [70, 135, 211][j] + 4) * s,
            x = at(t),
            y = edge(t) + 2;
          p.moveTo(x, y - a);
          for (let [u, v] of [
            [0.105, 0.38],
            [0.054, 0.34],
            [0.15, 0.62],
            [0.093, 0.57],
            [0.195, 0.85],
            [0.13, 0.8],
            [0.22, 1.06],
            [-0.23, 1.06],
            [-0.13, 0.8],
            [-0.195, 0.86],
            [-0.084, 0.54],
            [-0.15, 0.62],
            [-0.053, 0.35],
            [-0.11, 0.4],
          ])
            p.lineTo(x + u * 0.78 * a, y + (v - 1) * a);
          p.closePath();
        }
      }
      return p;
    });

    mirror = document.createElement("canvas");
    mirror.width = round(w * min(d, 1.25));
    mirror.height = round((H * mirror.width) / w);
    stars = Array.from({ length: m ? 145 : 386 }, (_, i) => [
      r() * w,
      (m ? H - 330 * s : 65) + r() * (m ? 270 * s : H * 0.75 - 50),
      (0.35 + r() ** 2 * 1.3) * s,
      i % 15 === 0,
      r() * tau,
      60 + round(90 * r()),
      r(),
    ]);
    galaxy = document.createElement("canvas");
    galaxy.width = w;
    galaxy.height = H;
    let g = galaxy.getContext("2d");
    for (let i = 0; i < 4200; i++) {
      const t = r(),
        dx = r() + r() + r() - 1.5,
        v = (m ? H - 335 * s : 0) + t * (m ? 335 * s : H),
        u = X + s * (323 - t * 620 + dx * 150 + 18 * sin(t * 15));
      if (i % 70 === 0) {
        let radius = (28 + r() * 75) * s,
          halo = g.createRadialGradient(u, v, 0, u, v, radius);
        halo.addColorStop(0, i % 3 ? "#69bcff21" : "#fac4ff20");
        halo.addColorStop(1, "#bcaeff00");
        g.fillStyle = halo;
        g.fillRect(u - radius, v - radius, 2 * radius, 2 * radius);
      } else {
        g.fillStyle = i % 2 ? "#f6edff" : "#bcdfff";
        g.globalAlpha = r() * 0.74;
        g.fillRect(u, v, r() * 1.5 * s, 0.9 * s);
        g.globalAlpha = 1;
      }
    }
    clouds = Array.from({ length: 16 }, (_, i) => {
      const path = new Path2D();
      path.moveTo(-1, 0);
      let y = 0;
      for (let j = -20; j <= 20; j++) {
        y = y * 0.7 + r() * 0.3;
        path.lineTo(j / 20, -(0.1 + 1.7 * y) * (1 - Math.abs(j / 20)) ** 1.2);
      }
      path.lineTo(0.28, 0.09);
      path.lineTo(-0.55, 0.05);
      path.closePath();
      return [
        r(),
        H - (56 + r() * 232) * s,
        (60 + r() * 156) * s,
        (6 + r() * 24) * s,
        r() * 0.34 + 0.19,
        r() * tau,
        path,
        3 + (i % 5),
      ];
    });
    ripples = Array.from({ length: m ? 440 : 760 }, (_, i) => {
      const y = r() ** 1.54 * 260;
      return [
        r(),
        y,
        (1 + r() ** 2 * 34) * (0.42 + y / 190),
        (0.4 + r() * 1.8) * (0.5 + y / 150),
        r() * tau,
        round(61 + r() * 80),
        i % 3,
      ];
    });
  }
  function gradient(x, y, u, v, rows) {
    let g = c.createLinearGradient(x, y, u, v);
    for (let [at, col] of rows) g.addColorStop(at, col);
    return g;
  }
  function rect(color, x = 0, y = 0, a = w, b = h) {
    c.fillStyle = color;
    c.fillRect(x, y, a, b);
  }
  function glow(x, y, r, col) {
    let g = c.createRadialGradient(x, y, 0, x, y, r);
    g.addColorStop(0, col);
    g.addColorStop(1, col.slice(0, 7) + "00");
    rect(g, x - r, y - r, 2 * r, 2 * r);
  }
  function poly(color, pts) {
    c.fillStyle = color;
    c.beginPath();
    for (let [x, y] of pts) c.lineTo(x, y);
    c.closePath();
    c.fill();
  }

  function streak(x, y, width, height, col) {
    c.fillStyle = col;
    c.beginPath();
    c.moveTo(x - width, y);
    c.quadraticCurveTo(x - width * 0.2, y - height, x + width, y);
    c.quadraticCurveTo(x + width * 0.12, y + height, x - width, y);
    c.fill();
  }
  function spark(x, y, r, col) {
    c.fillStyle = col;
    c.beginPath();
    c.moveTo(x, y - r);
    for (let [dx, dy] of [
      [0.68, 0],
      [0, 1],
      [-0.68, 0],
      [0, -1],
    ])
      c.quadraticCurveTo(x, y, x + r * dx, y + r * dy);
    c.fill();
  }
  function disk(x, y, r, color) {
    c.beginPath();
    c.arc(x, y, r, 0, tau);
    c.fillStyle = color;
    c.fill();
  }
  function sun(x, y, r, p, alpha, a, day) {
    if (alpha <= 0) return;
    c.save();
    c.translate(x, y);
    c.globalAlpha = alpha;
    const haze = blend("#ff9d53", "#fff6da", day);
    glow(0, 0, 3.55 * r, haze + "93");
    glow(0, 0, 1.9 * r, "#ffeb9778");
    glow(0, 0, 1.22 * r, "#ffffc59c");
    disk(
      0,
      0,
      r,
      gradient(0, -r, 0, r, [
        [0, "#fffdea"],
        [0.39, blend("#ffeaa2", "#fffde6", day)],
        [0.8, blend("#ffad69", "#fff8d1", day)],
        [1, blend("#ff9154", "#ffeaae", day)],
      ]),
    );
    // Fine strands of mist drift in front of the lower limb.
    c.scale(r, r);
    for (const [cx, cy, len, width, f] of [
      [-0.82, 0.17, 0.9, 0.036, 6],
      [-0.98, 0.24, 0.56, 0.012, 6],
      [0.86, 0.47, 1.03, 0.041, 4],
      [0.63, 0.51, 0.52, 0.014, 4],
    ]) {
      c.globalAlpha = alpha * (0.56 - 0.32 * day);
      let u = cx + sin(f * a) * 0.34;
      streak(
        u,
        cy,
        len,
        width,
        gradient(u - len, 0, u + len, 0, [
          [0, "#fff6dc00"],
          [0.5, "#fff7de"],
          [1, "#fff9df00"],
        ]),
      );
    }
    c.restore();
  }
  function crescent(x, y, r, alpha, a) {
    if (alpha <= 0) return;
    c.save();
    c.translate(x, y);
    c.globalAlpha = alpha;
    glow(-0.28 * r, 0.28 * r, 3.6 * r, "#94acff4c");
    glow(-0.34 * r, 0.4 * r, 1.85 * r, "#c1dbff69");
    c.save();
    c.rotate(-0.71);
    // Earthshine fades into the sky. An elliptical terminator keeps both tips fine.
    disk(
      0,
      0,
      r,
      gradient(-r, 0, r, 0, [
        [0, "#cbdcffb8"],
        [0.32, "#b8caff82"],
        [0.54, "#879ce447"],
        [1, "#9faef20a"],
      ]),
    );
    c.beginPath();
    c.arc(0, 0, r, PI / 2, 1.5 * PI);
    c.ellipse(0, 0, 0.38 * r, r, 0, -PI / 2, -1.5 * PI, true);
    c.closePath();
    c.fillStyle = gradient(0, -r, 0, r, [
      [0, "#cddcff"],
      [0.36, "#fffdf1"],
      [0.64, "#f0f9ff"],
      [1, "#b5cbfa"],
    ]);
    c.fill();
    c.restore();
    c.scale(r, r);
    for (let [u, v, l, b] of [
      [0.6, 0.59, 1.35, 0.037],
      [0.82, 0.67, 1.66, 0.018],
      [-0.85, -0.18, 0.86, 0.023],
    ]) {
      u += 0.53 * sin(6 * a);
      streak(
        u,
        v,
        l,
        b,
        gradient(u - l, 0, u + l, 0, [
          [0, "#cfdfff00"],
          [0.5, "#e4f4ffaf"],
          [1, "#bccfff00"],
        ]),
      );
    }
    c.restore();
  }
  function air(p, a, night, day) {
    c.globalAlpha = night ** 2;
    c.drawImage(galaxy, 8 * s * sin(a * 3), 0);
    c.globalAlpha = 1;
    c.fillStyle = "#fffaed";
    for (let [u, v, r, sp, ph, f, z] of stars) {
      let alpha = clamp((0.21 + 0.89 * night - 0.33 * day - z) * 5);
      if (!alpha) continue;
      c.globalAlpha = alpha * (0.71 + 0.28 * sin(a * f + ph));
      c.beginPath();
      c.arc(u, v, r, 0, tau);
      c.fill();
      if (sp) spark(u, v, 5 * r, "#fffaed");
    }
    for (let i = 0; i < 3; i++) {
      let phase = (((a / tau) * 30 + i * 0.34) % 1) * 10;
      if (phase > 1) continue;
      let u = X + s * ((i === 1 ? 278 : i === 2 ? 80 : -53) - phase * 235),
        v = H - s * ((i === 1 ? 290 : i === 2 ? 242 : 306) - phase * 115);
      c.globalAlpha = sin(phase * PI) * (0.21 + 0.79 * night) * (1 - day);
      poly(
        gradient(u, v, u + 122 * s, v - 60 * s, [
          [0, "#fffee5"],
          [1, "#fffee500"],
        ]),
        [
          [u, v],
          [u + 122 * s, v - 60 * s],
          [u + 1, v + 2.4 * s],
        ],
      );
      glow(u, v, 6 * s, "#fffacd");
    }
    c.globalAlpha = 1;
  }
  function cloudsAndBirds(p, a, night, day) {
    for (let [u, v, l, b, opacity, phi, path, f] of clouds) {
      let cx = ((u + (a / tau) * f) % 1) * (w + 2 * l) - l;
      c.save();
      c.translate(cx, v + 6 * sin(a * 6 + phi) * s);
      c.scale(l, b * (1 + 0.2 * sin(a * 10 + phi)));
      c.globalAlpha = opacity * (1 - night * 0.79);
      c.fillStyle = gradient(0, -1, 0, 0.09, [
        [0, p.sun[0] + "10"],
        [0.87, p.sun[0] + "b0"],
        [1, p.sun[0]],
      ]);
      c.fill(path);
      c.fillRect(-0.42, 0.24, 1.09, 0.043);
      c.fillRect(-0.85, 0.41, 0.59, 0.023);
      c.restore();
    }
    for (let [dx, dy, z] of [
      [-85, 26, 15],
      [-43, 12, 12],
      [0, 0, 17],
      [-33, -22, 10],
      [-58, -38, 7],
    ]) {
      let pass = ((a / tau) * 13 + 0.42) % 1;
      let u = X + (dx + 930 * pass - 447) * s,
        v = H - (186 + dy + 44 * sin(a * 13) + sin(a * 44 + dx) * 4) * s,
        b = z * s,
        f = (0.18 + 0.44 * sin(a * 381 + dx)) * b;
      c.globalAlpha =
        clamp(0.52 + 0.38 * day - night * 1.2) * clamp(min(pass, 1 - pass) * 6);
      c.beginPath();
      c.moveTo(u - b, v - f);
      c.quadraticCurveTo(u - 3 * s, v - f - 3 * s, u, v);
      c.quadraticCurveTo(u + 4 * s, v - f - 4 * s, u + b, v - f);
      c.quadraticCurveTo(u + 4 * s, v - 2 * s, u, v + 2 * s);
      c.fillStyle = p.mount[4];
      c.fill();
    }
    c.globalAlpha = 1;
  }

  function water(p, a, lamp) {
    const { x, u, r, alpha, lunar } = lamp;
    const span = h - H,
      depth = 0.57,
      focus = max(0, u * depth),
      light = alpha * clamp((u + 7) / 90),
      warm = lunar ? "#b6eaff" : p.sun[1],
      white = lunar ? "#e4f5ff" : "#ffffdd";
    rect(
      gradient(
        0,
        H,
        0,
        h,
        p.lake.map((col, i) => [[0, 0.23, 0.56, 1][i], col]),
      ),
      0,
      H,
      w,
      span,
    );
    const g = mirror.getContext("2d"),
      density = mirror.height / H,
      px = sky.height / h;
    g.drawImage(
      sky,
      0,
      0,
      sky.width,
      (sky.height * H) / h,
      0,
      0,
      mirror.width,
      mirror.height,
    );
    c.save();
    c.beginPath();
    c.rect(0, H, w, span);
    c.clip();
    c.translate(0, H);
    // Mirror the actual mountains and light through moving, perspective-spaced facets.
    c.save();
    c.scale(1, -1);
    for (let y = 0; y < span;) {
      let d = y / s,
        size = max(1, round(s * (0.96 + d * 0.014) * px)) / px,
        k = 8 * Math.sqrt(d + 3),
        phase = k - 109 * a,
        dx =
          (sin(phase) +
            0.52 * sin(k * 2.1 - 62 * a) +
            0.65 * cos(k * 4.4 + 89 * a)) *
          (2 + d * 0.11) *
          s,
        dy =
          (cos(k * 1.1 - 76 * a) + sin(k * 2.34 + 49 * a) * 0.5) *
          (2 + d * 0.064) *
          s,
        sy = mirror.height - (y / depth + dy + size / depth) * density;
      c.globalAlpha = 0.66 - 0.39 * clamp(y / span);
      if (sy < mirror.height && sy > 0)
        c.drawImage(
          mirror,
          0,
          sy,
          mirror.width,
          (size * density) / depth,
          dx,
          -y - size,
          w,
          size,
        );
      y += size;
    }
    c.restore();
    const length = 53 + focus * 0.42;
    c.save();
    c.translate(x, s * focus);
    c.scale(1, length / 104);
    c.globalAlpha = light * 0.75;
    glow(0, 0, (r + 56) * s, warm + "ee");
    c.restore();
    for (let [z, y, l, b, ph, f, j] of ripples) {
      let v = y * s;
      if (v > span) continue;
      let wave = sin(a * f + ph + y * 0.19),
        shift = cos(a * f + ph),
        k = clamp(1 - y / 288);
      if (j === 0) {
        c.globalAlpha = (0.12 + 0.15 * shift * shift) * k;
        streak(
          z * w + 10 * s * wave,
          v + 1.6 * s * shift,
          l * s * 1.7,
          b * s * 1.2,
          ph < 3 ? p.mount[4] : p.lake[0],
        );
        continue;
      }
      let dist = (y - focus) / length,
        fall = Math.exp(-dist * dist * 1.8),
        width = (r * (lunar ? 0.61 : 0.86) + y * 0.28) * (0.35 + 0.65 * fall);
      let offset = z * 2 - 1,
        side = offset * width,
        bright = (1 - offset * offset) * (0.13 + 0.87 * fall) * light;
      if (bright < 0.025) continue;
      let u =
          x + (side + sin(y * 0.63 - a * 100) * (y * 0.035 + 3) + wave * 7) * s,
        vv = v + shift * (1.3 + y * 0.006) * s;
      c.globalAlpha = min(1, bright * (0.71 + 0.48 * wave));
      streak(
        u,
        vv,
        l * s * (0.84 + 0.34 * wave),
        b * s * 1.6,
        j === 1 ? warm : white,
      );
      if (f % 13 === 0 && wave > 0.47) {
        c.globalAlpha = bright * (wave - 0.47) * 1.8;
        spark(u, vv, (2.2 + 5 * wave) * s, white);
      }
    }
    c.restore();
  }
  function hull(p, a, night) {
    const flutter = sin(a * 186);
    c.fillStyle = p.bg;
    c.beginPath();
    c.moveTo(-40, -13);
    c.quadraticCurveTo(0, -8, 41, -13);
    c.lineTo(30, -2);
    c.quadraticCurveTo(6, 3, -28, -1);
    c.fill();
    poly(p.sun[1], [
      [-39, -13],
      [41, -14],
      [37, -11],
      [-36, -11],
    ]);
    rect(p.mount[4], 0, -95, 2.6, 84);
    poly("#ff7856", [
      [1, -95],
      [-21, -90 + flutter * 2],
      [1, -85],
    ]);
    c.fillStyle = gradient(-32, -40, 0, -40, [
      [0, "#ffbf75"],
      [0.6, "#fff0bc"],
      [1, "#fffdec"],
    ]);
    c.beginPath();
    c.moveTo(-2, -85);
    c.quadraticCurveTo(-29 + flutter * 2, -48, -32, -18);
    c.quadraticCurveTo(-15, -23, -2, -18);
    c.fill();
    poly("#cc7b4e80", [
      [-2, -85],
      [-9, -58],
      [-3, -19],
    ]);
    c.fillStyle = gradient(5, -16, 31, -35, [
      [0, "#f6ad6a"],
      [1, "#fff7d6"],
    ]);
    c.beginPath();
    c.moveTo(5, -72);
    c.quadraticCurveTo(12, -39 + flutter, 33, -19);
    c.lineTo(5, -18);
    c.fill();
    for (let i = -2; i <= 2; i++) {
      rect("#ffdca0", i * 9, -8, 3, 2);
    }
    if (night > 0) {
      c.globalAlpha *= night;
      glow(1, -93, 16, "#ffd892c9");
      spark(1, -93, 4, "#fff5d0");
      glow(-29, -14, 13, "#ffbd68");
      rect("#fffcdf", -30, -17, 3, 4);
    }
  }
  function sail(p, a, q, night) {
    let path = 11 * a + q - 0.49,
      vel = cos(path),
      dir = vel / Math.sqrt(vel * vel + 0.042),
      x = X + w * (m ? 0.235 : 0.142) * sin(path),
      y =
        H +
        s *
          ((m ? 93 : 103) +
            20 * cos(path) +
            3 * sin(a * 133) +
            1.3 * sin(a * 78)),
      scale = s * (0.93 + 0.13 * cos(path)),
      tilt = 0.054 * sin(a * 99) + 0.019 * sin(a * 137) - 0.055 * dir;
    c.save();
    c.translate(x, y);
    c.scale(scale, scale);
    for (let i = 0; i < 26; i++) {
      let t = i / 26,
        r = sin(a * 133 - i * 3),
        width = 34 * (1 - 0.8 * t);
      c.globalAlpha = (1 - t) * 0.48;
      streak(
        r * (3 + 10 * t),
        i * 2.2 + 3,
        width * (1 + 0.25 * r),
        2.9,
        i < 4 ? p.bg : "#ffecca",
      );
    }
    for (let i = 0; i < 52; i++) {
      let v = (i / 52 + (a * 35) / tau) % 1;
      c.globalAlpha = 0.72 * (1 - v) * Math.abs(dir);
      streak(
        -dir * (26 + v * 126),
        v * 17 * (i % 2 ? 1 : -0.64) + sin(i * 4) * 3,
        8 + sin(i * 3) * 6,
        1.7,
        p.sun[0],
      );
    }
    c.globalAlpha = 0.9;
    streak(0, 1, 55, 2.5, p.sun[0]);
    c.globalAlpha = 1;
    c.rotate(tilt);
    hull(p, a, night);
    c.restore();
  }
  function draw(t, life) {
    let p = tint(t),
      q = (t * tau) / 600,
      a = (life * tau) / 600,
      day = sin(q),
      night = clamp(-day),
      summer = clamp(day);
    const top = m ? min(227, (H - 287) / s - 68) : min(298, (H - 112) / s - 69);
    const up = 122 + (top - 122) * day - 365 * night * night,
      moon = top - 470 * (1 - night);
    const x = X - w * (m ? 0.184 : 0.114) * cos(q),
      mx = X + w * (m ? 0.183 : 0.139) * cos(q),
      R = 97 - 37 * summer,
      MR = 59,
      sa = clamp((up + 7) / 65),
      ma = clamp((moon - 10) / 64);
    rect(
      gradient(
        0,
        0,
        0,
        H,
        p.sky.map((col, i) => [
          (m ? [0, 0.48, 0.71, 0.9, 1] : [0, 0.29, 0.58, 0.86, 1])[i],
          col,
        ]),
      ),
      0,
      0,
      w,
      H,
    );
    air(p, a, night, summer);
    sun(x, H - up * s, R * s, p, sa, a, summer);
    crescent(mx, H - moon * s, MR * s, ma, a);
    cloudsAndBirds(p, a, night, summer);
    mountains.forEach((path, i) => {
      let color = p.mount[i];
      c.fillStyle = gradient(0, H - s * (214 - i * 37), 0, H, [
        [0, color],
        [1, blend(color, p.sky[3], i === 4 ? 0.015 : 0.18)],
      ]);
      c.fill(path);
      if (i === 1 || i === 3) {
        c.save();
        c.clip(path);
        c.globalAlpha = 0.27 * (1 - night);
        glow(x, H - 68 * s, 241 * s, p.sun[1]);
        c.restore();
      }
    });
    water(
      p,
      a,
      sa >= ma
        ? { x, u: up, r: R, alpha: sa, lunar: false }
        : { x: mx, u: moon, r: MR, alpha: ma, lunar: true },
    );
    sail(p, a, q, night);
    woods.forEach((path, i) => {
      c.fillStyle = [p.mount[4], p.lake[3], p.bg][i];
      c.fill(path);
    });
    let bg = p.bg;
    rect(
      m
        ? gradient(0, 0, 0, 355, [
            [0, bg + "93"],
            [0.66, bg + "98"],
            [1, bg + "00"],
          ])
        : gradient(0, 0, w * 0.664, 0, [
            [0, bg + "f3"],
            [0.36, bg + "df"],
            [0.59, bg + "b7"],
            [0.97, bg + "00"],
          ]),
    );
    rect(
      gradient(0, H + (m ? 98 : 123) * s, 0, h, [
        [0, bg + "00"],
        [0.52, bg + "b7"],
        [1, bg],
      ]),
    );
  }

  // One unit on the original 600-unit orbit equals 2.4 local minutes.
  // Ambient animation has its own clock so a real day never slows the boat.
  const reduce = matchMedia("(prefers-reduced-motion: reduce)");
  function phase(minutes) {
    return cycle((minutes - 360) / 2.4);
  }
  function localPhase() {
    const d = new Date();
    return phase(
      d.getHours() * 60 +
        d.getMinutes() +
        d.getSeconds() / 60 +
        d.getMilliseconds() / 60000,
    );
  }
  let life = 0,
    last = 0,
    id = 0;
  function frame(now) {
    if (now - last >= 32) {
      life = cycle(life + (now - last) / 1000);
      last = now;
      draw(localPhase(), life);
    }
    id = requestAnimationFrame(frame);
  }
  function refresh() {
    cancelAnimationFrame(id);
    if (document.hidden) return;
    last = performance.now();
    draw(localPhase(), life);
    if (!reduce.matches) id = requestAnimationFrame(frame);
  }
  document.addEventListener("visibilitychange", refresh);
  reduce.addEventListener("change", refresh);
  const timer = setInterval(() => {
    if (reduce.matches && !document.hidden) draw(localPhase(), life);
  }, 10000);
  function resize() {
    layout();
    refresh();
  }
  window.addEventListener("resize", resize);
  layout();
  refresh();
  return () => {
    clearInterval(timer);
    cancelAnimationFrame(id);
    document.removeEventListener("visibilitychange", refresh);
    reduce.removeEventListener("change", refresh);
    window.removeEventListener("resize", resize);
  };
}
