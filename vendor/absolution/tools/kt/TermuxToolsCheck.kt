// Local check: runs TermuxToolsTest.kt (the /termux console's extractor + catalog) via reflection.
var failed2 = 0
fun check2(c: Boolean, what: String) { println((if (c) "  ✅ " else "  ❌ ") + what); if (!c) failed2++ }

fun main() {
    println("TermuxToolsTest (JUnit file, via reflection)")
    val cls = Class.forName("com.absolute.maginx.TermuxToolsTest")
    for (m in cls.declaredMethods.filter { it.isAnnotationPresent(org.junit.Test::class.java) }.sortedBy { it.name }) {
        try { m.invoke(cls.getDeclaredConstructor().newInstance()); check2(true, m.name) }
        catch (e: java.lang.reflect.InvocationTargetException) { check2(false, m.name + " → " + e.targetException.message) }
    }
    if (failed2 > 0) { println("TERMUX CHECK FAILED ($failed2)"); kotlin.system.exitProcess(1) }
    println("Termux console checks OK")
}
