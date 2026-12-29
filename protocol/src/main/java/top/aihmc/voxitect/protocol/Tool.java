// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

/** Shared tool identifiers. The server validates all parameters, combinations and extra permissions. */
public enum Tool {
    BOX(Group.SELECT, "长方体", "selection.pos", 2),
    CYLINDER(Group.SELECT, "圆柱", "selection.pos", 2),
    ELLIPSOID(Group.SELECT, "椭球", "selection.pos", 2),
    POLYGON(Group.SELECT, "多边形", "selection.pos", 3),
    LASSO(Group.SELECT, "套索", "selection.pos", 3),
    CONVEX(Group.SELECT, "凸体", "selection.pos", 4),
    WAND(Group.SELECT, "魔棒", "selection.pos", 1),
    TRACE(Group.SELECT, "手绘选区", "selection.pos", 1),
    FILTER(Group.SELECT, "筛选选区", "selection.pos", 0),
    DRAW(Group.DRAW, "手绘", "region.set", 1),
    ERASE(Group.DRAW, "橡皮", "region.set", 1),
    LINE(Group.DRAW, "直线", "region.line", 2),
    WALLS(Group.DRAW, "墙面", "region.walls", 0),
    HOLLOW(Group.DRAW, "空心", "region.hollow", 0),
    STACK(Group.DRAW, "堆叠", "region.stack", 1),
    BALL(Group.DRAW, "球体", "region.set", 1),
    BUILD_CYLINDER(Group.DRAW, "圆柱", "region.set", 1),
    FACES(Group.DRAW, "封面", "region.faces", 0),
    ARRAY(Group.DRAW, "步长阵列", "region.stack", 0),
    EXTRUDE(Group.DRAW, "连通面挤出", "region.set", 1),
    SMEAR(Group.DRAW, "拖抹", "region.set", 1),
    CONNECTED_ERASE(Group.DRAW, "连通擦除", "region.set", 1),
    MIRROR(Group.DRAW, "镜像副本", "clipboard.copy", 0),
    PAINT(Group.BRUSH, "材质笔刷", "region.set", 1),
    NOISE(Group.BRUSH, "空间噪声", "region.set", 1),
    GRADIENT(Group.BRUSH, "渐变", "region.set", 2),
    FLOOD(Group.BRUSH, "连通填充", "region.replace", 1),
    RAISE(Group.TERRAIN, "升降", "region.set", 1),
    LEVEL(Group.TERRAIN, "整平", "region.set", 1),
    SLOPE(Group.TERRAIN, "斜坡", "region.set", 2),
    SMOOTH(Group.TERRAIN, "地表平滑", "region.smooth", 1),
    SCULPT(Group.TERRAIN, "雕刻", "region.set", 1),
    BIOME(Group.BRUSH, "群系绘制", "biome.set", 1),
    ROCK(Group.TERRAIN, "岩石", "region.set", 1),
    WELD(Group.TERRAIN, "融合", "region.set", 1),
    MELT(Group.TERRAIN, "消融", "region.set", 1),
    SMOOTH_3D(Group.TERRAIN, "三维平滑", "region.set", 1),
    DISTORT(Group.TERRAIN, "扭曲", "region.set", 1),
    ROUGH(Group.TERRAIN, "粗糙化", "region.set", 1),
    BLEND(Group.TERRAIN, "材质混合", "region.set", 1),
    CRACK(Group.BRUSH, "裂纹", "region.set", 1),
    STRIP(Group.PATH, "带状路径", "region.set", 2),
    PIPE(Group.PATH, "圆形管道", "region.set", 2),
    TUBE_BOX(Group.PATH, "方形管道", "region.set", 2),
    PATCH(Group.PATH, "贝塞尔曲面", "region.set", 4),
    FAN(Group.PATH, "三角扇", "region.set", 3),
    MESH(Group.PATH, "三角带", "region.set", 3),
    LATHE(Group.PATH, "绕轴回转", "region.set", 3),
    SUPER(Group.PATH, "超二次曲面", "region.set", 2),
    TEXT(Group.PATH, "文字建造", "region.set", 1),
    ROTATE_ARRAY(Group.PATH, "旋转阵列", "region.stack", 1),
    TWIST(Group.PATH, "扭转选区", "region.deform", 1),
    PATH(Group.PATH, "曲线路径", "region.set", 2),
    ROAD(Group.PATH, "双向公路", "region.set", 2),
    SWEEP(Group.PATH, "蓝图延伸", "clipboard.paste", 2),
    SCATTER(Group.PATH, "方块散布", "region.set", 1),
    STAMP(Group.PATH, "蓝图散布", "clipboard.paste", 1),
    CLONE(Group.CLIPBOARD, "选区副本", "clipboard.copy", 1),
    CUT(Group.CLIPBOARD, "剪切", "clipboard.cut", 0),
    MOVE(Group.CLIPBOARD, "移动", "region.move", 1),
    PASTE(Group.CLIPBOARD, "粘贴", "clipboard.paste", 1),
    EXPRESSION(Group.ADVANCED, "表达式笔刷", "brush.expression", 0),
    FLUID(Group.ADVANCED, "流体模拟", "fluid.simulate", 0);

    public static final String FEATURE = "editorTools";

    public boolean extended() {
        return switch (this) {
            case BALL, BUILD_CYLINDER, FACES, ARRAY, EXTRUDE, SMEAR, CONNECTED_ERASE, MIRROR,
                    BIOME, ROCK, WELD, MELT, SMOOTH_3D, DISTORT, ROUGH, BLEND, CRACK,
                    STRIP, PIPE, TUBE_BOX, PATCH, FAN, MESH, LATHE, SUPER, TEXT, ROTATE_ARRAY, TWIST, CLONE -> true;
            default -> false;
        };
    }

    public boolean pathEditor() {
        return group == Group.PATH && this != SWEEP && this != STAMP && this != SCATTER;
    }

    public boolean needsPaste() {
        return this == CLONE || this == MIRROR || readsClipboard();
    }

    public enum Group {
        SELECT("选区"), DRAW("建造"), BRUSH("笔刷"), TERRAIN("地形"), PATH("路径与散布"), CLIPBOARD("剪贴板"),
        ADVANCED("高级");

        public final String label;

        Group(String label) {
            this.label = label;
        }
    }

    public final Group group;
    public final String label;
    public final String permission;
    public final int minimum;

    Tool(Group group, String label, String permission, int minimum) {
        this.group = group;
        this.label = label;
        this.permission = permission;
        this.minimum = minimum;
    }

    public boolean stroke() {
        return this == DRAW || this == ERASE || this == SMEAR || this == EXPRESSION
                || group == Group.BRUSH && this != BIOME || group == Group.TERRAIN;
    }

    public boolean readsClipboard() {
        return this == PASTE || this == SWEEP || this == STAMP;
    }

    public static Tool parse(String id) {
        try {
            return valueOf(id);
        } catch (IllegalArgumentException unknown) {
            throw new IllegalArgumentException("未知的编辑工具", unknown);
        }
    }
}
