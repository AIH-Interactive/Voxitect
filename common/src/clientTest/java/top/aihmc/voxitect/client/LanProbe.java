// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** The test mixin restricts the shared world to loopback and suppresses LAN discovery. */
public final class LanProbe extends RemoteProbe {
    private static final String SYNC = System.getenv("VOXITECT_PAIR_SYNC");

    public static int port() {
        return SYNC == null ? 0 : Integer.parseInt(System.getenv("VOXITECT_LAN_PORT"));
    }

    public static boolean ready(Minecraft client) {
        if (SYNC == null) return true;
        if (!Files.isRegularFile(Path.of(SYNC, "guest-ready"))) return false;
        require(client.getConnection().getOnlinePlayers().size() == 2, "LAN guest disconnected");
        var guest = client.getConnection().getPlayerInfo("VoxitectGuest");
        require(guest != null && !guest.getProfile().getId().equals(client.player.getUUID()), "LAN identities");
        return true;
    }

    public static void finished() {
        if (SYNC != null) mark("host-edited");
    }

    public static boolean acknowledged() {
        return SYNC == null || Files.isRegularFile(Path.of(SYNC, "guest-done"));
    }

    private static void mark(String name) {
        try {
            Files.createFile(Path.of(SYNC, name));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @Override
    protected boolean advance(Minecraft client, RemoteEditor editor) {
        require(client.getConnection().getOnlinePlayers().size() == 2, "Missing LAN host");
        require(editor.box == null && !editor.hasDraft() && !editor.allowed("history.reverse")
                && !editor.allowed("admin") && !editor.allowed("region.set"), "Host state leaked to LAN guest");
        if (step == 0) {
            System.out.println("LAN_JOIN " + client.player.getUUID() + " peers=2");
            capture(client, "guest");
            mark("guest-ready");
            next(2);
            return false;
        }
        if (!Files.isRegularFile(Path.of(SYNC, "host-edited"))) return false;
        require(!editor.timeline.available() && editor.timeline.page == null, "Host history visible");
        mark("guest-done");
        System.out.println("LAN_GUEST PASS no client WorldEdit, no shared selection or history");
        return true;
    }
}
