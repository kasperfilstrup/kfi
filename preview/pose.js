// Stick-figure pose engine. This exact logic is ported 1:1 to Kotlin (FigureRenderer.kt).
//
// World units are metres, x to the right, y up, floor at y = 0, figure faces +x.
// A pose is IK-driven: hands and feet are explicit contact targets, so they never
// "swim" off the floor; elbows and knees are solved with 2-bone IK.
//
// Pose fields (short keys keep exercises.json small):
//   h  : [x,y]       hip joint
//   t  : degrees     direction hip -> neck (90 = up, 0 = forward, 180 = backward)
//   hd : degrees     direction neck -> head centre (defaults to t)
//   hn / hf : [x,y]  near / far hand targets (hf defaults to hn)
//   fn / ff : [x,y,a] near / far ANKLE targets, a = foot direction in degrees (default 0)
//   d  : number      relative duration of the segment that STARTS at this pose (default 1)

export const L = { torso: 0.50, neck: 0.15, headR: 0.10, ua: 0.30, fa: 0.27, th: 0.43, sh: 0.43, foot: 0.14 };
// Camera = [x0, y0, width, height] in metres; the canvas aspect is width/height.
export const DEFAULT_CAM = [-1.1, -0.12, 2.2, 1.82];

const rad = (d) => (d * Math.PI) / 180;
export const dir = (d) => [Math.cos(rad(d)), Math.sin(rad(d))];
const add = (p, q) => [p[0] + q[0], p[1] + q[1]];
const mul = (v, s) => [v[0] * s, v[1] * s];

// Two-bone IK. Returns the middle joint and the actual end point (clamped if out of reach).
export function ik2(root, target, a, b, sign) {
  const dx = target[0] - root[0];
  const dy = target[1] - root[1];
  const d = Math.hypot(dx, dy);
  const dc = Math.min(a + b - 1e-4, Math.max(Math.abs(a - b) + 1e-4, d));
  const base = Math.atan2(dy, dx);
  const cosA = (a * a + dc * dc - b * b) / (2 * a * dc);
  const A = Math.acos(Math.max(-1, Math.min(1, cosA)));
  const ang = base + sign * A;
  const mid = [root[0] + a * Math.cos(ang), root[1] + a * Math.sin(ang)];
  const end = [root[0] + dc * Math.cos(base), root[1] + dc * Math.sin(base)];
  return { mid, end };
}

export function normPose(p) {
  return { h: p.h, t: p.t, hd: p.hd ?? p.t, hn: p.hn, hf: p.hf ?? p.hn, fn: p.fn, ff: p.ff ?? p.fn, sp: p.sp ?? 0 };
}

const lerp = (a, b, u) => a + (b - a) * u;
const lerp2 = (a, b, u) => [lerp(a[0], b[0], u), lerp(a[1], b[1], u)];
const lerp3 = (a, b, u) => [lerp(a[0], b[0], u), lerp(a[1], b[1], u), lerp(a[2] ?? 0, b[2] ?? 0, u)];

export function lerpPose(a, b, u) {
  return {
    h: lerp2(a.h, b.h, u), t: lerp(a.t, b.t, u), hd: lerp(a.hd, b.hd, u),
    hn: lerp2(a.hn, b.hn, u), hf: lerp2(a.hf, b.hf, u),
    fn: lerp3(a.fn, b.fn, u), ff: lerp3(a.ff, b.ff, u), sp: lerp(a.sp, b.sp, u),
  };
}

const smooth = (u) => u * u * (3 - 2 * u);

// Pose at time `time` (seconds) of the looping animation.
export function evalAnim(anim, time) {
  const poses = anim.poses.map(normPose);
  const n = poses.length;
  if (n === 1) return poses[0];
  const w = anim.poses.map((p) => p.d ?? 1);
  const sum = w.reduce((s, x) => s + x, 0);
  let pos = (((time % anim.period) + anim.period) % anim.period) / anim.period * sum;
  for (let i = 0; i < n; i++) {
    if (pos <= w[i] || i === n - 1) {
      const u = Math.min(1, pos / w[i]);
      return lerpPose(poses[i], poses[(i + 1) % n], smooth(u));
    }
    pos -= w[i];
  }
  return poses[0];
}

// Solve all joints of a pose.
export function solve(p, anim) {
  const bendArm = anim.bendArm ?? -1;
  const bendLeg = anim.bendLeg ?? 1;
  const neck = add(p.h, mul(dir(p.t), L.torso));
  const head = add(neck, mul(dir(p.hd), L.neck));
  const limb = (hand, ankle, fa) => {
    const arm = ik2(neck, hand, L.ua, L.fa, bendArm);
    const leg = ik2(p.h, ankle, L.th, L.sh, bendLeg);
    const toe = add(leg.end, mul(dir(fa), L.foot));
    return { elbow: arm.mid, hand: arm.end, knee: leg.mid, ankle: leg.end, toe };
  };
  // Spine bow: control point of a quadratic curve hip -> neck. sp > 0 bulges to the left of
  // the hip->neck direction (up for a figure on all fours facing right).
  const pv = dir(p.t + 90);
  const ctrl = [(p.h[0] + neck[0]) / 2 + 2 * p.sp * pv[0], (p.h[1] + neck[1]) / 2 + 2 * p.sp * pv[1]];
  return { hip: p.h, neck, head, ctrl, bowed: Math.abs(p.sp) > 1e-4,
    near: limb(p.hn, p.fn, p.fn[2] ?? 0), far: limb(p.hf, p.ff, p.ff[2] ?? 0) };
}

// 45-degree back-extension bench geometry (matches the user's bench: ankle rollers low,
// hip pad high). All in metres, world space.
export const BENCH = (() => {
  const u = dir(45);
  const n = dir(135);
  const e0 = [-0.62, 0.06];
  const at = (s, o) => add(add(e0, mul(u, s)), mul(n, o));
  return {
    beam: [at(0, 0), at(1.55, 0)],
    rearLeg: [at(0.85, 0), [0.56, 0.04]],
    frontFoot: [[-0.74, 0.03], [-0.50, 0.03]],
    rearFoot: [[0.44, 0.03], [0.68, 0.03]],
    pad: [at(1.0, 0.07), at(1.5, 0.07)],
    rollers: [at(0.34, 0.27), at(0.46, 0.27)],
    rollerArm: [at(0.40, 0), at(0.40, 0.27)],
    hip: [0.116, 1.092],
    ankle: [-0.492, 0.484],
  };
})();

// ---------------------------------------------------------------- canvas drawing
const THEME = {
  bg: '#0f1420', fg: '#f3f5f9', far: 'rgba(243,245,249,0.45)', accent: '#ffb020',
  prop: '#3a4256', propLight: '#2a3144',
};

function line(ctx, X, Y, p, q) {
  ctx.beginPath();
  ctx.moveTo(X(p[0]), Y(p[1]));
  ctx.lineTo(X(q[0]), Y(q[1]));
  ctx.stroke();
}

function drawProps(ctx, X, Y, k, anim, theme) {
  ctx.lineCap = 'round';
  // floor
  ctx.strokeStyle = theme.prop;
  ctx.lineWidth = 0.012 * k;
  line(ctx, X, Y, [-5, 0], [5, 0]);
  for (const prop of anim.props || []) {
    if (prop.k === 'mat') {
      ctx.fillStyle = theme.propLight;
      ctx.fillRect(X(prop.x0 ?? -1.0), Y(0.0), (prop.x1 ?? 1.0) * k - (prop.x0 ?? -1.0) * k, 0.03 * k);
    } else if (prop.k === 'wall') {
      ctx.strokeStyle = theme.prop;
      ctx.lineWidth = 0.02 * k;
      line(ctx, X, Y, [prop.x, 0], [prop.x, 1.9]);
    } else if (prop.k === 'bench') {
      ctx.strokeStyle = theme.prop;
      ctx.lineWidth = 0.05 * k;
      line(ctx, X, Y, BENCH.beam[0], BENCH.beam[1]);
      ctx.lineWidth = 0.04 * k;
      line(ctx, X, Y, BENCH.rearLeg[0], BENCH.rearLeg[1]);
      line(ctx, X, Y, BENCH.frontFoot[0], BENCH.frontFoot[1]);
      line(ctx, X, Y, BENCH.rearFoot[0], BENCH.rearFoot[1]);
      ctx.lineWidth = 0.03 * k;
      line(ctx, X, Y, BENCH.rollerArm[0], BENCH.rollerArm[1]);
      ctx.strokeStyle = '#4a5370';
      ctx.lineWidth = 0.10 * k;
      line(ctx, X, Y, BENCH.pad[0], BENCH.pad[1]);
      ctx.lineWidth = 0.075 * k;
      line(ctx, X, Y, BENCH.rollers[0], BENCH.rollers[0]);
      line(ctx, X, Y, BENCH.rollers[1], BENCH.rollers[1]);
    }
  }
}

export function drawScene(ctx, W, H, anim, pose, opts = {}) {
  const theme = { ...THEME, ...(opts.theme || {}) };
  const cam = anim.cam || DEFAULT_CAM;
  const k = W / cam[2];
  const X = (x) => (x - cam[0]) * k;
  const Y = (y) => H - (y - cam[1]) * k;
  ctx.clearRect(0, 0, W, H);
  if (!opts.transparent) { ctx.fillStyle = theme.bg; ctx.fillRect(0, 0, W, H); }
  drawProps(ctx, X, Y, k, anim, theme);
  const j = solve(pose, anim);
  const lw = 0.034 * k;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  const limbPath = (pts) => {
    ctx.beginPath();
    ctx.moveTo(X(pts[0][0]), Y(pts[0][1]));
    for (let i = 1; i < pts.length; i++) ctx.lineTo(X(pts[i][0]), Y(pts[i][1]));
    ctx.stroke();
  };
  const drawLimbs = (side, color) => {
    ctx.strokeStyle = color;
    ctx.lineWidth = lw;
    limbPath([j.neck, side.elbow, side.hand]);
    limbPath([j.hip, side.knee, side.ankle, side.toe]);
  };
  const dumbbell = (hand) => {
    if (!anim.db) return;
    ctx.fillStyle = theme.accent;
    ctx.beginPath();
    ctx.arc(X(hand[0]), Y(hand[1]), 0.05 * k, 0, Math.PI * 2);
    ctx.fill();
  };
  // Loads: kettlebell (bell hangs along the forearm, or at a fixed offset `lo`) and sandbag
  // (a flat oval centred between the hands, shifted by `lo`).
  const kettlebell = (hand, elbow) => {
    const lo = anim.lo;
    let c;
    if (lo) c = [hand[0] + lo[0], hand[1] + lo[1]];
    else {
      const dx = hand[0] - elbow[0], dy = hand[1] - elbow[1], d = Math.hypot(dx, dy) || 1;
      c = [hand[0] + (dx / d) * 0.11, hand[1] + (dy / d) * 0.11];
    }
    // handle ring on the hand side of the bell, then the bell itself
    const ux = hand[0] - c[0], uy = hand[1] - c[1], ul = Math.hypot(ux, uy) || 1;
    const hc = [c[0] + (ux / ul) * 0.085, c[1] + (uy / ul) * 0.085];
    ctx.strokeStyle = theme.accent;
    ctx.lineWidth = 0.018 * k;
    ctx.beginPath();
    ctx.arc(X(hc[0]), Y(hc[1]), 0.045 * k, 0, Math.PI * 2);
    ctx.stroke();
    ctx.fillStyle = theme.accent;
    ctx.beginPath();
    ctx.arc(X(c[0]), Y(c[1]), 0.075 * k, 0, Math.PI * 2);
    ctx.fill();
  };
  const sandbag = () => {
    const lo = anim.lo || [0, 0];
    const cx = (j.near.hand[0] + j.far.hand[0]) / 2 + lo[0];
    const cy = (j.near.hand[1] + j.far.hand[1]) / 2 + lo[1];
    ctx.fillStyle = '#8a6a3c';
    ctx.strokeStyle = '#c9a566';
    ctx.lineWidth = 0.01 * k;
    ctx.beginPath();
    ctx.ellipse(X(cx), Y(cy), 0.2 * k, 0.1 * k, 0, 0, Math.PI * 2);
    ctx.fill();
    ctx.stroke();
  };
  drawLimbs(j.far, theme.far);
  if (anim.db) dumbbell(j.far.hand);
  ctx.strokeStyle = theme.fg;
  ctx.lineWidth = lw;
  if (j.bowed) {
    ctx.beginPath();
    ctx.moveTo(X(j.hip[0]), Y(j.hip[1]));
    ctx.quadraticCurveTo(X(j.ctrl[0]), Y(j.ctrl[1]), X(j.neck[0]), Y(j.neck[1]));
    ctx.stroke();
  } else {
    limbPath([j.hip, j.neck]);
  }
  if (anim.strap) {
    ctx.strokeStyle = theme.accent;
    ctx.lineWidth = 0.012 * k;
    limbPath([j.near.hand, j.near.toe]);
    ctx.strokeStyle = theme.fg;
    ctx.lineWidth = lw;
  }
  ctx.beginPath();
  ctx.arc(X(j.head[0]), Y(j.head[1]), L.headR * k, 0, Math.PI * 2);
  ctx.stroke();
  if (anim.load === 'sb') sandbag();
  drawLimbs(j.near, theme.fg);
  if (anim.db) dumbbell(j.near.hand);
  if (anim.load === 'kb') kettlebell(j.near.hand, j.near.elbow);
}
