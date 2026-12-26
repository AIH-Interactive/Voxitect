package top.aihmc.voxitect.world;

import com.sk89q.worldedit.math.BlockVector3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BrushExpressionTest {
    private final BrushExpression.Input input = new BrushExpression.Input(
            BlockVector3.at(-3, -2, 4), BlockVector3.at(0, -2, 0), 5, 0.61);

    private double evaluate(String text) {
        return BrushExpression.compile(text).get(input);
    }

    @Test
    void lazyBranchesCanChooseTwoMaterialsOrSkip() {
        assertEquals(-1, evaluate("d<=r && (y<0 || x>0) ? noise > .5 ? -1 : 1 : 0"));
        assertEquals(0, evaluate("dy != 0 && 1/dy > 1"));
        assertEquals(1, evaluate("!dy ? 1 : sqrt(-1)"));
        assertEquals(0, evaluate("x % 2 == 0 ? 1 : 0"));
    }

    @Test
    void precedenceAndLocalCoordinatesAreWellDefined() {
        assertEquals(5, evaluate("sqrt(dx * dx + dz * dz)"));
        assertEquals(4, evaluate("10 - 2 * 2 - 2"));
        assertEquals(7, evaluate("min(abs(x), 5) + max(floor(n), ceil(3.2))"));
        assertEquals(1, evaluate("sin(pi/2)"), 1e-10);
        assertEquals(0, evaluate("1 + 2*3 != 7 || 2 <= 1"));
    }

    @Test
    void rejectsUnknownSyntaxInvalidNumbersAndExcessiveWork() {
        for (var s : new String[]{"", "1 2", "x.y", "new File(0)", "System.exit(0)", "load('a')",
                "1+", "1/0", "1%0", "sqrt(-1)", "1.0.0", "1 ? 2", "(x", "a=1", "x;0", "min(3)",
                "!".repeat(30) + "1", "1+".repeat(129) + "1", "0".repeat(513)}) {
            assertThrows(IllegalArgumentException.class, () -> evaluate(s), s);
        }
    }
}
