// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

/** Shared tool identity, order and artwork. Protocol operations remain independent. */
enum EditorTool {
    INSPECT("取点", "grid"), HAND("查看", "hand"),
    SELECT("框选", "select"), SHIFT("平移选框", "move_selection"),
    MATERIAL("填充与换材", "replace"), HISTORY("历史", "history"),
    CLIPBOARD("剪贴板", "copy"), LIBRARY("蓝图库", "library"),
    SHAPE("复合选区", "magic"), BUILD("建造", "build"), BRUSH("笔刷与地形", "brush"),
    PATH("路径与建模", "path"), SCATTER("蓝图散布", "stamp"),
    EXPRESSION("表达式笔刷", "paint"), FLUID("流体模拟", "terrain"),
    RULER("标尺测量", "ruler"), NOTE("场景标注", "note"), DRAFTS("草稿箱", "save");

    final String label;
    final String icon;

    EditorTool(String label, String icon) {
        this.label = label;
        this.icon = icon;
    }

    String tooltip() {
        return switch (this) {
            case INSPECT -> "取点: 左键点击或拖动吸附方块格";
            case HAND -> "查看: 左键拖动平移视角，右键拖动独立旋转视角";
            case SELECT -> "框选: 左键点击或拖动选择长方体两角点";
            case SHIFT -> "平移选框: 左键拖动仅平移选区边界";
            case SHAPE -> "复合选区: 魔棒、几何、多边形、手绘、套索与筛选";
            case BUILD -> "建造: 手绘、几何、围墙、堆叠、阵列、挤出、拖抹、擦除与镜像";
            case BRUSH -> "笔刷与地形: 18 种材质、地形、雕刻与群系笔刷，左键落笔松开预览";
            case PATH -> "路径与建模: 公路、管道、曲面、文字与旋转扭转建模";
            case SCATTER -> "蓝图散布: 从选区生成或左键拖画追加散布，点击预览选中微调";
            case MATERIAL -> "填充与换材: 预览并执行选区填充、替换或清空";
            case CLIPBOARD -> "剪贴板: 复制/剪切/移动/副本/粘贴，左键点击方块顶面定落点";
            case LIBRARY -> "蓝图库: 浏览、预览并保存/转换 WorldEdit 蓝图";
            case HISTORY -> "历史: 撤销/重做、共享历史时间线、里程碑与独立恢复";
            case EXPRESSION -> "表达式笔刷: 按公式对选区或落笔范围求值替换双材质";
            case FLUID -> "流体模拟: 有限步数水/熔岩扩散预览";
            case RULER -> "标尺测量: 多点测距、坐标差、欧氏/曼哈顿距离与选框范围";
            case NOTE -> "场景标注: 本地文字、画笔、轮廓、图片标注与管理";
            case DRAFTS -> "草稿箱: 切换工具时自动保存本地草稿，按当前世界恢复预览";
        };
    }
}
