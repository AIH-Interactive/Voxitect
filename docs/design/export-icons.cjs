// Run with Node.js and sharp available on NODE_PATH.
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const sharp = require('sharp');
const spec = require('./actions.json');

const source = path.join(__dirname, 'icons');
const target = path.resolve(__dirname, '../../common/src/main/resources/assets/voxitect/textures/gui/icons');

async function exportIcons() {
  const files = (await fs.readdir(source)).filter(name => name.endsWith('.svg'));
  assert.deepEqual(files.sort(), spec.actions.map(action => action.svg).sort());
  const ids = new Set();
  await fs.mkdir(target, { recursive: true });
  for (const { id, svg } of spec.actions) {
    assert(!ids.has(id) && svg === id + '.svg', id);
    ids.add(id);
    const input = await fs.readFile(path.join(source, svg));
    for (const size of spec.png) {
      const suffix = size === spec.iconSize ? '' : '_' + size;
      const file = path.join(target, id + suffix + '.png');
      const density = 72 * size / spec.iconSize;
      const alpha = await sharp(input, { density }).extractChannel('alpha').toBuffer();
      await sharp({ create: { width: size, height: size, channels: 3, background: '#fff' } })
        .joinChannel(alpha).png().toFile(file);
      const { data, info } = await sharp(file).raw().toBuffer({ resolveWithObject: true });
      assert(info.width === size && info.height === size && info.channels === 4, file);
      let visible = 0;
      let soft = 0;
      for (let i = 0; i < data.length; i += 4) {
        const a = data[i + 3];
        if (!a) continue;
        const x = (i / 4) % size;
        const y = Math.floor(i / 4 / size);
        assert(x > 0 && y > 0 && x < size - 1 && y < size - 1, file);
        assert(data[i] === 255 && data[i + 1] === 255 && data[i + 2] === 255, file);
        visible++;
        if (a < 255) soft++;
      }
      assert(visible && soft, file);
    }
  }
  console.log('PASS', ids.size, 'SVG icons, sizes', spec.png, 'white RGB, alpha, bounds, unique names');
}

exportIcons().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
