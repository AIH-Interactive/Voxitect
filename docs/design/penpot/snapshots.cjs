// Static handoff PNGs from the same drawing instructions as the Penpot boards.
// Run scene.cjs first. VOX_OUTPUT may point to a different local art directory.
const fs = require('node:fs/promises');
const path = require('node:path');
const vm = require('node:vm');
const sharp = require('sharp');

const art = path.resolve(process.env.VOX_OUTPUT || path.join(__dirname, '../../../.local-docs/penpot'));
const output = path.resolve(__dirname, '../../../.local-docs/penpot/previews');
const icons = path.resolve(__dirname, '../icons');
const previews = [
  ['P01', '默认无选区', 'workspace'],
  ['P01', '菜单展开：视图', 'menu'],
  ['P01', '紧凑布局1280', 'compact'],
  ['P01', '高缩放与中文长标签1280', 'scaled'],
  ['P02', '完成框选', 'selection'],
  ['P02', '坐标越界与恢复', 'invalid'],
  ['P03b', '拖动中', 'move'],
  ['P04', '状态展开与按朝向选行', 'stats'],
  ['P05', '预览就绪', 'replace'],
  ['P06a', '提交中防重复触发', 'submitting'],
  ['P06a', '部分写入警告', 'partial'],
  ['P06a', '蓝图放置待确认', 'confirm'],
  ['P06a', '蓝图放置完成', 'placed'],
  ['P08', '混合格式缩略图网格', 'library'],
  ['P09', '斜俯视与正面双视图', 'detail'],
  ['P10', '旋转90度与镜像', 'turned'],
  ['P10', '调整前', 'initial'],
  ['P10', '拖动中', 'drag'],
  ['P10', '预览就绪', 'ready'],
  ['P10', '取消后', 'cancel'],
  ['P15a', '控制点与局部全局轴', 'path'],
  ['P17', '蓝图池权重与最小间距', 'stamp']
];

const escape = value => String(value)
  .replaceAll('&', '&amp;')
  .replaceAll('<', '&lt;')
  .replaceAll('>', '&gt;');

async function main() {
  const scripts = await Promise.all(['boards.js', 'live.js'].map(name =>
    fs.readFile(path.join(__dirname, name), 'utf8')
  ));
  const { screens, draw, live } = vm.runInNewContext(scripts.join('\n') + '\n({screens, draw, live})');
  await fs.mkdir(output, { recursive: true });
  const paths = new Map();
  for (const file of await fs.readdir(icons)) {
    if (!file.endsWith('.svg')) continue;
    const source = await fs.readFile(path.join(icons, file), 'utf8');
    paths.set(path.basename(file, '.svg'), source.match(/<path d="([^"]+)"/)[1]);
  }
  for (const [id, state, label] of previews) {
    const screen = screens.find(item => item.id === id);
    const isPreview = ['调整前', '拖动中', '预览就绪', '取消后'].includes(state);
    if (!screen || !(isPreview || screen.states.includes(state))) {
      throw Error('Unknown Penpot board ' + id + ' / ' + state);
    }
    const width = state.includes('1280') ? 1280 : 1920;
    const height = width * 9 / 16;
    const shapes = [];
    const jobs = [];
    let clip = 0;
    const api = {
      rect(x, y, w, h, color, radius = 0, opacity = 1) {
        shapes.push(`<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${color}" rx="${radius}" opacity="${opacity}"/>`);
      },
      text(x, y, value, size, color, bold) {
        shapes.push(`<text x="${x}" y="${y + size}" font-size="${size}" font-weight="${bold ? 600 : 400}" fill="${color}">${escape(value)}</text>`);
      },
      line(x, y, x2, y2, color, weight = 1) {
        shapes.push(`<line x1="${x}" y1="${y}" x2="${x2}" y2="${y2}" stroke="${color}" stroke-width="${weight}"/>`);
      },
      icon(x, y, key, size = 24, color = '#C8CEDB') {
        if (!paths.has(key)) throw Error(key);
        shapes.push(`<path transform="translate(${x},${y}) scale(${size / 24})" d="${paths.get(key)}" stroke="${color}" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" fill="none"/>`);
      },
      polygon(points, color, opacity = 1) {
        shapes.push(`<polygon points="${points.map(p => p.join(',')).join(' ')}" fill="${color}" opacity="${opacity}"/>`);
      },
      image(x, y, w, h, key, opacity = 1) {
        const slot = shapes.length;
        const name = 'crop' + clip++;
        shapes.push('');
        jobs.push(fs.readFile(path.join(art, key + '.png'), 'base64').then(bytes => {
          shapes[slot] = `<clipPath id="${name}"><rect x="${x}" y="${y}" width="${w}" height="${h}"/></clipPath>
            <image x="${x}" y="${y}" width="${w}" height="${h}" preserveAspectRatio="xMidYMid slice" clip-path="url(#${name})" opacity="${opacity}" href="data:image/png;base64,${bytes}"/>`;
        }));
      }
    };
    draw(screen, state, width, height, api);
    if (isPreview) live(screen, state, width, height, api);
    await Promise.all(jobs);
    const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="${height}" font-family="Noto Sans SC, Microsoft YaHei UI, sans-serif">${shapes.join('')}</svg>`;
    const filename = path.join(output, id + '-' + label + '.png');
    const info = await sharp(Buffer.from(svg)).png().toFile(filename);
    if (info.width !== width || info.height !== height) throw Error('Unexpected size ' + filename);
    console.log('PNG', filename);
  }
  console.log('PASS', previews.length, 'static previews');
}

main().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
