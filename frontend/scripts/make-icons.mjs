// Draws the installable-app icons in public/icons from the same shapes as public/favicon.svg.
// No image libraries are needed: the two shapes are filled with a small anti-aliased scanline
// rasteriser and written as PNG with Node's zlib. Run after changing the logo:
//   node scripts/make-icons.mjs
import { deflateSync } from 'node:zlib';
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const BLUE = [0x1d, 0x4e, 0xd8]; // DEFAULT_PRIMARY in src/theme.ts
const WHITE = [0xff, 0xff, 0xff];
// The mortarboard in favicon.svg (a 64 x 64 box).
const GLYPH =
  'M32 16 8 27l24 11 19.6-9v13.5h3.4V27.4L56 27 32 16zm-13.5 18.2v8.3C22 46.3 26.7 48 32 48s10-1.7 13.5-5.5v-8.3L32 40.4l-13.5-6.2z';

/** Turns SVG path data (M L H V C S Z, absolute and relative) into closed polygons. */
function pathToPolygons(d) {
  const tokens = d.match(/[a-zA-Z]|-?(?:\d*\.\d+|\d+)(?:e-?\d+)?/g);
  const polys = [];
  let poly = null;
  let i = 0, cmd = '', x = 0, y = 0, sx = 0, sy = 0, cx2 = 0, cy2 = 0, prev = '';
  const num = () => Number(tokens[i++]);
  const isNum = () => i < tokens.length && !/[a-zA-Z]/.test(tokens[i]);
  const cubic = (x1, y1, x2, y2, x3, y3) => {
    const x0 = x, y0 = y;
    for (let k = 1; k <= 24; k++) {
      const t = k / 24, u = 1 - t;
      poly.push([
        u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3,
        u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3,
      ]);
    }
    cx2 = x2; cy2 = y2; x = x3; y = y3;
  };
  while (i < tokens.length) {
    if (!isNum()) cmd = tokens[i++];
    const rel = cmd === cmd.toLowerCase();
    const ox = rel ? x : 0, oy = rel ? y : 0;
    switch (cmd.toUpperCase()) {
      case 'M':
        x = ox + num(); y = oy + num(); sx = x; sy = y;
        poly = [[x, y]]; polys.push(poly);
        cmd = rel ? 'l' : 'L'; // further pairs are line-tos
        break;
      case 'L': x = ox + num(); y = oy + num(); poly.push([x, y]); break;
      case 'H': x = ox + num(); poly.push([x, y]); break;
      case 'V': y = oy + num(); poly.push([x, y]); break;
      case 'C': { const a = [num(), num(), num(), num(), num(), num()];
        cubic(ox + a[0], oy + a[1], ox + a[2], oy + a[3], ox + a[4], oy + a[5]); break; }
      case 'S': { const a = [num(), num(), num(), num()];
        const smooth = /[CS]/i.test(prev);
        const x1 = smooth ? 2 * x - cx2 : x, y1 = smooth ? 2 * y - cy2 : y;
        cubic(x1, y1, ox + a[0], oy + a[1], ox + a[2], oy + a[3]); break; }
      case 'Z': x = sx; y = sy; poly = [[x, y]]; polys.push(poly); break;
      default: throw new Error(`Unsupported path command ${cmd}`);
    }
    prev = cmd;
  }
  return polys.filter((p) => p.length > 2);
}

function roundedRect(size, radius) {
  const pts = [];
  const corner = (cx, cy, start) => {
    for (let k = 0; k <= 12; k++) {
      const a = start + (k / 12) * (Math.PI / 2);
      pts.push([cx + radius * Math.cos(a), cy + radius * Math.sin(a)]);
    }
  };
  corner(size - radius, radius, -Math.PI / 2);
  corner(size - radius, size - radius, 0);
  corner(radius, size - radius, Math.PI / 2);
  corner(radius, radius, Math.PI);
  return [pts];
}

/** Coverage (0..1) of each pixel by the polygons, non-zero rule, 8 sub-rows per pixel. */
function coverage(polys, size) {
  const cov = new Float32Array(size * size);
  const SUB = 8;
  const edges = [];
  for (const p of polys) {
    for (let k = 0; k < p.length; k++) {
      const [x0, y0] = p[k], [x1, y1] = p[(k + 1) % p.length];
      if (y0 !== y1) edges.push(y0 < y1 ? [x0, y0, x1, y1, 1] : [x1, y1, x0, y0, -1]);
    }
  }
  for (let row = 0; row < size; row++) {
    for (let s = 0; s < SUB; s++) {
      const sy = row + (s + 0.5) / SUB;
      const hits = [];
      for (const [x0, y0, x1, y1, w] of edges) {
        if (sy >= y0 && sy < y1) hits.push([x0 + ((sy - y0) / (y1 - y0)) * (x1 - x0), w]);
      }
      hits.sort((a, b) => a[0] - b[0]);
      let wind = 0;
      for (let h = 0; h < hits.length - 1; h++) {
        wind += hits[h][1];
        if (wind === 0) continue;
        const a = Math.max(0, hits[h][0]), b = Math.min(size, hits[h + 1][0]);
        for (let px = Math.floor(a); px < b; px++) {
          const span = Math.min(b, px + 1) - Math.max(a, px);
          if (span > 0) cov[row * size + px] += span / SUB;
        }
      }
    }
  }
  return cov;
}

function transform(polys, scale, dx, dy) {
  return polys.map((p) => p.map(([x, y]) => [x * scale + dx, y * scale + dy]));
}

function crc32(buf) {
  let c, crc = 0xffffffff;
  for (let n = 0; n < buf.length; n++) {
    c = (crc ^ buf[n]) & 0xff;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    crc = (crc >>> 8) ^ c;
  }
  return (crc ^ 0xffffffff) >>> 0;
}

function png(size, rgba) {
  const chunk = (type, data) => {
    const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
    const td = Buffer.concat([Buffer.from(type), data]);
    const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(td));
    return Buffer.concat([len, td, crc]);
  };
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(size, 0); ihdr.writeUInt32BE(size, 4);
  ihdr[8] = 8; ihdr[9] = 6; // 8-bit RGBA
  const raw = Buffer.alloc(size * (size * 4 + 1));
  for (let y = 0; y < size; y++) {
    raw[y * (size * 4 + 1)] = 0;
    rgba.copy(raw, y * (size * 4 + 1) + 1, y * size * 4, (y + 1) * size * 4);
  }
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr), chunk('IDAT', deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0)),
  ]);
}

/**
 * @param fullBleed true for a square background (maskable and Apple icons: the system rounds or masks it)
 * @param glyphScale size of the mortarboard relative to the favicon
 */
function icon(size, { fullBleed, glyphScale }) {
  const bg = fullBleed ? coverage([[[0, 0], [size, 0], [size, size], [0, size]]], size)
    : coverage(roundedRect(size, (14 / 64) * size), size);
  const unit = (size / 64) * glyphScale;
  const offset = (size - 64 * unit) / 2;
  const fg = coverage(transform(pathToPolygons(GLYPH), unit, offset, offset), size);
  const out = Buffer.alloc(size * size * 4);
  for (let p = 0; p < size * size; p++) {
    const a = Math.min(1, bg[p]), g = Math.min(1, fg[p]);
    for (let c = 0; c < 3; c++) {
      out[p * 4 + c] = Math.round(BLUE[c] * (1 - g) + WHITE[c] * g);
    }
    out[p * 4 + 3] = Math.round(255 * Math.max(a, g));
  }
  return png(size, out);
}

const dir = join(dirname(fileURLToPath(import.meta.url)), '..', 'public', 'icons');
mkdirSync(dir, { recursive: true });
writeFileSync(join(dir, 'icon-192.png'), icon(192, { fullBleed: false, glyphScale: 1 }));
writeFileSync(join(dir, 'icon-512.png'), icon(512, { fullBleed: false, glyphScale: 1 }));
// Maskable: the launcher may cut it to a circle, so the mark stays inside the central safe zone.
writeFileSync(join(dir, 'icon-maskable-512.png'), icon(512, { fullBleed: true, glyphScale: 0.72 }));
writeFileSync(join(dir, 'apple-touch-icon.png'), icon(180, { fullBleed: true, glyphScale: 0.85 }));
console.log(`Icons written to ${dir}`);
