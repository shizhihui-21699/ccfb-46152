package gov.msa.cert;

import java.util.ArrayList;
import java.util.List;

/**
 * 零依赖的极简测试运行器：不引入 JUnit，离线环境也能执行。
 * 测试类继承本类，构造器中用 {@link #test} 注册用例，main 调用 {@link #run}。
 */
public abstract class TestCase {

    private record NamedTest(String name, ThrowingBody body) {
    }

    /** 允许抛出任意受检异常的测试体。 */
    @FunctionalInterface
    public interface ThrowingBody {
        void run() throws Exception;
    }

    private final List<NamedTest> tests = new ArrayList<>();
    private int failures = 0;

    protected void test(String name, Runnable body) {
        tests.add(new NamedTest(name, body::run));
    }

    protected void testWithCase(String name, ThrowingBody body) {
        tests.add(new NamedTest(name, body));
    }

    public final int run() {
        System.out.println("---- " + getClass().getSimpleName() + " (" + tests.size() + " cases) ----");
        for (NamedTest named : tests) {
            try {
                named.body().run();
                System.out.println("  PASS " + named.name());
            } catch (AssertionError | Exception e) {
                failures++;
                System.out.println("  FAIL " + named.name() + " -> " + e.getMessage());
            }
        }
        return failures;
    }

    // ---- 断言 ----

    public void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    public void assertFalse(boolean condition, String message) {
        assertTrue(!condition, message);
    }

    public void assertEquals(Object expected, Object actual, String message) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new AssertionError(message + " | expected=<" + expected + "> actual=<" + actual + ">");
        }
    }

    public void assertEquals(long expected, long actual, String message) {
        if (expected != actual) {
            throw new AssertionError(message + " | expected=<" + expected + "> actual=<" + actual + ">");
        }
    }

    public void assertThrows(Class<? extends Throwable> expected, Runnable body, String message) {
        try {
            body.run();
        } catch (Throwable t) {
            if (expected.isInstance(t)) {
                return;
            }
            throw new AssertionError(message + " | 期望异常 " + expected.getSimpleName()
                    + " 但抛出 " + t.getClass().getSimpleName());
        }
        throw new AssertionError(message + " | 期望异常 " + expected.getSimpleName() + " 但未抛出");
    }
}
