// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PathSurfaceTest {
    private static PathCurve.Node at(int x, int y, int z) {
        return new PathCurve.Node(BlockVector3.at(x, y, z), 2, 0, "");
    }

    @Test
    void bundledFontProducesChineseLetteringWithoutWindowsFonts() {
        var sign = new PathOps.Lettering("南门 09", "Noto Sans SC", 20, 0, false);
        assertFalse(PathSurface.text(BlockVector3.ZERO, sign).isEmpty());
    }

    @Test
    void flatBezierPatchAndTriangleFanHaveNoInteriorHoles() {
        var a = at(-4, 0, 0);
        var b = at(4, 0, 0);
        var c = at(-4, 0, 5);
        var d = at(4, 0, 5);
        var patch = PathSurface.patch(List.of(a, b, c, d), 2);
        assertEquals(54, patch.size());
        assertEquals(patch, PathSurface.triangles(List.of(a, b, d, c), true, false));
        assertEquals(patch, PathSurface.triangles(List.of(a, b, c, d), false, false));
        assertThrows(IllegalArgumentException.class, () -> PathSurface.patch(List.of(a, b, c, d), 3));
    }

    @Test
    void letterRasterUsesLowerLeftOriginAndRotatesWithoutStretching() {
        var origin = BlockVector3.at(-5, 13, -3);
        var glyphs = PathSurface.text(origin, new PathOps.Lettering("Road", "Dialog", 14, 0, false));
        var rotated = PathSurface.text(origin, new PathOps.Lettering("Road", "Dialog", 14, 1, false));
        var flat = PathSurface.text(origin, new PathOps.Lettering("Road", "Dialog", 14, 0, true));
        var larger = PathSurface.text(origin, new PathOps.Lettering("Road", "Dialog", 28, 0, false));
        assertFalse(glyphs.isEmpty());
        assertTrue(larger.size() > glyphs.size());
        assertEquals(glyphs.size(), rotated.size());
        assertEquals(glyphs.size(), flat.size());
        assertTrue(glyphs.stream().allMatch(p -> p.getX() >= origin.getX() && p.getY() >= origin.getY() && p.getZ() == origin.getZ()));
        assertTrue(rotated.stream().allMatch(p -> p.getZ() >= origin.getZ() && p.getX() == origin.getX()));
        assertTrue(flat.stream().allMatch(p -> p.getZ() <= origin.getZ() && p.getY() == origin.getY()));
    }

    @Test
    void sweptSectionsAndLathePreserveHollowSpace() {
        var a = at(0, 0, 0);
        var b = at(0, 0, 6);
        var samples = PathCurve.sample(List.of(a, b), PathCurve.Kind.DDA, false, 10);
        var center = BlockVector3.at(0, 0, 3);
        assertTrue(PathMesh.tube(samples, false, false).containsKey(center));
        assertFalse(PathMesh.tube(samples, false, true).containsKey(center));
        assertFalse(PathMesh.tube(samples, true, true).containsKey(center));
        assertFalse(PathSurface.superquadric(a, b, 20, true).contains(a.position()));
        var spin = PathSurface.lathe(List.of(a, at(3, 0, 0), at(3, 4, 0)), 360);
        assertFalse(spin.contains(a.position()));
        assertTrue(spin.contains(BlockVector3.at(0, 4, -3)));
        assertTrue(spin.contains(BlockVector3.at(3, 2, 0)));
    }
}
