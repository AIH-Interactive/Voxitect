// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.protocol;

import java.util.List;

/** A bounded arithmetic grammar. No host language, namespaced lookups, strings or callbacks. */
public final class BrushExpression {
    public record Input(Cell p, Cell center, double radius, double noise) {
        double dx() { return p.x() - center.x(); }
        double dy() { return p.y() - center.y(); }
        double dz() { return p.z() - center.z(); }
    }

    @FunctionalInterface
    public interface Value {
        double get(Input input);
    }

    private static final List<String> OPERATORS = List.of("&&", "||", "==", "!=", ">=", "<=",
            ">", "<", "+", "-", "*", "/", "%");
    private final String source;
    private int offset;
    private int terms;

    private BrushExpression(String source) {
        this.source = source;
    }

    public static Value compile(String text) {
        if (text.isBlank() || text.length() > 512) {
            throw new IllegalArgumentException("表达式需要 1–512 个字符");
        }
        var parser = new BrushExpression(text);
        var result = parser.expression(0, 0);
        parser.spaces();
        if (parser.offset != text.length()) {
            throw parser.invalid("存在未识别的内容");
        }
        return result;
    }

    private IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("表达式第 " + (offset + 1) + " 个字符 · " + reason);
    }

    private void spaces() {
        while (offset < source.length() && Character.isWhitespace(source.charAt(offset))) {
            offset++;
        }
    }

    private boolean take(String token) {
        spaces();
        if (!source.startsWith(token, offset)) {
            return false;
        }
        offset += token.length();
        return true;
    }

    private void require(String token) {
        if (!take(token)) {
            throw invalid("需要 " + token);
        }
    }

    private Value expression(int minimum, int depth) {
        if (depth > 24 || ++terms > 128) {
            throw invalid("表达式过于复杂，请缩短或减少嵌套");
        }
        Value left = primary(depth);
        while (true) {
            spaces();
            String operator = "";
            for (String candidate : OPERATORS) {
                if (source.startsWith(candidate, offset)) {
                    operator = candidate;
                    break;
                }
            }
            int level = switch (operator) {
                case "||" -> 1;
                case "&&" -> 2;
                case "==", "!=" -> 3;
                case "<", "<=", ">", ">=" -> 4;
                case "+", "-" -> 5;
                case "*", "/", "%" -> 6;
                default -> -1;
            };
            if (level < minimum) {
                break;
            }
            offset += operator.length();
            left = binary(operator, left, expression(level + 1, depth + 1));
        }
        if (minimum == 0 && take("?")) {
            Value test = left;
            Value yes = expression(0, depth + 1);
            require(":");
            Value no = expression(0, depth + 1);
            return v -> test.get(v) != 0 ? yes.get(v) : no.get(v);
        }
        return left;
    }

    private Value primary(int depth) {
        if (take("(")) {
            Value result = expression(0, depth + 1);
            require(")");
            return result;
        }
        if (take("-")) {
            Value operand = expression(7, depth + 1);
            return v -> -operand.get(v);
        }
        if (take("!")) {
            Value operand = expression(7, depth + 1);
            return v -> operand.get(v) == 0 ? 1 : 0;
        }
        if (offset >= source.length()) {
            throw invalid("需要数字、变量或括号");
        }
        int start = offset;
        while (offset < source.length() && (Character.isDigit(source.charAt(offset)) || source.charAt(offset) == '.')) {
            offset++;
        }
        if (offset > start) {
            try {
                double number = finite(Double.parseDouble(source.substring(start, offset)));
                return v -> number;
            } catch (NumberFormatException badNumber) {
                throw invalid("数字格式有误");
            }
        }
        while (offset < source.length() && Character.isLetter(source.charAt(offset))) {
            offset++;
        }
        String name = source.substring(start, offset);
        if (take("(")) {
            Value a = expression(0, depth + 1);
            Value b = take(",") ? expression(0, depth + 1) : null;
            require(")");
            if (b != null) {
                return switch (name) {
                    case "min" -> v -> Math.min(a.get(v), b.get(v));
                    case "max" -> v -> Math.max(a.get(v), b.get(v));
                    default -> throw invalid("仅 min 和 max 接受两个参数");
                };
            }
            return switch (name) {
                case "abs" -> v -> Math.abs(a.get(v));
                case "sin" -> v -> Math.sin(a.get(v));
                case "cos" -> v -> Math.cos(a.get(v));
                case "sqrt" -> v -> finite(Math.sqrt(a.get(v)));
                case "floor" -> v -> Math.floor(a.get(v));
                case "ceil" -> v -> Math.ceil(a.get(v));
                default -> throw invalid("没有这个单参数函数");
            };
        }
        return switch (name) {
            case "x" -> v -> v.p.x();
            case "y" -> v -> v.p.y();
            case "z" -> v -> v.p.z();
            case "dx" -> Input::dx;
            case "dy" -> Input::dy;
            case "dz" -> Input::dz;
            case "d" -> v -> Math.sqrt(v.dx() * v.dx() + v.dy() * v.dy() + v.dz() * v.dz());
            case "r" -> Input::radius;
            case "n", "noise" -> Input::noise;
            case "pi" -> v -> Math.PI;
            default -> throw invalid("未知变量，请检查坐标、距离或噪声名称");
        };
    }

    private static double finite(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("表达式产生无效数值，请检查除零、开方或溢出");
        }
        return value;
    }

    private static Value binary(String operator, Value a, Value b) {
        return switch (operator) {
            case "+" -> v -> finite(a.get(v) + b.get(v));
            case "-" -> v -> finite(a.get(v) - b.get(v));
            case "*" -> v -> finite(a.get(v) * b.get(v));
            case "/" -> v -> finite(a.get(v) / b.get(v));
            case "%" -> v -> finite(a.get(v) % b.get(v));
            case "==" -> v -> a.get(v) == b.get(v) ? 1 : 0;
            case "!=" -> v -> a.get(v) != b.get(v) ? 1 : 0;
            case ">" -> v -> a.get(v) > b.get(v) ? 1 : 0;
            case "<" -> v -> a.get(v) < b.get(v) ? 1 : 0;
            case ">=" -> v -> a.get(v) >= b.get(v) ? 1 : 0;
            case "<=" -> v -> a.get(v) <= b.get(v) ? 1 : 0;
            case "&&" -> v -> a.get(v) != 0 && b.get(v) != 0 ? 1 : 0;
            case "||" -> v -> a.get(v) != 0 || b.get(v) != 0 ? 1 : 0;
            default -> throw new IllegalArgumentException("不支持此运算");
        };
    }
}
