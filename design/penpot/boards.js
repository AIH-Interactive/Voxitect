// Voxitect Penpot 布局生成器（纯 JS，无依赖，无 DOM，仅调用 api 原语）
// 阶段Ⅰ D0/D1 静态原型：覆盖 P01–P18d 全流程、顶栏桌面菜单与 P13 变体

const TOKENS = {
  chrome: '#181A1F',
  menuBar: '#14161B',
  panel: '#1F2229',
  raised: '#272B33',
  hover: '#2F3541',
  input: '#13151A',
  border: '#323742',
  divider: '#2A2F3A',
  primary: '#E6E9EF',
  secondary: '#9BA3B4',
  muted: '#6B7280',
  accent: '#3B82F6',
  selection: '#38BDF8',
  diff: '#A855F7',
  success: '#22C55E',
  warning: '#F59E0B',
  danger: '#EF4444',
  iconDefault: '#C8CEDB',
  iconDisabled: '#5D657580'
};

const MENU_TITLES = ['文件', '编辑', '选择', '视图', '工具', '窗口', '帮助'];

const MENU_DEFS = {
  文件: [
    { label: '新建工作区草稿', shortcut: 'Ctrl+N', icon: 'home' },
    { label: '打开蓝图库...', shortcut: 'L', icon: 'library' },
    { label: '切换蓝图目录...', shortcut: 'Ctrl+O', icon: 'folder' },
    { sep: true },
    { label: '保存选区为蓝图', shortcut: 'Ctrl+S', icon: 'save', disabled: true },
    { label: '另存为现代 .schem...', shortcut: 'Ctrl+Shift+S', icon: 'save', disabled: true },
    { sep: true },
    { label: '返回游戏视口', shortcut: 'Esc', icon: 'cancel' }
  ],
  编辑: [
    { label: '撤销', shortcut: 'Ctrl+Z', icon: 'undo', disabled: true },
    { label: '重做', shortcut: 'Ctrl+Y', icon: 'redo', disabled: true },
    { sep: true },
    { label: '复制选区', shortcut: 'Ctrl+C', icon: 'copy', disabled: true },
    { label: '剪切选区', shortcut: 'Ctrl+X', icon: 'cut', disabled: true },
    { label: '预放置粘贴', shortcut: 'Ctrl+V', icon: 'paste' },
    { sep: true },
    { label: '材质替换...', shortcut: 'R', icon: 'replace', disabled: true },
    { label: '清空选中方块', shortcut: 'Del', icon: 'eraser', disabled: true }
  ],
  选择: [
    { label: '长方体框选', shortcut: 'B', icon: 'select', checked: true },
    { label: '魔棒连通选区', shortcut: 'W', icon: 'magic' },
    { label: '套索深度选区', shortcut: 'Q', icon: 'lasso' },
    { sep: true },
    { label: '编辑限制遮罩...', shortcut: 'M', icon: 'mask' },
    { label: '统计选区方块', shortcut: 'S', icon: 'stats', disabled: true },
    { sep: true },
    { label: '仅移动选框', shortcut: 'G', icon: 'move_selection', disabled: true },
    { label: '取消当前选区', shortcut: 'Ctrl+D', icon: 'cancel', disabled: true }
  ],
  视图: [
    { label: '重置取景视角', shortcut: 'F', icon: 'frame' },
    { label: '缩放至完整选区', shortcut: 'Shift+F', icon: 'zoom', disabled: true },
    { sep: true },
    { label: '网格与辅助线', icon: 'grid', submenu: true, active: true },
    { label: '显示差异高亮预览', shortcut: 'H', icon: 'eye', checked: true },
    { label: '显示选区角点坐标', icon: 'measure', checked: true },
    { sep: true },
    { label: '紧凑布局模式 (1280)', icon: 'expand', checked: false }
  ],
  工具: [
    { label: '移动建筑', shortcut: 'V', icon: 'move_blocks', disabled: true },
    { label: '路径建模', shortcut: 'P', icon: 'path' },
    { label: '形体建造', shortcut: 'O', icon: 'shape' },
    { sep: true },
    { label: '笔刷绘制', shortcut: 'K', icon: 'brush' },
    { label: '地形雕刻', shortcut: 'T', icon: 'terrain' },
    { label: '多蓝图散布', shortcut: 'U', icon: 'stamp' },
    { sep: true },
    { label: '标尺测量', shortcut: 'N', icon: 'ruler' },
    { label: '建造快捷操作', shortcut: 'J', icon: 'build' }
  ],
  窗口: [
    { label: '右侧属性检查器', shortcut: 'Tab', icon: 'info', checked: true },
    { label: '底部统计与图库停靠', shortcut: 'Ctrl+`', icon: 'expand', checked: false },
    { label: '历史记录面板', shortcut: 'Ctrl+H', icon: 'history', checked: false },
    { label: '场景标注列表', icon: 'note', checked: false },
    { sep: true },
    { label: '重置默认工作区布局', icon: 'refresh' }
  ],
  帮助: [
    { label: '快捷键一览表', shortcut: 'F1', icon: 'info' },
    { label: '编辑安全上限说明', icon: 'warning' },
    { sep: true },
    { label: '编辑器首选项...', shortcut: 'Ctrl+,', icon: 'settings' }
  ]
};

const VIEW_SUBMENU = [
  { label: '方块对齐网格', shortcut: 'Alt+G', checked: true },
  { label: '选区外边界 (+1)', checked: true },
  { label: '坐标轴与锚点标尺', checked: false },
  { label: '深色洞穴高对比轮廓', checked: true }
];

const screens = [
  {
    id: 'P01',
    name: '进入编辑器',
    states: [
      '默认无选区',
      '深色洞穴背景',
      '工具提示与禁用原因',
      '紧凑布局1280',
      '鼠标移出视口（P13）',
      '浮动面板拖拽（P13）',
      '菜单展开：文件',
      '菜单展开：编辑',
      '菜单展开：选择',
      '菜单展开：视图',
      '菜单展开：工具',
      '菜单展开：窗口',
      '菜单展开：帮助',
      '高缩放与中文长标签1280'
    ],
    entry: '单人世界按编辑热键进入',
    next: 'P02 / P08',
    back: '返回游戏视口',
    milestone: 'F1',
    tool: 'select',
    scene: 'house'
  },
  {
    id: 'P02',
    name: '长方体选区',
    states: ['第一角点', '第二角点草稿', '完成框选', '数字框输入焦点', '坐标越界与恢复'],
    entry: 'P01 选择框选工具',
    next: 'P03a / P04 / P07',
    back: 'P01',
    milestone: 'F2',
    tool: 'select',
    scene: 'house'
  },
  {
    id: 'P03a',
    name: '移动选框',
    states: ['自由平移', '轴锁定与吸附', '数值输入负坐标'],
    entry: 'P02 完成框选后切换移动选框',
    next: 'P02 / P04',
    back: 'P02',
    milestone: 'F2',
    tool: 'move_selection',
    scene: 'house'
  },
  {
    id: 'P03b',
    name: '移动建筑',
    states: ['拖动预览含源区回填', '创建副本模式', '枢轴与碰撞提示'],
    entry: 'P02 完成框选后切换移动建筑',
    next: 'P06a',
    back: 'P02',
    milestone: 'F4',
    tool: 'move_blocks',
    scene: 'house'
  },
  {
    id: 'P04',
    name: '统计与筛选',
    states: ['类型汇总', '状态展开与按朝向选行', '零结果与重新统计', '紧凑抽屉1280'],
    entry: 'P02 打开底部统计面板',
    next: 'P05',
    back: 'P02',
    milestone: 'F2',
    tool: 'stats',
    scene: 'house'
  },
  {
    id: 'P05',
    name: '材质替换',
    states: ['配置来源与目标材质', '差异预览与预计匹配', '限制遮罩生效'],
    entry: 'P04 选中4个东向楼梯后点击替换',
    next: 'P06a',
    back: 'P04',
    milestone: 'F3',
    tool: 'replace',
    scene: 'house'
  },
  {
    id: 'P06a',
    name: '操作确认',
    states: ['待确认草稿', '提交中防重复触发', '写入完成', '部分写入警告', '蓝图放置待确认', '蓝图放置完成'],
    entry: 'P03b / P05 / P10 发起写入确认',
    next: 'P06b / P02',
    back: '取消草稿返回原工具',
    milestone: 'F3',
    tool: 'replace',
    scene: 'house'
  },
  {
    id: 'P06b',
    name: '历史面板',
    states: ['已执行记录', '撤销一步后状态', '重做可用与命令混合'],
    entry: '顶部历史按钮或底部历史标签',
    next: 'P02 / P05',
    back: '折叠历史面板',
    milestone: 'F3',
    tool: 'history',
    scene: 'house'
  },
  {
    id: 'P07',
    name: '剪贴板',
    states: ['复制与原点设置', '剪切源区变化提示', '旋转步进与镜像轴'],
    entry: 'P02 选区后执行复制或剪切',
    next: 'P10 / P11a',
    back: 'P02',
    milestone: 'F4',
    tool: 'copy',
    scene: 'house'
  },
  {
    id: 'P08',
    name: '蓝图库',
    states: ['混合格式缩略图网格', '搜索与目录筛选', '生成中空文件与损坏项', '紧凑图库1280'],
    entry: 'P01 底部蓝图库标签或快捷键',
    next: 'P09 / P10 / P11a',
    back: 'P01',
    milestone: 'F5',
    tool: 'library',
    scene: 'house'
  },
  {
    id: 'P09',
    name: '蓝图详情',
    states: ['斜俯视与正面双视图', '旋转缩放与锚点标识', '旧格式缺失内容警告'],
    entry: 'P08 点击建筑卡片查看详情',
    next: 'P10',
    back: 'P08',
    milestone: 'F5',
    tool: 'library',
    scene: 'front'
  },
  {
    id: 'P10',
    name: '世界预放置',
    states: ['锚点对齐路沿', '旋转90度与镜像', '包含空气覆盖提示', '紧凑预放置1280'],
    entry: 'P09 点击预放置或 P07 粘贴',
    next: 'P06a',
    back: 'P09 / P08',
    milestone: 'F6',
    tool: 'move_anchor',
    scene: 'house'
  },
  {
    id: 'P11a',
    name: '保存蓝图',
    states: ['默认保存现代schem', '旧格式另存提示', '保存失败路径只读'],
    entry: 'P02 / P07 / P08 点击保存蓝图',
    next: 'P11b / P08',
    back: 'P08',
    milestone: 'F5',
    tool: 'save',
    scene: 'house'
  },
  {
    id: 'P11b',
    name: '重名覆盖确认弹窗',
    states: ['覆盖或另存副本', '覆盖确认中'],
    entry: 'P11a 检测到同名蓝图文件',
    next: 'P08',
    back: 'P11a',
    milestone: 'F5',
    tool: 'save',
    scene: 'house'
  },
  {
    id: 'P12a',
    name: '失效与过期弹窗',
    states: ['选区过期需重新预览', '蓝图文件已被外部修改'],
    entry: 'P05 / P06a / P10 提交前校验失败',
    next: '重新统计或重载蓝图',
    back: '返回当前工具保留草稿',
    milestone: 'F2/F6',
    tool: 'warning',
    scene: 'house'
  },
  {
    id: 'P12b',
    name: '超限与权限弹窗',
    states: ['单次修改超限', '权限不足拦截', '模型过大超出渲染预算'],
    entry: 'P06a / P09 触发安全阈值或权限拦截',
    next: '调整范围或缩小选区',
    back: '关闭弹窗（未写入世界）',
    milestone: 'F3/F5',
    tool: 'warning',
    scene: 'stone'
  },
  {
    id: 'P14a',
    name: '魔棒选区',
    states: ['连通替换与间隔容差', '加减交与选中空气对比'],
    entry: '左侧选取组切换魔棒',
    next: 'P04 / P05',
    back: 'P02',
    milestone: 'F7',
    tool: 'magic',
    scene: 'stone'
  },
  {
    id: 'P14b',
    name: '套索选区',
    states: ['自由勾勒轮廓', '深度范围与命中结果'],
    entry: '左侧选取组切换套索',
    next: 'P04 / P05',
    back: 'P02',
    milestone: 'F7',
    tool: 'lasso',
    scene: 'house'
  },
  {
    id: 'P14c',
    name: '遮罩编辑器',
    states: ['组合类型与状态条件', '邻接空气与命中高亮'],
    entry: 'P05 / P14a / P16a 点击编辑遮罩',
    next: '返回调用工具',
    back: '取消遮罩更改',
    milestone: 'F7',
    tool: 'mask',
    scene: 'stone'
  },
  {
    id: 'P15a',
    name: '路径建模',
    states: ['控制点与局部全局轴', '变径截面与逐点覆盖'],
    entry: '左侧建造组切换路径建模',
    next: 'P06a',
    back: 'P01',
    milestone: 'F10',
    tool: 'path',
    scene: 'bridge'
  },
  {
    id: 'P15b',
    name: '形体建造',
    states: ['空心圆柱与首尾半径', '闭合预览与重新编辑'],
    entry: '左侧建造组切换形体建造',
    next: 'P06a',
    back: 'P01',
    milestone: 'F8',
    tool: 'shape',
    scene: 'tower'
  },
  {
    id: 'P16a',
    name: '笔刷绘制',
    states: ['半径强度与笔触间距', '表面模式与随机噪声'],
    entry: '左侧绘制组切换笔刷',
    next: 'P06b',
    back: 'P01',
    milestone: 'F9',
    tool: 'brush',
    scene: 'stone'
  },
  {
    id: 'P16b',
    name: '地形雕刻',
    states: ['三维平滑与薄顶保护', '斜坡方向与落笔范围'],
    entry: '左侧地形组切换雕刻',
    next: 'P06b',
    back: 'P01',
    milestone: 'F9',
    tool: 'terrain',
    scene: 'cave'
  },
  {
    id: 'P17',
    name: '多蓝图散布',
    states: ['蓝图池权重与最小间距', '预放置清单与单候选微调'],
    entry: '左侧建造组切换多蓝图散布',
    next: 'P06a',
    back: 'P08',
    milestone: 'F11',
    tool: 'stamp',
    scene: 'house'
  },
  {
    id: 'P18a',
    name: '标尺测量',
    states: ['两点距离与负坐标差', '多段折线测量'],
    entry: '左侧测量组切换标尺',
    next: 'P02',
    back: 'P01',
    milestone: 'F12',
    tool: 'ruler',
    scene: 'house'
  },
  {
    id: 'P18b',
    name: '建造快捷操作',
    states: ['围墙与堆叠', '阵列复制预览'],
    entry: '顶部工具菜单或快捷操作',
    next: 'P06a',
    back: 'P01',
    milestone: 'F8',
    tool: 'build',
    scene: 'tower'
  },
  {
    id: 'P18c',
    name: '场景标注',
    states: ['视口标注点与列表', '新建与筛选标注'],
    entry: '窗口菜单或左侧标注工具',
    next: 'P02',
    back: 'P01',
    milestone: 'F12',
    tool: 'note',
    scene: 'house'
  },
  {
    id: 'P18d',
    name: '工具草稿与里程碑',
    states: ['未提交草稿恢复', '阶段里程碑标记'],
    entry: '文件菜单或历史入口',
    next: 'P06a',
    back: 'P01',
    milestone: 'F12',
    tool: 'history',
    scene: 'house'
  }
];

function isCompactLayout(w, state) {
  return w <= 1366 || (state && (state.indexOf('紧凑') !== -1 || state.indexOf('1280') !== -1));
}

function getActiveMenuFromState(state) {
  if (!state || state.indexOf('菜单展开：') !== 0) return null;
  return state.slice('菜单展开：'.length);
}

function getLayout(w, h, opts) {
  const compact = isCompactLayout(w, opts.state);
  const menuH = 28;
  const toolBarH = 34;
  const topH = menuH + toolBarH;
  const leftW = 48;
  const statusH = 24;
  const rightW = opts.hideRight ? 0 : (compact ? 252 : 288);
  const bottomH = opts.showDock ? (opts.dockHeight || (compact ? 168 : 200)) : 0;
  const vpX = leftW;
  const vpY = topH;
  const vpW = w - leftW - rightW;
  const vpH = h - topH - statusH - bottomH;
  return {
    w, h, compact, menuH, toolBarH,
    top: { x: 0, y: 0, w, h: topH },
    left: { x: 0, y: topH, w: leftW, h: h - topH - statusH },
    right: { x: w - rightW, y: topH, w: rightW, h: h - topH - statusH },
    bottom: { x: leftW, y: h - statusH - bottomH, w: vpW, h: bottomH },
    status: { x: 0, y: h - statusH, w, h: statusH },
    vp: { x: vpX, y: vpY, w: vpW, h: vpH }
  };
}

function drawViewport(api, L, sceneKey) {
  const vp = L.vp;
  api.image(vp.x, vp.y, vp.w, vp.h, sceneKey || 'house');
  api.line(vp.x, vp.y, vp.x + vp.w, vp.y, TOKENS.border, 1);
  api.line(vp.x, vp.y + vp.h, vp.x + vp.w, vp.y + vp.h, TOKENS.border, 1);
}

function getMenuItemX(index) {
  return 100 + index * 46;
}

function drawTopBar(api, L, screen, state, opts) {
  const t = L.top;
  const activeMenu = opts.activeMenu || null;

  // Row 1: Persistent Desktop Menu Bar (28px)
  api.rect(t.x, t.y, t.w, L.menuH, TOKENS.menuBar, 0, 1, 'MenuBar');
  api.line(t.x, L.menuH, t.w, L.menuH, TOKENS.divider, 1);

  // Compact Brand mark on left of menu bar
  api.rect(8, 4, 80, 20, TOKENS.raised, 4, 1, 'BrandPill');
  api.text(16, 8, 'VOXITECT', 11, TOKENS.primary, true);

  // 7 Chinese top-level menu headings (100 .. 422px -> safe at 1280 & 1920)
  for (let i = 0; i < MENU_TITLES.length; i++) {
    const title = MENU_TITLES[i];
    const mx = getMenuItemX(i);
    const isOpen = activeMenu === title;
    if (isOpen) {
      api.rect(mx, 3, 42, 22, TOKENS.accent, 4, 0.24, 'MenuHeadingActive');
    }
    api.text(mx + 9, 8, title, 12, isOpen ? TOKENS.primary : TOKENS.secondary, isOpen);
  }

  // Right side of Menu Bar: Mode badge + World/Milestone pill
  const rightEdge = t.w - 10;
  api.rect(rightEdge - 108, 4, 108, 20, TOKENS.raised, 4, 1, 'DimPill');
  api.text(rightEdge - 100, 8, '主世界 · ' + screen.milestone, 11, TOKENS.secondary, false);
  api.rect(rightEdge - 184, 4, 70, 20, TOKENS.accent, 4, 0.2, 'ModeBadge');
  api.text(rightEdge - 174, 8, '编辑模式', 11, TOKENS.accent, true);

  // Row 2: Quick Action & Context Toolbar (34px)
  const y2 = L.menuH;
  api.rect(t.x, y2, t.w, L.toolBarH, TOKENS.chrome, 0, 1, 'QuickActionBar');
  api.line(t.x, t.h, t.w, t.h, TOKENS.border, 1);

  const canUndo = opts.canUndo !== false;
  const canRedo = !!opts.canRedo;
  const hasSel = opts.hasSelection !== false;

  // Quick action buttons (left)
  const quickBtns = [
    { id: 'undo', enabled: canUndo },
    { id: 'redo', enabled: canRedo },
    null,
    { id: 'save', enabled: hasSel },
    { id: 'copy', enabled: hasSel },
    { id: 'paste', enabled: true },
    null,
    { id: 'grid', enabled: true, active: true },
    { id: 'history', enabled: true, active: screen.id === 'P06b' }
  ];
  let qx = 8;
  for (let i = 0; i < quickBtns.length; i++) {
    const qb = quickBtns[i];
    if (!qb) {
      api.line(qx + 3, y2 + 7, qx + 3, y2 + 27, TOKENS.divider, 1);
      qx += 9;
      continue;
    }
    api.rect(qx, y2 + 4, 26, 26, qb.active ? TOKENS.accent : TOKENS.raised, 4, qb.active ? 0.22 : 1, 'QBtn_' + qb.id);
    api.icon(qx + 4, y2 + 8, qb.id, 18, qb.active ? TOKENS.accent : (qb.enabled ? TOKENS.iconDefault : TOKENS.iconDisabled));
    qx += 30;
  }

  // Screen & State breadcrumb (safely bounded between quick actions and right controls)
  const crumbX = qx + 10;
  const crumbText = screen.id + ' ' + screen.name + '  ·  ' + state;
  api.text(crumbX, y2 + 10, crumbText, 12, TOKENS.primary, true);

  // Right side of Toolbar: Confirm / Cancel when drafting
  if (opts.topConfirm === 'disabled') {
    drawButton(api, rightEdge - 74, y2 + 4, 74, 26, '确认', 'disabled', 'confirm');
    drawButton(api, rightEdge - 154, y2 + 4, 74, 26, '取消', 'disabled', 'cancel');
  } else if (opts.topConfirm) {
    drawButton(api, rightEdge - 74, y2 + 4, 74, 26, '确认', 'accent', 'confirm');
    drawButton(api, rightEdge - 154, y2 + 4, 74, 26, '取消', 'raised', 'cancel');
  } else {
    const hintW = opts.topHint ? 156 : 146;
    api.rect(rightEdge - hintW, y2 + 5, hintW, 24, TOKENS.input, 4, 1, 'QuickHintPill');
    api.icon(rightEdge - hintW + 6, y2 + 8, opts.topHintIcon || 'frame', 16, TOKENS.secondary);
    api.text(rightEdge - hintW + 26, y2 + 11, opts.topHint || 'F 取景 · Esc 退出', 11, TOKENS.secondary, false);
  }
}

function drawMenuDropdownOverlay(api, L, menuTitle) {
  const idx = MENU_TITLES.indexOf(menuTitle);
  if (idx === -1) return;
  const items = MENU_DEFS[menuTitle] || [];
  const dx = getMenuItemX(idx);
  const dy = L.menuH;
  const dw = 236;

  let totalH = 12;
  for (let i = 0; i < items.length; i++) {
    totalH += items[i].sep ? 9 : 28;
  }

  // Drop shadow + Panel
  api.rect(dx + 3, dy + 4, dw, totalH, '#090B0E', 6, 0.5, 'MenuShadow');
  api.rect(dx, dy, dw, totalH, TOKENS.panel, 6, 1, 'MenuDropdown_' + menuTitle);
  api.line(dx, dy, dx + dw, dy, TOKENS.border, 1);
  api.line(dx + dw, dy, dx + dw, dy + totalH, TOKENS.border, 1);
  api.line(dx, dy + totalH, dx + dw, dy + totalH, TOKENS.border, 1);
  api.line(dx, dy, dx, dy + totalH, TOKENS.border, 1);

  let iy = dy + 6;
  let submenuAnchorY = null;
  for (let i = 0; i < items.length; i++) {
    const it = items[i];
    if (it.sep) {
      api.line(dx + 10, iy + 4, dx + dw - 10, iy + 4, TOKENS.divider, 1);
      iy += 9;
      continue;
    }
    if (it.active) {
      api.rect(dx + 4, iy, dw - 8, 26, TOKENS.accent, 4, 0.22, 'MenuItemHover');
      if (it.submenu) submenuAnchorY = iy;
    }
    const fg = it.disabled ? TOKENS.iconDisabled : TOKENS.primary;
    const scColor = it.disabled ? TOKENS.iconDisabled : TOKENS.muted;

    if (it.checked) {
      api.icon(dx + 10, iy + 5, 'confirm', 16, TOKENS.accent);
    } else if (it.icon) {
      api.icon(dx + 10, iy + 5, it.icon, 16, it.disabled ? TOKENS.iconDisabled : TOKENS.iconDefault);
    }
    api.text(dx + 32, iy + 7, it.label, 12, fg, !!it.active);

    if (it.submenu) {
      api.icon(dx + dw - 22, iy + 5, 'chevron', 16, TOKENS.primary);
    } else if (it.shortcut) {
      const sw = it.shortcut.length * 6.5;
      api.text(dx + dw - 12 - Math.min(72, Math.floor(sw)), iy + 7, it.shortcut, 11, scColor, false);
    }
    iy += 28;
  }

  // Cascade submenu for 视图 -> 网格与辅助线
  if (menuTitle === '视图' && submenuAnchorY !== null) {
    const sx = dx + dw + 2;
    const sy = submenuAnchorY - 4;
    const sw = 216;
    const sh = VIEW_SUBMENU.length * 28 + 12;
    api.rect(sx + 3, sy + 4, sw, sh, '#090B0E', 6, 0.5, 'SubmenuShadow');
    api.rect(sx, sy, sw, sh, TOKENS.panel, 6, 1, 'ViewSubmenu');
    api.line(sx, sy, sx + sw, sy, TOKENS.border, 1);
    api.line(sx + sw, sy, sx + sw, sy + sh, TOKENS.border, 1);
    api.line(sx, sy + sh, sx + sw, sy + sh, TOKENS.border, 1);
    api.line(sx, sy, sx, sy + sh, TOKENS.border, 1);

    let subY = sy + 6;
    for (let j = 0; j < VIEW_SUBMENU.length; j++) {
      const sub = VIEW_SUBMENU[j];
      if (sub.checked) {
        api.icon(sx + 10, subY + 5, 'confirm', 16, TOKENS.accent);
      }
      api.text(sx + 32, subY + 7, sub.label, 12, TOKENS.primary, false);
      if (sub.shortcut) {
        api.text(sx + sw - 46, subY + 7, sub.shortcut, 11, TOKENS.muted, false);
      }
      subY += 28;
    }
  }
}

function drawLeftRail(api, L, activeTool) {
  const l = L.left;
  api.rect(l.x, l.y, l.w, l.h, TOKENS.chrome, 0, 1, 'LeftRail');
  api.line(l.w, l.y, l.w, l.y + l.h, TOKENS.border, 1);

  const tools = [
    'select', 'magic', 'lasso', null,
    'move_selection', 'move_blocks', 'move_anchor', null,
    'replace', 'copy', 'library', null,
    'path', 'shape', 'brush', 'terrain', 'stamp', 'ruler', 'note'
  ];
  let y = l.y + 8;
  for (let i = 0; i < tools.length; i++) {
    const id = tools[i];
    if (id === null) {
      api.line(10, y + 3, 38, y + 3, TOKENS.border, 1);
      y += 9;
      continue;
    }
    if (y + 30 > l.y + l.h - 38) break;
    const active = id === activeTool;
    if (active) {
      api.rect(6, y, 36, 30, TOKENS.accent, 6, 0.22, 'ToolActive');
      api.rect(2, y + 5, 3, 20, TOKENS.accent, 2, 1, 'ToolBar');
    }
    api.icon(13, y + 4, id, 22, active ? TOKENS.accent : TOKENS.iconDefault);
    y += 33;
  }

  api.icon(13, l.y + l.h - 30, 'settings', 22, TOKENS.secondary);
}

function drawStatusBar(api, L, coordsText, scopeText, hintText) {
  const s = L.status;
  api.rect(s.x, s.y, s.w, s.h, TOKENS.chrome, 0, 1, 'StatusBar');
  api.line(s.x, s.y, s.w, s.y, TOKENS.border, 1);
  api.text(12, s.y + 6, coordsText || '坐标: -42, 64, -18', 11, TOKENS.primary, false);
  api.text(220, s.y + 6, scopeText || '范围: 19×14×15 (3,990 格)', 11, TOKENS.secondary, false);
  const hintX = L.compact ? s.w - 310 : s.w - 390;
  api.text(hintX, s.y + 6, hintText || 'Esc 取消草稿  ·  Ctrl+Z 撤销  ·  Enter 确认', 11, TOKENS.secondary, false);
}

function drawRightPanelShell(api, L, title, iconId, badge) {
  const r = L.right;
  if (r.w <= 0) return { x: 0, y: 0, w: 0, h: 0 };
  api.rect(r.x, r.y, r.w, r.h, TOKENS.panel, 0, 1, 'RightInspector');
  api.line(r.x, r.y, r.x, r.y + r.h, TOKENS.border, 1);

  api.rect(r.x, r.y, r.w, 40, TOKENS.chrome, 0, 0.6, 'InspectorHeader');
  api.icon(r.x + 12, r.y + 10, iconId || 'info', 20, TOKENS.accent);
  api.text(r.x + 38, r.y + 13, title, 14, TOKENS.primary, true);
  if (badge) {
    const bw = Math.max(54, Math.min(82, badge.length * 10 + 18));
    api.rect(r.x + r.w - bw - 10, r.y + 10, bw, 20, TOKENS.raised, 4, 1, 'HeaderBadge');
    api.text(r.x + r.w - bw - 2, r.y + 14, badge, 11, TOKENS.secondary, false);
  }
  api.line(r.x, r.y + 40, r.x + r.w, r.y + 40, TOKENS.border, 1);
  return { x: r.x + 12, y: r.y + 52, w: r.w - 24, h: r.h - 64 };
}

function drawButton(api, x, y, w, h, label, variant, iconId) {
  let bg = TOKENS.raised;
  let fg = TOKENS.primary;
  if (variant === 'accent') {
    bg = TOKENS.accent;
    fg = '#FFFFFF';
  } else if (variant === 'danger') {
    bg = TOKENS.danger;
    fg = '#FFFFFF';
  } else if (variant === 'disabled') {
    bg = TOKENS.input;
    fg = TOKENS.iconDisabled;
  }
  api.rect(x, y, w, h, bg, 4, 1, 'Btn_' + label);
  const textX = iconId ? x + 28 : x + 12;
  if (iconId) {
    api.icon(x + 7, y + Math.floor((h - 16) / 2), iconId, 16, fg);
  }
  api.text(textX, y + Math.floor((h - 13) / 2), label, 12, fg, variant === 'accent' || variant === 'danger');
}

function drawInputRow(api, x, y, w, label, value, focused) {
  api.text(x, y + 6, label, 12, TOKENS.secondary, false);
  const inputX = x + Math.min(88, Math.floor(w * 0.36));
  const inputW = w - (inputX - x);
  api.rect(inputX, y, inputW, 28, TOKENS.input, 4, 1, 'Input_' + label);
  if (focused) {
    api.line(inputX, y, inputX + inputW, y, TOKENS.accent, 2);
    api.line(inputX, y + 28, inputX + inputW, y + 28, TOKENS.accent, 2);
  }
  api.text(inputX + 8, y + 7, value, 12, TOKENS.primary, false);
}

function drawToggleRow(api, x, y, w, label, checked) {
  api.text(x, y + 4, label, 12, TOKENS.primary, false);
  const swX = x + w - 36;
  api.rect(swX, y + 2, 36, 20, checked ? TOKENS.accent : TOKENS.raised, 10, 1, 'Toggle');
  api.rect(checked ? swX + 18 : swX + 2, y + 4, 16, 16, TOKENS.primary, 8, 1, 'Knob');
}

function isLivePreviewState(state) {
  return state === '调整前' || state === '拖动中' || state === '预览就绪' || state === '取消后';
}

function drawSelectionWireframe(api, vp, color, label, dashedDiff) {
  const cx = vp.x + Math.round(vp.w * 0.5);
  const cy = vp.y + Math.round(vp.h * 0.5);
  const bw = Math.round(vp.w * 0.47);
  const bh = Math.round(vp.h * 0.67);
  const rx = Math.round(bw * 0.5);
  const ry = Math.round(bh * 0.24);
  const vh = bh - ry * 2;
  const topY = cy - Math.round(bh * 0.5);
  const col = color || TOKENS.selection;

  const tN = [cx, topY];
  const tE = [cx + rx, topY + ry];
  const tS = [cx, topY + ry * 2];
  const tW = [cx - rx, topY + ry];

  const bN = [cx, topY + vh];
  const bE = [cx + rx, topY + ry + vh];
  const bS = [cx, topY + ry * 2 + vh];
  const bW = [cx - rx, topY + ry + vh];

  // Translucent isometric volume faces
  api.polygon([tN, tE, tS, tW], col, dashedDiff ? 0.14 : 0.08);
  api.polygon([tW, tS, bS, bW], col, dashedDiff ? 0.11 : 0.06);
  api.polygon([tS, tE, bE, bS], col, dashedDiff ? 0.09 : 0.05);

  // Subtle back/inner wireframe edges
  api.line(tN[0], tN[1], bN[0], bN[1], col, 1);
  api.line(bN[0], bN[1], bW[0], bW[1], col, 1);
  api.line(bN[0], bN[1], bE[0], bE[1], col, 1);

  // Crisp top diamond edges
  api.line(tN[0], tN[1], tE[0], tE[1], col, 2);
  api.line(tE[0], tE[1], tS[0], tS[1], col, 2);
  api.line(tS[0], tS[1], tW[0], tW[1], col, 2);
  api.line(tW[0], tW[1], tN[0], tN[1], col, 2);

  // Crisp vertical edges
  api.line(tW[0], tW[1], bW[0], bW[1], col, 2);
  api.line(tS[0], tS[1], bS[0], bS[1], col, 2);
  api.line(tE[0], tE[1], bE[0], bE[1], col, 2);

  // Crisp visible base edges
  api.line(bW[0], bW[1], bS[0], bS[1], col, 2);
  api.line(bS[0], bS[1], bE[0], bE[1], col, 2);

  // Corner handles
  const minorPts = [tW, tE, tS, bW, bE];
  for (let i = 0; i < minorPts.length; i++) {
    api.rect(minorPts[i][0] - 3, minorPts[i][1] - 3, 6, 6, col, 2, 1, 'HandleMinor_' + i);
  }
  api.rect(tN[0] - 4, tN[1] - 4, 8, 8, col, 2, 1, 'Handle1');
  api.rect(tN[0] - 2, tN[1] - 2, 4, 4, '#FFFFFF', 1, 1, 'Handle1Core');
  api.rect(bS[0] - 4, bS[1] - 4, 8, 8, col, 2, 1, 'Handle2');
  api.rect(bS[0] - 2, bS[1] - 2, 4, 4, '#FFFFFF', 1, 1, 'Handle2Core');

  if (label) {
    const tagW = Math.min(bw, 300);
    const tagX = cx - Math.floor(tagW / 2);
    const tagY = Math.max(vp.y + 8, topY - 28);
    api.rect(tagX, tagY, tagW, 22, TOKENS.chrome, 4, 0.92, 'SelTag');
    api.text(tagX + 8, tagY + 5, label, 12, col, true);
  }
}

function drawPolygonRing(api, cx, cy, rx, ry, sides, color, width) {
  let prevX = cx + rx;
  let prevY = cy;
  for (let i = 1; i <= sides; i++) {
    const a = (i / sides) * Math.PI * 2;
    const nx = Math.round(cx + Math.cos(a) * rx);
    const ny = Math.round(cy + Math.sin(a) * ry);
    api.line(prevX, prevY, nx, ny, color, width || 2);
    prevX = nx;
    prevY = ny;
  }
}

function drawBottomDock(api, L, activeTab) {
  const b = L.bottom;
  if (b.h <= 0) return { x: 0, y: 0, w: 0, h: 0 };
  api.rect(b.x, b.y, b.w, b.h, TOKENS.panel, 0, 1, 'BottomDock');
  api.line(b.x, b.y, b.x + b.w, b.y, TOKENS.border, 1);

  const tabs = [
    { id: 'stats', label: '统计与筛选' },
    { id: 'library', label: '蓝图库' },
    { id: 'history', label: '历史记录' }
  ];
  let tx = b.x + 12;
  for (let i = 0; i < tabs.length; i++) {
    const tab = tabs[i];
    const active = tab.id === activeTab;
    api.rect(tx, b.y + 4, 96, 26, active ? TOKENS.raised : TOKENS.panel, 4, 1, 'DockTab');
    if (active) {
      api.line(tx, b.y + 30, tx + 96, b.y + 30, TOKENS.accent, 2);
    }
    api.text(tx + 12, b.y + 10, tab.label, 12, active ? TOKENS.primary : TOKENS.secondary, active);
    tx += 104;
  }
  api.line(b.x, b.y + 32, b.x + b.w, b.y + 32, TOKENS.border, 1);
  return { x: b.x + 12, y: b.y + 40, w: b.w - 24, h: b.h - 48 };
}

function drawModalDialog(api, w, h, title, tone, lines, primaryLabel, secondaryLabel, primaryDisabled) {
  api.rect(0, 0, w, h, '#0B0D11', 0, 0.62, 'ModalBackdrop');
  const dw = 480;
  const dh = 236;
  const dx = Math.floor((w - dw) / 2);
  const dy = Math.floor((h - dh) / 2);

  api.rect(dx, dy, dw, dh, TOKENS.panel, 8, 1, 'ModalCard');
  const toneCol = tone === 'danger' ? TOKENS.danger : (tone === 'warning' ? TOKENS.warning : TOKENS.accent);
  api.rect(dx, dy, dw, 44, TOKENS.chrome, 8, 1, 'ModalHeader');
  api.icon(dx + 16, dy + 12, tone === 'info' ? 'info' : 'warning', 20, toneCol);
  api.text(dx + 44, dy + 14, title, 15, TOKENS.primary, true);
  api.line(dx, dy + 44, dx + dw, dy + 44, TOKENS.border, 1);

  let ly = dy + 62;
  for (let i = 0; i < lines.length; i++) {
    api.text(dx + 20, ly, lines[i], 13, i === 0 ? TOKENS.primary : TOKENS.secondary, false);
    ly += 24;
  }

  api.line(dx, dy + dh - 56, dx + dw, dy + dh - 56, TOKENS.border, 1);
  const primaryVariant = primaryDisabled ? 'disabled' : (tone === 'danger' ? 'danger' : 'accent');
  drawButton(api, dx + dw - 134, dy + dh - 44, 114, 32, primaryLabel, primaryVariant, 'confirm');
  if (secondaryLabel) {
    drawButton(api, dx + dw - 256, dy + dh - 44, 112, 32, secondaryLabel, 'raised', 'cancel');
  }
}

function drawGroundGhost(api, vp, opacity, sceneKey) {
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
  const originX = vp.x + Math.round(vp.w * 0.50);
  const originY = vp.y + Math.round(vp.h * 0.69);
  const gx = Math.max(vp.x + 16, Math.min(vp.x + vp.w - gw - 16, originX - Math.round(gw * 0.50)));
  const gy = Math.max(vp.y + 64, Math.min(vp.y + vp.h - gh - 40, originY - Math.round(gh * 0.70)));
  api.image(gx, gy, gw, gh, sceneKey || 'ghost', opacity || 0.78);
}

function draw(screen, state, w, h, api) {
  const id = screen.id;
  const compact = isCompactLayout(w, state);
  const activeMenu = id === 'P01' ? getActiveMenuFromState(state) : null;
  const showDock = (id === 'P04' || id === 'P06b' || id === 'P08') && !(compact && id === 'P04');
  let sceneKey = screen.scene || 'house';
  if (id === 'P01' && state.indexOf('洞穴') !== -1) {
    sceneKey = 'cave';
  } else if (id === 'P10') {
    sceneKey = 'lot';
  } else if (id === 'P03b' && (state === '拖动中' || state === '预览就绪')) {
    sceneKey = 'lot';
  } else if (id === 'P06a' && state === '蓝图放置待确认') {
    sceneKey = 'lot';
  }
  const dockHeight = id === 'P08' ? (compact ? 268 : 360) : 0;
  const L = getLayout(w, h, { state, showDock, dockHeight, hideRight: false });

  drawViewport(api, L, sceneKey);
  drawLeftRail(api, L, screen.tool);

  const isLiveCancelled = (id === 'P03b' || id === 'P05' || id === 'P10') && state === '取消后';
  const isP06aSubmitting = id === 'P06a' && state.indexOf('提交中') !== -1;
  const isP06aDone = id === 'P06a' && (state === '写入完成' || state === '部分写入警告' || state === '蓝图放置完成');
  const topConfirm = isP06aSubmitting
    ? 'disabled'
    : (!isLiveCancelled && !isP06aDone && (id === 'P03b' || id === 'P05' || id === 'P06a' || id === 'P10' || id === 'P15a' || id === 'P15b' || id === 'P17' || id === 'P18b'));
  drawTopBar(api, L, screen, state, {
    topConfirm,
    topHint: isP06aDone ? '已写入 · Ctrl+Z 撤销' : null,
    topHintIcon: isP06aDone ? 'undo' : null,
    activeMenu,
    hasSelection: id !== 'P01',
    canUndo: id !== 'P01' && !isP06aSubmitting,
    canRedo: id === 'P06b' && (state.indexOf('撤销') !== -1 || state.indexOf('重做') !== -1)
  });

  // P01 + P13 variants + 7 static menu dropdowns
  if (id === 'P01') {
    const isOutside = state.indexOf('鼠标移出') !== -1;
    const isDragging = state.indexOf('浮动面板') !== -1;
    const isHighScale = state.indexOf('高缩放') !== -1;

    if (isOutside) {
      api.rect(L.vp.x, L.vp.y, L.vp.w, L.vp.h, '#0B0D11', 0, 0.32, 'OutsideDim');
      api.rect(L.vp.x + 20, L.vp.y + 18, 310, 36, TOKENS.chrome, 6, 0.94, 'OutsideNotice');
      api.icon(L.vp.x + 30, L.vp.y + 27, 'hand', 18, TOKENS.warning);
      api.text(L.vp.x + 56, L.vp.y + 30, '鼠标已移出视口 · 视口相机与选区预览暂停', 12, TOKENS.primary, true);
    }

    if (isHighScale) {
      api.rect(L.vp.x + 16, L.vp.y + 16, 368, 38, TOKENS.chrome, 6, 0.94, 'HighScaleBadge');
      api.icon(L.vp.x + 26, L.vp.y + 26, 'expand', 18, TOKENS.accent);
      api.text(L.vp.x + 50, L.vp.y + 27, '高缩放 125% · 1280 紧凑中文长标签检查', 13, TOKENS.primary, true);
    }

    if (isDragging) {
      // Dock drop-zone highlight on right edge of viewport
      api.rect(L.vp.x + L.vp.w - 44, L.vp.y + 8, 36, L.vp.h - 16, TOKENS.accent, 6, 0.2, 'DockDropZone');
      api.line(L.vp.x + L.vp.w - 44, L.vp.y + 8, L.vp.x + L.vp.w - 44, L.vp.y + L.vp.h - 8, TOKENS.accent, 2);

      // Floating panel being dragged
      const fx = L.vp.x + Math.floor(L.vp.w * 0.34);
      const fy = L.vp.y + Math.floor(L.vp.h * 0.24);
      const fw = 248;
      const fh = 186;
      api.rect(fx + 5, fy + 6, fw, fh, '#080A0D', 8, 0.55, 'FloatShadow');
      api.rect(fx, fy, fw, fh, TOKENS.panel, 8, 0.96, 'FloatingPanel');
      api.rect(fx, fy, fw, 32, TOKENS.accent, 8, 0.24, 'FloatDragHeader');
      api.icon(fx + 10, fy + 7, 'move_selection', 16, TOKENS.accent);
      api.text(fx + 32, fy + 10, '浮动检查器 · 拖拽中', 12, TOKENS.primary, true);
      api.text(fx + 14, fy + 48, '释放至右侧高亮区以重新停靠', 12, TOKENS.secondary, false);
      drawToggleRow(api, fx + 14, fy + 78, fw - 28, '吸附边缘自动停靠', true);
      drawToggleRow(api, fx + 14, fy + 112, fw - 28, '保持面板置顶', true);
      api.text(fx + 14, fy + 154, '位置: X=' + fx + '  Y=' + fy, 11, TOKENS.muted, false);
    }

    const p = drawRightPanelShell(api, L, '工作区概览', 'home', isHighScale ? '高缩放' : (compact ? '紧凑' : '无选区'));
    if (isHighScale) {
      api.rect(p.x, p.y, p.w, 92, TOKENS.raised, 6, 1, 'EmptyHintHighScale');
      api.icon(p.x + 10, p.y + 12, 'info', 20, TOKENS.accent);
      api.text(p.x + 36, p.y + 12, '当前尚未建立三维选区', 14, TOKENS.primary, true);
      api.text(p.x + 12, p.y + 40, '左键设第一角点，右键设第二角点', 13, TOKENS.secondary, false);
      api.text(p.x + 12, p.y + 62, '支持负坐标输入与长标签完整显示', 13, TOKENS.secondary, false);

      api.text(p.x, p.y + 106, '当前参考坐标（支持负坐标）', 13, TOKENS.secondary, false);
      api.rect(p.x, p.y + 128, p.w, 34, TOKENS.input, 4, 1, 'Input_HighScaleCoord');
      api.line(p.x, p.y + 128, p.x + p.w, p.y + 128, TOKENS.border, 1);
      api.line(p.x, p.y + 162, p.x + p.w, p.y + 162, TOKENS.border, 1);
      api.text(p.x + 10, p.y + 137, '-42, 64, -18', 14, TOKENS.primary, false);

      drawButton(api, p.x, p.y + 176, p.w, 36, '开始长方体框选 (B)', 'accent', 'select');
      drawButton(api, p.x, p.y + 220, p.w, 36, '打开本地蓝图库 (L)', 'raised', 'library');
      drawButton(api, p.x, p.y + 264, p.w, 36, '材质替换（需先框选）', 'disabled', 'replace');
    } else {
      api.rect(p.x, p.y, p.w, 64, TOKENS.raised, 6, 1, 'EmptyHint');
      api.icon(p.x + 10, p.y + 12, 'info', 20, TOKENS.accent);
      api.text(p.x + 38, p.y + 12, '尚未建立选区', 13, TOKENS.primary, true);
      api.text(p.x + 38, p.y + 34, '左键设角点1，右键设角点2', 12, TOKENS.secondary, false);

      drawButton(api, p.x, p.y + 80, p.w, 32, '开始框选 (B)', 'accent', 'select');
      drawButton(api, p.x, p.y + 120, p.w, 32, '打开蓝图库 (L)', 'raised', 'library');
      drawButton(api, p.x, p.y + 160, p.w, 32, '材质替换（需先框选）', 'disabled', 'replace');
    }

    if (state.indexOf('禁用') !== -1) {
      api.rect(L.left.w + 8, L.top.h + 150, 232, 52, TOKENS.chrome, 6, 0.96, 'Tooltip');
      api.text(L.left.w + 18, L.top.h + 158, '材质替换 [R] · 已禁用', 12, TOKENS.warning, true);
      api.text(L.left.w + 18, L.top.h + 178, '原因：当前无有效选区', 12, TOKENS.secondary, false);
    }
    drawStatusBar(
      api, L,
      isOutside ? '鼠标: 视口外' : '坐标: -42, 64, -18',
      isDragging ? '布局: 浮动拖拽中' : (isHighScale ? '高缩放 125% · 选区: 无' : '选区: 无'),
      isHighScale ? 'B 框选 · L 图库 · Esc 退出' : 'B 框选  ·  L 蓝图库  ·  Esc 退出编辑'
    );

    // Dropdown overlay MUST be drawn last
    if (activeMenu) {
      drawMenuDropdownOverlay(api, L, activeMenu);
    }
    return;
  }

  if (id === 'P02') {
    const isFocused = state.indexOf('焦点') !== -1;
    const isP1 = state.indexOf('第一角点') !== -1;
    const isDraft = state.indexOf('草稿') !== -1;
    const isOutOfBounds = state.indexOf('越界') !== -1;
    if (isP1) {
      const cx = L.vp.x + Math.floor(L.vp.w * 0.42);
      const cy = L.vp.y + Math.floor(L.vp.h * 0.48);
      api.rect(cx - 6, cy - 6, 12, 12, TOKENS.selection, 3, 1, 'Corner1');
      api.rect(cx + 12, cy - 10, 166, 22, TOKENS.chrome, 4, 0.9, 'Corner1Tag');
      api.text(cx + 20, cy - 5, '角点1: -42, 64, -18', 12, TOKENS.selection, true);
    } else if (isDraft) {
      drawSelectionWireframe(api, L.vp, TOKENS.warning, '拖拽第二角点草稿 · 实时 19×14×15', true);
    } else if (isOutOfBounds) {
      drawSelectionWireframe(api, L.vp, TOKENS.danger, '坐标越界拦截 · 原有效负坐标已保留', true);
    } else {
      drawSelectionWireframe(api, L.vp, TOKENS.selection, '木屋选区 19×14×15 · 外边界含 +1', false);
    }
    const p = drawRightPanelShell(api, L, '长方体选区', 'select', isOutOfBounds ? '坐标越界' : (isP1 ? '仅角点1' : '19×14×15'));
    drawInputRow(api, p.x, p.y, p.w, '最小点', isOutOfBounds ? '-42, 420, -18' : '-42, 64, -18', isFocused);
    if (isOutOfBounds) {
      const inputX = p.x + Math.min(88, Math.floor(p.w * 0.36));
      const inputW = p.w - (inputX - p.x);
      api.line(inputX, p.y, inputX + inputW, p.y, TOKENS.danger, 2);
      api.line(inputX, p.y + 28, inputX + inputW, p.y + 28, TOKENS.danger, 2);
    }
    drawInputRow(api, p.x, p.y + 38, p.w, '最大点', isP1 ? '待设置' : '-24, 77, -4', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '尺寸', isP1 ? '1 × 1 × 1' : '19 × 14 × 15', false);
    drawInputRow(api, p.x, p.y + 114, p.w, '中心', isP1 ? '待设置' : '-33, 71, -11', false);
    if (isOutOfBounds) {
      api.rect(p.x, p.y + 154, p.w, 48, TOKENS.danger, 4, 0.18, 'BoundsError');
      api.text(p.x + 8, p.y + 161, 'Y=420 超出世界高度 (-64~319)', 12, TOKENS.danger, true);
      api.text(p.x + 8, p.y + 181, '已禁止提交 · Esc 恢复 -42, 64, -18', 11, TOKENS.primary, false);
    } else if (isFocused) {
      api.rect(p.x, p.y + 156, p.w, 40, TOKENS.accent, 4, 0.16, 'FocusNotice');
      api.text(p.x + 8, p.y + 168, '输入焦点生效：游戏移动键已屏蔽', 12, TOKENS.accent, true);
    }
    drawButton(api, p.x, p.y + 210, p.w, 32, '统计方块与状态', (isP1 || isOutOfBounds) ? 'disabled' : 'accent', 'stats');
    drawButton(api, p.x, p.y + 250, p.w, 32, '复制到剪贴板', (isP1 || isOutOfBounds) ? 'disabled' : 'raised', 'copy');
    drawStatusBar(
      api, L,
      isOutOfBounds ? '越界: Y=420 (原: -42, 64, -18)' : '角点1: -42, 64, -18',
      isOutOfBounds ? '校验失败 · 禁止误提交' : '选区: 19×14×15 (3,990 格)',
      isOutOfBounds ? 'Esc 恢复有效负坐标  ·  禁止提交' : (isFocused ? 'Enter 确认数值  ·  Esc 退出输入' : '拖动角点调整  ·  S 统计')
    );
    return;
  }

  if (id === 'P03a') {
    const axisLock = state.indexOf('轴锁定') !== -1;
    drawSelectionWireframe(api, L.vp, TOKENS.selection, axisLock ? 'X 轴锁定平移 · 整格吸附' : '仅移动选框 · 不修改世界方块', false);
    if (axisLock) {
      const midY = L.vp.y + Math.floor(L.vp.h * 0.47);
      api.line(L.vp.x + 40, midY, L.vp.x + L.vp.w - 40, midY, TOKENS.danger, 2);
      api.rect(L.vp.x + 48, midY - 24, 96, 20, TOKENS.chrome, 4, 0.9, 'AxisBadge');
      api.text(L.vp.x + 56, midY - 19, '锁定 X 轴', 11, TOKENS.danger, true);
    }
    const p = drawRightPanelShell(api, L, '移动选框', 'move_selection', '只读');
    api.rect(p.x, p.y, p.w, 36, TOKENS.raised, 4, 1, 'InfoStrip');
    api.text(p.x + 8, p.y + 10, '选框平移不写入世界，无需撤销', 12, TOKENS.selection, false);
    drawInputRow(api, p.x, p.y + 48, p.w, '偏移 X', '-4', state.indexOf('负坐标') !== -1);
    drawInputRow(api, p.x, p.y + 86, p.w, '偏移 Y', '0', false);
    drawInputRow(api, p.x, p.y + 124, p.w, '偏移 Z', axisLock ? '0' : '+2', false);
    drawToggleRow(api, p.x, p.y + 168, p.w, '轴锁定 (仅 X 轴)', axisLock);
    drawToggleRow(api, p.x, p.y + 202, p.w, '整格吸附', true);
    drawButton(api, p.x, p.y + 246, p.w, 32, '应用选框偏移', 'accent', 'confirm');
    drawStatusBar(api, L, '新最小点: -46, 64, -16', '范围: 19×14×15（仅选框）', 'X/Y/Z 轴锁定  ·  Esc 还原');
    return;
  }

  if (id === 'P03b') {
    const isLive = isLivePreviewState(state);
    const isCancelled = state === '取消后';
    const isDragging = state === '拖动中';
    const isReady = state === '预览就绪';
    const isBefore = state === '调整前';
    const isCopy = state.indexOf('副本') !== -1;
    const isCollision = state.indexOf('碰撞') !== -1;
    if (!isLive) {
      drawSelectionWireframe(api, L.vp, isCollision ? TOKENS.warning : TOKENS.diff, isCopy ? '创建副本预览 · 保留源区建筑' : (isCollision ? '枢轴碰撞提示：目标区含 38 个非空气方块' : '移动建筑预览 · 源区回填空气'), true);
    }
    const badge = isCancelled ? '已取消' : (isDragging ? '拖动中' : (isReady ? '待确认' : (isBefore ? '调整前' : (isCopy ? '副本' : '写世界'))));
    const p = drawRightPanelShell(api, L, '移动建筑', 'move_blocks', badge);
    const offsetVal = (isCancelled || isBefore) ? '0, 0, 0' : (isDragging ? '+4, 0, -2' : (isReady ? '+6, 0, -2' : '+4, 0, 0'));
    drawInputRow(api, p.x, p.y, p.w, '位移', offsetVal, false);
    drawInputRow(api, p.x, p.y + 38, p.w, '枢轴', isCollision ? '西南底角' : '选区中心', false);
    drawToggleRow(api, p.x, p.y + 80, p.w, '源区回填空气', !isCopy);
    drawToggleRow(api, p.x, p.y + 114, p.w, '保留源区（副本）', isCopy);
    drawToggleRow(api, p.x, p.y + 148, p.w, '包含实体与群系', true);
    const impactCol = isCancelled ? TOKENS.muted : (isCollision ? TOKENS.warning : TOKENS.diff);
    api.rect(p.x, p.y + 190, p.w, 48, impactCol, 4, 0.16, 'ImpactBox');
    api.text(
      p.x + 8, p.y + 198,
      isCancelled ? '草稿已取消 · 未写入世界' : (isBefore ? '初始基线：尚未产生位移' : (isCollision ? '碰撞警告：将覆盖 38 格已有建筑' : '预计修改：目标 1,284 格')),
      12, TOKENS.primary, true
    );
    api.text(
      p.x + 8, p.y + 216,
      isCancelled ? '源区保持原样（无撤销记录）' : (isBefore ? '拖动锚点手柄开始实时预览' : (isCopy ? '源区保持不变（可一步撤销）' : '源区清空：1,284 格（可一步撤销）')),
      12, TOKENS.secondary, false
    );
    if (isCancelled) {
      drawButton(api, p.x, p.y + 252, p.w, 32, '已取消（未写入）', 'disabled', 'cancel');
    } else {
      drawButton(api, p.x, p.y + 252, p.w, 32, isCopy ? '确认生成副本' : '确认移动建筑', 'accent', 'confirm');
    }
    const statusLeft = isCancelled ? '源区: -42, 64, -18（已还原）' : (isBefore ? '源区: -42, 64, -18' : (isDragging ? '目标: -38, 64, -20' : (isReady ? '目标: -36, 64, -20' : '目标最小点: -38, 64, -18')));
    const statusMid = isCancelled ? '已取消 · 未写入世界' : (isBefore ? '位移: 0, 0, 0（未写入）' : (isDragging ? '拖动实时预览 · 未写入' : '预计变更: 2,568 格'));
    const statusHint = isCancelled ? '重新拖动开启新草稿  ·  Esc 退出' : 'Enter 确认写入  ·  Esc 取消草稿';
    drawStatusBar(api, L, statusLeft, statusMid, statusHint);
    return;
  }

  if (id === 'P04') {
    const isSummary = state.indexOf('汇总') !== -1;
    const isEmpty = state.indexOf('零结果') !== -1;
    drawSelectionWireframe(api, L.vp, TOKENS.selection, isSummary ? '选区统计：共 18 类方块' : '已高亮：4 个东向橡木楼梯', false);
    const p = drawRightPanelShell(api, L, '统计与筛选', 'stats', '3,990 格');
    drawInputRow(api, p.x, p.y, p.w, '筛选', isEmpty ? '深板岩砖' : (isSummary ? '全部类型' : '橡木楼梯'), false);
    drawButton(api, p.x, p.y + 42, p.w, 32, '按选中状态替换材质', isEmpty ? 'disabled' : 'accent', 'replace');
    drawButton(api, p.x, p.y + 82, p.w, 32, '重新统计当前选区', 'raised', 'refresh');

    if (showDock) {
      const d = drawBottomDock(api, L, 'stats');
      if (isEmpty) {
        api.text(d.x + 12, d.y + 36, '未找到匹配方块，请修改筛选词或重新统计。', 13, TOKENS.warning, true);
      } else {
        const rows = isSummary ? [
          ['oak_stairs (全部朝向汇总)', '10 格', '点击展开状态', true],
          ['spruce_planks', '412 格', '10.3%', false],
          ['cobblestone', '268 格', '6.7%', false],
          ['air (空气)', '2,706 格', '67.8%', false]
        ] : [
          ['oak_stairs [facing=east, half=bottom]', '4 格', '已选中 · 高亮', true],
          ['oak_stairs [facing=west, half=bottom]', '6 格', '未选中', false],
          ['spruce_planks', '412 格', '未选中', false],
          ['cobblestone', '268 格', '未选中', false]
        ];
        let ry = d.y + 4;
        for (let i = 0; i < rows.length; i++) {
          const r = rows[i];
          api.rect(d.x, ry, d.w, 28, r[3] ? TOKENS.accent : TOKENS.raised, 4, r[3] ? 0.24 : 0.7, 'StatRow');
          api.text(d.x + 12, ry + 7, r[0], 12, TOKENS.primary, r[3]);
          api.text(d.x + d.w - 190, ry + 7, r[1], 12, TOKENS.primary, true);
          api.text(d.x + d.w - 110, ry + 7, r[2], 12, r[3] ? TOKENS.selection : TOKENS.secondary, false);
          ry += 32;
        }
      }
    } else {
      api.rect(p.x, p.y + 128, p.w, 32, TOKENS.accent, 4, 0.24, 'CompactRow1');
      api.text(p.x + 8, p.y + 137, '东向橡木楼梯 · 4 格', 12, TOKENS.primary, true);
      api.rect(p.x, p.y + 166, p.w, 32, TOKENS.raised, 4, 1, 'CompactRow2');
      api.text(p.x + 8, p.y + 175, '西向橡木楼梯 · 6 格', 12, TOKENS.secondary, false);
    }
    drawStatusBar(api, L, '坐标: -42, 64, -18', '匹配: 4 / 10 橡木楼梯', '点击状态行高亮  ·  R 替换选中项');
    return;
  }

  if (id === 'P05') {
    const isLive = isLivePreviewState(state);
    const isCancelled = state === '取消后';
    const isDragging = state === '拖动中';
    const isReady = state === '预览就绪';
    const isBefore = state === '调整前';
    const maskOn = state.indexOf('遮罩') !== -1;
    if (!isLive) {
      drawSelectionWireframe(api, L.vp, TOKENS.diff, maskOn ? '遮罩过滤后：仅 3 个露天东向楼梯' : '差异预览：4 个东向楼梯 → 云杉木楼梯', true);
    }
    const badge = isCancelled ? '已取消' : (isDragging ? '预览中' : (isReady ? '待确认' : (maskOn ? '3 格匹配' : '4 格匹配')));
    const p = drawRightPanelShell(api, L, '材质替换', 'replace', badge);
    drawInputRow(api, p.x, p.y, p.w, '来源条件', 'oak_stairs[east]', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '目标材质', 'spruce_stairs', false);
    drawToggleRow(api, p.x, p.y + 80, p.w, '保留兼容方块属性', true);
    drawToggleRow(api, p.x, p.y + 114, p.w, '启用限制遮罩', maskOn);
    api.rect(p.x, p.y + 156, p.w, 64, isCancelled ? TOKENS.muted : TOKENS.diff, 4, 0.16, 'DiffSummary');
    api.text(
      p.x + 8, p.y + 164,
      isCancelled ? '替换草稿已取消 · 未写入' : (maskOn ? '预计匹配：3 格（上方为空气）' : '预计匹配：4 格（东向楼梯）'),
      12, TOKENS.primary, true
    );
    api.text(
      p.x + 8, p.y + 184,
      isCancelled ? '4 个东向楼梯保持原橡木材质' : '其余 6 个西向楼梯保持不变',
      12, TOKENS.secondary, false
    );
    api.text(
      p.x + 8, p.y + 202,
      isCancelled ? '不产生 Ctrl+Z 历史记录' : '几何体积：3,990 格',
      12, TOKENS.secondary, false
    );
    if (isCancelled) {
      drawButton(api, p.x, p.y + 234, p.w, 32, '已取消（未写入）', 'disabled', 'cancel');
    } else {
      drawButton(api, p.x, p.y + 234, p.w, 32, '预览并确认替换', 'accent', 'confirm');
    }
    const statusMid = isCancelled ? '已取消 · 未写入世界' : (isBefore ? '命中 4 格东向楼梯 · 未写入' : (isDragging ? '实时预览: 4 格待替换' : (maskOn ? '预计修改: 3 格（遮罩生效）' : '预计修改: 4 格')));
    const statusHint = isCancelled ? '修改目标材质可重新预览  ·  Esc 退出' : 'Enter 确认  ·  Esc 取消草稿';
    drawStatusBar(api, L, '坐标: -42, 64, -18', statusMid, statusHint);
    return;
  }

  if (id === 'P06a') {
    const submitting = state.indexOf('提交中') !== -1;
    const doneOk = state === '写入完成';
    const partialWarn = state === '部分写入警告';
    const bpPending = state === '蓝图放置待确认';
    const bpDone = state === '蓝图放置完成';

    if (bpPending || bpDone) {
      if (bpPending) {
        drawGroundGhost(api, L.vp, 0.80);
      }
      const wireCol = bpDone ? TOKENS.success : TOKENS.selection;
      const wireLabel = bpDone
        ? '蓝图放置完成 · 1,284/1,284 格已写入 (-34, 64, -20)'
        : '蓝图放置预览 · timber_house_v3.schem (-34, 64, -20)';
      drawSelectionWireframe(api, L.vp, wireCol, wireLabel, !bpDone);

      const p = drawRightPanelShell(api, L, '操作确认', 'confirm', bpDone ? '已完成' : '待确认');
      const cardCol = bpDone ? TOKENS.success : TOKENS.raised;
      api.rect(p.x, p.y, p.w, 102, cardCol, 6, bpDone ? 0.16 : 1, 'CommitCard');
      api.text(p.x + 10, p.y + 10, '蓝图：timber_house_v3.schem', 13, TOKENS.primary, true);
      api.text(p.x + 10, p.y + 32, '落点：-34, 64, -20  ·  忽略空气', 12, TOKENS.secondary, false);
      api.text(
        p.x + 10, p.y + 54,
        bpDone ? '实际写入：1,284 / 1,284 格' : '预计写入：1,284 格  ·  实际：待执行',
        12, bpDone ? TOKENS.success : TOKENS.selection, bpDone
      );
      api.text(
        p.x + 10, p.y + 76,
        bpDone ? '已写入世界，不可 Esc 取消（可 Ctrl+Z 撤销）' : '提交后可一步撤销 · Esc 取消草稿',
        11, TOKENS.secondary, false
      );

      drawButton(
        api, p.x, p.y + 118, p.w, 32,
        bpDone ? '返回编辑工具' : '确认放置到世界',
        'accent',
        bpDone ? 'select' : 'confirm'
      );
      drawButton(
        api, p.x, p.y + 158, p.w, 32,
        bpDone ? '一步撤销本次放置 (Ctrl+Z)' : '取消草稿 (Esc)',
        'raised',
        bpDone ? 'undo' : 'cancel'
      );
      drawStatusBar(
        api, L, '落点: -34, 64, -20',
        bpDone ? '蓝图放置完成: 1,284/1,284 格' : '蓝图待确认: 1,284 格 (忽略空气)',
        bpDone ? '不可 Esc 取消  ·  Ctrl+Z 撤销本次放置' : 'Enter 确认放置  ·  Esc 取消草稿'
      );
      return;
    }

    const wireCol = doneOk ? TOKENS.success : (partialWarn ? TOKENS.warning : TOKENS.diff);
    const wireLabel = doneOk
      ? '写入完成 · 4/4 格已更新'
      : (partialWarn ? '部分写入 · 3/4 格成功，1 格跳过' : (submitting ? '提交中 · 材质替换 (4 格)' : '提交确认 · 材质替换 (4 格)'));
    drawSelectionWireframe(api, L.vp, wireCol, wireLabel, !doneOk);

    const badge = submitting ? '执行中' : (doneOk ? '已完成' : (partialWarn ? '部分写入' : '草稿'));
    const p = drawRightPanelShell(api, L, '操作确认', 'confirm', badge);

    const cardCol = doneOk ? TOKENS.success : (partialWarn ? TOKENS.warning : TOKENS.raised);
    api.rect(p.x, p.y, p.w, 84, cardCol, 6, (doneOk || partialWarn) ? 0.16 : 1, 'CommitCard');
    api.text(p.x + 10, p.y + 10, '操作：材质替换（保留朝向）', 13, TOKENS.primary, true);
    api.text(
      p.x + 10, p.y + 32,
      doneOk ? '结果：4 / 4 格全部写入成功' : (partialWarn ? '结果：3 / 4 格写入，1 格被跳过' : (submitting ? '预计：4 格  ·  状态：正在写入' : '预计：4 格  ·  实际：待执行')),
      12, doneOk ? TOKENS.success : (partialWarn ? TOKENS.warning : TOKENS.secondary), doneOk || partialWarn
    );
    api.text(
      p.x + 10, p.y + 54,
      submitting
        ? '正在写入世界，确认与取消已锁定'
        : (doneOk ? '实际修改不可 Esc 取消（可 Ctrl+Z 撤销）' : (partialWarn ? '1 格受保护跳过；已写修改不可 Esc 取消' : '取消草稿不产生历史记录')),
      12, submitting ? TOKENS.warning : TOKENS.secondary, false
    );

    drawButton(
      api, p.x, p.y + 100, p.w, 32,
      submitting ? '写入中（防重复）...' : (doneOk ? '返回编辑工具' : (partialWarn ? '查看跳过坐标' : '确认写入世界')),
      submitting ? 'disabled' : 'accent',
      doneOk ? 'select' : 'confirm'
    );
    drawButton(
      api, p.x, p.y + 140, p.w, 32,
      submitting ? '取消已禁用（写入中）' : ((doneOk || partialWarn) ? '一步撤销本次写入 (Ctrl+Z)' : '取消草稿 (Esc)'),
      submitting ? 'disabled' : 'raised',
      (doneOk || partialWarn) ? 'undo' : 'cancel'
    );
    drawStatusBar(
      api, L, '坐标: -42, 64, -18',
      submitting ? '正在写入世界: 4 格' : (doneOk ? '写入完成: 4/4 格' : (partialWarn ? '部分写入: 3/4 格 (1 跳过)' : '待确认草稿')),
      submitting ? '写入进行中 · 不可 Esc 取消或撤销' : ((doneOk || partialWarn) ? '不可 Esc 取消  ·  Ctrl+Z 撤销本次写入' : 'Enter 确认写入  ·  Esc 取消草稿')
    );
    return;
  }

  if (id === 'P06b') {
    const undone = state.indexOf('撤销') !== -1;
    const mixed = state.indexOf('混合') !== -1;
    const p = drawRightPanelShell(api, L, '历史详情', 'history', '共享会话');
    api.text(p.x, p.y, '与 WorldEdit 命令共享撤销栈', 12, TOKENS.secondary, false);
    drawButton(api, p.x, p.y + 28, p.w, 32, '撤销上一步 (Ctrl+Z)', 'accent', 'undo');
    drawButton(api, p.x, p.y + 68, p.w, 32, '重做 (Ctrl+Y)', (undone || mixed) ? 'raised' : 'disabled', 'redo');

    const d = drawBottomDock(api, L, 'history');
    const items = [
      ['#12 材质替换 · 4 格东向楼梯 → 云杉木楼梯', undone ? '已撤销（可重做）' : '当前位置', !undone],
      ['#11 蓝图预放置 · timber_house_v3.schem (1,284 格)', undone ? '当前位置' : '已执行', undone],
      ['#10 //set cobblestone (WorldEdit 命令)', mixed ? '外部命令 · 已混合' : '已执行', false]
    ];
    let ry = d.y + 4;
    for (let i = 0; i < items.length; i++) {
      const it = items[i];
      api.rect(d.x, ry, d.w, 30, it[2] ? TOKENS.accent : TOKENS.raised, 4, it[2] ? 0.22 : 0.8, 'HistRow');
      api.text(d.x + 12, ry + 8, it[0], 12, TOKENS.primary, it[2]);
      api.text(d.x + d.w - 116, ry + 8, it[1], 12, it[2] ? TOKENS.accent : TOKENS.secondary, false);
      ry += 34;
    }
    drawStatusBar(api, L, '坐标: -42, 64, -18', '历史深度: 12 步', 'Ctrl+Z 撤销  ·  Ctrl+Y 重做');
    return;
  }

  if (id === 'P07') {
    const isCut = state.indexOf('剪切') !== -1;
    const isTransform = state.indexOf('旋转') !== -1;
    drawSelectionWireframe(
      api, L.vp,
      isCut ? TOKENS.warning : TOKENS.selection,
      isCut ? '剪切：源区将清空为空气' : (isTransform ? '剪贴板变换：顺时针 90° · X 轴镜像' : '剪贴板原点: -33, 64, -11'),
      isCut
    );
    const p = drawRightPanelShell(api, L, '剪贴板', 'copy', isCut ? '剪切' : (isTransform ? '已变换' : '复制'));
    drawButton(api, p.x, p.y, Math.floor((p.w - 8) / 2), 32, '复制', isCut ? 'raised' : 'accent', 'copy');
    drawButton(api, p.x + Math.floor((p.w + 8) / 2), p.y, Math.floor((p.w - 8) / 2), 32, '剪切', isCut ? 'danger' : 'raised', 'cut');
    drawInputRow(api, p.x, p.y + 46, p.w, '原点模式', '底面中心', false);
    drawInputRow(api, p.x, p.y + 84, p.w, '旋转步进', isTransform ? '90° (已应用)' : '0°', false);
    drawToggleRow(api, p.x, p.y + 126, p.w, 'X 轴镜像翻转', isTransform);
    drawToggleRow(api, p.x, p.y + 160, p.w, '忽略空气方块', true);
    drawToggleRow(api, p.x, p.y + 194, p.w, '复制实体', true);
    drawToggleRow(api, p.x, p.y + 228, p.w, '复制生物群系', true);
    drawButton(api, p.x, p.y + 272, p.w, 32, '进入世界预放置', 'accent', 'paste');
    drawButton(api, p.x, p.y + 312, p.w, 32, '保存为蓝图文件', 'raised', 'save');
    drawStatusBar(api, L, '原点: -33, 64, -11', '剪贴板: 19×14×15', 'R 旋转 90°  ·  M 镜像  ·  V 预放置');
    return;
  }

  if (id === 'P08') {
    const isSearch = state.indexOf('搜索') !== -1;
    const isBroken = state.indexOf('损坏') !== -1;
    const badgeText = isSearch ? '1 项匹配' : (isBroken ? '1 项可用' : '3 项可用');
    const p = drawRightPanelShell(api, L, '蓝图摘要', 'library', badgeText);
    api.image(p.x, p.y, p.w, 120, 'house');
    api.text(p.x, p.y + 130, 'timber_house_v3.schem', 13, TOKENS.primary, true);
    api.text(p.x, p.y + 150, 'Sponge v3 · 19×14×15 · 1,284 格', 12, TOKENS.secondary, false);
    drawButton(api, p.x, p.y + 180, p.w, 32, '查看详情与3D取景', 'accent', 'eye');
    drawButton(api, p.x, p.y + 220, p.w, 32, '直接世界预放置', 'raised', 'move_anchor');

    const d = drawBottomDock(api, L, 'library');
    api.rect(d.x, d.y, 200, 26, TOKENS.input, 4, 1, 'SearchBox');
    api.icon(d.x + 6, d.y + 4, 'search', 18, TOKENS.secondary);
    api.text(d.x + 28, d.y + 6, isSearch ? 'timber' : '搜索蓝图 / 目录...', 12, isSearch ? TOKENS.primary : TOKENS.secondary, false);
    if (isSearch) {
      api.text(d.x + 212, d.y + 6, '匹配 1 项（已隐藏 3 项不匹配）', 11, TOKENS.secondary, false);
    }

    const cards = isSearch ? [
      { key: 'house', title: 'timber_house_v3', meta: '.schem · 19×14×15', status: 'selected' }
    ] : (isBroken ? [
      { key: null, title: 'generating_keep', meta: '缩略图生成中...', status: 'loading' },
      { key: null, title: 'empty_draft', meta: '空蓝图 (0 格)', status: 'warn' },
      { key: null, title: 'broken_legacy', meta: '损坏文件 · 解析失败', status: 'error' },
      { key: 'house', title: 'timber_house_v3', meta: '.schem · 19×14×15', status: 'selected' }
    ] : [
      { key: 'house', title: 'timber_house_v3', meta: '.schem · 19×14×15', status: 'selected' },
      { key: 'tower', title: 'watch_tower', meta: '.schem v2 · 11×24×11', status: 'ok' },
      { key: 'bridge', title: 'stone_bridge', meta: '.schematic · 23×9×9', status: 'warn' },
      { key: null, title: 'broken_legacy', meta: '损坏文件 · 解析失败', status: 'error' }
    ]);
    const cardW = Math.floor((d.w - 36) / 4);
    let cx = d.x;
    for (let i = 0; i < cards.length; i++) {
      const c = cards[i];
      const cy = d.y + 34;
      const ch = d.h - 38;
      api.rect(cx, cy, cardW, ch, TOKENS.raised, 6, 1, 'BlueprintCard');
      if (c.status === 'selected') {
        api.line(cx, cy, cx + cardW, cy, TOKENS.accent, 2);
      }
      const thumbW = cardW - 8;
      const thumbH = Math.min(ch - 46, Math.round(thumbW * 9 / 16));
      if (c.key) {
        api.image(cx + 4, cy + 4, thumbW, thumbH, c.key);
      } else {
        api.rect(cx + 4, cy + 4, thumbW, thumbH, TOKENS.input, 4, 1, 'PlaceholderThumb');
        const iconName = c.status === 'loading' ? 'refresh' : 'warning';
        const iconCol = c.status === 'error' ? TOKENS.danger : (c.status === 'loading' ? TOKENS.accent : TOKENS.warning);
        const phLabel = c.status === 'loading' ? '缩略图生成中' : (c.status === 'error' ? '无法解析预览' : '空蓝图 · 无图像');
        const midY = cy + 4 + Math.floor(thumbH / 2);
        api.icon(cx + Math.floor(cardW / 2) - 12, midY - 18, iconName, 24, iconCol);
        api.text(cx + Math.max(12, Math.floor(cardW / 2) - 36), midY + 12, phLabel, 11, iconCol, false);
      }
      api.text(cx + 8, cy + ch - 36, c.title, 12, TOKENS.primary, c.status === 'selected');
      api.text(cx + 8, cy + ch - 18, c.meta, 11, c.status === 'error' ? TOKENS.danger : TOKENS.secondary, false);
      cx += cardW + 12;
    }
    drawStatusBar(api, L, '目录: schematics/town', '浏览不覆盖当前剪贴板', '双击进入详情  ·  Enter 预放置');
    return;
  }

  if (id === 'P09') {
    const vp = L.vp;
    const halfW = Math.floor((vp.w - 16) / 2);
    const slotW = halfW - 4;
    const slotH = vp.h - 80;
    const slotY = vp.y + 40;
    const leftSlotX = vp.x + 8;
    const rightSlotX = vp.x + 12 + halfW;
    const imgW = Math.min(slotW, Math.round(slotH * 16 / 9));
    const imgH = Math.round(imgW * 9 / 16);
    const imgY = slotY + Math.floor((slotH - imgH) / 2);
    const leftImgX = leftSlotX + Math.floor((slotW - imgW) / 2);
    const rightImgX = rightSlotX + Math.floor((slotW - imgW) / 2);

    api.rect(vp.x, vp.y, vp.w, vp.h, TOKENS.chrome, 0, 1, 'DetailCanvas');
    api.rect(leftSlotX, slotY, slotW, slotH, TOKENS.input, 6, 1, 'IsoMatte');
    api.rect(rightSlotX, slotY, slotW, slotH, TOKENS.input, 6, 1, 'FrontMatte');
    api.image(leftImgX, imgY, imgW, imgH, 'house');
    api.image(rightImgX, imgY, imgW, imgH, 'front');
    api.text(vp.x + 16, vp.y + 14, '斜俯视（左键旋转 · 滚轮缩放）', 13, TOKENS.primary, true);
    api.text(vp.x + 20 + halfW, vp.y + 14, '正面视图 · 锚点标识：底面路沿中心', 13, TOKENS.selection, true);

    if (state.indexOf('锚点') !== -1) {
      const ax = rightImgX + Math.floor(imgW / 2);
      const ay = imgY + imgH - 24;
      api.line(ax - 18, ay, ax + 18, ay, TOKENS.selection, 2);
      api.line(ax, ay - 18, ax, ay + 18, TOKENS.selection, 2);
      api.rect(ax - 4, ay - 4, 8, 8, TOKENS.accent, 4, 1, 'AnchorDot');
    }

    const p = drawRightPanelShell(api, L, '蓝图详情', 'library', 'Sponge v3');
    drawInputRow(api, p.x, p.y, p.w, '文件名', 'timber_house_v3', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '尺寸', '19 × 14 × 15', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '文件原点', '-9, 0, -7', false);
    if (state.indexOf('警告') !== -1) {
      api.rect(p.x, p.y + 118, p.w, 52, TOKENS.warning, 4, 0.16, 'LegacyWarn');
      api.text(p.x + 8, p.y + 126, '旧格式提示：含 2 个未绘制实体', 12, TOKENS.warning, true);
      api.text(p.x + 8, p.y + 146, '旋转与查看不覆盖现有剪贴板', 12, TOKENS.secondary, false);
    }
    drawButton(api, p.x, p.y + 184, p.w, 32, '重置取景视角', 'raised', 'frame');
    drawButton(api, p.x, p.y + 224, p.w, 32, '进入世界预放置', 'accent', 'move_anchor');
    drawStatusBar(api, L, '锚点: 路沿底面中心', '1,284 非空气方块', '左键拖动旋转  ·  F 重置取景  ·  Esc 返回图库');
    return;
  }

  if (id === 'P10') {
    const isLive = isLivePreviewState(state);
    const isCancelled = state === '取消后';
    const isDragging = state === '拖动中';
    const isReady = state === '预览就绪';
    const isBefore = state === '调整前';
    const includeAir = !isLive && state.indexOf('空气') !== -1;
    const isRot90 = !isLive && state.indexOf('90') !== -1;
    if (!isLive) {
      drawGroundGhost(api, L.vp, 0.76, state === '旋转90度与镜像' ? 'turned' : 'ghost');
      drawSelectionWireframe(
        api, L.vp,
        includeAir ? TOKENS.warning : TOKENS.selection,
        includeAir ? '警告：包含空气将覆盖已有道路方块' : (isRot90 ? '预放置锚点对齐路沿 · 旋转 90°' : '预放置锚点对齐路沿 · 旋转 0°'),
        true
      );
    }
    const badge = isCancelled ? '已取消' : (isDragging ? '拖动中' : (isReady ? '已吸附' : '候选中'));
    const p = drawRightPanelShell(api, L, '世界预放置', 'move_anchor', badge);
    const dropCoord = isCancelled ? '已取消（无落点）' : (isDragging ? '-36, 64, -20' : (isReady ? '-34, 64, -20' : '-42, 64, -18'));
    drawInputRow(api, p.x, p.y, p.w, '落点', dropCoord, false);
    drawInputRow(api, p.x, p.y + 38, p.w, '旋转', isRot90 ? '90°' : '0°', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '镜像', (!isLive && state.indexOf('镜像') !== -1) ? 'X 轴镜像' : '无', false);
    drawToggleRow(api, p.x, p.y + 118, p.w, '包含空气（覆盖原方块）', includeAir);
    drawToggleRow(api, p.x, p.y + 152, p.w, '吸附道路边缘', !isCancelled);
    if (isCancelled) {
      drawButton(api, p.x, p.y + 196, p.w, 32, '已取消（未写入）', 'disabled', 'cancel');
      drawButton(api, p.x, p.y + 236, p.w, 32, '重新进入预放置', 'raised', 'move_anchor');
    } else {
      drawButton(api, p.x, p.y + 196, p.w, 32, '确认放置到世界', 'accent', 'confirm');
      drawButton(api, p.x, p.y + 236, p.w, 32, '取消（保留原剪贴板）', 'raised', 'cancel');
    }
    const statusLeft = isCancelled ? '已取消落点 · 保留原剪贴板' : (isDragging ? '落点: -36, 64, -20' : (isReady ? '落点: -34, 64, -20' : (isBefore ? '锚点: -42, 64, -18' : '落点: -42, 64, -18')));
    const statusMid = isCancelled ? '未写入世界 · 无撤销记录' : (isDragging ? '拖动实时预览 · 整格吸附' : (isReady ? '1,284 非空气格 · 待确认' : 'timber_house_v3 · 19×14×15'));
    const statusHint = isCancelled ? 'V 重新预放置  ·  Esc 退出' : 'R 旋转90°  ·  Enter 确认放置  ·  Esc 取消';
    drawStatusBar(api, L, statusLeft, statusMid, statusHint);
    return;
  }

  if (id === 'P11a' || id === 'P11b') {
    const isLegacy = state.indexOf('旧格式') !== -1;
    const isFail = state.indexOf('失败') !== -1;
    const p = drawRightPanelShell(api, L, '保存蓝图', 'save', '.schem v3');
    drawInputRow(api, p.x, p.y, p.w, '来源', '当前选区 (19×14×15)', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '名称', 'timber_house_v3', true);
    drawInputRow(api, p.x, p.y + 76, p.w, '目录', 'schematics/town/', false);
    drawInputRow(api, p.x, p.y + 114, p.w, '格式', 'Sponge .schem v3', false);
    if (isFail) {
      api.rect(p.x, p.y + 156, p.w, 44, TOKENS.danger, 4, 0.18, 'SaveErr');
      api.text(p.x + 8, p.y + 170, '保存失败：目标目录无写入权限', 12, TOKENS.danger, true);
    } else if (isLegacy) {
      api.rect(p.x, p.y + 156, p.w, 44, TOKENS.warning, 4, 0.16, 'LegacyHint');
      api.text(p.x + 8, p.y + 170, '旧 .schematic 将另存为 .schem v3', 12, TOKENS.warning, true);
    }
    drawButton(api, p.x, p.y + 214, p.w, 32, '保存蓝图', 'accent', 'save');
    drawStatusBar(api, L, '目标: timber_house_v3.schem', '现代格式默认保留完整状态', 'Enter 保存  ·  Esc 取消');

    if (id === 'P11b') {
      const confirming = state.indexOf('确认中') !== -1;
      drawModalDialog(
        api, w, h,
        '同名蓝图已存在',
        'warning',
        [
          '目录 schematics/town/ 中已存在 timber_house_v3.schem。',
          '覆盖将替换磁盘文件；另存副本将保留原有旧文件。',
          confirming ? '正在写入磁盘文件，请勿关闭编辑器...' : '当前世界与玩家剪贴板不受影响。'
        ],
        confirming ? '正在覆盖...' : '覆盖保存',
        '另存为副本',
        confirming
      );
    }
    return;
  }

  if (id === 'P12a') {
    const isExt = state.indexOf('蓝图') !== -1;
    drawStatusBar(api, L, '坐标: -42, 64, -18', '校验拦截 · 未写入世界', 'Esc 关闭弹窗并保留当前草稿');
    drawModalDialog(
      api, w, h,
      isExt ? '蓝图文件已被外部修改' : '选区已过期，需要重新预览',
      'warning',
      [
        isExt ? '检测到磁盘上的 timber_house_v3.schem 已更新。' : '提交前检测到目标区域方块发生变化。',
        '已阻止本次写入，世界未被修改。',
        '点击下方按钮重新计算预览，原参数草稿已保留。'
      ],
      isExt ? '重载蓝图' : '重新预览',
      '返回工具'
    );
    return;
  }

  if (id === 'P12b') {
    const isPerm = state.indexOf('权限') !== -1;
    const isModel = state.indexOf('模型过大') !== -1;
    drawStatusBar(api, L, '坐标: -42, 64, -18', '安全限制 · 未写入世界', '调整条件后可重试');
    if (isPerm) {
      drawModalDialog(
        api, w, h,
        '权限不足，操作已拦截',
        'danger',
        [
          '当前账号缺少 worldedit.region.replace 写入权限。',
          '目标区域位于服务器受保护领地内，未修改任何方块。',
          '请联系管理员授权，或切换至有权限的建造区域。'
        ],
        '查看权限说明',
        '关闭'
      );
    } else if (isModel) {
      drawModalDialog(
        api, w, h,
        '模型过大，超出3D预览渲染预算',
        'warning',
        [
          '当前蓝图包含 482,000 个非空气方块，超出预览上限 150,000 格。',
          '已自动切换为包围盒轮廓预览，避免客户端卡顿。',
          '您仍可查看尺寸信息，或使用分块模式进行放置。'
        ],
        '仅包围盒预览',
        '返回图库'
      );
    } else {
      drawModalDialog(
        api, w, h,
        '单次修改超出安全上限',
        'danger',
        [
          '当前操作预计影响 128,400 格，超过会话上限 50,000 格。',
          '本次请求已被拒绝，未向世界写入任何方块。',
          '建议分批框选或调整会话上限后再提交。'
        ],
        '调整选区',
        '关闭'
      );
    }
    return;
  }

  // P14a - P18d Specialized overlays & inspectors
  const vp = L.vp;
  const cx = vp.x + Math.floor(vp.w * 0.5);
  const cy = vp.y + Math.floor(vp.h * 0.5);

  if (id === 'P14a') {
    const isCombine = state.indexOf('加减交') !== -1;
    // Connected stepped cluster highlight
    const rects = [
      [cx - 110, cy - 60, 76, 54],
      [cx - 34, cy - 84, 88, 78],
      [cx + 54, cy - 42, 64, 66],
      [cx - 64, cy - 6, 118, 56]
    ];
    for (let i = 0; i < rects.length; i++) {
      const r = rects[i];
      api.rect(r[0], r[1], r[2], r[3], isCombine ? TOKENS.diff : TOKENS.selection, 3, 0.2, 'MagicCluster');
      api.line(r[0], r[1], r[0] + r[2], r[1], isCombine ? TOKENS.diff : TOKENS.selection, 2);
    }
    api.rect(cx - 5, cy - 5, 10, 10, TOKENS.warning, 5, 1, 'MagicSeed');
    api.rect(cx + 12, cy - 12, 164, 22, TOKENS.chrome, 4, 0.92, 'MagicTag');
    api.text(cx + 20, cy - 7, isCombine ? '加选模式 · 含空气对比' : '魔棒命中：318 格连通石头', 11, TOKENS.selection, true);

    const p = drawRightPanelShell(api, L, '魔棒选区', 'magic', 'F7 扩展');
    drawInputRow(api, p.x, p.y, p.w, '布尔模式', isCombine ? '加选 (+)' : '替换', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '间隔容差', '1 格 · 相邻', false);
    drawToggleRow(api, p.x, p.y + 80, p.w, isCombine ? '允许选中空气 · 已选空气' : '允许选中空气 · 未选中', isCombine);
    drawToggleRow(api, p.x, p.y + 114, p.w, '匹配方块状态', true);
    drawButton(api, p.x, p.y + 158, p.w, 32, '确认魔棒选区', 'accent', 'confirm');
    drawStatusBar(api, L, '种子点: -34, 66, -12', '魔棒命中: 318 格', 'Shift 加选  ·  Alt 减选  ·  Esc 取消');
    return;
  }

  if (id === 'P14b') {
    const isDepth = state.indexOf('深度') !== -1;
    // Actual freeform lasso polygon silhouette
    const pts = [
      [cx - 140, cy - 40],
      [cx - 85, cy - 105],
      [cx + 15, cy - 115],
      [cx + 115, cy - 70],
      [cx + 135, cy + 25],
      [cx + 55, cy + 95],
      [cx - 65, cy + 85],
      [cx - 135, cy + 30]
    ];
    for (let i = 0; i < pts.length; i++) {
      const a = pts[i];
      const b = pts[(i + 1) % pts.length];
      api.line(a[0], a[1], b[0], b[1], TOKENS.selection, 2);
      api.rect(a[0] - 3, a[1] - 3, 6, 6, TOKENS.primary, 3, 1, 'LassoNode');
      if (isDepth) {
        api.line(a[0], a[1], a[0] + 24, a[1] - 18, TOKENS.accent, 1);
      }
    }
    api.rect(cx - 88, cy - 142, 220, 22, TOKENS.chrome, 4, 0.92, 'LassoTag');
    api.text(cx - 80, cy - 137, isDepth ? '套索深度投影: 16 格 · 命中 642 格' : '套索自由勾勒 · 8 个轮廓节点', 11, TOKENS.selection, true);

    const p = drawRightPanelShell(api, L, '套索选区', 'lasso', 'F7 扩展');
    drawInputRow(api, p.x, p.y, p.w, '勾勒模式', '自由闭合', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '视线深度', isDepth ? '4 ~ 20 格' : '自动命中', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '命中方块', '642 格', false);
    drawToggleRow(api, p.x, p.y + 118, p.w, '忽略空气穿透', true);
    drawButton(api, p.x, p.y + 162, p.w, 32, '生成套索选区', 'accent', 'confirm');
    drawStatusBar(api, L, '节点数: 8', '套索命中: 642 格', '闭合轮廓自动投影  ·  Esc 清除');
    return;
  }

  if (id === 'P14c') {
    const isAdj = state.indexOf('邻接') !== -1;
    drawSelectionWireframe(api, vp, TOKENS.diff, isAdj ? '遮罩命中高亮：上方邻接空气 (42 格)' : '遮罩条件预览：oak_stairs[facing=east]', true);
    const p = drawRightPanelShell(api, L, '遮罩编辑器', 'mask', 'F7 扩展');
    drawInputRow(api, p.x, p.y, p.w, '方块类型', 'oak_stairs', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '状态条件', 'facing=east', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '邻接规则', isAdj ? '上方为 air' : '无限制', false);
    drawToggleRow(api, p.x, p.y + 118, p.w, '反转遮罩条件', false);
    drawButton(api, p.x, p.y + 162, p.w, 32, '应用遮罩并返回', 'accent', 'confirm');
    drawStatusBar(api, L, '组合规则: 2 条生效', '命中高亮: 42 格', 'Enter 应用遮罩  ·  Esc 取消');
    return;
  }

  if (id === 'P15a') {
    const isVarRadius = state.indexOf('变径') !== -1;
    // Curve spline nodes + tangent handles + cross-section rings
    const nodes = [
      [cx - 200, cy + 70, 26],
      [cx - 105, cy + 15, 22],
      [cx, cy - 25, 18],
      [cx + 105, cy - 10, 14],
      [cx + 195, cy + 40, 10]
    ];
    for (let i = 0; i < nodes.length - 1; i++) {
      api.line(nodes[i][0], nodes[i][1], nodes[i + 1][0], nodes[i + 1][1], TOKENS.accent, 3);
    }
    for (let i = 0; i < nodes.length; i++) {
      const n = nodes[i];
      const rad = isVarRadius ? n[2] : 18;
      drawPolygonRing(api, n[0], n[1], rad, Math.floor(rad * 0.6), 8, TOKENS.selection, 1);
      api.rect(n[0] - 5, n[1] - 5, 10, 10, i === 2 ? TOKENS.warning : TOKENS.primary, 5, 1, 'PathNode_' + i);
      api.text(n[0] - 8, n[1] - 24, 'P' + (i + 1), 11, TOKENS.primary, true);
    }
    // Local axis gizmo at P3
    api.line(nodes[2][0], nodes[2][1], nodes[2][0] + 42, nodes[2][1] - 12, TOKENS.danger, 2);
    api.line(nodes[2][0], nodes[2][1], nodes[2][0], nodes[2][1] - 42, TOKENS.success, 2);

    const p = drawRightPanelShell(api, L, '路径建模', 'path', 'F10 扩展');
    drawInputRow(api, p.x, p.y, p.w, '控制点', '5 个节点 (P3 选中)', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '坐标系', '局部切线轴', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '截面半径', isVarRadius ? '3 → 1 格 (渐变)' : '统一 2 格', false);
    drawToggleRow(api, p.x, p.y + 118, p.w, '逐点半径覆盖', isVarRadius);
    drawToggleRow(api, p.x, p.y + 152, p.w, '闭合路径', false);
    drawButton(api, p.x, p.y + 196, p.w, 32, '生成路径预览', 'accent', 'confirm');
    drawButton(api, p.x, p.y + 236, p.w, 32, '重新编辑', 'raised', 'refresh');
    drawStatusBar(api, L, '当前节点: P3 (-33, 68, -11)', '路径长度: 28 格', '点击添加节点  ·  Enter 确认生成');
    return;
  }

  if (id === 'P15b') {
    const isClosed = state.indexOf('闭合') !== -1;
    // Hollow cylinder wireframe with top/bottom polygonal rings and vertical ribs
    const rx = 86;
    const ry = 30;
    const topY = cy - 86;
    const botY = cy + 74;
    drawPolygonRing(api, cx, topY, rx, ry, 12, TOKENS.selection, 2);
    drawPolygonRing(api, cx, topY, rx - 24, ry - 10, 12, TOKENS.accent, 1);
    drawPolygonRing(api, cx, botY, rx, ry, 12, TOKENS.selection, 2);
    api.line(cx - rx, topY, cx - rx, botY, TOKENS.selection, 2);
    api.line(cx + rx, topY, cx + rx, botY, TOKENS.selection, 2);
    api.line(cx, topY + ry, cx, botY + ry, TOKENS.accent, 1);
    api.rect(cx - 90, topY - 34, 210, 22, TOKENS.chrome, 4, 0.92, 'ShapeTag');
    api.text(cx - 82, topY - 29, isClosed ? '闭合预览 · 可继续拖拽参数' : '空心圆柱 · 半径 6 · 高度 14', 11, TOKENS.selection, true);

    const p = drawRightPanelShell(api, L, '形体建造', 'shape', 'F8 扩展');
    drawInputRow(api, p.x, p.y, p.w, '形体类型', '空心圆柱', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '首尾半径', '6 / 6 格', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '高度 / 壁厚', '14 格 / 1 格', false);
    drawToggleRow(api, p.x, p.y + 118, p.w, '顶部封口', isClosed);
    drawButton(api, p.x, p.y + 162, p.w, 32, '确认建造形体', 'accent', 'confirm');
    drawStatusBar(api, L, '中心: -33, 64, -11', '预计生成: 492 格', 'Enter 确认  ·  Esc 取消');
    return;
  }

  if (id === 'P16a') {
    const isNoise = state.indexOf('噪声') !== -1;
    // Brush footprint rings + stroke spacing trail
    drawPolygonRing(api, cx, cy, 74, 48, 16, TOKENS.accent, 2);
    drawPolygonRing(api, cx, cy, 42, 27, 12, TOKENS.selection, 1);
    api.line(cx - 10, cy, cx + 10, cy, TOKENS.primary, 2);
    api.line(cx, cy - 10, cx, cy + 10, TOKENS.primary, 2);
    const trail = [[cx - 130, cy + 52], [cx - 86, cy + 34], [cx - 42, cy + 18]];
    for (let i = 0; i < trail.length; i++) {
      drawPolygonRing(api, trail[i][0], trail[i][1], 24, 15, 10, TOKENS.muted, 1);
    }
    api.rect(cx + 82, cy - 14, 158, 22, TOKENS.chrome, 4, 0.92, 'BrushTag');
    api.text(cx + 90, cy - 9, isNoise ? '表面随机噪声 · 强度 80%' : '笔刷半径 5 · 间距 2 格', 11, TOKENS.selection, true);

    const p = drawRightPanelShell(api, L, '笔刷绘制', 'brush', 'F9 扩展');
    drawInputRow(api, p.x, p.y, p.w, '笔刷半径', '5 格', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '强度 / 间距', '80% / 2 格', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '绘制模式', isNoise ? '表面随机噪声' : '均匀覆盖', false);
    drawToggleRow(api, p.x, p.y + 118, p.w, '仅作用于表层方块', true);
    drawButton(api, p.x, p.y + 162, p.w, 32, '落笔并记录历史', 'accent', 'paint');
    drawStatusBar(api, L, '落点: -36, 65, -14', '笔刷: 半径 5 格', '[ / ] 调半径  ·  Ctrl+Z 撤销');
    return;
  }

  if (id === 'P16b') {
    const isSlope = state.indexOf('斜坡') !== -1;
    // Terrain sculpt contour rings + slope arrow
    drawPolygonRing(api, cx, cy, 92, 54, 16, TOKENS.warning, 2);
    drawPolygonRing(api, cx, cy, 56, 32, 12, TOKENS.selection, 1);
    if (isSlope) {
      api.line(cx - 70, cy + 30, cx + 70, cy - 30, TOKENS.success, 3);
      api.rect(cx + 66, cy - 34, 8, 8, TOKENS.success, 4, 1, 'SlopeHead');
    }
    api.rect(cx - 92, cy - 86, 210, 22, TOKENS.chrome, 4, 0.92, 'TerrainTag');
    api.text(cx - 84, cy - 81, isSlope ? '斜坡方向：东北 +18° · 半径 7' : '三维平滑 · 薄顶保护已开启', 11, TOKENS.warning, true);

    const p = drawRightPanelShell(api, L, '地形雕刻', 'terrain', 'F9 扩展');
    drawInputRow(api, p.x, p.y, p.w, '雕刻模式', isSlope ? '定向斜坡' : '三维平滑', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '落笔半径', '7 格', false);
    drawToggleRow(api, p.x, p.y + 80, p.w, '薄顶保护（防洞穿）', true);
    drawToggleRow(api, p.x, p.y + 114, p.w, '保持地表草皮层', true);
    drawButton(api, p.x, p.y + 158, p.w, 32, '应用地形雕刻', 'accent', 'confirm');
    drawStatusBar(api, L, '落点: -38, 62, -16', '地形半径: 7 格', '薄顶保护生效  ·  Ctrl+Z 撤销');
    return;
  }

  if (id === 'P17') {
    const isFine = state.indexOf('微调') !== -1;
    // Scatter candidate footprints & min-spacing rings on viewport
    const spots = [
      [cx - 150, cy - 30, '#1 house', true],
      [cx + 10, cy - 70, '#2 tower', false],
      [cx + 125, cy + 45, '#3 house', false]
    ];
    for (let i = 0; i < spots.length; i++) {
      const sp = spots[i];
      const active = isFine && sp[3];
      drawPolygonRing(api, sp[0], sp[1], 52, 30, 12, active ? TOKENS.accent : TOKENS.muted, active ? 2 : 1);
      api.rect(sp[0] - 18, sp[1] - 14, 36, 28, active ? TOKENS.accent : TOKENS.selection, 3, 0.25, 'ScatterFootprint');
      api.text(sp[0] - 24, sp[1] - 32, sp[2], 11, active ? TOKENS.accent : TOKENS.primary, active);
    }

    const p = drawRightPanelShell(api, L, '多蓝图散布', 'stamp', 'F11 扩展');
    // Thumbnail pool inside right inspector
    api.text(p.x, p.y, '蓝图池（权重 3 : 2 : 1）', 12, TOKENS.secondary, true);
    const pool = [
      { key: 'house', w: '50%' },
      { key: 'tower', w: '33%' },
      { key: 'bridge', w: '17%' }
    ];
    const tw = Math.floor((p.w - 12) / 3);
    for (let i = 0; i < pool.length; i++) {
      const tx = p.x + i * (tw + 6);
      api.rect(tx, p.y + 20, tw, 64, TOKENS.raised, 4, 1, 'PoolThumb');
      api.image(tx + 3, p.y + 23, tw - 6, 40, pool[i].key);
      api.text(tx + 8, p.y + 67, pool[i].w, 11, TOKENS.primary, true);
    }
    drawInputRow(api, p.x, p.y + 96, p.w, '最小间距', '6 格', false);
    drawInputRow(api, p.x, p.y + 134, p.w, '候选数量', isFine ? '3 项 (#1 微调中)' : '3 项待确认', false);
    drawToggleRow(api, p.x, p.y + 176, p.w, '随机90°旋转与接地', true);
    drawButton(api, p.x, p.y + 218, p.w, 32, '确认批量散布', 'accent', 'confirm');
    drawStatusBar(api, L, '候选点: 3 处', '最小间距: 6 格', '点击候选微调  ·  Enter 确认散布');
    return;
  }

  if (id === 'P18a') {
    const isMulti = state.indexOf('折线') !== -1;
    // Ruler overlay with start/end pins, tick marks, and axis projection
    const x1 = cx - 170, y1 = cy + 65;
    const x2 = cx + 160, y2 = cy - 70;
    api.line(x1, y1, x2, y1, TOKENS.muted, 1);
    api.line(x2, y1, x2, y2, TOKENS.muted, 1);
    if (isMulti) {
      const xm = cx - 10, ym = cy - 45;
      api.line(x1, y1, xm, ym, TOKENS.selection, 3);
      api.line(xm, ym, x2, y2, TOKENS.selection, 3);
      api.rect(xm - 5, ym - 5, 10, 10, TOKENS.warning, 5, 1, 'RulerMid');
    } else {
      api.line(x1, y1, x2, y2, TOKENS.selection, 3);
    }
    api.rect(x1 - 5, y1 - 5, 10, 10, TOKENS.accent, 5, 1, 'RulerStart');
    api.rect(x2 - 5, y2 - 5, 10, 10, TOKENS.accent, 5, 1, 'RulerEnd');
    api.rect(cx - 72, cy - 16, 162, 24, TOKENS.chrome, 4, 0.94, 'RulerBadge');
    api.text(cx - 64, cy - 10, isMulti ? '折线总长: 34.8 格 (2 段)' : '直线距离: 26.2 格', 12, TOKENS.selection, true);

    const p = drawRightPanelShell(api, L, '标尺测量', 'ruler', 'F12 扩展');
    drawInputRow(api, p.x, p.y, p.w, '起点 A', '-42, 64, -18', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '终点 B', '-24, 77, -4', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '坐标差', '+18, +13, +14', false);
    drawInputRow(api, p.x, p.y + 114, p.w, '欧氏距离', isMulti ? '34.8 格' : '26.2 格', false);
    drawButton(api, p.x, p.y + 158, p.w, 32, '将测量范围转为选区', 'accent', 'select');
    drawStatusBar(api, L, 'ΔX:+18 ΔY:+13 ΔZ:+14', '欧氏距离: 26.2 格', '点击设点  ·  Esc 清除标尺');
    return;
  }

  if (id === 'P18b') {
    const isArray = state.indexOf('阵列') !== -1;
    // Repeated wireframe array / stack preview
    for (let i = 0; i < 3; i++) {
      const ox = cx - 150 + i * 105;
      const oy = cy - 55;
      api.rect(ox, oy, 84, 110, i === 0 ? TOKENS.selection : TOKENS.diff, 2, 0.14, 'ArrayBox_' + i);
      api.line(ox, oy, ox + 84, oy, i === 0 ? TOKENS.selection : TOKENS.diff, 2);
      api.line(ox + 84, oy, ox + 84, oy + 110, i === 0 ? TOKENS.selection : TOKENS.diff, 2);
      api.line(ox + 84, oy + 110, ox, oy + 110, i === 0 ? TOKENS.selection : TOKENS.diff, 2);
      api.line(ox, oy + 110, ox, oy, i === 0 ? TOKENS.selection : TOKENS.diff, 2);
    }
    const p = drawRightPanelShell(api, L, '建造快捷操作', 'build', 'F8 扩展');
    drawInputRow(api, p.x, p.y, p.w, '快捷模式', isArray ? '线性阵列' : '沿边围墙/堆叠', false);
    drawInputRow(api, p.x, p.y + 38, p.w, '重复次数', '3 份', false);
    drawInputRow(api, p.x, p.y + 76, p.w, '步长间距', '5 格 (X 轴)', false);
    drawToggleRow(api, p.x, p.y + 118, p.w, '忽略空气方块', true);
    drawButton(api, p.x, p.y + 162, p.w, 32, '确认生成建造结果', 'accent', 'confirm');
    drawStatusBar(api, L, '基准: 19×14×15', isArray ? '阵列: 3 份' : '围墙/堆叠预览', 'Enter 确认  ·  Esc 取消');
    return;
  }

  if (id === 'P18c') {
    const isNew = state.indexOf('新建') !== -1;
    // Viewport annotation pins with leader lines
    const pins = [
      [cx - 120, cy - 50, '#1 屋顶缺口待补'],
      [cx + 90, cy + 20, '#2 东侧门廊对齐']
    ];
    for (let i = 0; i < pins.length; i++) {
      const pn = pins[i];
      api.line(pn[0], pn[1], pn[0] + 18, pn[1] - 26, TOKENS.warning, 2);
      api.rect(pn[0] - 4, pn[1] - 4, 8, 8, TOKENS.warning, 4, 1, 'NotePin');
      api.rect(pn[0] + 18, pn[1] - 40, 140, 24, TOKENS.chrome, 4, 0.94, 'NoteBadge');
      api.icon(pn[0] + 22, pn[1] - 36, 'note', 16, TOKENS.warning);
      api.text(pn[0] + 42, pn[1] - 33, pn[2], 11, TOKENS.primary, true);
    }

    const p = drawRightPanelShell(api, L, '场景标注', 'note', '2 条标注');
    drawInputRow(api, p.x, p.y, p.w, '筛选标签', isNew ? '待修复' : '全部标注', isNew);
    api.rect(p.x, p.y + 42, p.w, 42, TOKENS.raised, 4, 1, 'NoteRow1');
    api.text(p.x + 8, p.y + 49, '#1 屋顶缺口待补', 12, TOKENS.primary, true);
    api.text(p.x + 8, p.y + 66, '-36, 75, -12 · 待修复', 11, TOKENS.secondary, false);
    api.rect(p.x, p.y + 92, p.w, 42, TOKENS.raised, 4, 1, 'NoteRow2');
    api.text(p.x + 8, p.y + 99, '#2 东侧门廊对齐', 12, TOKENS.primary, false);
    api.text(p.x + 8, p.y + 116, '-24, 64, -10 · 布局', 11, TOKENS.secondary, false);
    drawButton(api, p.x, p.y + 148, p.w, 32, '在当前准星新建标注', 'accent', 'plus');
    drawStatusBar(api, L, '场景标注: 2 条', '点击列表自动飞向坐标', 'N 新建标注  ·  Esc 关闭');
    return;
  }

  // P18d: Tool drafts & milestones
  const isMilestone = state.indexOf('里程碑') !== -1;
  drawSelectionWireframe(api, vp, TOKENS.accent, isMilestone ? '里程碑快照：主屋封顶 (F8)' : '已恢复上次未提交草稿：路径建模', true);
  const p = drawRightPanelShell(api, L, '草稿与里程碑', 'history', isMilestone ? '里程碑' : '草稿箱');
  api.rect(p.x, p.y, p.w, 56, TOKENS.accent, 6, 0.16, 'DraftCard');
  api.text(p.x + 10, p.y + 10, isMilestone ? 'M2 · 木屋主体封顶完成' : '未提交草稿：路径建模 (5 节点)', 12, TOKENS.primary, true);
  api.text(p.x + 10, p.y + 32, isMilestone ? '保存于 14:20 · 关联历史 #11' : '保存于 3 分钟前 · 仅参数未写入世界', 11, TOKENS.secondary, false);
  drawButton(api, p.x, p.y + 72, p.w, 32, isMilestone ? '创建新里程碑标记' : '恢复此工具草稿', 'accent', 'refresh');
  drawButton(api, p.x, p.y + 112, p.w, 32, '丢弃过期草稿', 'raised', 'eraser');
  drawStatusBar(api, L, '草稿状态: 已自动本地保存', '不占用世界撤销栈', 'Enter 恢复  ·  Esc 返回');
}
