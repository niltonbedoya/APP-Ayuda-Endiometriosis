#!/usr/bin/env node
// One source for the exercise illustrations (S1): a calm line drawing of the key position of every exercise in
// `shared/contracts/catalog/exercises.json`. It writes, from the same pose data:
//   - Android VectorDrawables: android/app/src/main/res/drawable/exercise_<id>.xml
//   - iOS vector assets:       ios/AyudaEndo/Resources/Assets.xcassets/Exercises/exercise_<id>.imageset/
// Everything is drawn in one color (black) with alpha for depth; each app tints it with its theme color, so it
// reads in light and dark mode. There is never text in an image.
//
// Usage (plain Node, no dependencies):
//   node tools/illustrations/generate.mjs          write every file
//   node tools/illustrations/generate.mjs --check  fail when a generated file is missing or out of date
//   node tools/illustrations/generate.mjs --preview <file.html> [--dark]  an HTML sheet of every drawing

import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const CATALOG = join(ROOT, 'shared', 'contracts', 'catalog', 'exercises.json');
const ANDROID_DIR = join(ROOT, 'android', 'app', 'src', 'main', 'res', 'drawable');
const IOS_DIR = join(ROOT, 'ios', 'AyudaEndo', 'Resources', 'Assets.xcassets', 'Exercises');

// ---------------------------------------------------------------------------------------------------------------
// Drawing vocabulary. Poses are drawn in "world" units with y growing downwards; angles are in degrees with 0
// pointing right, 90 down, 180 left and -90 up. Every drawing is then framed onto the same 240 x 160 (3:2) output.
// ---------------------------------------------------------------------------------------------------------------

/** Output viewport. Android declares half of it as the intrinsic size (lint VectorRaster: at most 200dp); the
 * screens size the drawing themselves. */
const VIEW = { width: 240, height: 160 };
const FLOOR = 140;
const MAT = FLOOR - 4;
/** Body proportions shared by every pose. */
const LEN = { torso: 44, neck: 7, head: 11, upperArm: 24, foreArm: 22, thigh: 32, shin: 31, foot: 9 };
/** Line weights in output units: the same in every drawing, whatever its framing. */
const WIDTH = { body: 8, torso: 13, prop: 4, floor: 3 };
/** The near limbs are solid; the far limbs and props are lighter, so overlapping lines still read. */
const ALPHA = { body: 1, far: 0.5, prop: 0.45, floor: 0.35 };
/** Space around the drawing, in world units, and the widest world span shown (so small poses are not blown up). */
const PADDING = 10;
const MIN_SPAN = 150;

const rad = (deg) => (deg * Math.PI) / 180;
const at = ([x, y], angle, length) => [x + Math.cos(rad(angle)) * length, y + Math.sin(rad(angle)) * length];
/** A chain of segments from [start], each one [angle, length]. */
const chain = (start, segments) => segments.reduce((points, [angle, length]) => [...points, at(points.at(-1), angle, length)], [start]);
const arm = (shoulder, [upper, fore]) => chain(shoulder, [[upper, LEN.upperArm], [fore, LEN.foreArm]]);
const leg = (hip, [thigh, shin, foot = null]) =>
  chain(hip, [[thigh, LEN.thigh], [shin, LEN.shin], ...(foot === null ? [] : [[foot, LEN.foot]])]);

const n = (value) => {
  const rounded = Math.round(value * 10) / 10;
  return Object.is(rounded, -0) ? '0' : String(rounded);
};

/**
 * Shapes keep their geometry and write path data only once framed ([t] maps world points to output points), so
 * both outputs are paths only. [box] lists points that bound the shape.
 */
const line = (points, style = 'body') => ({
  style,
  box: points,
  path: (t) => `M${points.map((p) => t.pt(p)).join(' L')}`,
});
const curve = (from, control, to, style = 'body') => ({
  style,
  box: [from, to, [(from[0] + to[0]) / 4 + control[0] / 2, (from[1] + to[1]) / 4 + control[1] / 2]],
  path: (t) => `M${t.pt(from)} Q${t.pt(control)} ${t.pt(to)}`,
});
const ellipse = ([cx, cy], rx, ry, style = 'prop') => ({
  style,
  box: [[cx - rx, cy - ry], [cx + rx, cy + ry]],
  path: (t) => {
    const [x, y] = [t.x(cx - rx), t.y(cy)];
    const [a, b] = [n(rx * t.scale), n(ry * t.scale)];
    return `M${n(x)},${n(y)} A${a},${b} 0 1,0 ${n(x + 2 * rx * t.scale)},${n(y)} A${a},${b} 0 1,0 ${n(x)},${n(y)} Z`;
  },
});
const rect = ([x, y], width, height, style = 'prop') => line([[x, y], [x + width, y], [x + width, y + height], [x, y + height], [x, y]], style);
const head = (center) => ({ ...ellipse(center, LEN.head, LEN.head), style: 'head' });
/** A small solid dot: a rounded hand or foot, so no limb ends in a bare line. */
const dot = (center, radius = 4, style = 'dot') => ({ ...ellipse(center, radius, radius), style });
/** The hair: a soft top bun that sits on the head whatever way the figure faces. */
const hair = (center) => [dot(at(center, -78, LEN.head + 2), 6, 'head')];
/** A heart, for the kind-words pause; [size] is its half width in world units. */
const heart = ([x, y], size = 10) => {
  const k = size / 10;
  const p = (dx, dy) => [x + dx * k, y + dy * k];
  const pts = [p(0, 9), p(-14, 1), p(-12, -9), p(-5, -8), p(-2, -8), p(0, -6), p(0, -4), p(0, -6), p(2, -8), p(5, -8), p(12, -9), p(14, 1)];
  return {
    style: 'prop',
    box: [p(-12, -9), p(12, 9)],
    path: (t) =>
      `M${t.pt(pts[0])} C${t.pt(pts[1])} ${t.pt(pts[2])} ${t.pt(pts[3])} C${t.pt(pts[4])} ${t.pt(pts[5])} ${t.pt(pts[6])} C${t.pt(pts[7])} ${t.pt(pts[8])} ${t.pt(pts[9])} C${t.pt(pts[10])} ${t.pt(pts[11])} ${t.pt(pts[0])} Z`,
  };
};
/** A straight arrow along [from] to [to], for a slow lift or a slow scan. */
const arrow = (from, to) => {
  const angle = (Math.atan2(to[1] - from[1], to[0] - from[0]) * 180) / Math.PI;
  return [line([from, to], 'prop'), line([at(to, angle + 150, 6), to, at(to, angle - 150, 6)], 'prop')];
};
/** The mat under a figure on the floor: [frame] fits it to the figure. */
const mat = () => ({ style: 'prop', mat: true });

/** A small curved arrow for a slow movement (rocking, rounding, opening), never a number or a word. */
const motionArc = (center, radius, from, to) => {
  const start = at(center, from, radius);
  const end = at(center, to, radius);
  const sweep = to > from ? 1 : 0;
  const tip = (point, direction) => [at(point, direction + 150, 6), point, at(point, direction - 150, 6)];
  return [
    {
      style: 'prop',
      box: [0, 0.25, 0.5, 0.75, 1].map((k) => at(center, from + (to - from) * k, radius)),
      path: (t) => `M${t.pt(start)} A${n(radius * t.scale)},${n(radius * t.scale)} 0 0,${sweep} ${t.pt(end)}`,
    },
    line(tip(end, to + (sweep ? 90 : -90)), 'prop'),
    line(tip(start, from + (sweep ? -90 : 90)), 'prop'),
  ];
};

/**
 * A figure in profile: the torso from [hip] at [torso] degrees (curved by [bend], positive rounds it upwards), the
 * head after a short neck, and the arms and legs as joint angles. Far limbs are drawn first and lighter.
 */
function figure({ hip, torso, bend = 0, headAngle = torso, arms = {}, legs = {} }) {
  const shoulder = at(hip, torso, LEN.torso);
  const control = at(at(hip, torso, LEN.torso / 2), torso - 90, bend * 2);
  const headCenter = at(shoulder, headAngle, LEN.neck + LEN.head);
  const shapes = [];
  const limb = (points, style, dotStyle) => [line(points, style), dot(points.at(-1), style === 'far' ? 3.5 : 4, dotStyle)];
  if (arms.far) shapes.push(...limb(arm(shoulder, arms.far), 'far', 'dotFar'));
  if (legs.far) shapes.push(...limb(leg(hip, legs.far), 'far', 'dotFar'));
  shapes.push(bend === 0 ? line([hip, shoulder], 'torso') : curve(hip, control, shoulder, 'torso'));
  shapes.push(line([shoulder, at(shoulder, headAngle, LEN.neck)]));
  shapes.push(head(headCenter), ...hair(headCenter));
  if (legs.near) shapes.push(...limb(leg(hip, legs.near), 'body', 'dot'));
  if (arms.near) shapes.push(...limb(arm(shoulder, arms.near), 'body', 'dot'));
  return { shapes, shoulder, headCenter };
}

/** Lying on the back on the mat: the torso line rests just above it. */
const LYING = MAT - 5;
const lyingOnTheBack = (hipX, { arms = { near: [4, 0] }, legs }) => figure({ hip: [hipX, LYING], torso: 180, headAngle: 202, arms, legs });

/** Sitting tall on the mat with the legs folded in front; far leg lighter. */
const seated = (hipX, arms) =>
  figure({ hip: [hipX, MAT - 11], torso: -90, headAngle: -92, arms, legs: { far: [24, 168, 180], near: [8, 172, 180] } });

// ---------------------------------------------------------------------------------------------------------------
// Poses, keyed by catalog id. Each follows the catalog summary and the posture cues in the string resources.
// A pose returns { shapes, floor } (floor false for the drawing seen from above).
// ---------------------------------------------------------------------------------------------------------------

const POSES = {
  // Lying on the back, knees bent, feet flat, slow belly breathing: two soft breath lines rise from the belly.
  diaphragmatic_breathing: () => {
    const body = lyingOnTheBack(140, { legs: { near: [-56, 62, 0] } });
    return [mat(), ...body.shapes, curve([108, 116], [116, 110], [124, 116], 'prop'), curve([104, 106], [116, 98], [128, 106], 'prop')];
  },

  // Lying with the knees supported on a cushion, everything soft and released.
  pelvic_floor_relaxation: () => {
    const body = lyingOnTheBack(130, { legs: { near: [-24, 24, -70] } });
    return [mat(), ellipse([160, MAT - 8], 18, 8), ...body.shapes];
  },

  // Kneeling, hips back to the heels, the torso folded forward over a cushion, the forehead and arms on the mat.
  childs_pose: () => {
    const body = figure({
      hip: [80, 108],
      torso: 10,
      bend: 2,
      headAngle: 42,
      arms: { far: [18, 4] },
      legs: { near: [48, 180, 180] },
    });
    return [mat(), ellipse([116, MAT - 7], 14, 7), ...body.shapes];
  },

  // Lying on the back, knees bent and together, rocking slowly from side to side.
  supine_knee_rock: () => {
    const body = lyingOnTheBack(140, { legs: { far: [-44, 70, 0], near: [-66, 56, 0] } });
    return [mat(), ...body.shapes, ...motionArc([152, 112], 26, -125, -55)];
  },

  // On hands and knees, the back gently rounded with the breath; a soft arrow for the slow rounding and arching.
  cat_cow: () => {
    const body = figure({
      hip: [96, 101],
      torso: -14,
      bend: 7,
      headAngle: 48,
      arms: { near: [90, 90] },
      legs: { near: [90, 180, 180] },
    });
    return [mat(), ...body.shapes, ...motionArc([118, 98], 26, -125, -55)];
  },

  // Lying on the back, the soles of the feet together and the knees open, each knee resting on a cushion.
  supported_butterfly: () => {
    const hip = [134, LYING];
    const knee = at(hip, -24, LEN.thigh);
    const cushion = (MAT - knee[1] - 3) / 2;
    const body = lyingOnTheBack(134, {});
    return [mat(), ellipse([knee[0], MAT - cushion], 16, cushion), ...body.shapes, line([hip, knee, [hip[0] + 10, LYING + 1]])];
  },

  // Lying on the back with the legs resting up a wall, a folded towel under the hips.
  legs_up_the_wall: () => {
    const wall = 194;
    const body = figure({ hip: [wall - 12, LYING - 4], torso: 176, headAngle: 198, arms: { near: [6, 0] }, legs: { near: [-90, -90, 200] } });
    return [line([[wall, 22], [wall, FLOOR]], 'prop'), mat(), rect([wall - 26, MAT - 9], 20, 6), ...body.shapes];
  },

  // Standing with the back towards a wall, a soft ball between one buttock and the wall, knees soft.
  glute_ball_release: () => {
    const wall = 72;
    const body = figure({
      hip: [94, 78],
      torso: -95,
      arms: { near: [100, 40] },
      legs: { far: [74, 96, 0], near: [70, 98, 0] },
    });
    return [line([[wall, 14], [wall, FLOOR]], 'prop'), ellipse([wall + 8, 82], 7, 7), ...body.shapes];
  },

  // Lying on the back, one ankle crossed over the opposite knee, the hands drawing the lower leg towards the chest.
  supine_piriformis_stretch: () => {
    const hip = [146, LYING];
    const body = lyingOnTheBack(146, { arms: { near: [-24, -56] }, legs: { near: [-104, -2] } });
    // The crossed leg: its knee opens outwards (shorter in profile) and its ankle rests on the other knee.
    const otherKnee = at(hip, -104, LEN.thigh);
    const knee = at(hip, -34, 26);
    return [mat(), ...body.shapes, line([hip, knee, [otherKnee[0] + 3, otherKnee[1] + 1]], 'far')];
  },

  // Lying on the back, knees bent, feet flat, hips lifted into one line from the shoulders to the knees.
  glute_bridge: () => {
    const shoulder = [92, LYING];
    const body = figure({ hip: at(shoulder, -26, LEN.torso), torso: 154, headAngle: 198, arms: { near: [0, 0] }, legs: { near: [-26, 80, 0] } });
    return [mat(), ...body.shapes];
  },

  // On hands and knees, one arm reaching forward and the opposite leg reaching back, the back long.
  bird_dog: () => {
    const body = figure({
      hip: [94, 101],
      torso: -14,
      headAngle: -2,
      arms: { far: [-8, -6], near: [90, 90] },
      legs: { far: [90, 180, 180], near: [178, 180, 190] },
    });
    return [mat(), ...body.shapes];
  },

  // Seen from the front: lying on the side, the head on the lower arm, knees bent, the top knee opening like a shell.
  side_lying_clam: () => {
    const hip = [142, MAT - 10];
    const shoulder = [98, MAT - 10];
    const feet = [188, MAT - 6];
    return [
      mat(),
      line([shoulder, [74, MAT - 4], [50, MAT - 6]], 'far'),
      line([hip, shoulder], 'torso'),
      line([shoulder, [90, MAT - 14]]),
      head([75, MAT - 19]),
      ...hair([75, MAT - 19]),
      line([[104, MAT - 8], [118, MAT - 2], [134, MAT - 2]]),
      line([hip, [166, MAT - 4], feet]),
      line([hip, [162, MAT - 38], feet]),
      ...motionArc(hip, 46, -52, -16),
    ];
  },

  // Lying on the back, one arm up and the opposite leg bent over the hip; the other arm and leg lowering slowly.
  dead_bug: () => {
    const body = lyingOnTheBack(140, { arms: { far: [-150, -160], near: [-90, -90] }, legs: { far: [-90, 0], near: [-16, -6, -70] } });
    return [mat(), ...body.shapes];
  },

  // Feet hip-width apart, sitting back towards a chair, arms forward for balance.
  bodyweight_squat: () => {
    const ankle = [116, FLOOR - 4];
    const knee = at(ankle, -68, LEN.shin);
    const hip = at(knee, 192, LEN.thigh);
    const body = figure({ hip, torso: -58, headAngle: -66, arms: { near: [-6, -4] }, legs: { near: [12, 112, 0] } });
    const seat = hip[1] + 10;
    return [
      line([[40, seat], [82, seat]], 'prop'),
      line([[44, seat], [44, FLOOR]], 'prop'),
      line([[78, seat], [78, FLOOR]], 'prop'),
      line([[44, seat], [40, seat - 42]], 'prop'),
      ...body.shapes,
    ];
  },

  // Hands on a wall at shoulder height, the body leaning in one line from the heels to the head.
  wall_push_up: () => {
    const wall = 194;
    const lean = -72;
    const hip = chain([118, FLOOR - 4], [[lean, LEN.shin], [lean, LEN.thigh]]).at(-1);
    const body = figure({
      hip,
      torso: lean,
      arms: { far: [26, -34], near: [32, -38] },
      legs: { far: [lean + 180, lean + 180, 0], near: [lean + 180, lean + 180, 0] },
    });
    return [line([[wall, 10], [wall, FLOOR]], 'prop'), ...body.shapes];
  },

  // Seated on the mat with the legs long, pulling an elastic band from the feet towards the ribs, shoulders down.
  band_row: () => {
    const hip = [74, MAT - 6];
    const pull = [116, -8];
    const body = figure({ hip, torso: -92, headAngle: -96, arms: { near: pull }, legs: { near: [2, 0, -84] } });
    const hand = arm(body.shoulder, pull).at(-1);
    const foot = leg(hip, [2, 0]).at(-1);
    return [
      mat(),
      line([hand, [foot[0] + 8, foot[1] - 5]], 'prop'),
      line([[hand[0], hand[1] + 4], [foot[0] + 8, foot[1] + 1]], 'prop'),
      ...body.shapes,
    ];
  },

  // On the forearms and toes, elbows under the shoulders, the body in one line.
  forearm_plank: () => {
    const slope = 166;
    const shoulder = at([152, MAT - 4], -90, LEN.upperArm);
    const body = figure({
      hip: at(shoulder, slope, LEN.torso),
      torso: slope - 180,
      arms: { near: [90, 0] },
      legs: { near: [slope, slope, 100] },
    });
    return [mat(), ...body.shapes];
  },

  // Standing with dumbbells, hips back in a hinge with a long back, the hands lowering to mid-shin.
  dumbbell_romanian_deadlift: () => {
    const knee = at([118, FLOOR - 4], -84, LEN.shin);
    const hip = at(knee, -112, LEN.thigh);
    const hang = [86, 90];
    const body = figure({ hip, torso: 2, headAngle: -6, arms: { near: hang }, legs: { near: [68, 96, 0] } });
    const hand = arm(body.shoulder, hang).at(-1);
    return [
      ...body.shapes,
      line([[hand[0] - 9, hand[1]], [hand[0] + 9, hand[1]]], 'prop'),
      rect([hand[0] - 13, hand[1] - 6], 4, 12),
      rect([hand[0] + 9, hand[1] - 6], 4, 12),
    ];
  },

  // Seated with the legs folded, the back tall, the hands resting on the thighs: the out-breath is the longer line.
  extended_exhale_breathing: () => {
    const body = seated(100, { near: [76, 14] });
    return [mat(), ...body.shapes, curve([124, 38], [136, 32], [150, 38], 'prop'), curve([124, 47], [140, 41], [160, 47], 'prop')];
  },

  // Seated, the hands resting on the lower ribs; the ribs widen sideways with the breath, shown by two soft arcs.
  rib_expansion_breathing: () => {
    const body = seated(100, { near: [96, -34] });
    const ribs = at(body.shoulder, 90, 14);
    return [mat(), ...body.shapes, ...motionArc(ribs, 20, -50, 5), ...motionArc(ribs, 20, 185, 130)];
  },

  // Lying on the back with a cushion under the knees and another under the head, the arms loose beside the body.
  supported_rest_pose: () => {
    const body = lyingOnTheBack(128, { arms: { near: [14, 6] }, legs: { near: [-12, 8, 0] } });
    const knee = at([128, LYING], -12, LEN.thigh);
    return [mat(), ellipse([knee[0], MAT - 6], 15, 6), ellipse([66, MAT - 5], 13, 5), ...body.shapes];
  },

  // Lying flat on the back; a slow arrow runs along the body from the head to the feet as the attention travels.
  body_scan_meditation: () => {
    const body = lyingOnTheBack(124, { arms: { near: [8, 4] }, legs: { near: [-2, 0, -80] } });
    return [mat(), ...body.shapes, ...arrow([70, 82], [170, 82])];
  },

  // Seated and still, the hands on the knees, with a soft ring around the figure for the quiet attention.
  mindful_sitting: () => {
    const body = seated(100, { near: [80, 14] });
    return [mat(), ...body.shapes, ellipse([body.shoulder[0], body.shoulder[1] - 4], 46, 52)];
  },

  // Seated, both hands at the chest, with a small heart in front for the kind words.
  loving_kindness_pause: () => {
    const body = seated(96, { near: [60, -120] });
    return [mat(), ...body.shapes, heart([body.shoulder[0] + 38, body.shoulder[1] + 4], 9)];
  },

  // Lying with the knees bent, a soft lift arrow above the pelvis and a breath line on the exhale.
  gentle_pelvic_floor_activation: () => {
    const body = lyingOnTheBack(140, { legs: { near: [-56, 62, 0] } });
    return [mat(), ...body.shapes, ...arrow([138, 120], [138, 98]), curve([100, 118], [108, 110], [118, 118], 'prop')];
  },

  // Lying with the knees bent, the pelvis rocking slowly: a small arc at the hips for the tilt.
  pelvic_tilts: () => {
    const body = lyingOnTheBack(140, { legs: { near: [-56, 62, 0] } });
    return [mat(), ...body.shapes, ...motionArc([140, 116], 22, 160, 90)];
  },
};

// ---------------------------------------------------------------------------------------------------------------
// Framing and output
// ---------------------------------------------------------------------------------------------------------------

const STYLES = {
  body: { width: WIDTH.body, alpha: ALPHA.body, fill: false },
  torso: { width: WIDTH.torso, alpha: ALPHA.body, fill: false },
  dot: { width: 0, alpha: ALPHA.body, fill: true },
  dotFar: { width: 0, alpha: ALPHA.far, fill: true },
  far: { width: WIDTH.body, alpha: ALPHA.far, fill: false },
  head: { width: 0, alpha: ALPHA.body, fill: true },
  prop: { width: WIDTH.prop, alpha: ALPHA.prop, fill: false },
  floor: { width: WIDTH.floor, alpha: ALPHA.floor, fill: false },
};

const bounds = (shapes) => {
  const points = shapes.flatMap((shape) => shape.box ?? []);
  const xs = points.map(([x]) => x);
  const ys = points.map(([, y]) => y);
  return { left: Math.min(...xs), right: Math.max(...xs), top: Math.min(...ys), bottom: Math.max(...ys) };
};

/**
 * Fits a pose onto the 3:2 output: the drawing is centered and scaled to fill it (never more than [MIN_SPAN]
 * allows), the mat is fitted under the figure and the floor spans the whole width.
 */
function frame(id) {
  const pose = POSES[id];
  if (!pose) throw new Error(`no pose for catalog id "${id}": add one to POSES in tools/illustrations/generate.mjs`);
  const raw = pose();
  const figureBox = bounds(raw.filter((shape) => shape.style !== 'prop' || shape.box));
  const shapes = raw.map((shape) => (shape.mat ? line([[figureBox.left - 8, MAT], [figureBox.right + 8, MAT]], 'prop') : shape));
  const box = bounds([...shapes, line([[figureBox.left, FLOOR], [figureBox.right, FLOOR]], 'floor')]);
  const ratio = VIEW.width / VIEW.height;
  const width = Math.max(box.right - box.left + 2 * PADDING, (box.bottom - box.top + 2 * PADDING) * ratio, MIN_SPAN);
  const height = width / ratio;
  const left = (box.left + box.right) / 2 - width / 2;
  const top = box.bottom + PADDING - height;
  const scale = VIEW.width / width;
  const t = {
    scale,
    x: (x) => (x - left) * scale,
    y: (y) => (y - top) * scale,
    pt: ([x, y]) => `${n((x - left) * scale)},${n((y - top) * scale)}`,
  };
  const out = shapes.map((shape) => ({ style: shape.style, d: shape.path(t) }));
  const floorY = n(t.y(FLOOR));
  out.unshift({ style: 'floor', d: `M8,${floorY} L${VIEW.width - 8},${floorY}` });
  return out;
}

function vectorDrawable(id, shapes, view = VIEW) {
  const paths = shapes.map(({ d, style }) => {
    const s = STYLES[style];
    const paint = s.fill
      ? ['android:fillColor="#FF000000"', ...(s.alpha < 1 ? [`android:fillAlpha="${s.alpha}"`] : [])]
      : [
          'android:fillColor="#00000000"',
          'android:strokeColor="#FF000000"',
          `android:strokeWidth="${s.width}"`,
          'android:strokeLineCap="round"',
          'android:strokeLineJoin="round"',
          ...(s.alpha < 1 ? [`android:strokeAlpha="${s.alpha}"`] : []),
        ];
    return ['    <path', ...paint.map((attr) => `        ${attr}`), `        android:pathData="${d}" />`].join('\n');
  });
  return [
    '<?xml version="1.0" encoding="utf-8"?>',
    `<!-- Generated by tools/illustrations/generate.mjs from the "${id}" pose; do not edit. Tinted with the theme where it is shown. -->`,
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
    `    android:width="${view.width / 2}dp"`,
    `    android:height="${view.height / 2}dp"`,
    `    android:viewportWidth="${view.width}"`,
    `    android:viewportHeight="${view.height}">`,
    ...paths,
    '</vector>',
    '',
  ].join('\n');
}

function svg(id, shapes, view = VIEW) {
  const paths = shapes.map(({ d, style }) => {
    const s = STYLES[style];
    const paint = s.fill
      ? `fill="#000000"${s.alpha < 1 ? ` fill-opacity="${s.alpha}"` : ''}`
      : `fill="none" stroke="#000000" stroke-width="${s.width}" stroke-linecap="round" stroke-linejoin="round"${s.alpha < 1 ? ` stroke-opacity="${s.alpha}"` : ''}`;
    return `  <path ${paint} d="${d}"/>`;
  });
  return [
    `<svg xmlns="http://www.w3.org/2000/svg" width="${view.width}" height="${view.height}" viewBox="0 0 ${view.width} ${view.height}">`,
    `  <!-- Generated by tools/illustrations/generate.mjs from the "${id}" pose; do not edit. -->`,
    ...paths,
    '</svg>',
    '',
  ].join('\n');
}

const json = (value) => `${JSON.stringify(value, null, 2)}\n`;
const imageSetContents = (id) =>
  json({
    images: [{ filename: `exercise_${id}.svg`, idiom: 'universal' }],
    info: { author: 'xcode', version: 1 },
    properties: { 'preserves-vector-representation': true, 'template-rendering-intent': 'template' },
  });
const groupContents = json({ info: { author: 'xcode', version: 1 } });

/**
 * The default avatar (S8): the same softer figure as a head-and-shoulders portrait with the hair in a bun, drawn
 * straight onto a square 96 x 96 canvas. It sits in a circle in the apps and is replaced by the user's own photo.
 */
const AVATAR_VIEW = { width: 96, height: 96 };
const AVATAR = [
  { style: 'dotFar', d: 'M14,96 C14,74 30,64 48,64 C66,64 82,74 82,96 Z' },
  { style: 'body', d: 'M48,54 L48,66' },
  { style: 'dot', d: 'M31,41 A17,17 0 1,0 65,41 A17,17 0 1,0 31,41 Z' },
  { style: 'dot', d: 'M40,17 A8,8 0 1,0 56,17 A8,8 0 1,0 40,17 Z' },
];

/** Every file this generator owns, as path → content. */
function outputs() {
  const ids = JSON.parse(readFileSync(CATALOG, 'utf8')).exercises.map((exercise) => exercise.id);
  const extra = Object.keys(POSES).filter((id) => !ids.includes(id));
  if (extra.length > 0) throw new Error(`poses for ids not in the catalog: ${extra.join(', ')}`);
  const files = new Map([[join(IOS_DIR, 'Contents.json'), groupContents]]);
  for (const id of ids) {
    const shapes = frame(id);
    files.set(join(ANDROID_DIR, `exercise_${id}.xml`), vectorDrawable(id, shapes));
    files.set(join(IOS_DIR, `exercise_${id}.imageset`, `exercise_${id}.svg`), svg(id, shapes));
    files.set(join(IOS_DIR, `exercise_${id}.imageset`, 'Contents.json'), imageSetContents(id));
  }
  files.set(join(ANDROID_DIR, 'avatar_default.xml'), vectorDrawable('avatar_default', AVATAR, AVATAR_VIEW));
  files.set(join(IOS_DIR, 'avatar_default.imageset', 'avatar_default.svg'), svg('avatar_default', AVATAR, AVATAR_VIEW));
  files.set(join(IOS_DIR, 'avatar_default.imageset', 'Contents.json'), imageSetContents('avatar_default').replace('exercise_avatar_default','avatar_default'));
  return { ids, files };
}

/** Generated files for ids that left the catalog. */
function stale(files) {
  const androidStale = readdirSync(ANDROID_DIR)
    .filter((name) => name.startsWith('exercise_') && name.endsWith('.xml'))
    .map((name) => join(ANDROID_DIR, name))
    .filter((path) => !files.has(path));
  const iosStale = existsSync(IOS_DIR)
    ? readdirSync(IOS_DIR)
        .filter((name) => name.endsWith('.imageset') && !files.has(join(IOS_DIR, name, 'Contents.json')))
        .map((name) => join(IOS_DIR, name))
    : [];
  return [...androidStale, ...iosStale];
}

function preview(target, ids, dark) {
  const cards = ids.map((id) => `<figure><div>${svg(id, frame(id))}</div><figcaption>${id}</figcaption></figure>`).join('\n');
  const css =
    'body{font:14px system-ui;margin:16px;display:grid;grid-template-columns:repeat(4,1fr);gap:12px;background:#f2eff4}' +
    'figure{margin:0;background:#fff;border-radius:12px;padding:8px}figure div{color:#7a2e57}' +
    'svg{width:100%;height:auto;display:block}path[stroke]{stroke:currentColor}path[fill="#000000"]{fill:currentColor}' +
    'body.dark{background:#1d1a20;color:#eee}.dark figure{background:#2b2530}.dark figure div{color:#f2b8d3}';
  writeFileSync(target, `<!doctype html><meta charset="utf-8"><style>${css}</style><body class="${dark ? 'dark' : ''}">${cards}</body>`);
}

const args = process.argv.slice(2);
const { ids, files } = outputs();
if (args[0] === '--preview') {
  preview(args[1] ?? 'illustrations-preview.html', ids, args.includes('--dark'));
} else if (args[0] === '--check') {
  const problems = [...files].filter(([path, content]) => !existsSync(path) || readFileSync(path, 'utf8') !== content).map(([path]) => path);
  problems.push(...stale(files));
  if (problems.length > 0) {
    console.error(`Exercise illustrations are out of date; run node tools/illustrations/generate.mjs\n${problems.join('\n')}`);
    process.exit(1);
  }
  console.log(`Exercise illustrations are up to date (${ids.length}).`);
} else {
  for (const path of stale(files)) rmSync(path, { recursive: true, force: true });
  for (const [path, content] of files) {
    mkdirSync(dirname(path), { recursive: true });
    writeFileSync(path, content);
  }
  console.log(`Wrote ${ids.length} exercise illustrations for Android and iOS.`);
}
