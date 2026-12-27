// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.entity.Player;
import com.sk89q.worldedit.extension.input.ParserContext;
import com.sk89q.worldedit.session.request.Request;
import com.sk89q.worldedit.world.World;

import java.util.Objects;

/** Short-lived view of the WorldEdit actor in the server's current dimension. */
public record EditContext(Player actor, String dimension, Edits edits) {
    public EditContext {
        Objects.requireNonNull(actor);
        Objects.requireNonNull(dimension);
        Objects.requireNonNull(edits);
    }

    public World world() {
        return actor.getWorld();
    }

    public LocalSession session() {
        return WorldEdit.getInstance().getSessionManager().get(actor);
    }

    public EditSession open() {
        var session = session();
        if (session.hasWorldOverride() && !world().equals(session.getWorldOverride())) {
            throw new IllegalStateException("WorldEdit 正在操作其他维度，请先清除世界覆盖");
        }
        Request.applyIfPresent(request -> request.setSession(session));
        return session.createEditSession(actor);
    }

    public ParserContext parser(EditSession edit) {
        var parser = new ParserContext();
        parser.setWorld(world());
        parser.setActor(actor);
        parser.setSession(session());
        parser.setExtent(edit);
        parser.setRestricted(true);
        parser.setTryLegacy(false);
        return parser;
    }

    public record Info(String dimension, boolean hasSession, long selectedVolume) {}

    public Info inspect() throws IncompleteRegionException {
        LocalSession existing = WorldEdit.getInstance().getSessionManager().getIfPresent(actor);
        // Calling getRegionSelector for a different dimension can clear the existing selection.
        long volume = existing != null && existing.isSelectionDefined(world())
                ? existing.getSelection(world()).getVolume() : 0;
        return new Info(dimension, existing != null, volume);
    }
}
