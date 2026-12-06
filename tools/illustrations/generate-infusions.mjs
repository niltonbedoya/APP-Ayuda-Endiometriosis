#!/usr/bin/env node
// One source for the infusion plant illustrations (S10, decision D4): a calm line drawing of the plant (leaf, flower,
// root or spice) of every infusion in `shared/contracts/catalog/infusions.json`. Our own drawings, so there is no
// licensing question. It writes, from the same shapes:
//   - Android VectorDrawables: android/app/src/main/res/drawable/infusion_<id>.xml
//   - iOS vector assets:       ios/AyudaEndo/Resources/Assets.xcassets/Infusions/infusion_<id>.imageset/
// Everything is drawn in one color (black) with alpha for depth; each app tints it with its theme color, so it reads
// in light and dark mode. There is never text in an image.
//
// Usage (plain Node, no dependencies):
//   node tools/illustrations/generate-infusions.mjs          write every file
//   node tools/illustrations/generate-infusions.mjs --check  fail when a generated file is missing or out of date
//   node tools/illustrations/generate-infusions.mjs --preview <file.html> [--dark]  an HTML sheet of every drawing

import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..', '..');
const CATALOG = join(ROOT, 'shared', 'contracts', 'catalog', 'infusions.json');
const ANDROID_DIR = join(ROOT, 'android', 'app', 'src', 'main', 'res', 'drawable');
const IOS_DIR = join(ROOT, 'ios', 'AyudaEndo', 'Resources', 'Assets.xcassets', 'Infusions');

const VIEW = { width: 240, height: 160 };
const n = (value) => {
  const rounded = Math.round(value * 10) / 10;
  return Object.is(rounded, -0) ? '0' : String(rounded);
};
const rad = (deg) => (deg * Math.PI) / 180;
const polar = ([x, y], angle, length) => [x + Math.cos(rad(angle)) * length, y + Math.sin(rad(angle)) * length];
const P = ([x, y]) => `${n(x)},${n(y)}`;

/** Styles: stroke width and alpha, and an optional soft fill so shapes have body without a heavy outline. */
const STYLES = {
  line: { width: 4, strokeAlpha: 1, fillAlpha: 0 },
  thin: { width: 2.5, strokeAlpha: 1, fillAlpha: 0 },
  soft: { width: 3, strokeAlpha: 0.5, fillAlpha: 0 },
  leaf: { width: 4, strokeAlpha: 1, fillAlpha: 0.16 },
  solid: { width: 0, strokeAlpha: 0, fillAlpha: 1 },
};

const shape = (style, d) => ({ style, d });
const polyline = (style, points) => shape(style, `M${points.map(P).join(' L')}`);
const curve = (style, from, control, to) => shape(style, `M${P(from)} Q${P(control)} ${P(to)}`);
const circle = (style, [cx, cy], r) =>
  shape(style, `M${n(cx - r)},${n(cy)} A${n(r)},${n(r)} 0 1,0 ${n(cx + r)},${n(cy)} A${n(r)},${n(r)} 0 1,0 ${n(cx - r)},${n(cy)} Z`);

/** A pointed oval leaf from [base] along [angle]; [halfWidth] is its widest half. The midrib is a separate shape. */
function leaf(base, angle, length, halfWidth, style = 'leaf', rib = true) {
  const tip = polar(base, angle, length);
  const mid = polar(base, angle, length / 2);
  const c1 = polar(mid, angle + 90, halfWidth * 2);
  const c2 = polar(mid, angle - 90, halfWidth * 2);
  const shapes = [shape(style, `M${P(base)} Q${P(c1)} ${P(tip)} Q${P(c2)} ${P(base)} Z`)];
  if (rib) shapes.push(polyline('soft', [base, polar(base, angle, length * 0.82)]));
  return shapes;
}

/** A pointed oval between two ends, with [ridges] lines along it (a pod). */
function pod(center, angle, length, halfWidth) {
  const a = polar(center, angle + 180, length / 2);
  const b = polar(center, angle, length / 2);
  const out = [shape('leaf', `M${P(a)} Q${P(polar(center, angle + 90, halfWidth * 2))} ${P(b)} Q${P(polar(center, angle - 90, halfWidth * 2))} ${P(a)} Z`)];
  for (const k of [-0.5, 0, 0.5]) out.push(curve('soft', a, polar(center, angle + 90, halfWidth * 2 * k), b));
  return out;
}

/** A rotated rounded stick of [length] and [width] with a rolled end (a cinnamon quill). */
function quill(center, angle, length, width) {
  const a = polar(center, angle + 180, length / 2);
  const b = polar(center, angle, length / 2);
  const corners = [polar(a, angle + 90, width / 2), polar(b, angle + 90, width / 2), polar(b, angle - 90, width / 2), polar(a, angle - 90, width / 2)];
  return [
    shape('leaf', `M${corners.map(P).join(' L')} Z`),
    circle('line', b, width / 2),
    circle('soft', b, width / 5),
    polyline('soft', [polar(center, angle, -length / 4), polar(center, angle, length / 5)]),
  ];
}

/** Scales and moves path commands given as [letter, ...numbers] lists (numbers are x,y pairs). */
const transformPath = (commands, [cx, cy], s, [ox, oy]) =>
  commands
    .map(([letter, ...nums]) => letter + nums.map((v, i) => n(i % 2 === 0 ? ox + (v - cx) * s : oy + (v - cy) * s)).join(' '))
    .join(' ');

const HEART = [['M', 120, 135], ['C', 70, 115, 62, 70, 98, 62], ['C', 112, 59, 120, 68, 120, 76], ['C', 120, 68, 128, 59, 142, 62], ['C', 178, 70, 170, 115, 120, 135]];

const bezier = (from, control, to, t) => [
  (1 - t) ** 2 * from[0] + 2 * (1 - t) * t * control[0] + t ** 2 * to[0],
  (1 - t) ** 2 * from[1] + 2 * (1 - t) * t * control[1] + t ** 2 * to[1],
];

/** A branch with short needle-like leaves fanned from points along it (rooibos). */
function needleBranch(from, control, to, tufts) {
  const out = [curve('line', from, control, to)];
  for (let i = 1; i <= tufts; i += 1) {
    const t = i / (tufts + 0.6);
    const at = bezier(from, control, to, t);
    const direction = (Math.atan2(to[1] - from[1], to[0] - from[0]) * 180) / Math.PI;
    for (const turn of [-55, -20, 20, 55]) out.push(polyline('thin', [at, polar(at, direction + turn, 15)]));
  }
  return out;
}

const DRAWINGS = {
  chamomile: () => {
    const center = [120, 62];
    const petals = Array.from({ length: 12 }, (_, i) => leaf(polar(center, i * 30, 10), i * 30, 27, 5, 'leaf', false)).flat();
    return [
      curve('line', [120, 100], [126, 126], [119, 152]),
      ...leaf([121, 130], -38, 24, 5),
      ...leaf([120, 140], 218, 22, 5),
      ...petals,
      circle('solid', center, 9),
    ];
  },
  peppermint: () => [
    polyline('line', [[120, 152], [120, 38]]),
    ...[128, 98, 68].flatMap((y) => [...leaf([120, y], -38, 40, 10), ...leaf([120, y], -142, 40, 10)]),
    ...leaf([120, 42], -90, 22, 7),
  ],
  fennel: () => {
    const umbel = [-165, -140, -115, -90, -65, -40, -15].flatMap((a) => [polyline('thin', [[120, 72], polar([120, 72], a, 40)]), circle('solid', polar([120, 72], a, 40), 3)]);
    const frond = (sign) => [
      polyline('thin', [[120, 130], polar([120, 130], sign > 0 ? -35 : -145, 34)]),
      ...[-70, -42, -14].map((a) => polyline('thin', [polar([120, 130], sign > 0 ? -35 : -145, 18 + (a + 70) / 4), polar(polar([120, 130], sign > 0 ? -35 : -145, 18 + (a + 70) / 4), sign > 0 ? a : 180 - a, 14)])),
    ];
    return [polyline('line', [[120, 152], [120, 72]]), ...umbel, ...frond(1), ...frond(-1)];
  },
  rooibos: () => [...needleBranch([122, 152], [128, 96], [152, 40], 6), ...needleBranch([118, 152], [110, 104], [84, 54], 5)],
  lemon_verbena: () => [
    polyline('line', [[120, 152], [120, 30]]),
    ...[124, 94, 64].flatMap((y) => [...leaf([120, y], -22, 46, 6), ...leaf([120, y], -158, 46, 6)]),
    ...leaf([120, 34], -90, 24, 5),
  ],
  poleo_mint: () => [
    polyline('line', [[120, 152], [120, 26]]),
    ...[136, 112, 88, 64, 40].flatMap((y) => [...leaf([120, y], -48, 24, 9), ...leaf([120, y], -132, 24, 9)]),
    circle('leaf', [120, 24], 7),
  ],
  linden: () => {
    const tx = (commands, s, o) => shape('leaf', `${transformPath(commands, [120, 97], s, o)} Z`);
    return [
      tx(HEART, 0.78, [88, 100]),
      polyline('soft', [[88, 137], [88, 76]]),
      polyline('soft', [[88, 118], [70, 98]]),
      polyline('soft', [[88, 118], [106, 98]]),
      curve('line', [150, 22], [168, 40], [160, 58]),
      ...leaf([164, 34], 120, 56, 9),
      ...[[160, 62], [150, 70], [170, 70], [160, 80]].map((c) => circle('leaf', c, 5)),
    ];
  },
  lemon_balm: () => [
    polyline('line', [[120, 152], [120, 120]]),
    ...leaf([120, 124], -62, 76, 24),
    ...leaf([120, 124], -118, 76, 24),
    ...[0.3, 0.5, 0.7].flatMap((t) => [
      polyline('thin', [polar([120, 124], -62, 76 * t), polar(polar([120, 124], -62, 76 * t), -20, 16)]),
      polyline('thin', [polar([120, 124], -118, 76 * t), polar(polar([120, 124], -118, 76 * t), -160, 16)]),
    ]),
  ],
  lavender: () => [
    polyline('line', [[120, 152], [120, 26]]),
    ...[84, 68, 52, 38].flatMap((y) => [...leaf([120, y], -62, 15, 4.5, 'leaf', false), ...leaf([120, y], -118, 15, 4.5, 'leaf', false)]),
    ...leaf([120, 36], -90, 15, 4.5, 'leaf', false),
    ...leaf([120, 152], -128, 56, 4.5),
    ...leaf([120, 152], -52, 56, 4.5),
  ],
  ginger_lemon: () => {
    const root = 'M30,122 C30,102 50,100 56,107 C62,92 82,94 84,106 C94,100 110,106 106,120 C114,130 100,144 84,140 C74,150 52,148 46,140 C32,144 24,132 30,122 Z';
    const lemon = [circle('leaf', [166, 62], 32), circle('line', [166, 62], 25)];
    const segments = Array.from({ length: 8 }, (_, i) => polyline('soft', [[166, 62], polar([166, 62], i * 45, 25)]));
    return [
      shape('leaf', root),
      polyline('soft', [[50, 120], [64, 120]]),
      polyline('soft', [[74, 126], [90, 126]]),
      polyline('soft', [[44, 130], [54, 130]]),
      ...lemon,
      ...segments,
    ];
  },
  cinnamon: () => [...quill([112, 56], -14, 150, 20), ...quill([128, 106], 10, 150, 20)],
  cardamom: () => [...pod([78, 96], -22, 66, 17), ...pod([128, 74], 14, 66, 17), ...pod([160, 108], -58, 64, 16)],
};

function vectorDrawable(id, shapes) {
  const paths = shapes.map(({ d, style }) => {
    const s = STYLES[style];
    const paint = [
      ...(s.fillAlpha > 0 ? ['android:fillColor="#FF000000"', ...(s.fillAlpha < 1 ? [`android:fillAlpha="${s.fillAlpha}"`] : [])] : ['android:fillColor="#00000000"']),
      ...(s.width > 0
        ? [
            'android:strokeColor="#FF000000"',
            `android:strokeWidth="${s.width}"`,
            'android:strokeLineCap="round"',
            'android:strokeLineJoin="round"',
            ...(s.strokeAlpha < 1 ? [`android:strokeAlpha="${s.strokeAlpha}"`] : []),
          ]
        : []),
    ];
    return ['    <path', ...paint.map((attr) => `        ${attr}`), `        android:pathData="${d}" />`].join('\n');
  });
  return [
    '<?xml version="1.0" encoding="utf-8"?>',
    `<!-- Generated by tools/illustrations/generate-infusions.mjs from the "${id}" drawing; do not edit. Tinted with the theme where it is shown. -->`,
    '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
    `    android:width="${VIEW.width / 2}dp"`,
    `    android:height="${VIEW.height / 2}dp"`,
    `    android:viewportWidth="${VIEW.width}"`,
    `    android:viewportHeight="${VIEW.height}">`,
    ...paths,
    '</vector>',
    '',
  ].join('\n');
}

function svg(id, shapes) {
  const paths = shapes.map(({ d, style }) => {
    const s = STYLES[style];
    const fill = s.fillAlpha > 0 ? `fill="#000000"${s.fillAlpha < 1 ? ` fill-opacity="${s.fillAlpha}"` : ''}` : 'fill="none"';
    const stroke = s.width > 0 ? ` stroke="#000000" stroke-width="${s.width}" stroke-linecap="round" stroke-linejoin="round"${s.strokeAlpha < 1 ? ` stroke-opacity="${s.strokeAlpha}"` : ''}` : '';
    return `  <path ${fill}${stroke} d="${d}"/>`;
  });
  return [
    `<svg xmlns="http://www.w3.org/2000/svg" width="${VIEW.width}" height="${VIEW.height}" viewBox="0 0 ${VIEW.width} ${VIEW.height}">`,
    `  <!-- Generated by tools/illustrations/generate-infusions.mjs from the "${id}" drawing; do not edit. -->`,
    ...paths,
    '</svg>',
    '',
  ].join('\n');
}

const json = (value) => `${JSON.stringify(value, null, 2)}\n`;
const imageSetContents = (id) =>
  json({
    images: [{ filename: `infusion_${id}.svg`, idiom: 'universal' }],
    info: { author: 'xcode', version: 1 },
    properties: { 'preserves-vector-representation': true, 'template-rendering-intent': 'template' },
  });
const groupContents = json({ info: { author: 'xcode', version: 1 } });

/** Every file this generator owns, as path → content. */
function outputs() {
  const ids = JSON.parse(readFileSync(CATALOG, 'utf8')).infusions.map((infusion) => infusion.id);
  const extra = Object.keys(DRAWINGS).filter((id) => !ids.includes(id));
  if (extra.length > 0) throw new Error(`drawings for ids not in the catalog: ${extra.join(', ')}`);
  const files = new Map([[join(IOS_DIR, 'Contents.json'), groupContents]]);
  const drawings = new Map();
  for (const id of ids) {
    const draw = DRAWINGS[id];
    if (!draw) throw new Error(`no drawing for catalog id "${id}": add one to DRAWINGS in tools/illustrations/generate-infusions.mjs`);
    const shapes = draw();
    drawings.set(id, shapes);
    files.set(join(ANDROID_DIR, `infusion_${id}.xml`), vectorDrawable(id, shapes));
    files.set(join(IOS_DIR, `infusion_${id}.imageset`, `infusion_${id}.svg`), svg(id, shapes));
    files.set(join(IOS_DIR, `infusion_${id}.imageset`, 'Contents.json'), imageSetContents(id));
  }
  return { ids, files, drawings };
}

/** Generated files for ids that left the catalog. */
function stale(files) {
  const androidStale = readdirSync(ANDROID_DIR)
    .filter((name) => name.startsWith('infusion_') && name.endsWith('.xml'))
    .map((name) => join(ANDROID_DIR, name))
    .filter((path) => !files.has(path));
  const iosStale = existsSync(IOS_DIR)
    ? readdirSync(IOS_DIR)
        .filter((name) => name.endsWith('.imageset') && !files.has(join(IOS_DIR, name, 'Contents.json')))
        .map((name) => join(IOS_DIR, name))
    : [];
  return [...androidStale, ...iosStale];
}

function preview(target, ids, drawings, dark) {
  const cards = ids.map((id) => `<figure><div>${svg(id, drawings.get(id))}</div><figcaption>${id}</figcaption></figure>`).join('\n');
  const css =
    'body{font:14px system-ui;margin:16px;display:grid;grid-template-columns:repeat(4,1fr);gap:12px;background:#eef5ee}' +
    'figure{margin:0;background:#fff;border-radius:12px;padding:8px}figure div{color:#3f6b4d}' +
    'svg{width:100%;height:auto;display:block}path[stroke]{stroke:currentColor}path[fill="#000000"]{fill:currentColor}' +
    'body.dark{background:#1d1a20;color:#eee}.dark figure{background:#2b2530}.dark figure div{color:#9fd3ad}';
  writeFileSync(target, `<!doctype html><meta charset="utf-8"><style>${css}</style><body class="${dark ? 'dark' : ''}">${cards}</body>`);
}

const args = process.argv.slice(2);
const { ids, files, drawings } = outputs();
if (args[0] === '--preview') {
  preview(args[1] ?? 'infusions-preview.html', ids, drawings, args.includes('--dark'));
} else if (args[0] === '--check') {
  const problems = [...files].filter(([path, content]) => !existsSync(path) || readFileSync(path, 'utf8') !== content).map(([path]) => path);
  problems.push(...stale(files));
  if (problems.length > 0) {
    console.error(`Infusion illustrations are out of date; run node tools/illustrations/generate-infusions.mjs\n${problems.join('\n')}`);
    process.exit(1);
  }
  console.log(`Infusion illustrations are up to date (${ids.length}).`);
} else {
  for (const path of stale(files)) rmSync(path, { recursive: true, force: true });
  for (const [path, content] of files) {
    mkdirSync(dirname(path), { recursive: true });
    writeFileSync(path, content);
  }
  console.log(`Wrote ${ids.length} infusion illustrations for Android and iOS.`);
}
