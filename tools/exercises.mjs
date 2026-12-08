// Authoring script: builds app/src/main/assets/exercises.json from compact pose definitions.
// Run: node tools/exercises.mjs
//
// Flags used by the app's filters
//   phases : which block(s) an exercise can appear in: warmup | main | cooldown
//   impact : 0 none, 1 low (marching), 2 high (jumping)
//   spine  : movements that load the spine and can be switched off: flex | ext | twist | hinge
//   equip  : dumbbell | bench | kettlebell | sandbag
//   floor  : needs getting down to the floor
//   mode   : time (work for the set duration) | hold (static hold; sides=true => switch halfway)
import fs from 'node:fs';
import { L, BENCH } from '../preview/pose.js';

const rad = (d) => (d * Math.PI) / 180;
const cos = (d) => Math.cos(rad(d));
const sin = (d) => Math.sin(rad(d));

const neckOf = (h, t) => [h[0] + L.torso * cos(t), h[1] + L.torso * sin(t)];
const hipOf = (n, t) => [n[0] - L.torso * cos(t), n[1] - L.torso * sin(t)];
// Straight body from an ankle up to a given neck height (plank / push-up family).
function line(A, neckY) {
  const a = (Math.asin((neckY - A[1]) / (L.th + L.sh + L.torso)) * 180) / Math.PI;
  const h = [A[0] + (L.th + L.sh) * cos(a), A[1] + (L.th + L.sh) * sin(a)];
  return { h, t: a, neck: neckOf(h, a) };
}

const STAND_CAM = [-1.1, -0.12, 2.2, 1.82];
const FLOOR_CAM = [-1.1, -0.1, 2.2, 1.15];
const TALL_CAM = [-1.0, -0.12, 2.0, 2.2];

const E = [];
function ex(id, name, phases, group, m, anim) {
  const ph = Array.isArray(phases) ? phases : [phases];
  E.push({
    id, name, phases: ph, group,
    equip: m.equip || [], impact: m.impact ?? 0, spine: m.spine || [],
    mode: m.mode || 'time', sides: !!m.sides, level: m.level || 1, floor: !!m.floor,
    pos: m.pos ?? (m.floor ? 'floor' : 'stand'),
    cue: m.cue, tips: m.tips || [],
    anim: {
      period: anim.period ?? 3, bendArm: anim.bendArm ?? -1, bendLeg: anim.bendLeg ?? 1,
      db: !!anim.db, strap: !!anim.strap, props: anim.props || [],
      ...(anim.load ? { load: anim.load } : {}), ...(anim.lo ? { lo: anim.lo } : {}),
      cam: anim.cam ?? (m.floor ? FLOOR_CAM : STAND_CAM), poses: anim.poses,
    },
  });
}

const MAT = [{ k: 'mat' }];
const F = (x, a = 0) => [x, 0.04, a];
const STAND = (o = {}) => ({ h: [0, 0.9], t: 90, hd: 90, fn: F(0), hn: [0.02, 0.84], ...o });
const NK = [-0.5, 0.1]; // neck when lying head-left
const BRIDGE_UP = 224.4;
const bridgeUp = (o = {}) => ({ h: hipOf(NK, BRIDGE_UP), t: BRIDGE_UP, hd: 180, fn: F(0.38), ...o });

// ================================================================== MAIN: upper body
{
  const A = [-0.75, 0.12, -60];
  const up = line(A, 0.57), dn = line(A, 0.25);
  const hx = up.neck[0];
  ex('pushup', 'Push-ups', 'main', 'upper', { level: 2, floor: true,
    cue: 'Body in one straight line. Lower your chest to a fist above the floor.',
    tips: ['Squeeze glutes and abs', 'Drop to your knees if form breaks'] },
    { period: 2.6, props: MAT, poses: [
      { h: up.h, t: up.t, hd: up.t - 5, hn: [hx, 0], fn: A },
      { h: dn.h, t: dn.t, hd: dn.t - 5, hn: [hx, 0], fn: A }] });
}
ex('curl', 'Biceps curl', 'main', 'upper', { equip: ['dumbbell'], level: 1,
  cue: 'Elbows glued to your sides. Lift with control, lower slower.',
  tips: ['No swinging from the hips'] },
  { period: 3, db: true, poses: [STAND(), STAND({ hn: [0.12, 1.34] })] });
ex('ohp', 'Overhead press', 'main', 'upper', { equip: ['dumbbell'], level: 2,
  cue: 'Press straight up until your arms are long. Ribs down, do not lean back.',
  tips: ['Squeeze your glutes to stay tall'] },
  { period: 3.4, db: true, cam: TALL_CAM, poses: [STAND({ hn: [0.14, 1.4] }), STAND({ hn: [0.03, 1.96] })] });
ex('row', 'Bent-over row', 'main', 'upper', { equip: ['dumbbell'], level: 2, spine: ['hinge'],
  cue: 'Hinge forward with a flat back and soft knees. Pull the weights to your hips.',
  tips: ['Squeeze your shoulder blades together'] },
  { period: 3, db: true, poses: [
    { h: [-0.28, 0.84], t: 25, hd: 8, fn: F(0), hn: [0.17, 0.5] },
    { h: [-0.28, 0.84], t: 25, hd: 8, fn: F(0), hn: [-0.05, 0.9] }] });
ex('floorpress', 'Dumbbell floor press', 'main', 'upper', { equip: ['dumbbell'], level: 1, floor: true,
  cue: 'Lie on your back, knees bent. Press the weights straight up over your chest.',
  tips: ['Lower until your elbows touch the floor'] },
  { period: 3, db: true, props: MAT, poses: [
    { h: [0, 0.1], t: 180, hd: 180, fn: F(0.38), hn: [-0.5, 0.66] },
    { h: [0, 0.1], t: 180, hd: 180, fn: F(0.38), hn: [-0.5, 0.38] }] });
{
  const A = [-0.75, 0.12, -60];
  const up = line(A, 0.57);
  const hx = up.neck[0];
  const base = { h: up.h, t: up.t, hd: up.t - 5, fn: A };
  const planted = [hx, 0], tap = [hx + 0.06, 0.47];
  ex('shouldertap', 'Plank shoulder taps', 'main', 'core', { level: 2, floor: true,
    cue: 'Stay in a high plank. Tap each shoulder without letting your hips rock.',
    tips: ['Widen your feet to steady yourself'] },
    { period: 3.2, props: MAT, poses: [
      { ...base, hn: planted, hf: planted },
      { ...base, hn: tap, hf: planted },
      { ...base, hn: planted, hf: planted },
      { ...base, hn: planted, hf: tap }] });
}

// ================================================================== MAIN: core
{
  const A = [-0.75, 0.12, -60];
  const a = line(A, 0.34), b = line(A, 0.345);
  const exx = a.neck[0];
  const mk = (l) => ({ h: l.h, t: l.t, hd: l.t - 3, hn: [exx + 0.269, 0.04], fn: A });
  ex('plank', 'Forearm plank', 'main', 'core', { mode: 'hold', level: 2, floor: true,
    cue: 'Elbows under shoulders. Straight line from head to heels. Breathe.',
    tips: ['Tuck your tailbone slightly', 'Do not let your hips sag'] },
    { period: 4, props: MAT, poses: [mk(a), mk(b)] });
}
{
  const up = [-0.5, 0.66], over = [-0.98, 0.3];
  const tab = [0.43, 0.53, 80], ext = [0.82, 0.31, 70];
  const base = { h: [0, 0.1], t: 180, hd: 180 };
  const A = { ...base, hn: up, hf: up, fn: tab, ff: tab };
  ex('deadbug', 'Dead bug', 'main', 'core', { level: 1, floor: true,
    cue: 'Press your lower back into the floor. Lower opposite arm and leg slowly.',
    tips: ['Only go as far as your back stays flat'] },
    { period: 6, bendArm: 1, props: MAT, poses: [
      A, { ...base, hn: up, hf: over, fn: tab, ff: ext }, A, { ...base, hn: over, hf: up, fn: ext, ff: tab }] });
}
{
  const hx = -0.15, hy = 0.52;
  const knee = [-0.58, 0.06, 180], hand = [hx + 0.5, 0];
  const base = { h: [hx, hy], t: 0, hd: -12 };
  const Q = { ...base, hn: hand, hf: hand, fn: knee, ff: knee };
  const armOut = [hx + 1.05, 0.58], legOut = [hx - 0.86, 0.6, 180];
  ex('birddog', 'Bird dog', 'main', 'core', { level: 1, floor: true,
    cue: 'Reach long, not high. Keep your hips level and your back flat.',
    tips: ['Pause one second at full reach'] },
    { period: 7, bendArm: 1, props: MAT, poses: [
      Q, { ...base, hn: hand, hf: armOut, fn: legOut, ff: knee }, Q,
      { ...base, hn: armOut, hf: hand, fn: knee, ff: legOut }] });
}
{
  const A = [-0.75, 0.12, -60];
  const up = line(A, 0.57);
  const base = { h: up.h, t: up.t, hd: up.t - 5, hn: [up.neck[0], 0] };
  const drive = [0.22, 0.14, -60];
  ex('climbers', 'Mountain climbers', 'main', 'core', { level: 2, floor: true, impact: 1,
    cue: 'Strong plank, then run your knees toward your chest, one at a time.',
    tips: ['Keep hips low, shoulders over hands', 'Slow it down if your back hurts'] },
    { period: 1.4, props: MAT, poses: [{ ...base, fn: drive, ff: A }, { ...base, fn: A, ff: drive }] });
}
ex('legraise', 'Lying leg raises', 'main', 'core', { level: 2, floor: true, spine: ['flex'],
  cue: 'Raise straight legs to vertical, lower slowly. Keep your lower back on the floor.',
  tips: ['Bend your knees if your back arches', 'Hands under your hips for support'] },
  { period: 4, bendArm: 1, props: MAT, poses: [
    { h: [0, 0.1], t: 180, hd: 180, hn: [0.05, 0.04], fn: [0.86, 0.07, 80] },
    { h: [0, 0.1], t: 180, hd: 180, hn: [0.05, 0.04], fn: [0.0, 0.96, 95] }] });
ex('superman', 'Superman', 'main', 'back', { level: 1, floor: true, spine: ['ext'],
  cue: 'Lift arms, chest and legs a few centimetres. Long neck, look at the floor.',
  tips: ['Small lift only', 'Squeeze glutes, do not crank your neck up'] },
  { period: 4, props: MAT, poses: [
    { h: [-0.2, 0.1], t: 0, hd: 0, hn: [0.86, 0.07], fn: [-1.05, 0.07, 180] },
    { h: [-0.2, 0.1], t: 10, hd: 12, hn: [0.86, 0.3], fn: [-1.047, 0.249, 180] }] });

// ================================================================== MAIN: lower body
ex('squat', 'Bodyweight squat', 'main', 'lower', { level: 1,
  cue: 'Sit back like onto a chair. Knees track over your toes, chest proud.',
  tips: ['Weight in your heels', 'Stand all the way up'] },
  { period: 3, poses: [STAND(), { h: [-0.3, 0.48], t: 60, hd: 62, fn: F(0), hn: [0.45, 0.93] }] });
ex('goblet', 'Goblet squat', 'main', 'lower', { equip: ['dumbbell'], level: 2,
  cue: 'Hold the dumbbell at your chest. Sit between your hips.',
  tips: ['Elbows inside your knees'] },
  { period: 3, db: true, poses: [
    STAND({ hn: [0.17, 1.2] }),
    { h: [-0.3, 0.48], t: 70, hd: 72, fn: F(0), hn: [0.1, 0.84] }] });
ex('bridge', 'Glute bridge', 'main', 'lower', { level: 1, floor: true,
  cue: 'Push through your heels and squeeze your glutes at the top.',
  tips: ['Ribs down, do not arch your lower back'] },
  { period: 3, bendArm: 1, props: MAT, poses: [
    { h: [0, 0.1], t: 180, hd: 180, hn: [0.06, 0.04], fn: F(0.38) }, bridgeUp({ hn: [0.06, 0.04] })] });
{
  const lift = [0.25, 0.46, 0];
  const up = bridgeUp({ hn: [0.06, 0.04] });
  ex('bridgemarch', 'Glute bridge march', 'main', 'lower', { level: 2, floor: true,
    cue: 'Hold the bridge and lift one foot at a time without your hips dropping.',
    tips: ['Imagine a glass of water on your hips'] },
    { period: 4, bendArm: 1, props: MAT, poses: [up, { ...up, fn: lift, ff: up.fn }, up, { ...up, ff: lift }] });
}
ex('dbbridge', 'Dumbbell glute bridge', 'main', 'lower', { equip: ['dumbbell'], level: 2, floor: true,
  cue: 'Rest the dumbbell on your hips. Drive up through your heels.',
  tips: ['Pause one second at the top'] },
  { period: 3, bendArm: 1, db: true, props: MAT, poses: [
    { h: [0, 0.1], t: 180, hd: 180, hn: [0.0, 0.26], fn: F(0.38) }, bridgeUp({ hn: [-0.13, 0.52] })] });
{
  const stand = STAND({ hn: [0.14, 1.18] });
  const front = F(0.18), rear = [-0.5, 0.12, -60];
  const mk = (n, f) => ({ h: [0, 0.6], t: 90, hd: 90, fn: n, ff: f, hn: [0.14, 1.18] });
  ex('lunge', 'Reverse lunge', 'main', 'lower', { level: 2,
    cue: 'Step back, drop straight down, drive through your front heel to stand.',
    tips: ['Front knee over your ankle', 'Tall chest'] },
    { period: 4.4, poses: [stand, mk(front, rear), stand, mk(rear, front)] });
}
{
  const stand = STAND();
  const front = F(0.18), rear = [-0.5, 0.12, -60];
  const mk = (n, f) => ({ h: [0, 0.6], t: 90, hd: 90, fn: n, ff: f, hn: [0.02, 0.56] });
  ex('dblunge', 'Dumbbell reverse lunge', 'main', 'lower', { equip: ['dumbbell'], level: 3,
    cue: 'Weights at your sides. Step back and lower under control.',
    tips: ['Use a wall for balance if needed'] },
    { period: 4.8, db: true, poses: [stand, mk(front, rear), stand, mk(rear, front)] });
}
ex('calf', 'Calf raises', 'main', 'lower', { level: 1,
  cue: 'Rise onto your toes, pause, lower slowly.',
  tips: ['Hold a wall if you wobble'] },
  { period: 2.4, poses: [STAND(), { h: [0, 0.995], t: 90, hd: 90, fn: [0, 0.135, -75], hn: [0.02, 0.93] }] });
ex('wallsit', 'Wall sit', 'main', 'lower', { mode: 'hold', level: 2,
  cue: 'Back flat on the wall, thighs parallel to the floor. Breathe steadily.',
  tips: ['Come up a little if your knees complain'] },
  { period: 4, props: [{ k: 'wall', x: -0.31 }], poses: [{ h: [-0.22, 0.52], t: 90, hd: 90, fn: [0.21, 0.09, 0], hn: [0.1, 0.58] }] });
ex('goodmorning', 'Good morning', 'main', 'lower', { level: 1, spine: ['hinge'],
  cue: 'Hands behind your head. Push your hips back with a flat back, then stand tall.',
  tips: ['Soft knees', 'Only hinge as far as your back stays flat'] },
  { period: 3.4, bendArm: 1, poses: [STAND({ hn: [-0.07, 1.55] }),
    { h: [-0.28, 0.84], t: 20, hd: 12, fn: F(0), hn: [0.22, 1.12] }] });
ex('rdl', 'Dumbbell Romanian deadlift', 'main', 'lower', { equip: ['dumbbell'], level: 2, spine: ['hinge'],
  cue: 'Slide the weights down your legs while your hips travel back. Flat back.',
  tips: ['Stop when you feel a hamstring stretch'] },
  { period: 3.6, db: true, poses: [STAND(), { h: [-0.32, 0.83], t: 15, hd: 8, fn: F(0), hn: [0.13, 0.47] }] });

// ================================================================== MAIN: full body & low-impact cardio
{
  const m = (x, y, a = -60) => [x, y, a];
  const A = { h: [0, 0.9], t: 90, hd: 90, fn: m(0.43, 0.47), ff: F(0), hn: [-0.22, 1.12], hf: [0.3, 1.15] };
  const B = { h: [0, 0.9], t: 90, hd: 90, fn: F(0), ff: m(0.43, 0.47), hn: [0.3, 1.15], hf: [-0.22, 1.12] };
  ex('march', 'High knees (no jump)', 'main', 'cardio', { level: 1, impact: 1,
    cue: 'Drive your knees up, pump your arms. Stay light, no jumping.',
    tips: ['Tall posture', 'Speed up if you want it harder'] },
    { period: 1.4, poses: [A, B] });
  const a2 = { ...A, fn: m(0.3, 0.62, -50) }, b2 = { ...B, ff: m(0.3, 0.62, -50) };
  ex('marchwarm', 'Easy march', 'warmup', 'cardio', { level: 1,
    cue: 'Relaxed marching on the spot. Swing your arms and loosen up.',
    tips: ['Lift your knees only to a comfortable height'] },
    { period: 2.4, poses: [a2, b2] });
}
{
  const A2 = [-0.88, 0.12, -60];
  const pl = line(A2, 0.57);
  const hx = pl.neck[0];
  ex('burpee', 'Step-back burpee', 'main', 'full', { level: 3, floor: true,
    cue: 'Squat, hands down, step back to plank, step in, stand and reach up. No jumping.',
    tips: ['Add a push-up if you feel strong', 'Move smoothly, not fast'] },
    { period: 7, cam: [-1.0, -0.12, 2.0, 2.2], props: MAT, poses: [
      STAND(),
      { h: [-0.2, 0.4], t: 10, hd: 0, fn: F(0), hn: [hx, 0] },
      { h: pl.h, t: pl.t, hd: pl.t - 5, fn: A2, hn: [hx, 0] },
      { h: [-0.2, 0.4], t: 10, hd: 0, fn: F(0), hn: [hx, 0] },
      STAND({ hn: [0.05, 1.95] })] });
}
{
  const a = -0.55;
  const A = [a, 0.12, -60];
  const pl = line(A, 0.57);
  const stand = { h: [a, 0.9], t: 90, hd: 90, fn: F(a), hn: [a + 0.02, 0.84] };
  const fold = { h: [a, 0.86], t: -80, hd: -85, fn: F(a), hn: [a + 0.15, 0] };
  const mid = { h: [a + 0.12, 0.8], t: -35, hd: -45, fn: A, hn: [a + 0.6, 0] };
  const plank = { h: pl.h, t: pl.t, hd: pl.t - 5, fn: A, hn: [pl.neck[0], 0] };
  ex('inchworm', 'Inchworm walk-out', 'main', 'full', { level: 2, spine: ['flex'], floor: true,
    cue: 'Fold forward with soft knees, walk your hands out to plank, walk them back.',
    tips: ['Bend your knees as much as you like', 'Breathe out as you walk out'] },
    { period: 9, props: MAT, cam: STAND_CAM, poses: [stand, fold, mid, plank, mid, fold] });
}
ex('thruster', 'Dumbbell squat and press', 'main', 'full', { equip: ['dumbbell'], level: 3,
  cue: 'Squat down, then stand and press the weights overhead in one smooth move.',
  tips: ['Use the leg drive to help the press'] },
  { period: 4.2, db: true, cam: TALL_CAM, poses: [
    { h: [-0.3, 0.48], t: 70, hd: 72, fn: F(0), hn: [-0.01, 0.98] },
    STAND({ hn: [0.03, 1.96] }),
    STAND({ hn: [0.14, 1.4] })] });

// ================================================================== MAIN: 45-degree bench
{
  const H = BENCH.hip;
  const A = [BENCH.ankle[0], BENCH.ankle[1], -45];
  const chest = (t) => [H[0] + 0.38 * cos(t) + 0.09 * cos(t - 90), H[1] + 0.38 * sin(t) + 0.09 * sin(t - 90)];
  const top = { h: H, t: 45, hd: 40, hn: chest(45), fn: A };
  const bot = { h: H, t: -55, hd: -62, hn: chest(-55), fn: A };
  const common = { level: 2, equip: ['bench'], spine: ['ext'] };
  const bench = { period: 4, bendArm: 1, props: [{ k: 'bench' }] };
  ex('benchext', 'Bench back extension', 'main', 'back', { ...common,
    cue: 'Hinge from the hips and rise only until your body is in one straight line. Do not arch past neutral.',
    tips: ['Cross your arms over your chest', 'Slow down, slow up'] },
    { ...bench, poses: [top, bot] });
  ex('benchextdb', 'Bench back extension with dumbbell', 'main', 'back', { ...common, level: 3, equip: ['bench', 'dumbbell'],
    cue: 'Hug the dumbbell to your chest. Rise to a straight line, never past it.',
    tips: ['Start light', 'Stop if your back complains'] },
    { ...bench, db: true, poses: [top, bot] });
  ex('benchhold', 'Bench neutral hold', 'main', 'back', { ...common, mode: 'hold',
    cue: 'Hold your body in one straight line from head to heels. Breathe.',
    tips: ['Do not lift higher than a straight line'] },
    { ...bench, poses: [top, { ...top, t: 44, hd: 39 }] });
}

// ================================================================== MAIN: kettlebell (8-10 kg)
{
  const KB = { equip: ['kettlebell'] };
  const top = STAND({ hn: [0.54, 1.22] });
  const bottom = { h: [-0.3, 0.82], t: 22, hd: 12, fn: F(0), hn: [-0.08, 0.6] };
  ex('kbswing', 'Kettlebell swing', 'main', 'full', { ...KB, level: 3, spine: ['hinge'],
    cue: 'Hike the bell back between your legs, then snap your hips forward and let it float to chest height.',
    tips: ['It is a hip snap, not an arm lift', 'Flat back, soft knees', 'Stop if your back complains'] },
    { period: 2.4, load: 'kb', poses: [top, bottom] });
  ex('kbgoblet', 'Kettlebell goblet squat', 'main', 'lower', { ...KB, level: 2,
    cue: 'Hold the bell by the horns at your chest. Sit down between your hips, stand tall.',
    tips: ['Elbows inside your knees', 'Chest proud'] },
    { period: 3, load: 'kb', lo: [0, -0.1], poses: [
      STAND({ hn: [0.17, 1.2] }),
      { h: [-0.3, 0.48], t: 70, hd: 72, fn: F(0), hn: [0.1, 0.84] }] });
  ex('kbpress', 'Kettlebell single-arm press', 'main', 'upper', { ...KB, level: 2, sides: true,
    cue: 'Bell racked at your shoulder. Press straight up, ribs down. Switch arms halfway.',
    tips: ['Squeeze your glutes to stay tall', 'Do not lean back'] },
    { period: 3.4, load: 'kb', lo: [-0.07, 0], cam: TALL_CAM, poses: [
      STAND({ hn: [0.12, 1.36], hf: [0.03, 0.84] }),
      STAND({ hn: [0.03, 1.96], hf: [0.03, 0.84] })] });
  const rowBase = { h: [-0.28, 0.84], t: 25, hd: 8, fn: F(0), hf: [-0.05, 0.58] };
  ex('kbrow', 'Kettlebell single-arm row', 'main', 'upper', { ...KB, level: 2, sides: true, spine: ['hinge'],
    cue: 'Hinge forward with a flat back, free hand on your thigh. Row the bell to your hip. Switch arms halfway.',
    tips: ['Elbow brushes past your ribs', 'Keep your hips still'] },
    { period: 3, load: 'kb', poses: [{ ...rowBase, hn: [0.17, 0.5] }, { ...rowBase, hn: [-0.05, 0.9] }] });
  ex('kbrdl', 'Kettlebell Romanian deadlift', 'main', 'lower', { ...KB, level: 2, spine: ['hinge'],
    cue: 'Bell in both hands. Push your hips back and slide it down your legs with a flat back.',
    tips: ['Stop when you feel a hamstring stretch', 'Squeeze your glutes to stand'] },
    { period: 3.6, load: 'kb', poses: [STAND({ hn: [0.1, 0.84] }), { h: [-0.32, 0.83], t: 15, hd: 8, fn: F(0), hn: [0.13, 0.47] }] });
  {
    const hand = (a) => [0.26 * cos(a), 1.52 + 0.2 * sin(a)];
    ex('kbhalo', 'Kettlebell halo', 'main', 'upper', { ...KB, level: 2,
      cue: 'Hold the bell upside down at chest height and circle it slowly around your head. Switch direction halfway.',
      tips: ['Ribs down, do not lean back', 'Keep the bell close to your head'] },
      { period: 5, load: 'kb', lo: [0, -0.11], cam: TALL_CAM, poses: [90, 45, 0, -45, -90, -135, 180, 135].map((a) => STAND({ hn: hand(a) })) });
  }
  {
    const m = (x, y, a = -60) => [x, y, a];
    const arms = { hn: [0.04, 0.84], hf: [0.0, 0.84] };
    const A = STAND({ ...arms, fn: m(0.43, 0.47), ff: F(0) });
    const B = STAND({ ...arms, fn: F(0), ff: m(0.43, 0.47) });
    ex('kbsuitcase', 'Kettlebell suitcase march', 'main', 'core', { ...KB, level: 2, impact: 1, sides: true,
      cue: 'Carry the bell at your side and march on the spot without leaning. Switch hands halfway.',
      tips: ['Stand tall, do not tilt toward the bell', 'Knees only as high as is comfortable'] },
      { period: 1.8, load: 'kb', poses: [A, B] });
  }
  {
    const stand = STAND({ hn: [0.17, 1.18] });
    const front = F(0.18), rear = [-0.5, 0.12, -60];
    const mk = (n, f) => ({ h: [0, 0.6], t: 90, hd: 90, fn: n, ff: f, hn: [0.17, 1.18] });
    ex('kbgobletlunge', 'Kettlebell goblet reverse lunge', 'main', 'lower', { ...KB, level: 3,
      cue: 'Hold the bell at your chest. Step back, drop straight down, drive through your front heel.',
      tips: ['Front knee over your ankle', 'Use a wall for balance if needed'] },
      { period: 4.8, load: 'kb', lo: [0, -0.1], poses: [stand, mk(front, rear), stand, mk(rear, front)] });
  }
}

// ================================================================== MAIN: sandbag (12-15 kg)
{
  const SB = { equip: ['sandbag'] };
  const chest = STAND({ hn: [0.18, 1.15] });
  ex('sbsquat', 'Sandbag front squat', 'main', 'lower', { ...SB, level: 2,
    cue: 'Hug the bag to your chest. Sit back and down, then stand tall.',
    tips: ['Elbows up and in', 'Weight in your heels'] },
    { period: 3.2, load: 'sb', lo: [0.05, 0], poses: [
      chest, { h: [-0.3, 0.48], t: 70, hd: 72, fn: F(0), hn: [0.1, 0.84] }] });
  {
    const m = (x, y, a = -60) => [x, y, a];
    const A = { ...chest, fn: m(0.43, 0.47), ff: F(0) };
    const B = { ...chest, fn: F(0), ff: m(0.43, 0.47) };
    ex('sbmarch', 'Sandbag bear-hug march', 'main', 'core', { ...SB, level: 2, impact: 1,
      cue: 'Hug the bag to your chest and march on the spot. Stay tall and brace your core.',
      tips: ['Squeeze the bag to keep your ribs down', 'Slow down if you wobble'] },
      { period: 1.8, load: 'sb', lo: [0.05, 0], poses: [A, B] });
  }
  {
    const front = F(0.18), rear = [-0.5, 0.12, -60];
    const mk = (n, f) => ({ h: [0, 0.6], t: 90, hd: 90, fn: n, ff: f, hn: [0.18, 1.15] });
    ex('sblunge', 'Sandbag reverse lunge', 'main', 'lower', { ...SB, level: 3,
      cue: 'Hold the bag at your chest. Step back, lower straight down, drive up through your front heel.',
      tips: ['Tall chest', 'Hold a wall if you need balance'] },
      { period: 4.8, load: 'sb', lo: [0.05, 0], poses: [chest, mk(front, rear), chest, mk(rear, front)] });
  }
  ex('sbdeadlift', 'Sandbag deadlift', 'main', 'lower', { ...SB, level: 2, spine: ['hinge'],
    cue: 'Hold the bag at your thighs. Push your hips back, lower it along your shins with a flat back, then stand.',
    tips: ['Keep the bag close', 'Stop where your back stays flat'] },
    { period: 3.6, load: 'sb', lo: [0.08, 0], poses: [
      STAND({ hn: [0.1, 0.84] }), { h: [-0.32, 0.83], t: 15, hd: 8, fn: F(0), hn: [0.14, 0.47] }] });
  ex('sbbridge', 'Sandbag glute bridge', 'main', 'lower', { ...SB, level: 2, floor: true,
    cue: 'Rest the bag on your hips. Drive up through your heels and squeeze your glutes.',
    tips: ['Pause one second at the top', 'Ribs down, do not arch your back'] },
    { period: 3, bendArm: 1, load: 'sb', lo: [0.05, 0.04], props: MAT, poses: [
      { h: [0, 0.1], t: 180, hd: 180, hn: [0.0, 0.26], fn: F(0.38) }, bridgeUp({ hn: [-0.13, 0.52] })] });
  ex('sbpress', 'Sandbag floor press', 'main', 'upper', { ...SB, level: 2, floor: true,
    cue: 'Lie on your back, knees bent, bag on your chest. Press it straight up, lower until your elbows touch the floor.',
    tips: ['Keep your lower back relaxed on the floor'] },
    { period: 3.2, load: 'sb', props: MAT, poses: [
      { h: [0, 0.1], t: 180, hd: 180, fn: F(0.38), hn: [-0.5, 0.66] },
      { h: [0, 0.1], t: 180, hd: 180, fn: F(0.38), hn: [-0.5, 0.38] }] });
}

// ================================================================== WARM-UP: mobility
{
  const hx = -0.15, hy = 0.52;
  const knee = [-0.58, 0.06, 180], hand = [hx + 0.5, 0];
  const Q = { h: [hx, hy], t: 0, hd: -12, hn: hand, fn: knee };
  ex('catcow', 'Cat-cow', ['warmup', 'cooldown'], 'mobility', { level: 1, floor: true, spine: ['flex', 'ext'],
    cue: 'Slowly round your back up, then let it sag gently. Move only within comfort.',
    tips: ['Breathe out rounding, in sagging', 'Small and smooth is perfect'] },
    { period: 6, bendArm: 1, props: MAT, poses: [
      { ...Q, hd: -62, sp: 0.11 }, { ...Q, hd: 22, sp: -0.08, h: [hx, hy - 0.01] }] });
}
ex('pelvictilt', 'Pelvic tilts', 'warmup', 'mobility', { level: 1, floor: true,
  cue: 'Flatten your lower back into the floor, then release. Tiny, slow movement.',
  tips: ['Feel your belly button draw in'] },
  { period: 4, bendArm: 1, props: MAT, poses: [
    { h: [0, 0.1], t: 180, hd: 180, hn: [0.06, 0.04], fn: F(0.38), sp: -0.035 },
    { h: [0, 0.12], t: 180, hd: 180, hn: [0.06, 0.04], fn: F(0.38), sp: 0 }] });
{
  const r = 0.56, neck = [0, 1.4];
  const hand = (a) => [neck[0] + r * cos(a), neck[1] + r * sin(a)];
  ex('armcircles', 'Arm circles', 'warmup', 'mobility', { level: 1,
    cue: 'Big slow circles with straight arms. Switch direction halfway.',
    tips: ['Keep your shoulders relaxed'] },
    { period: 4, cam: TALL_CAM, poses: [90, 45, 0, -45, -90, -135, 180, 135].map((a) => STAND({ hn: hand(a) })) });
}
{
  const base = { h: [0, 0.9], t: 90, hd: 90, hn: [0.55, 1.3], ff: F(0) };
  ex('legswing', 'Leg swings', 'warmup', 'mobility', { level: 1, sides: true,
    cue: 'Hold the wall. Swing one leg forward and back, loose and easy. Switch legs halfway.',
    tips: ['Keep your torso still', 'Start small, get bigger'] },
    { period: 2.4, props: [{ k: 'wall', x: 0.62 }], poses: [
      { ...base, fn: [-0.363, 0.121, -60] }, { ...base, fn: [0.493, 0.196, 0] }] });
}
ex('hinge', 'Hip hinge', 'warmup', 'mobility', { level: 1, spine: ['hinge'],
  cue: 'Hands on your hips. Push your hips back, flat spine, then stand tall.',
  tips: ['Soft knees', 'Move slowly'] },
  { period: 4, bendArm: 1, poses: [STAND({ hn: [0.06, 0.92] }),
    { h: [-0.28, 0.84], t: 20, hd: 12, fn: F(0), hn: [-0.2, 0.92] }] });

// ================================================================== COOL-DOWN: stretches (back & hips)
{
  const base = { h: [0, 0.1], t: 180, hd: 180 };
  ex('kneechest', 'Knee to chest', 'cooldown', 'hip', { mode: 'hold', sides: true, level: 1, floor: true, spine: ['flex'],
    cue: 'Hug one knee toward your chest, other leg long on the floor. Breathe slowly.',
    tips: ['Gentle pull, no pain', 'Keep your head and shoulders relaxed'] },
    { period: 5, bendArm: 1, props: MAT, poses: [
      { ...base, hn: [-0.11, 0.42], fn: [0.1, 0.45, 0], ff: [0.86, 0.08, 80] },
      { ...base, hn: [-0.11, 0.42], fn: [0.06, 0.4, 0], ff: [0.86, 0.08, 80] }] });
  ex('bothknees', 'Both knees to chest', 'cooldown', 'back', { mode: 'hold', level: 1, floor: true, spine: ['flex'],
    cue: 'Hug both knees in. Let your lower back melt into the floor.',
    tips: ['Rock side to side very gently if it feels good'] },
    { period: 5, bendArm: 1, props: MAT, poses: [
      { ...base, hn: [-0.11, 0.42], fn: [0.1, 0.45, 0] }, { ...base, hn: [-0.11, 0.42], fn: [0.06, 0.4, 0] }] });
  ex('figure4', 'Figure-4 hip stretch', 'cooldown', 'hip', { mode: 'hold', sides: true, level: 1, floor: true,
    cue: 'Ankle over opposite knee. Gently press the top knee away until you feel it in your hip.',
    tips: ['Flex the top foot to protect the knee', 'Ease off if your knee hurts'] },
    { period: 5, bendArm: 1, props: MAT, poses: [
      { ...base, hn: [-0.2, 0.46], fn: [0.2, 0.5, -30], ff: F(0.38) },
      { ...base, hn: [-0.2, 0.46], fn: [0.22, 0.48, -30], ff: F(0.38) }] });
  ex('hamstringstrap', 'Hamstring stretch (towel)', 'cooldown', 'hip', { mode: 'hold', sides: true, level: 1, floor: true,
    cue: 'Loop a towel around your foot. Raise the leg until you feel a mild stretch behind it.',
    tips: ['Knee can stay slightly bent', 'Other leg flat or bent, whichever is comfy'] },
    { period: 5, bendArm: 1, strap: true, props: MAT, poses: [
      { ...base, hn: [-0.1, 0.4], fn: [0.266, 0.918, 162], ff: [0.86, 0.08, 80] },
      { ...base, hn: [-0.1, 0.4], fn: [0.149, 0.947, 170], ff: [0.86, 0.08, 80] }] });
}
ex('childspose', "Child's pose", 'cooldown', 'back', { mode: 'hold', level: 1, floor: true, spine: ['flex'],
  cue: 'Sit back toward your heels, arms long in front. Let your back widen with each breath.',
  tips: ['Knees wider if that is more comfortable', 'Put a cushion under your hips if needed'] },
  { period: 6, props: MAT, poses: [
    { h: [-0.3, 0.25], t: -10, hd: -30, hn: [0.75, 0.03], fn: [-0.33, 0.06, 180] },
    { h: [-0.34, 0.23], t: -8, hd: -28, hn: [0.71, 0.03], fn: [-0.33, 0.06, 180] }] });
{
  const rear = [-0.68, 0.06, 180];
  ex('hipflexor', 'Kneeling hip flexor stretch', 'cooldown', 'hip', { mode: 'hold', sides: true, level: 1, floor: true,
    cue: 'Tuck your tailbone and shift your hips gently forward until the front of the rear hip stretches.',
    tips: ['Cushion under the rear knee', 'Stay tall, do not arch your lower back'] },
    { period: 5, bendArm: -1, props: MAT, cam: STAND_CAM, poses: [
      { h: [-0.12, 0.46], t: 90, hd: 90, hn: [0.06, 0.6], fn: F(0.3), ff: rear },
      { h: [-0.08, 0.47], t: 90, hd: 90, hn: [0.06, 0.6], fn: F(0.3), ff: rear }] });
}
ex('quadstretch', 'Standing quad stretch', 'cooldown', 'hip', { mode: 'hold', sides: true, level: 1,
  cue: 'Hold your ankle behind you, knees together, hips slightly tucked. Hold a wall if needed.',
  tips: ['Keep your standing knee soft'] },
  { period: 5, poses: [
    { h: [0, 0.9], t: 90, hd: 90, fn: [-0.18, 0.88, 150], ff: F(0), hn: [-0.18, 0.88], hf: [0.35, 1.2] },
    { h: [0.04, 0.9], t: 90, hd: 90, fn: [-0.19, 0.88, 150], ff: F(0), hn: [-0.19, 0.88], hf: [0.35, 1.2] }] });
ex('calfwall', 'Wall calf stretch', 'cooldown', 'hip', { mode: 'hold', sides: true, level: 1,
  cue: 'Hands on the wall, back heel pressed down, lean in until your calf stretches.',
  tips: ['Back leg straight, front knee bent'] },
  { period: 5, props: [{ k: 'wall', x: 0.66 }], poses: [
    { h: [0.05, 0.745], t: 65, hd: 60, hn: [0.62, 1.22], fn: F(0.35), ff: F(-0.443) },
    { h: [0.07, 0.745], t: 62, hd: 58, hn: [0.62, 1.22], fn: F(0.35), ff: F(-0.443) }] });
ex('seatedfold', 'Seated forward fold', 'cooldown', 'back', { mode: 'hold', level: 1, floor: true, spine: ['flex'],
  cue: 'Legs long, bend your knees slightly. Reach toward your shins and let your back round gently.',
  tips: ['Sit on a cushion if your hips are tight', 'No bouncing'] },
  { period: 6, props: MAT, poses: [
    { h: [0, 0.1], t: 75, hd: 70, hn: [0.45, 0.3], fn: [0.86, 0.09, 80] },
    { h: [0, 0.1], t: 25, hd: 12, hn: [0.75, 0.14], fn: [0.86, 0.09, 80] }] });
ex('standhamstring', 'Standing hamstring stretch', 'cooldown', 'hip', { mode: 'hold', sides: true, level: 1, spine: ['hinge'],
  cue: 'Heel forward, toes up. Hinge from the hips with a flat back until you feel the back of the thigh.',
  tips: ['Support your hands on your thigh', 'Soft bend in the standing knee'] },
  { period: 5, poses: [
    { h: [-0.25, 0.8], t: 15, hd: 8, hn: [0.25, 0.4], fn: [0.3, 0.12, 70], ff: F(-0.4) },
    { h: [-0.25, 0.79], t: 10, hd: 5, hn: [0.25, 0.4], fn: [0.3, 0.12, 70], ff: F(-0.4) }] });

// ================================================================== QA + write
const reach = { arm: L.ua + L.fa, leg: L.th + L.sh };
let warnings = 0;
for (const e of E) {
  e.anim.poses.forEach((p, i) => {
    const nk = neckOf(p.h, p.t);
    const chk = (what, from, to, max) => {
      if (!to) return;
      const d = Math.hypot(to[0] - from[0], to[1] - from[1]);
      if (d > max + 0.03) { warnings++; console.warn(`  reach: ${e.id} pose ${i} ${what} ${d.toFixed(2)} > ${max.toFixed(2)}`); }
    };
    chk('hand', nk, p.hn, reach.arm); chk('farhand', nk, p.hf ?? p.hn, reach.arm);
    chk('foot', p.h, p.fn, reach.leg); chk('farfoot', p.h, p.ff ?? p.fn, reach.leg);
  });
}
const out = { version: 1, exercises: JSON.parse(JSON.stringify(E), (k, v) => (typeof v === 'number' ? Math.round(v * 1000) / 1000 : v)) };
fs.writeFileSync(new URL('../app/src/main/assets/exercises.json', import.meta.url), JSON.stringify(out));
const byPhase = (p) => E.filter((e) => e.phases.includes(p)).length;
console.log(`wrote ${E.length} exercises (warmup ${byPhase('warmup')}, main ${byPhase('main')}, cooldown ${byPhase('cooldown')}), ${warnings} reach warnings`);
