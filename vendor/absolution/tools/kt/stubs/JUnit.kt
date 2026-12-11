// Tiny JUnit stand-in so maginx/src/test/.../LinuxTest.kt compiles and runs in tools/kt/check.sh.
package org.junit

@Target(AnnotationTarget.FUNCTION) @Retention(AnnotationRetention.RUNTIME) annotation class Test

object Assert {
    @JvmStatic fun assertEquals(expected: Any?, actual: Any?) { if (expected != actual) throw AssertionError("expected <$expected> but was <$actual>") }
    @JvmStatic fun assertEquals(msg: String?, expected: Any?, actual: Any?) { if (expected != actual) throw AssertionError("$msg: expected <$expected> but was <$actual>") }
    @JvmStatic fun assertTrue(c: Boolean) { if (!c) throw AssertionError("expected true") }
    @JvmStatic fun assertTrue(msg: String?, c: Boolean) { if (!c) throw AssertionError(msg ?: "expected true") }
    @JvmStatic fun assertFalse(c: Boolean) { if (c) throw AssertionError("expected false") }
    @JvmStatic fun assertFalse(msg: String?, c: Boolean) { if (c) throw AssertionError(msg ?: "expected false") }
    @JvmStatic fun assertNull(v: Any?) { if (v != null) throw AssertionError("expected null but was <$v>") }
    @JvmStatic fun assertNotNull(v: Any?) { if (v == null) throw AssertionError("expected not null") }
}
