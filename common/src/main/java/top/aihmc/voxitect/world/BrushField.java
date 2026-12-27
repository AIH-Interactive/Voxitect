// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.noise.PerlinNoise;

import net.minecraft.util.Mth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stable samples in world space. The same seed and positions produce the same brush. */
final class BrushField {
    record Touch(BlockVector3 center, double weight, double distance) {}

    private final PerlinNoise perlin = new PerlinNoise();
    private final int seed;
    private final double scale;

    BrushField(int seed, int scale) {
        if (scale < 1 || scale > 1024) {
            throw new IllegalArgumentException("噪声尺度为 1 到 1024 格");
        }
        this.seed = seed;
        this.scale = scale;
        perlin.setSeed(seed);
        perlin.setFrequency(1.0 / scale);
        perlin.setOctaveCount(3);
    }

    double noise(BlockVector3 p) {
        return perlin.noise(p.toVector3().add(0.5, 0.5, 0.5));
    }

    double roll(BlockVector3 p) {
        return sample(p.getX(), p.getY(), p.getZ(), 0);
    }

    private double sample(int x, int y, int z, int channel) {
        long v = x * 0x9e3779b97f4a7c15L + y * 0xd1b54a32d192ed03L + z * 0x94d049bb133111ebL
                + seed * 0x632be59bd9b4e019L + channel * 0x8cb92baa3f3d8dd7L;
        v = (v ^ (v >>> 30)) * 0xbf58476d1ce4e5b9L;
        v = (v ^ (v >>> 27)) * 0x94d049bb133111ebL;
        return ((v ^ (v >>> 31)) >>> 11) * 0x1.0p-53;
    }

    /** Difference of the nearest two Voronoi site distances, in cell units. */
    double edge(BlockVector3 p, boolean flat) {
        double x = p.getX() / scale;
        double y = flat ? 0 : p.getY() / scale;
        double z = p.getZ() / scale;
        int cx = (int) Math.floor(x);
        int cy = (int) Math.floor(y);
        int cz = (int) Math.floor(z);
        double first = Double.POSITIVE_INFINITY;
        double second = first;
        for (int i = cx - 1; i <= cx + 1; i++) {
            for (int j = flat ? 0 : cy - 1; j <= (flat ? 0 : cy + 1); j++) {
                for (int k = cz - 1; k <= cz + 1; k++) {
                    double dx = i + sample(i, j, k, 1) - x;
                    double dy = flat ? 0 : j + sample(i, j, k, 2) - y;
                    double dz = k + sample(i, j, k, 3) - z;
                    double d = dx * dx + dy * dy + dz * dz;
                    if (d < first) {
                        second = first;
                        first = d;
                    } else if (d < second) {
                        second = d;
                    }
                }
            }
        }
        return Math.sqrt(second) - Math.sqrt(first);
    }

    static double along(BlockVector3 p, BlockVector3 a, BlockVector3 b) {
        var line = b.subtract(a);
        double lengthSq = line.dot(line);
        return lengthSq == 0 ? 0 : Mth.clamp(p.subtract(a).dot(line) / lengthSq, 0, 1);
    }

    static List<BlockVector3> stamps(List<BlockVector3> path, int spacing) {
        var line = Cells.stroke(path);
        var stamps = new ArrayList<BlockVector3>();
        for (var p : line.members()) {
            if (stamps.isEmpty() || p.distanceSq(stamps.get(stamps.size() - 1)) >= spacing * spacing) {
                stamps.add(p);
            }
        }
        if (!stamps.get(stamps.size() - 1).equals(path.get(path.size() - 1))) {
            stamps.add(path.get(path.size() - 1));
        }
        return stamps;
    }

    static Map<BlockVector3, Touch> coverage(List<BlockVector3> points, int radius, int spacing, int soft,
                                             boolean horizontal) {
        var centers = stamps(points, spacing);
        int width = 2 * radius + 1;
        int halfHeight = horizontal ? 0 : radius;
        if ((long) centers.size() * width * width * (halfHeight * 2 + 1) > 8_388_608L) {
            throw new IllegalArgumentException("笔迹采样过多，请缩小半径或增加间距");
        }
        var result = new LinkedHashMap<BlockVector3, Touch>();
        for (var center : centers) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    for (int y = -halfHeight; y <= halfHeight; y++) {
                        int sq = x * x + y * y + z * z;
                        if (sq > radius * radius) {
                            continue;
                        }
                        var p = center.add(x, y, z);
                        if (horizontal) {
                            p = p.withY(0);
                        }
                        var previous = result.get(p);
                        double distance = Math.sqrt(sq);
                        if (previous == null || distance < previous.distance) {
                            double weight = soft == 0 ? 1 : Math.min(1, (1 - distance / (radius + 0.5)) * 100 / soft);
                            result.put(p, new Touch(center, weight, distance));
                            Edits.checkLimit(-1, result.size());
                        }
                    }
                }
            }
        }
        return result;
    }
}
