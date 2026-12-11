package android.util
object Log { @JvmStatic fun d(t: String, m: String): Int { println("LOG $t: $m"); return 0 }; @JvmStatic fun w(t: String, m: String): Int = d(t, m); @JvmStatic fun e(t: String, m: String): Int = d(t, m); @JvmStatic fun i(t: String, m: String): Int = d(t, m) }
