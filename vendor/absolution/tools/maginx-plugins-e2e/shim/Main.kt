@file:OptIn(kotlinx.coroutines.InternalCoroutinesApi::class)
package shim
import kotlinx.coroutines.*
import kotlinx.coroutines.internal.MainDispatcherFactory
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext
val mainExec = Executors.newSingleThreadExecutor { r -> Thread(r, "main-ui").apply { isDaemon = true } }
class TestMain : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher get() = this
    override fun dispatch(context: CoroutineContext, block: Runnable) { mainExec.execute(block) }
}
class TestMainFactory : MainDispatcherFactory {
    override val loadPriority = Int.MAX_VALUE
    override fun createDispatcher(allFactories: List<MainDispatcherFactory>): MainCoroutineDispatcher = TestMain()
}
