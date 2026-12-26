// Voxitect Penpot 实时预览状态叠加层（纯 JS，无依赖，无 DOM，仅调用 api 原语）
// 在 boards.js 的 draw(screen, state, w, h, api) 之后调用，用于 P10 / P03b / P05 的 4 态实时预览：
// '调整前' | '拖动中' | '预览就绪' | '取消后'

const LIVE_T = {
  chrome: '#181A1F',
  panel: '#1F2229',
  raised: '#272B33',
  input: '#13151A',
  border: '#323742',
  primary: '#E6E9EF',
  secondary: '#9BA3B4',
  muted: '#6B7280',
  accent: '#3B82F6',
  selection: '#38BDF8',
  diff: '#A855F7',
  success: '#22C55E',
  warning: '#F59E0B',
  danger: '#EF4444'
};

const STAIR_OAK = {
  top: '#C8A36A',
  left: '#A98349',
  right: '#866331',
  edge: '#E3C38D'
};

const STAIR_SPRUCE = {
  top: '#7D5836',
  left: '#634326',
  right: '#4A311B',
  edge: '#B0845A'
};

function liveGetViewport(w, h, state) {
  const compact = w <= 1366 || (state && state.indexOf('紧凑') !== -1);
  const topH = 62;
  const leftW = 48;
  const statusH = 24;
  const rightW = compact ? 252 : 288;
  return {
    compact: compact,
    x: leftW,
    y: topH,
    w: w - leftW - rightW,
    h: h - topH - statusH
  };
}

function liveStateMeta(state) {
  if (state === '拖动中') {
    return {
      badge: '拖动中 · 实时跟踪',
      color: LIVE_T.warning,
      writeTag: '未写入世界（草稿拖动）',
      footer: '松开鼠标吸附落点 · Esc 立即取消'
    };
  }
  if (state === '预览就绪') {
    return {
      badge: '预览就绪 · 待确认',
      color: LIVE_T.success,
      writeTag: '尚未写入世界（按 Enter 提交）',
      footer: '确认后写入世界并记入 Ctrl+Z 历史'
    };
  }
  if (state === '取消后') {
    return {
      badge: '取消后 · 已还原',
      color: LIVE_T.secondary,
      writeTag: '已取消 · 未写入世界 · 无历史记录',
      footer: '取消草稿不改世界（区别于已提交后的撤销）'
    };
  }
  return {
    badge: '调整前 · 初始基线',
    color: LIVE_T.selection,
    writeTag: '仅实时预览 · 未写入世界',
    footer: '拖动锚点手柄调整位置或参数'
  };
}

function drawDashedLine(api, x1, y1, x2, y2, color, width, dashLen, gapLen) {
  const dx = x2 - x1;
  const dy = y2 - y1;
  const dist = Math.sqrt(dx * dx + dy * dy);
  if (dist < 1) return;
  const ux = dx / dist;
  const uy = dy / dist;
  let pos = 0;
  const d = dashLen || 8;
  const g = gapLen || 5;
  while (pos < dist) {
    const end = Math.min(pos + d, dist);
    api.line(
      Math.round(x1 + ux * pos),
      Math.round(y1 + uy * pos),
      Math.round(x1 + ux * end),
      Math.round(y1 + uy * end),
      color,
      width || 2
    );
    pos += d + g;
  }
}

function drawDashedRect(api, x, y, w, h, color, width) {
  drawDashedLine(api, x, y, x + w, y, color, width, 7, 5);
  drawDashedLine(api, x + w, y, x + w, y + h, color, width, 7, 5);
  drawDashedLine(api, x + w, y + h, x, y + h, color, width, 7, 5);
  drawDashedLine(api, x, y + h, x, y, color, width, 7, 5);
}

function drawArrow(api, x1, y1, x2, y2, color, width) {
  api.line(Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), color, width || 2);
  const angle = Math.atan2(y2 - y1, x2 - x1);
  const head = 10;
  const p1 = [Math.round(x2), Math.round(y2)];
  const p2 = [
    Math.round(x2 - head * Math.cos(angle - 0.45)),
    Math.round(y2 - head * Math.sin(angle - 0.45))
  ];
  const p3 = [
    Math.round(x2 - head * Math.cos(angle + 0.45)),
    Math.round(y2 - head * Math.sin(angle + 0.45))
  ];
  api.polygon([p1, p2, p3], color, 0.95);
}

// 模拟体素游戏准星与轻量迷你 HUD（克制、不遮挡顶部菜单与右侧检查器）
function drawGameHudOverlay(api, vp, state, coordText, extraTag) {
  const meta = liveStateMeta(state);

  // 1. 中心准星（轻微半透，模拟第一人称体素视口）
  const cx = vp.x + Math.floor(vp.w * 0.5);
  const cy = vp.y + Math.floor(vp.h * 0.5);
  const arm = 7;
  const gap = 3;
  api.line(cx - arm - gap, cy, cx - gap, cy, LIVE_T.primary, 1);
  api.line(cx + gap, cy, cx + arm + gap, cy, LIVE_T.primary, 1);
  api.line(cx, cy - arm - gap, cx, cy - gap, LIVE_T.primary, 1);
  api.line(cx, cy + gap, cx, cy + arm + gap, LIVE_T.primary, 1);

  // 2. 视口左上角：实时状态胶囊 + 非写入世界提示
  const pillX = vp.x + 14;
  const pillY = vp.y + 12;
  const pillW = Math.min(350, vp.w - 28);
  api.rect(pillX, pillY, pillW, 46, LIVE_T.chrome, 6, 0.88, 'LiveStatePill');
  api.rect(pillX + 10, pillY + 10, 8, 8, meta.color, 4, 1, 'LiveDot');
  api.text(pillX + 24, pillY + 7, meta.badge, 12, meta.color, true);
  api.text(pillX + 24, pillY + 25, meta.writeTag, 11, LIVE_T.secondary, false);

  // 3. 视口右上角（留出安全边距，不触碰右侧检查器）：实时坐标与状态对比
  const infoW = vp.compact ? 216 : 244;
  const infoX = vp.x + vp.w - infoW - 14;
  const infoY = vp.y + 12;
  if (infoX > pillX + pillW + 10) {
    api.rect(infoX, infoY, infoW, 46, LIVE_T.chrome, 6, 0.86, 'LiveCoordHud');
    api.text(infoX + 10, infoY + 8, coordText, 11, LIVE_T.primary, true);
    api.text(infoX + 10, infoY + 26, extraTag || meta.footer, 10, LIVE_T.secondary, false);
  }

  // 4. 视口底部居中：极简体素快捷栏（9 格迷你 HUD，半透明不抢视觉）
  const slotSize = 24;
  const slotGap = 3;
  const slots = 9;
  const barW = slots * slotSize + (slots - 1) * slotGap + 12;
  const barX = vp.x + Math.floor((vp.w - barW) / 2);
  const barY = vp.y + vp.h - 40;
  if (barW < vp.w - 32) {
    api.rect(barX, barY, barW, 30, LIVE_T.chrome, 5, 0.72, 'MiniHotbar');
    for (let i = 0; i < slots; i++) {
      const sx = barX + 6 + i * (slotSize + slotGap);
      const sy = barY + 3;
      const active = i === 0;
      api.rect(sx, sy, slotSize, slotSize, active ? LIVE_T.accent : LIVE_T.raised, 3, active ? 0.35 : 0.65, 'HotbarSlot');
      if (active) {
        api.line(sx, sy, sx + slotSize, sy, LIVE_T.selection, 1);
        api.line(sx, sy + slotSize, sx + slotSize, sy + slotSize, LIVE_T.selection, 1);
      }
    }
  }
}

// 地面投影菱形（19×15 木屋底面，与 house scale24 / ghost scale18 严格同比例）
function getGroundFootprintPoints(ox, oy, gw) {
  const s = gw / 1040;
  return [
    [Math.round(ox - 42 * s), Math.round(oy - 192 * s)], // N (-9, -7)
    [Math.round(ox + 333 * s), Math.round(oy + 24 * s)], // E (+9, -7)
    [Math.round(ox + 42 * s), Math.round(oy + 192 * s)], // S (+9, +7)
    [Math.round(ox - 333 * s), Math.round(oy - 24 * s)] // W (-9, +7)
  ];
}

function drawGroundFootprint(api, ox, oy, gw, color, fillAlpha, lineWidth) {
  const pts = getGroundFootprintPoints(ox, oy, gw);
  api.polygon(pts, color, fillAlpha);
  for (let i = 0; i < 4; i++) {
    const a = pts[i];
    const b = pts[(i + 1) % 4];
    api.line(a[0], a[1], b[0], b[1], color, lineWidth || 2);
  }
  return pts;
}

// 绘制地面投影锚点手柄与轴向控制柄（不穿切房屋主体）
function drawGroundAnchorHandles(api, ox, oy, pts, color, activeDrag) {
  for (let i = 0; i < pts.length; i++) {
    api.rect(pts[i][0] - 4, pts[i][1] - 4, 8, 8, color, 2, 1, 'GhostCornerHandle');
  }
  if (activeDrag) {
    api.rect(ox - 11, oy - 11, 22, 22, LIVE_T.warning, 11, 0.28, 'ActiveAnchorGlow');
  }
  api.rect(ox - 6, oy - 6, 12, 12, activeDrag ? LIVE_T.warning : color, 6, 1, 'MainAnchorHandle');
  api.rect(ox - 2, oy - 2, 4, 4, '#FFFFFF', 2, 1, 'MainAnchorCore');

  // 轻量 XYZ 轴向指示
  api.line(ox, oy, ox + 30, oy, LIVE_T.danger, 2);
  api.line(ox, oy, ox, oy - 28, LIVE_T.success, 2);
  api.line(ox, oy, ox - 20, oy + 12, LIVE_T.accent, 2);
}

// 计算与 house(scale=24) 同比例的 ghost(780x600, scale=18) 尺寸与视口内安全落点
function computeGroundGhostRect(vp, desiredOx, desiredOy) {
  let gw = Math.round(vp.w * 0.65);
  let gh = Math.round(gw / 1.3);
  const maxH = vp.h - 104;
  if (gh > maxH) {
    gh = maxH;
    gw = Math.round(gh * 1.3);
  }
  const maxW = vp.w - 32;
  if (gw > maxW) {
    gw = maxW;
    gh = Math.round(gw / 1.3);
  }
  const gx = Math.max(vp.x + 16, Math.min(vp.x + vp.w - gw - 16, desiredOx - Math.round(gw * 0.50)));
  const gy = Math.max(vp.y + 64, Math.min(vp.y + vp.h - gh - 40, desiredOy - Math.round(gh * 0.70)));
  return {
    gx: gx,
    gy: gy,
    gw: gw,
    gh: gh,
    ox: gx + Math.round(gw * 0.50),
    oy: gy + Math.round(gh * 0.70)
  };
}

// 绘制“取消后”与“已提交”状态区分卡（清晰说明未写入世界、无撤销记录）
function drawCancelVsCommitBanner(api, vp, title, detail) {
  const bw = Math.min(430, vp.w - 40);
  const bh = 62;
  const bx = vp.x + Math.floor((vp.w - bw) / 2);
  const by = vp.y + vp.h - 112;
  api.rect(bx, by, bw, bh, LIVE_T.chrome, 6, 0.92, 'CancelDistinctionCard');
  api.line(bx, by, bx + bw, by, LIVE_T.secondary, 2);
  api.icon(bx + 12, by + 12, 'info', 18, LIVE_T.secondary);
  api.text(bx + 36, by + 10, title, 12, LIVE_T.primary, true);
  api.text(bx + 36, by + 30, detail, 11, LIVE_T.secondary, false);
}

// P10（世界预放置）与 P03b（移动建筑）共用建筑半透明虚影与状态位移逻辑
function renderGhostPreview(api, vp, screenId, state) {
  const isMove = screenId === 'P03b';
  // 与 house.png (1600x900, cx=0.50, cy=0.69) 完全一致的地面基准原点
  const lotOriginX = vp.x + Math.round(vp.w * 0.50);
  const lotOriginY = vp.y + Math.round(vp.h * 0.69);

  // P10: 初始偏移在左下方，拖动后向道路边缘吸附，预览就绪落点贴合 house 完成位置
  // P03b: 源区在原木屋位，拖动中/预览就绪向右上方平移并在源区标出回填位置
  const p10StartOx = lotOriginX - Math.round(vp.w * 0.08);
  const p10StartOy = lotOriginY + Math.round(vp.h * 0.03);
  const baseOx = isMove ? lotOriginX : p10StartOx;
  const baseOy = isMove ? lotOriginY : p10StartOy;

  let targetOx = baseOx;
  let targetOy = baseOy;
  let ghostOpacity = isMove ? 0 : 0.66;
  let frameColor = isMove ? LIVE_T.diff : LIVE_T.selection;
  let coordText = isMove ? '源区: -42, 64, -18' : '锚点: -42, 64, -18';
  let extraTag = isMove ? '位移: 0, 0, 0 · 未写入' : '对齐: 路沿 · 旋转 0°';

  if (state === '拖动中') {
    if (isMove) {
      targetOx = lotOriginX + Math.round(vp.w * 0.06);
      targetOy = lotOriginY - Math.round(vp.h * 0.025);
    } else {
      targetOx = lotOriginX - Math.round(vp.w * 0.025);
      targetOy = lotOriginY + Math.round(vp.h * 0.01);
    }
    ghostOpacity = 0.72;
    frameColor = LIVE_T.warning;
    coordText = isMove ? '目标: -38, 64, -20 (Δ+4, 0, -2)' : '落点: -36, 64, -20 (Δ+6, 0, -2)';
    extraTag = '拖动实时预览 · 吸附道路边缘';
  } else if (state === '预览就绪') {
    if (isMove) {
      targetOx = lotOriginX + Math.round(vp.w * 0.085);
      targetOy = lotOriginY - Math.round(vp.h * 0.035);
    } else {
      targetOx = lotOriginX;
      targetOy = lotOriginY;
    }
    ghostOpacity = 0.84;
    frameColor = LIVE_T.success;
    coordText = isMove ? '目标: -36, 64, -20 (已就绪)' : '落点: -34, 64, -20 (已吸附路沿)';
    extraTag = isMove ? '预计变更 2,568 格 · 待确认' : '1,284 非空气格 · 待确认';
  } else if (state === '取消后') {
    ghostOpacity = 0;
    frameColor = LIVE_T.muted;
    coordText = isMove ? '已还原源区: -42, 64, -18' : '已取消落点 · 保留原剪贴板';
    extraTag = '未写入世界 · 不生成撤销记录';
  }

  const baseRect = computeGroundGhostRect(vp, baseOx, baseOy);
  const currRect = computeGroundGhostRect(vp, targetOx, targetOy);

  // 取消后不留房屋虚影及锚点，仅保留取消区分提示与 HUD
  if (state === '取消后') {
    drawCancelVsCommitBanner(
      api,
      vp,
      isMove ? '已取消移动建筑草稿（未写入世界）' : '已取消世界预放置（未写入世界）',
      '原建筑与剪贴板均未改动，不产生 Ctrl+Z 记录（已提交操作才会写入并入栈）'
    );
    drawGameHudOverlay(api, vp, state, coordText, extraTag);
    return;
  }

  // 源区回填 / 初始基线地面投影菱形（拖动中与预览就绪显示）
  if (state === '拖动中' || state === '预览就绪') {
    const originColor = isMove ? LIVE_T.diff : LIVE_T.muted;
    const originPts = drawGroundFootprint(api, baseRect.ox, baseRect.oy, baseRect.gw, originColor, isMove ? 0.14 : 0.08, 1);
    const tagX = Math.max(vp.x + 14, originPts[3][0]);
    const tagY = Math.min(vp.y + vp.h - 68, originPts[2][1] - 12);
    api.rect(tagX, tagY, 138, 20, LIVE_T.chrome, 4, 0.88, 'OriginFootprintTag');
    api.text(tagX + 8, tagY + 4, isMove ? '源区（将回填空气）' : '原锚点基线', 10, LIVE_T.secondary, false);
  }

  // 目标地面投影菱形（先于透明房屋绘制，避免线条穿切建筑）
  const currPts = drawGroundFootprint(api, currRect.ox, currRect.oy, currRect.gw, frameColor, 0.10, state === '拖动中' ? 2 : 1);

  // 建筑半透明虚影（key='ghost'，780x600 scale18 按视口与 house scale24 同比例缩放）
  if (ghostOpacity > 0) {
    api.image(currRect.gx, currRect.gy, currRect.gw, currRect.gh, 'ghost', ghostOpacity);
  }

  // 地面锚点与轴向控制柄
  drawGroundAnchorHandles(api, currRect.ox, currRect.oy, currPts, frameColor, state === '拖动中');

  // 拖动向量箭头与实时偏移反馈
  if (state === '拖动中' || state === '预览就绪') {
    drawArrow(api, baseRect.ox, baseRect.oy, currRect.ox, currRect.oy, state === '拖动中' ? LIVE_T.warning : LIVE_T.success, 2);
    const midX = Math.floor((baseRect.ox + currRect.ox) / 2) - 54;
    const midY = Math.floor((baseRect.oy + currRect.oy) / 2) - 30;
    api.rect(midX, midY, 108, 22, LIVE_T.chrome, 4, 0.92, 'DeltaBadge');
    const deltaLabel = isMove
      ? (state === '预览就绪' ? 'ΔX +6  ΔZ -2' : 'ΔX +4  ΔZ -2')
      : (state === '预览就绪' ? 'ΔX +8  ΔZ -2' : 'ΔX +6  ΔZ -2');
    api.text(
      midX + 8,
      midY + 5,
      deltaLabel,
      11,
      state === '拖动中' ? LIVE_T.warning : LIVE_T.success,
      true
    );
  }

  drawGameHudOverlay(api, vp, state, coordText, extraTag);
}

// 使用 api.polygon 绘制单个等距体素楼梯方块（朝东阶梯形态）
function drawIsoStair(api, cx, cy, s, palette, opacity, outlineColor) {
  const dx = Math.round(s * 0.86);
  const dy = Math.round(s * 0.46);
  const hFull = Math.round(s * 0.96);
  const hHalf = Math.round(hFull * 0.5);

  // 底层下半块右侧面 + 左侧面 + 前台阶顶面
  const lowerTop = [
    [cx, cy],
    [cx + dx, cy - dy],
    [cx, cy - dy * 2],
    [cx - dx, cy - dy]
  ];
  const lowerLeft = [
    [cx - dx, cy - dy],
    [cx, cy],
    [cx, cy + hHalf],
    [cx - dx, cy - dy + hHalf]
  ];
  const lowerRight = [
    [cx, cy],
    [cx + dx, cy - dy],
    [cx + dx, cy - dy + hHalf],
    [cx, cy + hHalf]
  ];

  // 上层后台阶（占后半部分，形成清晰楼梯轮廓）
  const backShiftX = Math.round(dx * 0.5);
  const backShiftY = Math.round(dy * 0.5);
  const upperTop = [
    [cx - backShiftX, cy - backShiftY - hHalf],
    [cx + dx - backShiftX, cy - dy - backShiftY - hHalf],
    [cx, cy - dy * 2 - hHalf],
    [cx - dx, cy - dy - hHalf]
  ];
  const upperFrontRight = [
    [cx - backShiftX, cy - backShiftY - hHalf],
    [cx + dx - backShiftX, cy - dy - backShiftY - hHalf],
    [cx + dx - backShiftX, cy - dy - backShiftY],
    [cx - backShiftX, cy - backShiftY]
  ];
  const upperLeft = [
    [cx - dx, cy - dy - hHalf],
    [cx - backShiftX, cy - backShiftY - hHalf],
    [cx - backShiftX, cy - backShiftY],
    [cx - dx, cy - dy]
  ];

  api.polygon(lowerLeft, palette.left, opacity);
  api.polygon(lowerRight, palette.right, opacity);
  api.polygon(lowerTop, palette.top, opacity);
  api.polygon(upperLeft, palette.left, opacity);
  api.polygon(upperFrontRight, palette.right, opacity);
  api.polygon(upperTop, palette.top, opacity);

  if (outlineColor) {
    api.line(cx - dx, cy - dy + hHalf, cx, cy + hHalf, outlineColor, 1);
    api.line(cx, cy + hHalf, cx + dx, cy - dy + hHalf, outlineColor, 1);
    api.line(cx - dx, cy - dy - hHalf, cx, cy - dy * 2 - hHalf, outlineColor, 1);
  }
}

// P05（材质替换）等距楼梯材质替换前后实时预览
function renderStairReplacePreview(api, vp, state) {
  const panelW = Math.min(460, vp.w - 40);
  const panelH = 190;
  const px = vp.x + Math.floor((vp.w - panelW) / 2);
  const py = vp.y + Math.floor((vp.h - panelH) / 2) - 8;

  // 视口内半透明等距对比舞台（不遮挡顶部菜单与右侧检查器）
  api.rect(px, py, panelW, panelH, LIVE_T.chrome, 8, 0.80, 'StairPreviewStage');
  api.line(px, py, px + panelW, py, state === '拖动中' ? LIVE_T.warning : (state === '预览就绪' ? LIVE_T.diff : LIVE_T.border), 2);

  const stageTitle =
    state === '调整前' ? '原始东向橡木楼梯 (oak_stairs[facing=east] × 4)' :
    state === '拖动中' ? '实时替换预览：橡木 → 云杉木楼梯（拖动切换目标材质）' :
    state === '预览就绪' ? '差异预览就绪：4 格东向楼梯 → spruce_stairs（保留朝向）' :
    '已取消材质替换预览 · 4 格楼梯保持原橡木材质';
  api.text(px + 14, py + 12, stageTitle, 12, LIVE_T.primary, true);

  // 4 个等距楼梯方块（按状态展示材质变化）
  const startX = px + Math.floor(panelW * 0.22);
  const stepX = Math.floor(panelW * 0.18);
  const baseY = py + 114;
  const stairSize = vp.compact ? 24 : 28;

  for (let i = 0; i < 4; i++) {
    const sx = startX + i * stepX;
    const sy = baseY + (i % 2 === 0 ? 0 : 8);
    let pal = STAIR_OAK;
    let op = 0.96;
    let outline = LIVE_T.selection;

    if (state === '拖动中') {
      // 前 2 格已切换为半透明云杉预览，后 2 格正在过渡
      pal = i < 3 ? STAIR_SPRUCE : STAIR_OAK;
      op = i < 3 ? 0.84 : 0.92;
      outline = LIVE_T.warning;
    } else if (state === '预览就绪') {
      pal = STAIR_SPRUCE;
      op = 0.95;
      outline = LIVE_T.diff;
    } else if (state === '取消后') {
      pal = STAIR_OAK;
      op = 0.92;
      outline = LIVE_T.muted;
    }
    drawIsoStair(api, sx, sy, stairSize, pal, op, outline);
  }

  // 底部材质色标与坐标说明
  const legendY = py + panelH - 34;
  api.rect(px + 14, legendY, 14, 14, STAIR_OAK.top, 2, 1, 'LegendOak');
  api.text(px + 34, legendY + 1, '原材质: oak_stairs', 11, LIVE_T.secondary, false);

  api.rect(px + 168, legendY, 14, 14, STAIR_SPRUCE.top, 2, 1, 'LegendSpruce');
  api.text(px + 188, legendY + 1, '目标: spruce_stairs', 11, state === '取消后' ? LIVE_T.muted : LIVE_T.primary, state === '预览就绪');

  if (state === '拖动中') {
    drawArrow(api, px + 142, legendY + 7, px + 164, legendY + 7, LIVE_T.warning, 2);
  }

  if (state === '取消后') {
    drawCancelVsCommitBanner(
      api,
      vp,
      '已取消材质替换草稿（未写入世界）',
      '4 个东向橡木楼梯保持原样，不产生撤销历史（已提交写入才会进入 Ctrl+Z）'
    );
  }

  const coordText = '选区: -42, 64, -18 → -24, 77, -4';
  const extraTag =
    state === '调整前' ? '命中 4 格东向楼梯 · 未写入' :
    state === '拖动中' ? '预览匹配 4 / 10 格 · 保留属性' :
    state === '预览就绪' ? '待确认写入 4 格 · 按 Enter 提交' :
    '已取消 · 世界与历史栈均未变更';
  drawGameHudOverlay(api, vp, state, coordText, extraTag);
}

function live(screen, state, w, h, api) {
  if (!screen || !api) return;
  const id = screen.id;
  const vp = liveGetViewport(w, h, state);

  if (id === 'P10' || id === 'P03b') {
    renderGhostPreview(api, vp, id, state);
    return;
  }

  if (id === 'P05') {
    renderStairReplacePreview(api, vp, state);
  }
}
