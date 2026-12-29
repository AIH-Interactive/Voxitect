// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiWindowFlags;
import imgui.type.ImString;
import net.minecraft.util.Mth;
import java.util.Locale;
import java.util.Objects;
import top.aihmc.voxitect.protocol.LibraryPage;
import top.aihmc.voxitect.protocol.LibraryPage.Row;
import top.aihmc.voxitect.protocol.Tool;

/** Dedicated multiplayer blueprint library workspace. Independent of WorldEdit classes. */
final class RemoteLibraryPanel {
    private static final String WORKSPACE_ID = "##voxitect_remote_library";
    private static final String DELETE_POPUP_ID = "确认删除蓝图##rm_del_confirm";
    private static final int WORKSPACE_FLAGS =
            ImGuiWindowFlags.NoTitleBar
                    | ImGuiWindowFlags.NoResize
                    | ImGuiWindowFlags.NoMove
                    | ImGuiWindowFlags.NoCollapse
                    | ImGuiWindowFlags.NoSavedSettings
                    | ImGuiWindowFlags.NoScrollbar
                    | ImGuiWindowFlags.NoScrollWithMouse;

    private static final String[] SOURCES = {"local", "private", "public", "engine"};
    private static final String[] SOURCE_LABELS = {"本地", "个人", "公共", "原引擎"};
    private static final String[] DESTS = {"local", "server", "both"};
    private static final String[] DEST_LABELS = {"仅本地", "仅服务器", "各存一份"};
    private static final Tool[] LOAD_TOOLS = {Tool.PASTE, Tool.SWEEP, Tool.STAMP};

    private final RemoteModelView modelView = new RemoteModelView();
    private final ImString searchBuf = new ImString(128);
    private final ImString saveFolderBuf = new ImString(128);
    private final ImString saveNameBuf = new ImString(128);
    private final ImString retryLocalBuf = new ImString(160);
    private final ImString retryServerBuf = new ImString(160);

    private String lastSyncedQuery = "";
    private boolean saveFromSelection;
    private String saveDest = "local";
    private String saveTarget = "private";
    private boolean confirmOverwrite;
    private String lastOverwriteKey = "";
    private boolean pendingDeletePopup;

    RemoteLibraryPanel() {}

    void draw(RemoteEditor editor, ImGuiRenderer renderer, float x, float y, float w, float h, boolean compact) {
        RemoteLibrary lib = editor.library;
        syncQuery(lib);

        ImGui.setNextWindowPos(x, y, ImGuiCond.Always);
        ImGui.setNextWindowSize(w, h, ImGuiCond.Always);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, compact ? 8f : 12f, compact ? 6f : 10f);
        try {
            if (ImGui.begin(WORKSPACE_ID, WORKSPACE_FLAGS)) {
                drawTopBar(editor, lib, compact);
                ImGui.separator();

                float availW = ImGui.getContentRegionAvailX();
                float availH = Math.max(120f, ImGui.getContentRegionAvailY());
                boolean stacked = availW < 760f;

                if (stacked) {
                    float topH = Math.max(120f, availH * 0.48f);
                    if (ImGui.beginChild("##rm_lib_list_pane", 0f, topH, false)) {
                        drawListPane(lib, compact);
                    }
                    ImGui.endChild();
                    ImGui.separator();
                    if (ImGui.beginChild("##rm_lib_detail_pane", 0f, 0f, false)) {
                        drawDetailPane(editor, lib, renderer, compact, true);
                    }
                    ImGui.endChild();
                } else {
                    float leftW = Mth.clamp(availW * 0.48f, 300f, 560f);
                    int colFlags = ImGuiWindowFlags.NoScrollbar | ImGuiWindowFlags.NoScrollWithMouse;
                    if (ImGui.beginChild("##rm_lib_left_col", leftW, availH, false, colFlags)) {
                        if (hasSaveSection(lib)) {
                            boolean hasResults = !lib.localResult.isEmpty() || !lib.serverResult.isEmpty();
                            boolean hasRetry = (!lib.localResult.isEmpty() && lib.canRetryLocal())
                                    || (!lib.serverResult.isEmpty() && lib.canRetryServer());
                            float extraSaveH = hasResults ? (hasRetry ? 54f : 36f) : 0f;
                            float saveH = Mth.clamp(availH * 0.40f + extraSaveH, 180f, 280f + extraSaveH);
                            float listH = Math.max(140f, availH - saveH - 8f);
                            if (ImGui.beginChild("##rm_lib_list_pane", 0f, listH, false)) {
                                drawListPane(lib, compact);
                            }
                            ImGui.endChild();
                            ImGui.separator();
                            if (ImGui.beginChild("##rm_lib_save_pane", 0f, 0f, true)) {
                                drawSaveSection(lib, compact);
                            }
                            ImGui.endChild();
                        } else {
                            if (ImGui.beginChild("##rm_lib_list_pane", 0f, 0f, false)) {
                                drawListPane(lib, compact);
                            }
                            ImGui.endChild();
                        }
                    }
                    ImGui.endChild();
                    ImGui.sameLine(0f, 8f);
                    if (ImGui.beginChild("##rm_lib_detail_pane", 0f, availH, false)) {
                        drawDetailPane(editor, lib, renderer, compact, false);
                    }
                    ImGui.endChild();
                }

                if (pendingDeletePopup) {
                    ImGui.openPopup(DELETE_POPUP_ID);
                    pendingDeletePopup = false;
                }
                drawDeleteModal(lib);
            }
        } finally {
            ImGui.end();
            ImGui.popStyleVar(2);
        }
    }

    private void syncQuery(RemoteLibrary lib) {
        if (!Objects.equals(lib.query, lastSyncedQuery)) {
            searchBuf.set(lib.query == null ? "" : lib.query);
            lastSyncedQuery = lib.query == null ? "" : lib.query;
        }
    }

    private void drawTopBar(RemoteEditor editor, RemoteLibrary lib, boolean compact) {
        boolean canReturn = !editor.busy;
        if (EditorWidgets.accentButton(compact ? "返回##rm_lib_back" : "返回编辑 (Esc)##rm_lib_back",
                compact ? 72f : 128f, canReturn)) {
            lib.visible = false;
        }
        ImGui.sameLine(0f, 8f);

        for (int i = 0; i < SOURCES.length; i++) {
            String src = SOURCES[i];
            if (!lib.canBrowse(src)) {
                continue;
            }
            boolean active = src.equals(lib.scope);
            if (sourceTab(SOURCE_LABELS[i] + "##rm_src_" + src, active, lib.ready())) {
                if (!active) {
                    lib.open(src);
                }
            }
            ImGui.sameLine(0f, 4f);
        }

        if (lib.transferring()) {
            ImGui.pushStyleColor(ImGuiCol.Button, EditorWidgets.COL_DANGER);
            try {
                if (ImGui.button("中止传输##rm_lib_abort", 92f, 32f)) {
                    lib.abort();
                }
            } finally {
                ImGui.popStyleColor();
            }
            ImGui.sameLine(0f, 8f);
        }

        String st = lib.status == null || lib.status.isBlank() ? "就绪" : lib.status;
        float stW = ImGui.calcTextSizeX(st);
        float rightX = ImGui.getWindowContentRegionMaxX() - stW;
        if (rightX > ImGui.getCursorPosX() + 12f) {
            ImGui.sameLine(rightX);
            EditorWidgets.textColored(editor.busy ? EditorWidgets.COL_WARNING : EditorWidgets.COL_TEXT_SECONDARY, st);
        } else {
            ImGui.newLine();
        }
    }

    private void drawListPane(RemoteLibrary lib, boolean compact) {
        boolean ready = lib.ready();

        // Navigation + search bar
        if (!ready) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.checkbox("全部##rm_lib_all", lib.all)) {
                lib.all = !lib.all;
                lib.refresh(0);
            }
            if (!lib.all) {
                ImGui.sameLine(0f, 6f);
                boolean hasParent = !lib.folder.isEmpty();
                if (!hasParent) {
                    ImGui.beginDisabled(true);
                }
                try {
                    if (ImGui.button("上级##rm_lib_up", 54f, 32f) && hasParent) {
                        int slash = lib.folder.lastIndexOf('/');
                        lib.navigate(slash < 0 ? "" : lib.folder.substring(0, slash));
                    }
                } finally {
                    if (!hasParent) {
                        ImGui.endDisabled();
                    }
                }
                ImGui.sameLine(0f, 6f);
                String dirText = lib.folder.isEmpty() ? "/" : "/" + lib.folder;
                EditorWidgets.textColored(EditorWidgets.COL_ACCENT_TEXT, dirText);
            }

            float availW = ImGui.getContentRegionAvailX();
            float btnW = compact ? 54f : 64f;
            float inputW = Math.max(80f, availW - btnW * 2f - 8f);
            ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
            ImGui.pushStyleVar(ImGuiStyleVar.FramePadding, 6f, 6f);
            try {
                ImGui.setNextItemWidth(inputW);
                boolean enter = ImGui.inputTextWithHint(
                        "##rm_lib_search", "搜索蓝图名称...", searchBuf,
                        imgui.flag.ImGuiInputTextFlags.EnterReturnsTrue);
                if (enter) {
                    applySearch(lib);
                }
            } finally {
                ImGui.popStyleVar(2);
            }
            ImGui.sameLine(0f, 4f);
            if (ImGui.button("搜索##rm_lib_go", btnW, 32f)) {
                applySearch(lib);
            }
            ImGui.sameLine(0f, 4f);
            if (ImGui.button("刷新##rm_lib_ref", btnW, 32f)) {
                lib.refresh(lib.page.start());
            }
        } finally {
            if (!ready) {
                ImGui.endDisabled();
            }
        }

        // Scrollable list
        float footerH = 38f;
        float listH = Math.max(80f, ImGui.getContentRegionAvailY() - footerH);
        if (ImGui.beginChild("##rm_lib_rows", 0f, listH, true)) {
            if (lib.page.rows().isEmpty()) {
                EditorWidgets.textWrappedColored(EditorWidgets.COL_TEXT_MUTED,
                        lib.query.isEmpty() ? "当前目录暂无蓝图" : "未找到匹配的蓝图");
            } else {
                for (int i = 0; i < lib.page.rows().size(); i++) {
                    Row row = lib.page.rows().get(i);
                    drawRow(lib, row, i, ready);
                }
            }
        }
        ImGui.endChild();

        // Pagination footer
        LibraryPage p = lib.page;
        int curPage = p.total() == 0 ? 0 : (p.start() / LibraryPage.SIZE) + 1;
        int maxPage = p.total() == 0 ? 0 : (p.total() + LibraryPage.SIZE - 1) / LibraryPage.SIZE;
        boolean hasPrev = ready && p.start() > 0;
        boolean hasNext = ready && p.start() + LibraryPage.SIZE < p.total();

        if (EditorWidgets.actionButton("上一页##rm_lib_prev", 74f, hasPrev)) {
            lib.refresh(Math.max(0, p.start() - LibraryPage.SIZE));
        }
        ImGui.sameLine(0f, 6f);
        if (EditorWidgets.actionButton("下一页##rm_lib_next", 74f, hasNext)) {
            lib.refresh(p.start() + LibraryPage.SIZE);
        }
        ImGui.sameLine(0f, 8f);
        String pageText = curPage + " / " + maxPage + " 页 · 共 " + p.total() + " 项";
        EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, pageText);
    }

    private void drawRow(RemoteLibrary lib, Row row, int index, boolean ready) {
        boolean selected = row.equals(lib.selected);
        String displayName = row.folder()
                ? "[目录] " + row.name()
                : (lib.all ? row.path() : row.name());
        String owner = row.folder()
                ? ""
                : (!row.owner().isEmpty() ? row.owner() : (row.mine() ? "本人" : ""));
        String size = row.folder() ? "目录" : formatBytes(row.bytes());

        String meta = owner.isEmpty() ? size : owner + " · " + size;
        float availW = ImGui.getContentRegionAvailX();
        float metaW = ImGui.calcTextSizeX(meta);

        if (!ready) {
            ImGui.beginDisabled(true);
        }
        try {
            if (ImGui.selectable(displayName + "##rm_row_" + index, selected)) {
                lib.select(row);
            }
        } finally {
            if (!ready) {
                ImGui.endDisabled();
            }
        }
        if (availW > metaW + 80f) {
            ImGui.sameLine(ImGui.getWindowContentRegionMaxX() - metaW - 4f);
            EditorWidgets.textColored(EditorWidgets.COL_TEXT_MUTED, meta);
        }
    }

    private void drawDetailPane(
            RemoteEditor editor, RemoteLibrary lib, ImGuiRenderer renderer, boolean compact, boolean includeSave) {
        Row sel = lib.selected;
        if (sel != null && !sel.folder()) {
            EditorWidgets.textColored(EditorWidgets.COL_ACCENT_TEXT, sel.path());
            String ownerText = !sel.owner().isEmpty() ? sel.owner() : (sel.mine() ? "本人" : "只读");
            EditorWidgets.keyValueRow("归属 / 大小", ownerText + " · " + formatBytes(sel.bytes()), EditorWidgets.COL_TEXT_SECONDARY);

            if (lib.canRead()) {
                RemoteLibrary.Model model = lib.model(sel);
                if (model != null) {
                    float availW = ImGui.getContentRegionAvailX();
                    float canvasH = compact ? 130f : Mth.clamp(availW * 0.45f, 150f, 220f);
                    modelView.draw(model, renderer, availW, canvasH, compact);
                } else {
                    EditorWidgets.textColored(EditorWidgets.COL_TEXT_MUTED,
                            editor.busy ? "正在加载模型预览..." : "点击条目按需加载预览");
                }
            }

            drawSelectedActions(editor, lib, compact);
            if (includeSave) {
                ImGui.separator();
            }
        } else {
            EditorWidgets.textColored(EditorWidgets.COL_TEXT_MUTED, "选择左侧蓝图条目以预览或加载");
            if (includeSave) {
                ImGui.separator();
            }
        }

        if (includeSave) {
            drawSaveSection(lib, compact);
        }
    }

    private void drawSelectedActions(RemoteEditor editor, RemoteLibrary lib, boolean compact) {
        boolean ready = lib.ready();
        boolean hasLoad = false;
        if (lib.canLoad()) {
            int count = 0;
            for (Tool t : LOAD_TOOLS) {
                if (editor.tools.allowed(t)) {
                    count++;
                }
            }
            if (count > 0) {
                hasLoad = true;
                EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, "加载到工具");
                float availW = ImGui.getContentRegionAvailX();
                float btnW = Math.max(64f, (availW - 4f * (count - 1)) / count);
                boolean first = true;
                for (Tool t : LOAD_TOOLS) {
                    if (!editor.tools.allowed(t)) {
                        continue;
                    }
                    if (!first) {
                        ImGui.sameLine(0f, 4f);
                    }
                    first = false;
                    if (EditorWidgets.accentButton(t.label + "##rm_load_" + t.name(), btnW, ready)) {
                        lib.load(t);
                    }
                }
                if (editor.extended && editor.tools.allowed(Tool.STAMP)
                        && EditorWidgets.actionButton("加入散布来源", availW, ready)) lib.addToScatter();
                if (editor.extended && editor.tools.allowed(Tool.PASTE) && editor.tools.allowed(Tool.ROAD)
                        && EditorWidgets.actionButton("用作公路截面", availW, ready)) lib.useRoad();
            }
        }

        if (lib.canDelete()) {
            if (hasLoad) {
                ImGui.spacing();
            }
            ImGui.pushStyleColor(ImGuiCol.Button, EditorWidgets.COL_DANGER);
            if (!ready) {
                ImGui.beginDisabled(true);
            }
            try {
                if (ImGui.button("删除本人条目##rm_lib_del", ImGui.getContentRegionAvailX(), 32f) && ready) {
                    pendingDeletePopup = true;
                }
            } finally {
                if (!ready) {
                    ImGui.endDisabled();
                }
                ImGui.popStyleColor();
            }
        }
    }

    private void drawSaveSection(RemoteLibrary lib, boolean compact) {
        boolean canFromClip = hasAnySaveDest(lib, false);
        boolean canFromSel = lib.selected != null && !lib.selected.folder() && hasAnySaveDest(lib, true);
        if (!canFromClip && !canFromSel && lib.localResult.isEmpty() && lib.serverResult.isEmpty()) {
            return;
        }

        EditorWidgets.textColored(EditorWidgets.COL_TEXT_SECONDARY, "保存蓝图");
        boolean ready = lib.ready();

        if (canFromClip || canFromSel) {
            if (saveFromSelection && !canFromSel) {
                saveFromSelection = false;
            } else if (!saveFromSelection && !canFromClip) {
                saveFromSelection = true;
            }

            if (!ready) {
                ImGui.beginDisabled(true);
            }
            try {
                // Source selection
                if (canFromClip && canFromSel) {
                    if (ImGui.radioButton("WE 剪贴板##rm_sv_clip", !saveFromSelection)) {
                        saveFromSelection = false;
                    }
                    ImGui.sameLine(0f, 10f);
                    if (ImGui.radioButton("选中条目##rm_sv_sel", saveFromSelection)) {
                        saveFromSelection = true;
                    }
                } else {
                    EditorWidgets.textColored(EditorWidgets.COL_TEXT_MUTED,
                            saveFromSelection ? "来源: 当前选中条目" : "来源: 本人 WE 剪贴板");
                }

                // Destination selection
                if (!lib.canSave(saveDest, saveFromSelection)) {
                    for (String d : DESTS) {
                        if (lib.canSave(d, saveFromSelection)) {
                            saveDest = d;
                            break;
                        }
                    }
                }
                boolean firstDest = true;
                for (int i = 0; i < DESTS.length; i++) {
                    String d = DESTS[i];
                    if (!lib.canSave(d, saveFromSelection)) {
                        continue;
                    }
                    if (!firstDest) {
                        ImGui.sameLine(0f, 8f);
                    }
                    firstDest = false;
                    if (ImGui.radioButton(DEST_LABELS[i] + "##rm_dest_" + d, d.equals(saveDest))) {
                        saveDest = d;
                    }
                }

                // Server scope (private default, public if canPublish)
                if (!saveDest.equals("local")) {
                    if (!lib.canPublish() && saveTarget.equals("public")) {
                        saveTarget = "private";
                    }
                    if (lib.canPublish()) {
                        if (ImGui.radioButton("个人库##rm_tgt_priv", saveTarget.equals("private"))) {
                            saveTarget = "private";
                        }
                        ImGui.sameLine(0f, 10f);
                        if (ImGui.radioButton("发布公共库##rm_tgt_pub", saveTarget.equals("public"))) {
                            saveTarget = "public";
                        }
                    } else {
                        EditorWidgets.textColored(EditorWidgets.COL_TEXT_MUTED, "服务器目标: 个人库");
                    }
                }

                // Folder and name inputs
                float availW = ImGui.getContentRegionAvailX();
                float folderW = compact ? availW : Math.max(80f, availW * 0.42f - 2f);
                float nameW = compact ? availW : Math.max(100f, availW - folderW - 4f);
                ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
                try {
                    ImGui.setNextItemWidth(folderW);
                    ImGui.inputTextWithHint("##rm_sv_folder", "文件夹 (可选)", saveFolderBuf);
                    if (!compact) {
                        ImGui.sameLine(0f, 4f);
                    }
                    ImGui.setNextItemWidth(nameW);
                    ImGui.inputTextWithHint("##rm_sv_name", "蓝图名称", saveNameBuf);
                } finally {
                    ImGui.popStyleVar();
                }

                String fullPath = combinePath(saveFolderBuf.get(), saveNameBuf.get());
                String overwriteKey = saveDest + "|" + saveTarget + "|" + fullPath + "|"
                        + (lib.selected == null ? "" : lib.selected.id());
                if (!overwriteKey.equals(lastOverwriteKey)) {
                    confirmOverwrite = false;
                    lastOverwriteKey = overwriteKey;
                }

                boolean canOverwrite = lib.canOverwrite(saveDest, saveTarget, fullPath);
                if (canOverwrite) {
                    if (ImGui.checkbox("确认覆盖同名条目##rm_sv_ow", confirmOverwrite)) {
                        confirmOverwrite = !confirmOverwrite;
                    }
                }

                boolean canSubmit = ready && !fullPath.isEmpty() && lib.canSave(saveDest, saveFromSelection);
                if (EditorWidgets.accentButton("保存蓝图##rm_sv_go", availW, canSubmit)) {
                    lib.save(saveDest, saveTarget, fullPath, saveFromSelection, canOverwrite && confirmOverwrite);
                }
                if (lib.canCopySelection() && lib.canSave(saveDest, false)) {
                    if (lib.hasReference() && ImGui.checkbox("使用参考点为原点", lib.selectionOrigin)) {
                        lib.selectionOrigin = !lib.selectionOrigin;
                    }
                    if (EditorWidgets.actionButton("复制世界选区并另存", availW, ready && !fullPath.isEmpty())) {
                        lib.saveSelection(saveDest, saveTarget, fullPath, canOverwrite && confirmOverwrite);
                    }
                }
            } finally {
                if (!ready) {
                    ImGui.endDisabled();
                }
            }
        }

        drawSaveResults(lib, ready);
    }

    private void drawSaveResults(RemoteLibrary lib, boolean ready) {
        if (!lib.localResult.isEmpty()) {
            EditorWidgets.textWrappedColored(resultColor(lib.localResult), lib.localResult);
        }
        if (!lib.serverResult.isEmpty()) {
            EditorWidgets.textWrappedColored(resultColor(lib.serverResult), lib.serverResult);
        }
        if (!lib.localResult.isEmpty() && lib.canRetryLocal()) {
            drawRetryRow("本地新路径", "##rm_retry_local", retryLocalBuf, "重试本地", true, lib, ready);
        }
        if (!lib.serverResult.isEmpty() && lib.canRetryServer()) {
            drawRetryRow("服务器新路径", "##rm_retry_server", retryServerBuf, "重试服务器", false, lib, ready);
        }
    }

    private static void drawRetryRow(
            String hint,
            String id,
            ImString buf,
            String btnLabel,
            boolean localOnly,
            RemoteLibrary lib,
            boolean ready) {
        float availW = ImGui.getContentRegionAvailX();
        float btnW = 88f;
        float inputW = Math.max(80f, availW - btnW - 4f);
        if (!ready) {
            ImGui.beginDisabled(true);
        }
        try {
            ImGui.pushStyleVar(ImGuiStyleVar.FrameBorderSize, 1f);
            try {
                ImGui.setNextItemWidth(inputW);
                ImGui.inputTextWithHint(id, hint, buf);
            } finally {
                ImGui.popStyleVar();
            }
            ImGui.sameLine(0f, 4f);
            String targetPath = buf.get().strip();
            if (EditorWidgets.actionButton(btnLabel + id + "_btn", btnW, ready && !targetPath.isEmpty())) {
                lib.retry(localOnly, targetPath);
            }
        } finally {
            if (!ready) {
                ImGui.endDisabled();
            }
        }
    }

    private void drawDeleteModal(RemoteLibrary lib) {
        if (ImGui.beginPopupModal(DELETE_POPUP_ID, ImGuiWindowFlags.AlwaysAutoResize)) {
            try {
                String path = lib.selected == null ? "" : lib.selected.path();
                EditorWidgets.textWrappedColored(EditorWidgets.COL_TEXT_PRIMARY, "确定要永久删除以下蓝图吗？");
                EditorWidgets.textColored(EditorWidgets.COL_WARNING, path);
                ImGui.spacing();

                ImGui.pushStyleColor(ImGuiCol.Button, EditorWidgets.COL_DANGER);
                try {
                    if (ImGui.button("确认删除##rm_del_yes", 104f, 32f)) {
                        lib.delete();
                        ImGui.closeCurrentPopup();
                    }
                } finally {
                    ImGui.popStyleColor();
                }
                ImGui.sameLine(0f, 8f);
                if (ImGui.button("取消##rm_del_no", 84f, 32f)) {
                    ImGui.closeCurrentPopup();
                }
            } finally {
                ImGui.endPopup();
            }
        }
    }

    private void applySearch(RemoteLibrary lib) {
        lib.query = searchBuf.get().strip();
        lastSyncedQuery = lib.query;
        lib.refresh(0);
    }

    private static boolean hasSaveSection(RemoteLibrary lib) {
        return hasAnySaveDest(lib, false)
                || (lib.selected != null && !lib.selected.folder() && hasAnySaveDest(lib, true))
                || !lib.localResult.isEmpty()
                || !lib.serverResult.isEmpty();
    }

    private static boolean hasAnySaveDest(RemoteLibrary lib, boolean fromSelection) {
        for (String d : DESTS) {
            if (lib.canSave(d, fromSelection)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sourceTab(String label, boolean active, boolean enabled) {
        if (!enabled) {
            ImGui.beginDisabled(true);
        }
        ImGui.pushStyleColor(ImGuiCol.Button, active ? EditorWidgets.COL_ACCENT_SOFT : EditorWidgets.COL_RAISED_BG);
        try {
            return ImGui.button(label, 0f, 32f) && enabled;
        } finally {
            ImGui.popStyleColor();
            if (!enabled) {
                ImGui.endDisabled();
            }
        }
    }

    private static String combinePath(String folder, String name) {
        String f = folder == null ? "" : folder.strip().replace('\\', '/');
        String n = name == null ? "" : name.strip().replace('\\', '/');
        while (f.startsWith("/")) f = f.substring(1);
        while (f.endsWith("/")) f = f.substring(0, f.length() - 1);
        while (n.startsWith("/")) n = n.substring(1);
        if (n.isEmpty()) {
            return "";
        }
        return f.isEmpty() ? n : f + "/" + n;
    }

    private static int resultColor(String result) {
        if (result.contains("失败")) return EditorWidgets.COL_DANGER;
        if (result.contains("处理中")) return EditorWidgets.COL_WARNING;
        return EditorWidgets.COL_SUCCESS;
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
