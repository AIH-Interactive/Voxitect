// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

/** Integer block coordinates, validated independently on each side of the connection. */
public record Cell(int x, int y, int z) {
    public Cell {
        if (x <= -30_000_000 || x >= 30_000_000 || z <= -30_000_000 || z >= 30_000_000
                || y < -65_536 || y > 65_535) {
            throw new IllegalArgumentException("坐标超出范围");
        }
    }

    public static Cell parse(String text) {
        if (text.length() <= 32) {
            var parts = text.split(",", -1);
            if (parts.length == 3) {
                try {
                    return new Cell(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
                } catch (NumberFormatException invalid) {
                    throw new IllegalArgumentException("坐标应为整数", invalid);
                }
            }
        }
        throw new IllegalArgumentException("需要 X,Y,Z 坐标");
    }

    public Cell offset(int dx, int dy, int dz) {
        return new Cell(x + dx, y + dy, z + dz);
    }

    public Bounds to(Cell other) {
        return new Bounds(new Cell(Math.min(x, other.x), Math.min(y, other.y), Math.min(z, other.z)),
                new Cell(Math.max(x, other.x), Math.max(y, other.y), Math.max(z, other.z)));
    }

    @Override
    public String toString() {
        return x + "," + y + "," + z;
    }

    public record Bounds(Cell min, Cell max) {
        public Bounds {
            if (min.x > max.x || min.y > max.y || min.z > max.z) {
                throw new IllegalArgumentException("无效的选区范围");
            }
        }

        public int width() {
            return max.x - min.x + 1;
        }

        public int height() {
            return max.y - min.y + 1;
        }

        public int length() {
            return max.z - min.z + 1;
        }

        public long volume() {
            long area = (long) width() * length();
            return area > Long.MAX_VALUE / height() ? Long.MAX_VALUE : area * height();
        }

        public boolean contains(Cell p) {
            return p.x >= min.x && p.y >= min.y && p.z >= min.z
                    && p.x <= max.x && p.y <= max.y && p.z <= max.z;
        }

        public Bounds offset(int dx, int dy, int dz) {
            return new Bounds(min.offset(dx, dy, dz), max.offset(dx, dy, dz));
        }
    }
}
