// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import top.aihmc.voxitect.protocol.Cell;
import java.util.List;

record RemoteMeasurement(String delta, double direct, double length, long manhattan, Cell.Bounds bounds) {
    private static double distance(Cell a, Cell b) {
        return Math.hypot(Math.hypot(a.x() - b.x(), a.z() - b.z()), a.y() - b.y());
    }

    static RemoteMeasurement of(List<Cell> points) {
        var start = points.get(0);
        var previous = start;
        var low = start;
        var high = start;
        double total = 0;
        long manhattan = 0;
        for (var next : points) {
            total += distance(previous, next);
            manhattan += Math.abs(next.x() - previous.x()) + Math.abs(next.y() - previous.y())
                    + Math.abs(next.z() - previous.z());
            low = low.to(next).min();
            high = high.to(next).max();
            previous = next;
        }
        String delta = (previous.x() - start.x()) + ", " + (previous.y() - start.y()) + ", " + (previous.z() - start.z());
        return new RemoteMeasurement(delta, distance(start, previous), total, manhattan, low.to(high));
    }
}
