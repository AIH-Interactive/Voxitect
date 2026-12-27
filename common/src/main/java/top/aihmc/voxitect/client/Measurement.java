// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import com.sk89q.worldedit.math.BlockVector3;
import top.aihmc.voxitect.world.Box;

import java.util.ArrayList;
import java.util.List;

record Measurement(BlockVector3 delta, double direct, double length, long manhattan, Box bounds,
                   List<Double> segments) {
    static Measurement of(List<BlockVector3> points) {
        var start = points.get(0);
        var previous = start;
        var low = start;
        var high = start;
        double total = 0;
        long manhattan = 0;
        var lengths = new ArrayList<Double>();
        for (int i = 1; i < points.size(); i++) {
            var next = points.get(i);
            double distance = previous.toVector3().distance(next.toVector3());
            lengths.add(distance);
            total += distance;
            var step = next.subtract(previous);
            manhattan += Math.abs(step.getX()) + Math.abs(step.getY()) + Math.abs(step.getZ());
            low = low.getMinimum(next);
            high = high.getMaximum(next);
            previous = next;
        }
        return new Measurement(previous.subtract(start), previous.toVector3().distance(start.toVector3()),
                total, manhattan, new Box(low, high), List.copyOf(lengths));
    }
}
