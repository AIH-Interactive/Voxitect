'use strict';

const fs = require('fs');
const path = require('path');
const sharp = require('sharp');

const WIDTH = 1600;
const HEIGHT = 900;
// Keep generated scenes and optional locally supplied textures outside Git.
const OUT_DIR = path.resolve(process.env.VOX_OUTPUT || path.join(__dirname, '../../../.local-docs/penpot'));
const TEX_DIR = process.env.VOX_TEXTURES ? path.resolve(process.env.VOX_TEXTURES) : null;

const TEXTURE_NAMES = [
  'oak_log', 'spruce_log', 'spruce_planks', 'stone', 'cobblestone',
  'deepslate_tiles', 'stone_bricks', 'dirt', 'grass_block_top',
  'white_terracotta', 'bricks', 'oak_leaves', 'mossy_cobblestone',
  'sand', 'basalt_side', 'deepslate_bricks',
];

const MATERIAL_TEXTURES = {
  grass:       { top: 'grass_block_top', side: 'dirt', topOpacity: 0.30, sideOpacity: 0.36, topBlend: 'multiply' },
  grassDark:   { top: 'grass_block_top', side: 'dirt', topOpacity: 0.30, sideOpacity: 0.36, topBlend: 'multiply' },
  grassLight:  { top: 'grass_block_top', side: 'dirt', topOpacity: 0.28, sideOpacity: 0.36, topBlend: 'multiply' },
  dirt:        { all: 'dirt', opacity: 0.38 },
  stone:       { all: 'stone', opacity: 0.38 },
  stoneDark:   { all: 'deepslate_bricks', opacity: 0.38 },
  stoneLight:  { all: 'stone_bricks', opacity: 0.38 },
  cobble:      { all: 'cobblestone', opacity: 0.42 },
  mossStone:   { all: 'mossy_cobblestone', opacity: 0.40 },
  plaster:     { all: 'white_terracotta', opacity: 0.34 },
  plasterWarm: { all: 'white_terracotta', opacity: 0.34 },
  timber:      { all: 'oak_log', opacity: 0.42 },
  timberDark:  { all: 'spruce_log', opacity: 0.42 },
  woodPlank:   { all: 'spruce_planks', opacity: 0.42 },
  slate:       { all: 'deepslate_tiles', opacity: 0.42 },
  slateDark:   { all: 'deepslate_tiles', opacity: 0.40 },
  slateRidge:  { all: 'deepslate_tiles', opacity: 0.40 },
  brick:       { all: 'bricks', opacity: 0.44 },
  leaf:        { all: 'oak_leaves', opacity: 0.30, blend: 'multiply' },
  leafLight:   { all: 'oak_leaves', opacity: 0.28, blend: 'multiply' },
  leafAutumn:  { all: 'oak_leaves', opacity: 0.30, blend: 'multiply' },
  pine:        { all: 'oak_leaves', opacity: 0.30, blend: 'multiply' },
  pineDark:    { all: 'oak_leaves', opacity: 0.28, blend: 'multiply' },
  trunk:       { all: 'oak_log', opacity: 0.42 },
  basalt:      { all: 'basalt_side', opacity: 0.42 },
  basaltDark:  { all: 'deepslate_bricks', opacity: 0.40 },
  cavernRock:  { all: 'stone', opacity: 0.38 },
  sand:        { all: 'sand', opacity: 0.38 },
};

function loadTextures(dir) {
  if (!dir) return null;
  const loaded = {};
  let count = 0;
  for (const name of TEXTURE_NAMES) {
    const filePath = path.join(dir, `${name}.png`);
    if (fs.existsSync(filePath)) {
      const b64 = fs.readFileSync(filePath).toString('base64');
      loaded[name] = `data:image/png;base64,${b64}`;
      count++;
    }
  }
  return count > 0 ? loaded : null;
}

const LOADED_TEXTURES = loadTextures(TEX_DIR);

// Deterministic PRNG (Mulberry32)
function createRng(seed) {
  let s = seed >>> 0;
  return function rng() {
    s = (s + 0x6d2b79f5) >>> 0;
    let t = Math.imul(s ^ (s >>> 15), 1 | s);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function hash3(x, y, z) {
  let h = (x * 374761393 + y * 668265263 + z * 2147483647) | 0;
  h = Math.imul(h ^ (h >>> 13), 1274126177);
  return ((h ^ (h >>> 16)) >>> 0) / 4294967296;
}

function clamp(v, lo, hi) {
  return v < lo ? lo : v > hi ? hi : v;
}

function lerp(a, b, t) {
  return a + (b - a) * t;
}

function rgbHex(r, g, b) {
  const rr = clamp(Math.round(r), 0, 255).toString(16).padStart(2, '0');
  const gg = clamp(Math.round(g), 0, 255).toString(16).padStart(2, '0');
  const bb = clamp(Math.round(b), 0, 255).toString(16).padStart(2, '0');
  return `#${rr}${gg}${bb}`;
}

function shadeRgb(base, factor, jitter, tint) {
  let r = base[0] * factor + jitter;
  let g = base[1] * factor + jitter;
  let b = base[2] * factor + jitter;
  if (tint) {
    r = lerp(r, tint[0], tint[3]);
    g = lerp(g, tint[1], tint[3]);
    b = lerp(b, tint[2], tint[3]);
  }
  return rgbHex(r, g, b);
}

// Material definitions
const MATERIALS = {
  grass:       { rgb: [104, 158, 72],  jitter: 14 },
  grassDark:   { rgb: [78, 130, 56],   jitter: 12 },
  grassLight:  { rgb: [132, 178, 86],  jitter: 12 },
  dirt:        { rgb: [122, 92, 66],   jitter: 12 },
  stone:       { rgb: [134, 138, 142], jitter: 16 },
  stoneDark:   { rgb: [92, 97, 104],   jitter: 14 },
  stoneLight:  { rgb: [166, 168, 166], jitter: 12 },
  cobble:      { rgb: [148, 146, 138], jitter: 20 },
  mossStone:   { rgb: [106, 128, 96],  jitter: 16 },
  plaster:     { rgb: [236, 226, 204], jitter: 9  },
  plasterWarm: { rgb: [226, 212, 186], jitter: 9  },
  timber:      { rgb: [96, 66, 44],    jitter: 10 },
  timberDark:  { rgb: [68, 46, 32],    jitter: 8  },
  woodPlank:   { rgb: [142, 102, 66],  jitter: 12 },
  slate:       { rgb: [76, 88, 108],   jitter: 14 },
  slateDark:   { rgb: [56, 66, 84],    jitter: 12 },
  slateRidge:  { rgb: [102, 114, 132], jitter: 10 },
  brick:       { rgb: [154, 102, 86],  jitter: 14 },
  leaf:        { rgb: [74, 132, 58],   jitter: 18 },
  leafLight:   { rgb: [112, 164, 72],  jitter: 16 },
  leafAutumn:  { rgb: [196, 128, 56],  jitter: 16 },
  pine:        { rgb: [48, 92, 56],    jitter: 14 },
  pineDark:    { rgb: [36, 72, 46],    jitter: 12 },
  trunk:       { rgb: [104, 74, 50],   jitter: 10 },
  water:       { rgb: [66, 148, 186],  jitter: 10, alpha: 0.86, water: true },
  waterFoam:   { rgb: [188, 226, 240], jitter: 8,  alpha: 0.92, water: true },
  waterCave:   { rgb: [36, 102, 138],  jitter: 10, alpha: 0.86, water: true },
  windowGlow:  { rgb: [255, 214, 118], jitter: 8,  emissive: true, glowColor: '#ffcf6e', glowR: 44 },
  lantern:     { rgb: [255, 198, 92],  jitter: 6,  emissive: true, glowColor: '#ffb84d', glowR: 52 },
  iron:        { rgb: [54, 58, 64],    jitter: 6  },
  flowerRed:   { rgb: [212, 78, 76],   jitter: 12 },
  flowerYel:   { rgb: [236, 198, 68],  jitter: 12 },
  flowerBlu:   { rgb: [102, 146, 224], jitter: 12 },
  reed:        { rgb: [122, 146, 70],  jitter: 12 },
  smoke:       { rgb: [228, 232, 238], jitter: 8,  alpha: 0.52 },
  basalt:      { rgb: [54, 58, 70],    jitter: 12 },
  basaltDark:  { rgb: [36, 40, 50],    jitter: 10 },
  cavernRock:  { rgb: [72, 74, 88],    jitter: 14 },
  crystalCyan: { rgb: [86, 234, 246],  jitter: 12, emissive: true, glowColor: '#56eaf6', glowR: 64 },
  crystalPurp: { rgb: [186, 112, 246], jitter: 12, emissive: true, glowColor: '#ba70f6', glowR: 58 },
  shroomGlow:  { rgb: [110, 244, 188], jitter: 10, emissive: true, glowColor: '#6ef4bc', glowR: 40 },
  fire:        { rgb: [255, 146, 48],  jitter: 14, emissive: true, glowColor: '#ff8a2b', glowR: 72 },
  banner:      { rgb: [178, 52, 56],   jitter: 8  },
  sand:        { rgb: [198, 180, 142], jitter: 10 },
};

class VoxelWorld {
  constructor() {
    this.map = new Map();
  }

  key(x, y, z) {
    return `${x},${y},${z}`;
  }

  set(x, y, z, mat) {
    x = Math.round(x);
    y = Math.round(y);
    z = Math.round(z);
    if (!mat) {
      this.map.delete(this.key(x, y, z));
      return;
    }
    this.map.set(this.key(x, y, z), { x, y, z, mat });
  }

  get(x, y, z) {
    return this.map.get(this.key(x, y, z));
  }

  hasOpaque(x, y, z) {
    const v = this.map.get(this.key(x, y, z));
    if (!v) return false;
    const m = MATERIALS[v.mat];
    return !m.alpha;
  }

  fillBox(x0, y0, z0, x1, y1, z1, mat) {
    const ax = Math.min(x0, x1), bx = Math.max(x0, x1);
    const ay = Math.min(y0, y1), by = Math.max(y0, y1);
    const az = Math.min(z0, z1), bz = Math.max(z0, z1);
    for (let x = ax; x <= bx; x++) {
      for (let y = ay; y <= by; y++) {
        for (let z = az; z <= bz; z++) {
          this.set(x, y, z, mat);
        }
      }
    }
  }

  // Soft directional shadow check
  inShadow(x, y, z, sunDir) {
    const [dx, dy, dz] = sunDir;
    for (let step = 1; step <= 14; step++) {
      const sx = Math.round(x + dx * step);
      const sy = Math.round(y + dy * step);
      const sz = Math.round(z + dz * step);
      if (this.hasOpaque(sx, sy, sz)) return true;
    }
    return false;
  }

  // Face ambient occlusion count (0..4)
  aoTop(x, y, z) {
    let occ = 0;
    if (this.hasOpaque(x + 1, y + 1, z)) occ++;
    if (this.hasOpaque(x - 1, y + 1, z)) occ++;
    if (this.hasOpaque(x, y + 1, z + 1)) occ++;
    if (this.hasOpaque(x, y + 1, z - 1)) occ++;
    if (this.hasOpaque(x + 1, y + 1, z + 1)) occ += 0.5;
    if (this.hasOpaque(x - 1, y + 1, z - 1)) occ += 0.5;
    return Math.min(occ, 4);
  }

  aoRight(x, y, z) { // +x face
    let occ = 0;
    if (this.hasOpaque(x + 1, y + 1, z)) occ++;
    if (this.hasOpaque(x + 1, y - 1, z)) occ++;
    if (this.hasOpaque(x + 1, y, z + 1)) occ++;
    if (this.hasOpaque(x + 1, y, z - 1)) occ++;
    return Math.min(occ, 4);
  }

  aoLeft(x, y, z) { // +z face
    let occ = 0;
    if (this.hasOpaque(x, y + 1, z + 1)) occ++;
    if (this.hasOpaque(x, y - 1, z + 1)) occ++;
    if (this.hasOpaque(x + 1, y, z + 1)) occ++;
    if (this.hasOpaque(x - 1, y, z + 1)) occ++;
    return Math.min(occ, 4);
  }
}

// Helper: add a lush deciduous voxel tree
function addTree(world, cx, baseY, cz, rng, style = 'oak') {
  const trunkH = style === 'pine' ? 3 + Math.floor(rng() * 2) : 4 + Math.floor(rng() * 3);
  for (let y = 0; y < trunkH; y++) {
    world.set(cx, baseY + y, cz, 'trunk');
  }

  if (style === 'pine') {
    const layers = 5 + Math.floor(rng() * 3);
    for (let i = 0; i < layers; i++) {
      const y = baseY + trunkH - 1 + i;
      const rad = Math.max(0, Math.ceil((layers - i) * 0.55));
      for (let dx = -rad; dx <= rad; dx++) {
        for (let dz = -rad; dz <= rad; dz++) {
          if (Math.abs(dx) + Math.abs(dz) <= rad + (i % 2 === 0 ? 1 : 0)) {
            const mat = rng() < 0.35 ? 'pineDark' : 'pine';
            world.set(cx + dx, y, cz + dz, mat);
          }
        }
      }
    }
    world.set(cx, baseY + trunkH - 1 + layers, cz, 'pine');
    return;
  }

  // Oak / lush broadleaf canopy
  const canopyY = baseY + trunkH;
  const rx = 2 + Math.floor(rng() * 2);
  const ry = 2 + Math.floor(rng() * 2);
  for (let dx = -rx; dx <= rx; dx++) {
    for (let dy = -1; dy <= ry; dy++) {
      for (let dz = -rx; dz <= rx; dz++) {
        const dist = (dx * dx) / (rx * rx + 0.6) + (dy * dy) / (ry * ry + 0.6) + (dz * dz) / (rx * rx + 0.6);
        if (dist <= 1.05 + rng() * 0.18) {
          let mat = 'leaf';
          if (dy >= 1 && rng() < 0.45) mat = 'leafLight';
          else if (style === 'autumn' && rng() < 0.6) mat = 'leafAutumn';
          world.set(cx + dx, canopyY + dy, cz + dz, mat);
        }
      }
    }
  }
}

// Helper: add a small voxel bush
function addBush(world, x, y, z, rng) {
  world.set(x, y, z, rng() < 0.5 ? 'leaf' : 'leafLight');
  if (rng() < 0.7) world.set(x + 1, y, z, 'leaf');
  if (rng() < 0.7) world.set(x, y, z + 1, 'leafLight');
  if (rng() < 0.5) world.set(x, y + 1, z, 'leafLight');
}

// ============================================================================
// SVG BACKDROP & ATMOSPHERE GENERATORS
// ============================================================================

function buildDaylightBackdrop(opts = {}) {
  const skyTop = opts.skyTop || '#4a8fe0';
  const skyMid = opts.skyMid || '#8ac2f5';
  const skyBot = opts.skyBot || '#dceeff';
  const sunX = opts.sunX ?? 260;
  const sunY = opts.sunY ?? 150;
  const sunColor = opts.sunColor || '#fff6d6';
  const hill1 = opts.hill1 || '#8ab0cf';
  const hill2 = opts.hill2 || '#6b94b4';
  const hill3 = opts.hill3 || '#58827a';

  // Stepped voxel-style distant hills
  function voxelHillPath(baseY, amp, freq, phase, stepW) {
    let d = `M 0 ${HEIGHT} L 0 ${baseY}`;
    for (let x = 0; x <= WIDTH; x += stepW) {
      const h = Math.round((Math.sin(x * freq + phase) * amp + Math.cos(x * freq * 0.47 + phase * 1.7) * amp * 0.55) / 10) * 10;
      const y = Math.round(baseY - h);
      d += ` L ${x} ${y} L ${x + stepW} ${y}`;
    }
    d += ` L ${WIDTH} ${HEIGHT} Z`;
    return d;
  }

  // Voxel cloud clusters
  function cloud(cx, cy, s) {
    const blocks = [
      [-2, 0, 5, 1], [-1, -1, 3, 1], [0, -2, 2, 1], [-3, 1, 6, 1],
    ];
    let out = `<g opacity="0.88">`;
    for (const [bx, by, bw, bh] of blocks) {
      out += `<rect x="${cx + bx * s}" y="${cy + by * s}" width="${bw * s}" height="${bh * s}" fill="#ffffff"/>`;
      out += `<rect x="${cx + bx * s}" y="${cy + (by + bh) * s - 4}" width="${bw * s}" height="4" fill="#d8e9fa"/>`;
    }
    out += `</g>`;
    return out;
  }

  return `
  <defs>
    <linearGradient id="skyGrad" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="${skyTop}"/>
      <stop offset="55%" stop-color="${skyMid}"/>
      <stop offset="100%" stop-color="${skyBot}"/>
    </linearGradient>
    <radialGradient id="sunGlow" cx="50%" cy="50%" r="50%">
      <stop offset="0%" stop-color="${sunColor}" stop-opacity="0.95"/>
      <stop offset="28%" stop-color="${sunColor}" stop-opacity="0.45"/>
      <stop offset="100%" stop-color="${sunColor}" stop-opacity="0"/>
    </radialGradient>
    <linearGradient id="hazeGrad" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="${skyBot}" stop-opacity="0"/>
      <stop offset="100%" stop-color="${skyBot}" stop-opacity="0.45"/>
    </linearGradient>
  </defs>
  <rect width="${WIDTH}" height="${HEIGHT}" fill="url(#skyGrad)"/>
  <circle cx="${sunX}" cy="${sunY}" r="240" fill="url(#sunGlow)"/>
  ${cloud(380, 145, 22)}
  ${cloud(1140, 125, 26)}
  ${cloud(1420, 210, 18)}
  ${cloud(140, 240, 16)}
  <path d="${voxelHillPath(430, 82, 0.0042, 0.6, 24)}" fill="${hill1}" opacity="0.72"/>
  <path d="${voxelHillPath(490, 68, 0.0055, 2.4, 20)}" fill="${hill2}" opacity="0.82"/>
  <path d="${voxelHillPath(550, 52, 0.0068, 4.1, 18)}" fill="${hill3}" opacity="0.88"/>
  <rect x="0" y="340" width="${WIDTH}" height="240" fill="url(#hazeGrad)"/>`;
}

function buildCaveBackdrop() {
  return `
  <defs>
    <linearGradient id="caveBg" x1="0" y1="0" x2="0" y2="1">
      <stop offset="0%" stop-color="#0a0e1a"/>
      <stop offset="50%" stop-color="#121a2e"/>
      <stop offset="100%" stop-color="#0b101c"/>
    </linearGradient>
    <radialGradient id="caveShaft" cx="52%" cy="18%" r="60%">
      <stop offset="0%" stop-color="#48c4e8" stop-opacity="0.28"/>
      <stop offset="50%" stop-color="#224a78" stop-opacity="0.12"/>
      <stop offset="100%" stop-color="#0a0e1a" stop-opacity="0"/>
    </radialGradient>
  </defs>
  <rect width="${WIDTH}" height="${HEIGHT}" fill="url(#caveBg)"/>
  <polygon points="620,0 980,0 1240,900 360,900" fill="url(#caveShaft)"/>`;
}

// ============================================================================
// RENDERER: ISOMETRIC & FRONT ELEVATION WITH PAINTER SORTING
// ============================================================================

function renderWorldToSvg(world, options) {
  const {
    width = WIDTH,
    height = HEIGHT,
    mode = 'iso', // 'iso' | 'front'
    scale = 26,
    cx = width / 2,
    cy = height / 2 + 60,
    backdropSvg = '',
    sunDir = [-0.6, 1.2, -0.5],
    ambientTint = null, // [r,g,b,strength]
    fogColor = null,    // [r,g,b]
    fogStart = 999,
    fogEnd = 999,
    faceShades = { top: 1.08, left: 0.78, right: 0.92 },
  } = options;

  const cos30 = 0.8660254;
  const sin30 = 0.5;
  const polys = [];
  const glows = [];
  const textures = LOADED_TEXTURES;
  const usedTextures = textures ? new Set() : null;

  function pushTexOverlay(mat, face, a, b, c, d, e, f) {
    if (!textures) return;
    const spec = MATERIAL_TEXTURES[mat];
    if (!spec) return;
    const isTop = face === 'top';
    const texName = spec.all || (isTop ? spec.top : spec.side);
    if (!texName || !textures[texName]) return;
    usedTextures.add(texName);
    const opacity = isTop ? (spec.topOpacity ?? spec.opacity ?? 0.38) : (spec.sideOpacity ?? spec.opacity ?? 0.38);
    const blend = isTop ? (spec.topBlend ?? spec.blend) : (spec.sideBlend ?? spec.blend);
    const blendAttr = blend ? ` style="mix-blend-mode:${blend}"` : '';
    polys.push(
      `<use href="#tex_${texName}" transform="matrix(${a.toFixed(4)} ${b.toFixed(4)} ${c.toFixed(4)} ${d.toFixed(4)} ${e.toFixed(1)} ${f.toFixed(1)})" opacity="${opacity}"${blendAttr}/>`
    );
  }

  const voxels = Array.from(world.map.values());

  if (mode === 'iso') {
    // Painter's sort: back-to-front for camera at (+x, +y, +z)
    voxels.sort((a, b) => {
      const da = a.x + a.z;
      const db = b.x + b.z;
      if (da !== db) return da - db;
      if (a.y !== b.y) return a.y - b.y;
      return a.x - b.x;
    });

    const dx = cos30 * scale;
    const dy = sin30 * scale;
    const h = scale;

    for (const v of voxels) {
      const { x, y, z, mat } = v;
      const m = MATERIALS[mat];
      if (!m) continue;

      const sx = cx + (x - z) * dx;
      const sy = cy + (x + z) * dy - y * h;

      // Frustum culling
      if (sx < -scale * 3 || sx > width + scale * 3 || sy < -scale * 3 || sy > height + scale * 3) {
        continue;
      }

      const showTop = !world.hasOpaque(x, y + 1, z);
      const showRight = !world.hasOpaque(x + 1, y, z);
      const showLeft = !world.hasOpaque(x, y, z + 1);
      if (!showTop && !showRight && !showLeft) continue;

      const jitter = (hash3(x, y, z) - 0.5) * 2 * (m.jitter || 8);
      const shadowed = !m.emissive && world.inShadow(x, y, z, sunDir);
      const shadowMul = shadowed ? 0.78 : 1.0;

      // Distance fog
      let tint = ambientTint;
      if (fogColor) {
        const depth = -(x + z);
        if (depth > fogStart) {
          const ft = clamp((depth - fogStart) / (fogEnd - fogStart), 0, 0.55);
          tint = [fogColor[0], fogColor[1], fogColor[2], ft];
        }
      }

      const alphaAttr = m.alpha ? ` fill-opacity="${m.alpha}" stroke-opacity="${m.alpha}"` : '';

      // Top face (+y)
      if (showTop) {
        const ao = m.emissive ? 0 : world.aoTop(x, y, z);
        const f = m.emissive ? 1.08 : faceShades.top * shadowMul * (1 - ao * 0.065);
        const col = shadeRgb(m.rgb, f, jitter, tint);
        const p1 = `${sx.toFixed(1)},${(sy - h).toFixed(1)}`;
        const p2 = `${(sx + dx).toFixed(1)},${(sy - h + dy).toFixed(1)}`;
        const p3 = `${sx.toFixed(1)},${(sy - h + 2 * dy).toFixed(1)}`;
        const p4 = `${(sx - dx).toFixed(1)},${(sy - h + dy).toFixed(1)}`;
        polys.push(`<polygon points="${p1} ${p2} ${p3} ${p4}" fill="${col}" stroke="${col}" stroke-width="0.55" stroke-linejoin="round"${alphaAttr}/>`);
        pushTexOverlay(mat, 'top', dx / 16, dy / 16, -dx / 16, dy / 16, sx, sy - h);
      }

      // Left face (+z)
      if (showLeft) {
        const ao = m.emissive ? 0 : world.aoLeft(x, y, z);
        const f = m.emissive ? 1.0 : faceShades.left * (shadowed ? 0.88 : 1.0) * (1 - ao * 0.06);
        const col = shadeRgb(m.rgb, f, jitter, tint);
        const p1 = `${(sx - dx).toFixed(1)},${(sy - h + dy).toFixed(1)}`;
        const p2 = `${sx.toFixed(1)},${(sy - h + 2 * dy).toFixed(1)}`;
        const p3 = `${sx.toFixed(1)},${(sy + 2 * dy).toFixed(1)}`;
        const p4 = `${(sx - dx).toFixed(1)},${(sy + dy).toFixed(1)}`;
        polys.push(`<polygon points="${p1} ${p2} ${p3} ${p4}" fill="${col}" stroke="${col}" stroke-width="0.55" stroke-linejoin="round"${alphaAttr}/>`);
        pushTexOverlay(mat, 'left', dx / 16, dy / 16, 0, h / 16, sx - dx, sy - h + dy);
      }

      // Right face (+x)
      if (showRight) {
        const ao = m.emissive ? 0 : world.aoRight(x, y, z);
        const f = m.emissive ? 1.04 : faceShades.right * shadowMul * (1 - ao * 0.06);
        const col = shadeRgb(m.rgb, f, jitter, tint);
        const p1 = `${sx.toFixed(1)},${(sy - h + 2 * dy).toFixed(1)}`;
        const p2 = `${(sx + dx).toFixed(1)},${(sy - h + dy).toFixed(1)}`;
        const p3 = `${(sx + dx).toFixed(1)},${(sy + dy).toFixed(1)}`;
        const p4 = `${sx.toFixed(1)},${(sy + 2 * dy).toFixed(1)}`;
        polys.push(`<polygon points="${p1} ${p2} ${p3} ${p4}" fill="${col}" stroke="${col}" stroke-width="0.55" stroke-linejoin="round"${alphaAttr}/>`);
        pushTexOverlay(mat, 'right', dx / 16, -dy / 16, 0, h / 16, sx, sy - h + 2 * dy);
      }

      if (m.emissive && m.glowColor) {
        glows.push({ x: sx, y: sy - h * 0.25, r: m.glowR || 48, color: m.glowColor });
      }
    }
  } else {
    // Front elevation view (looking from +z toward -z, with slight 2.5D top bevel)
    voxels.sort((a, b) => {
      if (a.z !== b.z) return a.z - b.z;
      if (a.y !== b.y) return a.y - b.y;
      return a.x - b.x;
    });

    const dzY = scale * 0.22;
    for (const v of voxels) {
      const { x, y, z, mat } = v;
      const m = MATERIALS[mat];
      if (!m) continue;

      const sx = cx + x * scale;
      const sy = cy - y * scale + z * dzY;

      if (sx < -scale * 2 || sx > width + scale * 2 || sy < -scale * 2 || sy > height + scale * 2) {
        continue;
      }

      const showFront = !world.hasOpaque(x, y, z + 1);
      const showTop = !world.hasOpaque(x, y + 1, z);
      if (!showFront && !showTop) continue;

      const jitter = (hash3(x, y, z) - 0.5) * 2 * (m.jitter || 8);
      const shadowed = !m.emissive && world.inShadow(x, y, z, sunDir);
      const shadowMul = shadowed ? 0.82 : 1.0;
      const alphaAttr = m.alpha ? ` fill-opacity="${m.alpha}" stroke-opacity="${m.alpha}"` : '';

      if (showTop) {
        const ao = m.emissive ? 0 : world.aoTop(x, y, z);
        const f = m.emissive ? 1.08 : 1.08 * shadowMul * (1 - ao * 0.06);
        const col = shadeRgb(m.rgb, f, jitter, ambientTint);
        const x0 = sx.toFixed(1), x1 = (sx + scale).toFixed(1);
        const y0 = (sy - scale - dzY).toFixed(1), y1 = (sy - scale).toFixed(1);
        polys.push(`<polygon points="${x0},${y0} ${x1},${y0} ${x1},${y1} ${x0},${y1}" fill="${col}" stroke="${col}" stroke-width="0.5"${alphaAttr}/>`);
        pushTexOverlay(mat, 'top', scale / 16, 0, 0, dzY / 16, sx, sy - scale - dzY);
      }

      if (showFront) {
        const ao = m.emissive ? 0 : world.aoLeft(x, y, z);
        const f = m.emissive ? 1.02 : 0.92 * shadowMul * (1 - ao * 0.06);
        const col = shadeRgb(m.rgb, f, jitter, ambientTint);
        polys.push(`<rect x="${sx.toFixed(1)}" y="${(sy - scale).toFixed(1)}" width="${scale.toFixed(1)}" height="${scale.toFixed(1)}" fill="${col}" stroke="${col}" stroke-width="0.5"${alphaAttr}/>`);
        pushTexOverlay(mat, 'front', scale / 16, 0, 0, scale / 16, sx, sy - scale);
      }

      if (m.emissive && m.glowColor) {
        glows.push({ x: sx + scale * 0.5, y: sy - scale * 0.5, r: (m.glowR || 48) * 1.15, color: m.glowColor });
      }
    }
  }

  // Build radial glow defs & circles
  let glowDefs = '';
  let glowEls = '';
  if (glows.length > 0) {
    const uniqueColors = [...new Set(glows.map((g) => g.color))];
    uniqueColors.forEach((col, idx) => {
      glowDefs += `
      <radialGradient id="glow_${idx}" cx="50%" cy="50%" r="50%">
        <stop offset="0%" stop-color="${col}" stop-opacity="0.55"/>
        <stop offset="45%" stop-color="${col}" stop-opacity="0.18"/>
        <stop offset="100%" stop-color="${col}" stop-opacity="0"/>
      </radialGradient>`;
    });
    for (const g of glows) {
      const idx = uniqueColors.indexOf(g.color);
      glowEls += `<circle cx="${g.x.toFixed(1)}" cy="${g.y.toFixed(1)}" r="${g.r.toFixed(1)}" fill="url(#glow_${idx})"/>`;
    }
  }

  let texDefs = '';
  if (usedTextures && usedTextures.size > 0) {
    for (const name of usedTextures) {
      texDefs += `<image id="tex_${name}" width="16" height="16" href="${textures[name]}" image-rendering="pixelated"/>`;
    }
  }

  return `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" viewBox="0 0 ${width} ${height}">
  ${backdropSvg}
  <defs>${texDefs}${glowDefs}</defs>
  <g>${polys.join('')}</g>
  <g style="mix-blend-mode:screen">${glowEls}</g>
</svg>`;
}

// ============================================================================
// REUSABLE TIMBER HOUSE STRUCTURE (19x14x15)
// ============================================================================

function addTimberHouse(world, rng, { includeSmoke = true } = {}) {
  const x0 = -9, x1 = 9;
  const z0 = -7, z1 = 7;

  // 1. Stone foundation plinth (y: 1..2)
  for (let x = x0; x <= x1; x++) {
    for (let z = z0; z <= z1; z++) {
      const isEdge = x === x0 || x === x1 || z === z0 || z === z1;
      if (isEdge) {
        const corner = (x === x0 || x === x1) && (z === z0 || z === z1);
        world.set(x, 1, z, corner ? 'stoneDark' : (rng() < 0.25 ? 'mossStone' : 'stone'));
        world.set(x, 2, z, corner ? 'stoneDark' : 'stone');
      } else {
        world.set(x, 1, z, 'woodPlank');
      }
    }
  }

  // 2. Half-timbered cream plaster walls (y: 3..8)
  for (let y = 3; y <= 8; y++) {
    for (let x = x0; x <= x1; x++) {
      for (let z = z0; z <= z1; z++) {
        const onX = x === x0 || x === x1;
        const onZ = z === z0 || z === z1;
        if (!onX && !onZ) continue;

        const isCorner = onX && onZ;
        const isBeamY = y === 3 || y === 6 || y === 8;
        const isBeamX = onZ && (x === -9 || x === -5 || x === -2 || x === 2 || x === 5 || x === 9);
        const isBeamZ = onX && (z === -7 || z === -3 || z === 0 || z === 3 || z === 7);

        let mat = (y % 2 === 0 && rng() < 0.3) ? 'plasterWarm' : 'plaster';
        if (isCorner || isBeamY || isBeamX || isBeamZ) {
          mat = isCorner ? 'timberDark' : 'timber';
        }
        world.set(x, y, z, mat);
      }
    }
  }

  // 3. Front door & porch (z = 7, x = -1..1)
  for (let y = 2; y <= 5; y++) {
    for (let x = -1; x <= 1; x++) {
      world.set(x, y, z1, 'timberDark');
    }
  }
  world.set(0, 6, z1, 'timber');
  // Stone entrance step
  world.fillBox(-2, 1, z1 + 1, 2, 1, z1 + 2, 'cobble');
  // Small timber porch canopy
  world.set(-2, 2, z1 + 2, 'timber');
  world.set(-2, 3, z1 + 2, 'timber');
  world.set(-2, 4, z1 + 2, 'timber');
  world.set(-2, 5, z1 + 2, 'timber');
  world.set(2, 2, z1 + 2, 'timber');
  world.set(2, 3, z1 + 2, 'timber');
  world.set(2, 4, z1 + 2, 'timber');
  world.set(2, 5, z1 + 2, 'timber');
  world.fillBox(-3, 6, z1 + 1, 3, 6, z1 + 2, 'slate');
  world.fillBox(-2, 7, z1 + 1, 2, 7, z1 + 1, 'slateDark');
  // Porch lanterns
  world.set(-2, 4, z1 + 3, 'lantern');
  world.set(2, 4, z1 + 3, 'lantern');

  // 4. Glowing windows with shutters & flower boxes
  // Front windows (z = 7)
  for (const wx of [-6, 6]) {
    for (let dx = -1; dx <= 0; dx++) {
      for (let dy = 4; dy <= 5; dy++) {
        world.set(wx + dx, dy, z1, 'windowGlow');
      }
    }
    // Wooden sill & flowers
    world.set(wx - 1, 3, z1 + 1, 'timber');
    world.set(wx, 3, z1 + 1, 'timber');
    world.set(wx - 1, 4, z1 + 1, 'flowerRed');
    world.set(wx, 4, z1 + 1, 'flowerYel');
  }

  // Right side windows (x = 9)
  for (const wz of [-4, 2]) {
    for (let dz = 0; dz <= 1; dz++) {
      for (let dy = 4; dy <= 5; dy++) {
        world.set(x1, dy, wz + dz, 'windowGlow');
      }
    }
    world.set(x1 + 1, 3, wz, 'timber');
    world.set(x1 + 1, 3, wz + 1, 'timber');
    world.set(x1 + 1, 4, wz, 'leafLight');
    world.set(x1 + 1, 4, wz + 1, 'flowerRed');
  }

  // 5. Gabled Slate Roof (ridge along Z so front gable faces +z)
  // Roof rises from y = 8 at x = ±10 (overhang 1) up to y = 14 at x = 0 (slope ~ 6/10)
  for (let step = 0; step <= 6; step++) {
    const ry = 8 + step;
    const halfW = 10 - Math.round(step * 1.55);
    const lx = -halfW;
    const rx = halfW;

    // Fill gable end walls (plaster + timber) at z = z0 and z = z1
    if (step > 0 && halfW > 0) {
      for (let x = lx + 1; x <= rx - 1; x++) {
        const isTimber = x === 0 || x === -4 || x === 4 || ry === 11;
        const m = isTimber ? 'timber' : 'plaster';
        world.set(x, ry, z1, m);
        world.set(x, ry, z0, m);
      }
    }

    // Roof slopes with 1-voxel overhang on z0-1 .. z1+1
    for (let z = z0 - 1; z <= z1 + 1; z++) {
      const isBarge = z === z0 - 1 || z === z1 + 1;
      const matL = isBarge ? 'timberDark' : (step === 6 ? 'slateRidge' : (rng() < 0.35 ? 'slateDark' : 'slate'));
      const matR = isBarge ? 'timberDark' : (step === 6 ? 'slateRidge' : (rng() < 0.35 ? 'slateDark' : 'slate'));

      world.set(lx, ry, z, matL);
      world.set(rx, ry, z, matR);
      // Fill thickness so no diagonal gaps show
      if (step < 6) {
        world.set(lx + 1, ry, z, 'slateDark');
        world.set(rx - 1, ry, z, 'slateDark');
      }
    }
  }

  // Attic glowing window in the front gable
  world.set(-1, 10, z1, 'windowGlow');
  world.set(0, 10, z1, 'windowGlow');
  world.set(1, 10, z1, 'windowGlow');
  world.set(0, 11, z1, 'windowGlow');

  // 6. Stone Chimney on right-back roof slope (x: 4..6, z: -5..-3, y: 10..17)
  for (let y = 10; y <= 16; y++) {
    for (let x = 4; x <= 6; x++) {
      for (let z = -5; z <= -3; z++) {
        if (y === 16 && x === 5 && z === -4) continue;
        world.set(x, y, z, (x + y + z) % 3 === 0 ? 'stoneDark' : 'stone');
      }
    }
  }
  // Chimney rim
  world.set(4, 17, -5, 'stoneDark');
  world.set(6, 17, -5, 'stoneDark');
  world.set(4, 17, -3, 'stoneDark');
  world.set(6, 17, -3, 'stoneDark');

  if (includeSmoke) {
    // Subtle voxel smoke puffs rising from chimney
    world.set(5, 18, -4, 'smoke');
    world.set(5, 19, -5, 'smoke');
    world.set(6, 20, -5, 'smoke');
    world.set(6, 21, -6, 'smoke');
  }
}

function buildGhostHouseWorld() {
  const world = new VoxelWorld();
  const rng = createRng(1042);
  addTimberHouse(world, rng, { includeSmoke: false });
  return world;
}

function buildTurnedGhostHouseWorld() {
  const source = buildGhostHouseWorld();
  const world = new VoxelWorld();
  for (const { x, y, z, mat } of source.map.values()) {
    world.set(z, y, x, mat);
  }
  return world;
}

// ============================================================================
// SCENE 1 & 2: MEDIEVAL HILLSIDE COTTAGE (19x14x15) -> house.png & front.png
// ============================================================================

function buildHouseWorld({ includeHouse = true } = {}) {
  const world = new VoxelWorld();
  const rng = createRng(1042);

  // Terrain bounds generous enough for full bleed
  const minX = -34, maxX = 38;
  const minZ = -34, maxZ = 38;

  // River centerline z = f(x) running across the front-right foreground
  function riverCenterZ(x) {
    return 15 + Math.round(Math.sin(x * 0.11) * 3.2 - x * 0.14);
  }

  // Rolling hillside height
  function groundY(x, z) {
    // Flat terraced plateau for the 19x15 cottage (-9..9, -7..7) + yard
    if (x >= -12 && x <= 12 && z >= -10 && z <= 10) return 0;

    // Gentle slope rising behind (-z, -x) and dipping toward river (+z)
    let h = 0;
    if (z < -10) h += Math.floor((-10 - z) * 0.32);
    if (x < -12) h += Math.floor((-12 - x) * 0.22);
    if (x > 12) h -= Math.floor((x - 12) * 0.12);
    if (z > 10) h -= Math.floor((z - 10) * 0.14);

    // Organic undulation
    h += Math.round(Math.sin(x * 0.14 + 0.5) * 1.4 + Math.cos(z * 0.13) * 1.4);

    // River channel carving
    const rz = riverCenterZ(x);
    const distR = Math.abs(z - rz);
    if (distR <= 3) {
      return -3;
    } else if (distR === 4) {
      return Math.min(h, -1);
    }
    return clamp(h, -2, 10);
  }

  // Generate terrain
  for (let x = minX; x <= maxX; x++) {
    for (let z = minZ; z <= maxZ; z++) {
      const gy = groundY(x, z);
      const rz = riverCenterZ(x);
      const distR = Math.abs(z - rz);

      if (distR <= 3) {
        world.set(x, -4, z, 'stoneDark');
        world.set(x, -3, z, 'sand');
        const foam = (distR === 3 && rng() < 0.25) || (Math.abs((x + z) % 7) === 0 && rng() < 0.2);
        world.set(x, -2, z, foam ? 'waterFoam' : 'water');
      } else {
        const topMat = distR === 4
          ? (rng() < 0.4 ? 'mossStone' : 'grassDark')
          : (gy >= 3 && rng() < 0.35 ? 'grassLight' : rng() < 0.25 ? 'grassDark' : 'grass');
        world.set(x, gy, z, topMat);
        world.set(x, gy - 1, z, 'dirt');
        if (gy > 0) {
          for (let d = 2; d <= 3; d++) {
            world.set(x, gy - d, z, 'stoneDark');
          }
        }
      }
    }
  }

  // Stone curb around cottage yard
  for (let x = -11; x <= 11; x++) {
    world.set(x, 1, -9, rng() < 0.3 ? 'mossStone' : 'stone');
  }
  for (let z = -9; z <= 9; z++) {
    world.set(-11, 1, z, rng() < 0.3 ? 'mossStone' : 'stone');
  }

  // Winding cobblestone path from front door (x=0, z=7) to foreground & across river
  for (let z = 7; z <= 28; z++) {
    const px = Math.round(Math.sin((z - 7) * 0.22) * 2.2);
    const rz = riverCenterZ(px);
    const onRiver = Math.abs(z - rz) <= 3;
    for (let dx = -1; dx <= 1; dx++) {
      const wx = px + dx;
      if (onRiver) {
        // Small wooden plank bridge over the stream
        world.set(wx, -1, z, 'woodPlank');
        if (dx === -1 || dx === 1) {
          if (z % 2 === 0) world.set(wx, 0, z, 'timber');
        }
      } else {
        const gy = groundY(wx, z);
        world.set(wx, gy, z, rng() < 0.25 ? 'stoneLight' : 'cobble');
      }
    }
  }

  // ========================================================================
  // MEDIEVAL COTTAGE: 19 wide (x: -9..9) x 14 high (y: 1..14) x 15 deep (z: -7..7)
  // ========================================================================
  if (includeHouse) {
    addTimberHouse(world, rng, { includeSmoke: true });
  } else {
    // Advance rng identically so lantern posts, trees, and foliage stay unchanged
    addTimberHouse(new VoxelWorld(), rng, { includeSmoke: true });
  }

  // 7. Lantern posts along the path
  for (const [lx, lz] of [[-3, 11], [3, 15], [-4, 21]]) {
    const gy = groundY(lx, lz);
    if (gy >= -1) {
      world.set(lx, gy + 1, lz, 'timberDark');
      world.set(lx, gy + 2, lz, 'timberDark');
      world.set(lx, gy + 3, lz, 'lantern');
    }
  }

  // 8. Lush Trees framing the hillside
  const treeSpots = [
    [-18, -14, 'oak'], [-24, -4, 'oak'], [-19, 8, 'oak'], [-26, 16, 'pine'],
    [18, -14, 'oak'], [24, -6, 'pine'], [20, 6, 'oak'], [26, 14, 'oak'],
    [-8, -22, 'pine'], [4, -24, 'oak'], [14, -22, 'pine'], [-15, -24, 'oak'],
    [-28, -18, 'pine'], [28, -18, 'oak'], [-16, 22, 'oak'], [16, 22, 'oak'],
  ];
  for (const [tx, tz, style] of treeSpots) {
    const gy = groundY(tx, tz);
    if (gy >= -1) {
      addTree(world, tx, gy + 1, tz, rng, style);
    }
  }

  // 9. Bushes, flowers, reeds along river & cottage walls
  for (let i = 0; i < 65; i++) {
    const fx = Math.floor(lerp(minX + 4, maxX - 4, rng()));
    const fz = Math.floor(lerp(minZ + 4, maxZ - 4, rng()));
    if (fx >= -10 && fx <= 10 && fz >= -8 && fz <= 8) continue;
    const gy = groundY(fx, fz);
    if (gy < -1) continue;
    const rz = riverCenterZ(fx);
    if (Math.abs(fz - rz) === 4) {
      world.set(fx, gy + 1, fz, 'reed');
      if (rng() < 0.5) world.set(fx, gy + 2, fz, 'reed');
    } else if (rng() < 0.28) {
      addBush(world, fx, gy + 1, fz, rng);
    } else {
      const fmat = rng() < 0.4 ? 'flowerRed' : rng() < 0.7 ? 'flowerYel' : 'flowerBlu';
      world.set(fx, gy + 1, fz, fmat);
    }
  }

  return world;
}

// ============================================================================
// SCENE 3: DARK CAVERN SETTING -> cave.png
// ============================================================================

function buildCaveWorld() {
  const world = new VoxelWorld();
  const rng = createRng(3091);

  for (let x = -28; x <= 28; x++) {
    for (let z = -28; z <= 28; z++) {
      const dist = Math.hypot(x * 0.9, z * 0.9);
      // Underground stream cutting diagonally
      const stream = Math.abs(x - z * 0.6 + Math.sin(z * 0.2) * 2.5) < 3.2;

      // Cavern walls rise steeply at back (-x, -z)
      let h = Math.round(Math.sin(x * 0.18) * 1.5 + Math.cos(z * 0.16) * 1.5);
      if (x < -10) h += Math.floor((-10 - x) * 0.85);
      if (z < -10) h += Math.floor((-10 - z) * 0.85);
      if (dist > 22 && (x < 6 || z < 6)) h += Math.floor((dist - 22) * 0.9);

      if (stream && h <= 1) {
        world.set(x, -3, z, 'basaltDark');
        world.set(x, -2, z, 'waterCave');
      } else {
        const mat = h > 5 ? 'basaltDark' : (rng() < 0.4 ? 'basalt' : 'cavernRock');
        world.set(x, h, z, mat);
        for (let d = 1; d <= 3; d++) {
          world.set(x, h - d, z, 'basaltDark');
        }
      }
    }
  }

  // Stalagmites & glowing crystal clusters
  const crystals = [
    [-6, 1, -5, 'crystalCyan', 6],
    [5, 1, -7, 'crystalPurp', 7],
    [-9, 2, 4, 'crystalPurp', 5],
    [8, 1, 6, 'crystalCyan', 6],
    [0, 1, -11, 'crystalCyan', 8],
  ];
  for (const [cx, cy, cz, mat, h] of crystals) {
    for (let y = 0; y < h; y++) {
      world.set(cx, cy + y, cz, mat);
      if (y < h - 2) {
        world.set(cx + 1, cy + y, cz, mat);
        world.set(cx, cy + y, cz + 1, mat);
      }
    }
    // Side shard
    for (let y = 0; y < Math.floor(h * 0.6); y++) {
      world.set(cx - 1, cy + y, cz + 1, mat);
    }
  }

  // Wooden explorer walkway & bridge over underground stream with warm torches
  for (let x = -8; x <= 10; x++) {
    const wz = Math.round(x * 0.3);
    world.fillBox(x, 0, wz - 1, x, 0, wz + 1, 'woodPlank');
    if (x % 4 === 0) {
      world.set(x, -1, wz - 1, 'timberDark');
      world.set(x, -1, wz + 1, 'timberDark');
      world.set(x, 1, wz - 1, 'timber');
      world.set(x, 2, wz - 1, 'lantern');
    }
  }

  // Bioluminescent mushrooms
  for (let i = 0; i < 36; i++) {
    const mx = Math.floor(lerp(-18, 18, rng()));
    const mz = Math.floor(lerp(-18, 18, rng()));
    for (let y = 8; y >= 0; y--) {
      if (world.hasOpaque(mx, y, mz) && !world.get(mx, y + 1, mz)) {
        world.set(mx, y + 1, mz, 'shroomGlow');
        break;
      }
    }
  }

  // Overhanging upper cavern arch / stalactites at back
  for (let x = -22; x <= 10; x += 4) {
    const len = 3 + Math.floor(rng() * 5);
    for (let y = 0; y < len; y++) {
      world.set(x, 18 - y, -16 + (x % 3), 'basalt');
    }
  }

  return world;
}

// ============================================================================
// SCENE 4: ROCKY FOREST SETTING -> stone.png
// ============================================================================

function buildStoneForestWorld() {
  const world = new VoxelWorld();
  const rng = createRng(4117);

  function groundY(x, z) {
    let h = Math.round(Math.sin(x * 0.13) * 1.8 + Math.cos(z * 0.14) * 1.8);
    if (z < -8) h += Math.floor((-8 - z) * 0.25);
    if (x < -10) h += Math.floor((-10 - x) * 0.18);
    return clamp(h, -2, 10);
  }

  for (let x = -30; x <= 30; x++) {
    for (let z = -30; z <= 30; z++) {
      const gy = groundY(x, z);
      const isPath = Math.abs(x - Math.sin(z * 0.16) * 4) < 1.8;
      const mat = isPath ? 'cobble' : (rng() < 0.35 ? 'grassDark' : 'grass');
      world.set(x, gy, z, mat);
      world.set(x, gy - 1, z, 'dirt');
      world.set(x, gy - 2, z, 'stoneDark');
    }
  }

  // Prominent weathered granite crag & ancient mossy stone arch centered
  function addBoulder(bx, bz, rx, ry, rz) {
    const by = groundY(bx, bz);
    for (let dx = -rx; dx <= rx; dx++) {
      for (let dy = 0; dy <= ry; dy++) {
        for (let dz = -rz; dz <= rz; dz++) {
          const d = (dx * dx) / (rx * rx + 0.5) + (dy * dy) / (ry * ry + 0.5) + (dz * dz) / (rz * rz + 0.5);
          if (d <= 1.05 + rng() * 0.15) {
            const mat = dy === ry && rng() < 0.55 ? 'mossStone' : (rng() < 0.35 ? 'stoneDark' : 'stone');
            world.set(bx + dx, by + dy, bz + dz, mat);
          }
        }
      }
    }
  }

  addBoulder(-7, -3, 5, 6, 4);
  addBoulder(7, -2, 4, 5, 4);
  addBoulder(-12, 6, 4, 4, 3);
  addBoulder(11, 8, 4, 3, 3);
  addBoulder(0, -10, 6, 7, 4);

  // Ancient mossy stone arch spanning the forest trail
  for (let y = 0; y <= 7; y++) {
    world.fillBox(-4, y, -1, -3, y, 1, y % 2 === 0 ? 'mossStone' : 'stone');
    world.fillBox(3, y, -1, 4, y, 1, y % 2 === 0 ? 'stoneDark' : 'stone');
  }
  world.fillBox(-4, 8, -1, 4, 9, 1, 'stone');
  world.fillBox(-3, 10, -1, 3, 10, 1, 'mossStone');
  // Warm trail lantern beside the arch
  world.set(-5, 1, 2, 'timberDark');
  world.set(-5, 2, 2, 'timberDark');
  world.set(-5, 3, 2, 'lantern');

  // Dense alpine spruce/pine & oak forest
  const trees = [
    [-16, -12, 'pine'], [-12, -16, 'pine'], [-4, -18, 'pine'], [8, -16, 'pine'],
    [16, -12, 'pine'], [18, -2, 'pine'], [-18, 2, 'pine'], [-16, 14, 'oak'],
    [15, 14, 'pine'], [20, 8, 'oak'], [-22, -6, 'pine'], [22, -8, 'pine'],
    [-8, 16, 'pine'], [8, 18, 'oak'],
  ];
  for (const [tx, tz, style] of trees) {
    addTree(world, tx, groundY(tx, tz) + 1, tz, rng, style);
  }

  for (let i = 0; i < 60; i++) {
    const fx = Math.floor(lerp(-22, 22, rng()));
    const fz = Math.floor(lerp(-22, 22, rng()));
    const gy = groundY(fx, fz);
    if (!world.get(fx, gy + 1, fz)) {
      if (rng() < 0.4) addBush(world, fx, gy + 1, fz, rng);
      else world.set(fx, gy + 1, fz, rng() < 0.5 ? 'flowerYel' : 'flowerBlu');
    }
  }

  return world;
}

// ============================================================================
// SCENE 5: DISTINCT ARCHED BRIDGE -> bridge.png
// ============================================================================

function buildBridgeWorld() {
  const world = new VoxelWorld();
  const rng = createRng(5209);

  // River flows along Z (x in -7..7) between steep banks
  for (let x = -30; x <= 30; x++) {
    for (let z = -30; z <= 30; z++) {
      const riverOffset = Math.sin(z * 0.12) * 1.5;
      const rx = Math.abs(x - riverOffset);
      if (rx <= 7.5) {
        world.set(x, -4, z, 'stoneDark');
        const foam = (rx > 6.2 && rng() < 0.35) || (Math.abs((x * 2 + z) % 9) === 0 && rng() < 0.25);
        world.set(x, -3, z, foam ? 'waterFoam' : 'water');
      } else {
        let h = Math.min(3, Math.floor((rx - 7.5) * 0.65));
        h += Math.round(Math.sin(z * 0.14) * 1.1);
        const topMat = rx < 9.5 ? 'mossStone' : (rng() < 0.3 ? 'grassLight' : 'grass');
        world.set(x, h, z, topMat);
        for (let d = 1; d <= 4; d++) {
          world.set(x, h - d, z, d === 1 ? 'dirt' : 'stoneDark');
        }
      }
    }
  }

  // Prominent Medieval Arched Stone Bridge spanning x: -13..13, z: -3..3
  for (let x = -13; x <= 13; x++) {
    // Arch profile: deck rises gracefully toward center x=0
    const t = Math.abs(x) / 13;
    const deckY = Math.round(3 + (1 - t * t) * 4.2);
    // Underside arch curve
    const archUnderY = Math.abs(x) <= 9 ? Math.round(-2 + Math.sqrt(Math.max(0, 81 - x * x)) * 0.72) : -4;

    for (let z = -3; z <= 3; z++) {
      const isEdge = z === -3 || z === 3;
      // Stone spandrel & arch structure
      for (let y = Math.max(-3, archUnderY); y <= deckY; y++) {
        const isVoussoir = y === archUnderY && isEdge;
        const mat = isVoussoir ? 'stoneLight' : ((x + y + z) % 3 === 0 ? 'stoneDark' : 'stone');
        world.set(x, y, z, mat);
      }
      // Cobblestone roadway
      if (!isEdge) {
        world.set(x, deckY, z, (x + z) % 2 === 0 ? 'cobble' : 'stoneLight');
      } else {
        // Stone parapet wall
        world.set(x, deckY + 1, z, 'stone');
        world.set(x, deckY + 2, z, x % 2 === 0 ? 'stoneLight' : 'stone');
      }
    }

    // Bridge lantern posts at center and ends
    if (x === 0 || x === -9 || x === 9) {
      for (const pz of [-3, 3]) {
        world.set(x, deckY + 3, pz, 'iron');
        world.set(x, deckY + 4, pz, 'lantern');
      }
    }
  }

  // Approach cobblestone roads on both banks
  for (let x = -28; x <= -14; x++) {
    for (let z = -2; z <= 2; z++) {
      world.set(x, 3, z, 'cobble');
    }
  }
  for (let x = 14; x <= 28; x++) {
    for (let z = -2; z <= 2; z++) {
      world.set(x, 3, z, 'cobble');
    }
  }

  // Trees & bushes along both riverbanks
  const trees = [
    [-16, -10, 'oak'], [-20, 8, 'oak'], [-14, 14, 'pine'], [-22, -16, 'pine'],
    [16, -10, 'oak'], [20, 9, 'oak'], [15, 15, 'oak'], [22, -14, 'pine'],
    [-18, -2, 'autumn'], [18, -18, 'oak'],
  ];
  for (const [tx, tz, style] of trees) {
    addTree(world, tx, 4, tz, rng, style);
  }

  return world;
}

// ============================================================================
// SCENE 6: HIGHLAND WATCHTOWER -> tower.png
// ============================================================================

function buildTowerWorld() {
  const world = new VoxelWorld();
  const rng = createRng(6331);

  // Rocky highland crag plateau centered at (0, 0)
  function groundY(x, z) {
    const d = Math.hypot(x, z);
    if (d <= 6.5) return 3;
    let h = Math.round(3 - (d - 6.5) * 0.45 + Math.sin(x * 0.16) * 1.2 + Math.cos(z * 0.16) * 1.2);
    return clamp(h, -4, 3);
  }

  for (let x = -28; x <= 28; x++) {
    for (let z = -28; z <= 28; z++) {
      const gy = groundY(x, z);
      const isCliff = gy <= 2 && Math.hypot(x, z) < 12;
      const mat = isCliff ? (rng() < 0.4 ? 'stoneDark' : 'stone') : (rng() < 0.35 ? 'grassDark' : 'grass');
      world.set(x, gy, z, mat);
      for (let d = 1; d <= 3; d++) {
        world.set(x, gy - d, z, 'stoneDark');
      }
    }
  }

  // Winding stone stair path up to the tower entrance (+z)
  for (let z = 6; z <= 22; z++) {
    const px = Math.round(Math.sin((z - 6) * 0.25) * 2.5);
    const gy = groundY(px, z);
    for (let dx = -1; dx <= 1; dx++) {
      world.set(px + dx, gy, z, 'cobble');
    }
  }

  // Medieval Watchtower (centered x: -4..4, z: -4..4, y: 4..24)
  // 1. Battered stone base (y: 4..6)
  for (let y = 4; y <= 6; y++) {
    const r = y === 4 ? 5 : 4;
    for (let x = -r; x <= r; x++) {
      for (let z = -r; z <= r; z++) {
        if (Math.abs(x) === r || Math.abs(z) === r) {
          world.set(x, y, z, (x + y + z) % 3 === 0 ? 'stoneDark' : 'stone');
        }
      }
    }
  }

  // 2. Main stone shaft (y: 7..17, r = 4)
  for (let y = 7; y <= 17; y++) {
    for (let x = -4; x <= 4; x++) {
      for (let z = -4; z <= 4; z++) {
        const onEdge = Math.abs(x) === 4 || Math.abs(z) === 4;
        if (!onEdge) continue;
        const corner = Math.abs(x) === 4 && Math.abs(z) === 4;
        world.set(x, y, z, corner ? 'stoneDark' : (rng() < 0.2 ? 'mossStone' : 'stone'));
      }
    }
  }

  // Arched wooden door at front (z = 4, y = 4..7)
  world.fillBox(-1, 4, 4, 1, 7, 4, 'timberDark');
  world.set(-2, 6, 5, 'lantern');
  world.set(2, 6, 5, 'lantern');

  // Glowing arrow-slit & upper windows
  for (const wy of [10, 14]) {
    world.set(0, wy, 4, 'windowGlow');
    world.set(0, wy + 1, 4, 'windowGlow');
    world.set(4, wy, 0, 'windowGlow');
    world.set(4, wy + 1, 0, 'windowGlow');
  }

  // 3. Overhanging timber-framed belfry / machicolation (y: 18..21, r = 5)
  for (let x = -5; x <= 5; x++) {
    for (let z = -5; z <= 5; z++) {
      if (Math.abs(x) === 5 || Math.abs(z) === 5) {
        world.set(x, 18, z, 'timberDark');
        // Crenellations & belfry walls
        const isCorner = Math.abs(x) === 5 && Math.abs(z) === 5;
        world.set(x, 19, z, isCorner ? 'timberDark' : 'plaster');
        world.set(x, 20, z, isCorner ? 'timberDark' : ((x === 0 || z === 0) ? 'windowGlow' : 'timber'));
        world.set(x, 21, z, 'timberDark');
      }
    }
  }

  // 4. Steep pyramidal slate roof (y: 22..27)
  for (let step = 0; step <= 5; step++) {
    const r = 5 - step;
    for (let x = -r; x <= r; x++) {
      for (let z = -r; z <= r; z++) {
        if (Math.abs(x) === r || Math.abs(z) === r || r === 0) {
          world.set(x, 22 + step, z, step === 5 ? 'slateRidge' : (rng() < 0.4 ? 'slateDark' : 'slate'));
        }
      }
    }
  }

  // Banner flag on the side
  for (let y = 13; y <= 16; y++) {
    world.set(5, y, 2, 'banner');
  }
  world.set(5, 17, 2, 'timber');

  // Glowing signal brazier on rocky outcrop beside tower
  world.fillBox(-7, 4, 4, -6, 5, 5, 'stoneDark');
  world.set(-7, 6, 4, 'fire');
  world.set(-6, 6, 5, 'fire');

  // Highland pines framing the crag
  const pines = [
    [-16, -12], [-18, 4], [-14, 14], [14, -14], [18, -2], [14, 14],
    [-8, -18], [8, -18], [-22, -4], [22, 6],
  ];
  for (const [tx, tz] of pines) {
    addTree(world, tx, groundY(tx, tz) + 1, tz, rng, 'pine');
  }

  return world;
}

// ============================================================================
// MAIN EXECUTION: GENERATE ALL 7 PNGS
// ============================================================================

async function writeScenePng(filename, svgString, width = WIDTH, height = HEIGHT) {
  fs.mkdirSync(OUT_DIR, { recursive: true });
  const outPath = path.join(OUT_DIR, filename);
  await sharp(Buffer.from(svgString))
    .resize(width, height)
    .png({ compressionLevel: 9 })
    .toFile(outPath);
  console.log(`Generated ${outPath}`);
}

async function main() {
  const onlyLot = process.env.VOX_ONLY_LOT === '1';
  const onlyTurned = process.env.VOX_ONLY_TURNED === '1';
  const GHOST_W = 780;
  const GHOST_H = 600;
  const ghostRenderOpts = {
    width: GHOST_W,
    height: GHOST_H,
    mode: 'iso',
    scale: 18,
    cx: GHOST_W * 0.5,
    cy: GHOST_H * 0.70,
    backdropSvg: '',
  };
  const houseRenderOpts = {
    mode: 'iso',
    scale: 24,
    cx: WIDTH * 0.5,
    cy: HEIGHT * 0.69,
    backdropSvg: buildDaylightBackdrop(),
    fogColor: [210, 232, 248],
    fogStart: 18,
    fogEnd: 56,
  };

  if (onlyLot) {
    const lotWorld = buildHouseWorld({ includeHouse: false });
    const lotSvg = renderWorldToSvg(lotWorld, houseRenderOpts);
    await writeScenePng('lot.png', lotSvg);
    return;
  }

  if (onlyTurned) {
    const turnedWorld = buildTurnedGhostHouseWorld();
    const turnedSvg = renderWorldToSvg(turnedWorld, ghostRenderOpts);
    await writeScenePng('turned.png', turnedSvg, GHOST_W, GHOST_H);
    return;
  }

  const houseWorld = buildHouseWorld({ includeHouse: true });

  // 1. house.png — Main isometric medieval cottage (full width, >=10% headroom above chimney & smoke)
  const houseSvg = renderWorldToSvg(houseWorld, houseRenderOpts);
  await writeScenePng('house.png', houseSvg);

  // 1b. lot.png — Same hillside, road, stream, yard & trees without the cottage
  const lotWorld = buildHouseWorld({ includeHouse: false });
  const lotSvg = renderWorldToSvg(lotWorld, houseRenderOpts);
  await writeScenePng('lot.png', lotSvg);

  // 2. front.png — Front elevation view of the exact same cottage (>=10% headroom)
  const frontSvg = renderWorldToSvg(houseWorld, {
    mode: 'front',
    scale: 26,
    cx: WIDTH * 0.5 - 13,
    cy: HEIGHT * 0.80,
    backdropSvg: buildDaylightBackdrop({ sunX: 290, sunY: 140 }),
  });
  await writeScenePng('front.png', frontSvg);

  // 3. cave.png — Dark atmospheric cavern (>=10% headroom)
  const caveWorld = buildCaveWorld();
  const caveSvg = renderWorldToSvg(caveWorld, {
    mode: 'iso',
    scale: 25,
    cx: WIDTH * 0.5,
    cy: HEIGHT * 0.58,
    backdropSvg: buildCaveBackdrop(),
    ambientTint: [18, 28, 52, 0.28],
    faceShades: { top: 0.85, left: 0.58, right: 0.72 },
  });
  await writeScenePng('cave.png', caveSvg);

  // 4. stone.png — Rocky alpine forest with mossy stone arch (>=10% headroom)
  const stoneWorld = buildStoneForestWorld();
  const stoneSvg = renderWorldToSvg(stoneWorld, {
    mode: 'iso',
    scale: 25,
    cx: WIDTH * 0.5,
    cy: HEIGHT * 0.60,
    backdropSvg: buildDaylightBackdrop({
      skyTop: '#5694c8',
      skyMid: '#98c4dc',
      skyBot: '#dcece8',
      hill1: '#7a9ea8',
      hill2: '#5c8284',
      hill3: '#486c62',
    }),
    fogColor: [204, 224, 222],
    fogStart: 16,
    fogEnd: 52,
  });
  await writeScenePng('stone.png', stoneSvg);

  // 5. bridge.png — Distinct arched medieval stone bridge (>=10% headroom)
  const bridgeWorld = buildBridgeWorld();
  const bridgeSvg = renderWorldToSvg(bridgeWorld, {
    mode: 'iso',
    scale: 25,
    cx: WIDTH * 0.5,
    cy: HEIGHT * 0.58,
    backdropSvg: buildDaylightBackdrop({
      skyTop: '#4e8cd4',
      skyMid: '#94c4ee',
      skyBot: '#f0e8d4',
      sunX: 1280,
      sunY: 160,
      sunColor: '#ffe8b6',
    }),
    fogColor: [224, 226, 224],
    fogStart: 18,
    fogEnd: 54,
  });
  await writeScenePng('bridge.png', bridgeSvg);

  // 6. tower.png — Highland cliffside watchtower at golden hour (>=10% headroom)
  const towerWorld = buildTowerWorld();
  const towerSvg = renderWorldToSvg(towerWorld, {
    mode: 'iso',
    scale: 21,
    cx: WIDTH * 0.5,
    cy: HEIGHT * 0.77,
    backdropSvg: buildDaylightBackdrop({
      skyTop: '#4c6fa8',
      skyMid: '#c48e82',
      skyBot: '#f5cfa0',
      sunX: 280,
      sunY: 220,
      sunColor: '#ffd48a',
      hill1: '#8c7a8e',
      hill2: '#6c6278',
      hill3: '#525660',
    }),
    ambientTint: [255, 192, 132, 0.10],
    fogColor: [232, 198, 168],
    fogStart: 18,
    fogEnd: 54,
  });
  await writeScenePng('tower.png', towerSvg);

  // 7. ghost.png — Isolated transparent timber house only (780x600) for ghost placement
  const ghostWorld = buildGhostHouseWorld();
  const ghostSvg = renderWorldToSvg(ghostWorld, ghostRenderOpts);
  await writeScenePng('ghost.png', ghostSvg, GHOST_W, GHOST_H);

  // 7b. turned.png — Same ghost house rotated 90° around Y and mirrored across X: (x,y,z) -> (z,y,x)
  const turnedWorld = buildTurnedGhostHouseWorld();
  const turnedSvg = renderWorldToSvg(turnedWorld, ghostRenderOpts);
  await writeScenePng('turned.png', turnedSvg, GHOST_W, GHOST_H);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
