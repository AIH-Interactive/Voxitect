// Static checks for the Penpot drawing instructions. Visual review remains separate.
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const { actions, iconSize, sizes, tint } = require('../actions.json');
const icons = new Set(actions.map(action => action.id));
const assets = new Set(['house', 'lot', 'cave', 'stone', 'front', 'bridge', 'tower', 'ghost', 'turned']);
const menus = ['文件', '编辑', '选择', '视图', '工具', '窗口', '帮助'];
const scripts = ['boards.js', 'live.js'].map(name => fs.readFileSync(path.join(__dirname, name), 'utf8'));
const { draw, live, screens, TOKENS } = vm.runInNewContext(scripts.join('\n') + '\n({draw, live, screens, TOKENS})');
const ids = new Set();
const previews = ['调整前', '拖动中', '预览就绪', '取消后'];
let boards = 0;

assert.equal(TOKENS.iconDefault, tint.default);
assert.equal(TOKENS.iconDisabled, tint.disabled);

function checkBoard(screen, state, width, height) {
  const calls = [];
  const api = {};
  for (const type of ['rect', 'text', 'line', 'icon', 'image', 'polygon']) {
    api[type] = (...args) => calls.push([type, ...args]);
  }
  draw(screen, state, width, height, api);
  if (previews.includes(state)) live(screen, state, width, height, api);
  const context = screen.id + ' / ' + state;
  const inside = (x, y) => Number.isFinite(x) && Number.isFinite(y)
    && x >= 0 && y >= 0 && x <= width && y <= height;
  const labels = calls.filter(op => op[0] === 'text').map(op => op[3]);
  for (const menu of menus) {
    assert(labels.includes(menu), context + ' / ' + menu);
  }
  // Keep the world visible at the same scale through placement, confirmation and cancellation.
  const images = calls.filter(op => op[0] === 'image');
  if (screen.id === 'P10' || (screen.id === 'P06a' && state === '蓝图放置待确认')) {
    const lot = images.find(op => op[5] === 'lot');
    const ghost = images.find(op => op[5] === 'ghost' || op[5] === 'turned');
    assert(lot, context + ' missing empty lot');
    if (state === '取消后') {
      assert(!ghost, context + ' stale preview');
    } else {
      assert(ghost && ghost[3] > lot[3] * 0.45, context + ' thumbnail used for placement');
      assert.equal(ghost[5], state === '旋转90度与镜像' ? 'turned' : 'ghost', context);
      assert(ghost[1] >= lot[1] && ghost[2] >= lot[2], context);
      assert(ghost[1] + ghost[3] <= lot[1] + lot[3], context);
      assert(ghost[2] + ghost[4] <= lot[2] + lot[4], context);
    }
  }
  if (state === '取消后') assert(labels.some(s => s.includes('未写入世界')), context);
  if (state === '提交中防重复触发') {
    assert(labels.some(s => s.includes('写入中')), context);
    assert(!labels.some(s => s.includes('取消草稿') || s.includes('待确认草稿')), context);
  }
  for (const [type, x, y, a, b, c] of calls) {
    if (type === 'polygon') {
      assert(x.length >= 3 && x.every(([u, v]) => inside(u, v)), context);
      continue;
    }
    assert(inside(x, y), context);
    if (type === 'rect' || type === 'image') {
      assert(a > 0 && b > 0 && inside(x + a, y + b), context);
    }
    if (type === 'line') assert(inside(a, b), context);
    if (type === 'text') assert(inside(x, y + (b ?? 13)), context);
    if (type === 'icon') {
      assert(icons.has(a), context + ' missing icon ' + a);
      const size = b ?? iconSize;
      assert(size > 0 && inside(x + size, y + size), context);
    }
    if (type === 'image') assert(assets.has(c), context + ' missing image ' + c);
  }
  boards++;
}

for (const screen of screens) {
  assert(!ids.has(screen.id) && screen.name && screen.entry && screen.next && screen.back && screen.milestone);
  ids.add(screen.id);
  const states = [...screen.states];
  if (screen.id === 'P01') {
    for (const menu of menus) assert(states.includes('菜单展开：' + menu), menu);
  }
  if (!states.some(state => state.includes('1280'))) states.push(states[0] + ' · 1280');
  if (['P03b', 'P05', 'P10'].includes(screen.id)) states.push(...previews);
  assert.equal(new Set(states).size, states.length, screen.id + ' duplicate board');
  const widths = new Set();
  for (const state of states) {
    const width = state.includes('1280') ? 1280 : 1920;
    widths.add(width);
    checkBoard(screen, state, width, width * 9 / 16);
  }
  for (const [width] of sizes) assert(widths.has(width), screen.id + ' missing width ' + width);
}
for (let i = 1; i <= 18; i++) {
  if (i === 13) continue; // P13 is verified within each screen's compact layout.
  const prefix = 'P' + String(i).padStart(2, '0');
  assert([...ids].some(id => id.startsWith(prefix)), prefix);
}
console.log('PASS', ids.size, 'screens,', boards, 'boards, menu headings, bounds and asset references');
