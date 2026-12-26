package top.aihmc.voxitect.world;

import com.sk89q.worldedit.IncompleteRegionException;
import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.entity.Player;
import com.sk89q.worldedit.world.World;

import java.util.Objects;

/** Short-lived view of the WorldEdit actor in the server's current dimension. */
public record EditContext(Player actor, String dimension) {
    public EditContext {
        Objects.requireNonNull(actor);
        Objects.requireNonNull(dimension);
    }

    public World world() {
        return actor.getWorld();
    }

    public LocalSession session() {
        return WorldEdit.getInstance().getSessionManager().get(actor);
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
