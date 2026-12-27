// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.service;

import top.aihmc.voxitect.protocol.Cell;
import top.aihmc.voxitect.protocol.Message;
import top.aihmc.voxitect.protocol.PathPoints;
import top.aihmc.voxitect.protocol.Tool;

import java.util.List;

record Gesture(Tool tool, List<Cell> points, Message message) {
    static Gesture read(Engine engine, Session session, Message request) {
        var tool = Tool.parse(request.require("tool"));
        session.require(tool.permission);
        var points = PathPoints.decode(request.data());
        if (points.size() < tool.minimum) {
            throw new IllegalArgumentException(tool.label + "至少需要 " + tool.minimum + " 个点");
        }
        for (var point : points) engine.peer.check(point);
        return new Gesture(tool, points, request);
    }

    int number(String key, int fallback, int low, int high) {
        int value = Integer.parseInt(message.get(key, Integer.toString(fallback)));
        if (value < low || value > high) throw new IllegalArgumentException("参数 " + key + " 超出范围");
        return value;
    }

    boolean flag(String key) {
        return "true".equals(message.get(key, "false"));
    }

    String curve() {
        return message.get("curve", "line");
    }

    Cell first() {
        return points.get(0);
    }

    Cell last() {
        return points.get(points.size() - 1);
    }
}
