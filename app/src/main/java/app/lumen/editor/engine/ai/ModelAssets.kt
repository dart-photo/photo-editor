package app.lumen.editor.engine.ai

import app.lumen.editor.data.ModelStore
import com.google.mediapipe.tasks.core.BaseOptions
import java.nio.channels.FileChannel

/** MediaPipe base options for a model that is either bundled in assets or imported into the [ModelStore]. */
internal object ModelAssets {
    fun baseOptions(store: ModelStore, name: String): BaseOptions {
        val builder = BaseOptions.builder()
        val imported = store.file(name)
        when {
            store.isBundled(name) -> builder.setModelAssetPath("models/$name")
            // tasks-vision 1.2.2 takes a direct buffer (the file mapped read-only), so a 16 MB model is not copied onto the heap.
            imported != null -> builder.setModelAssetBuffer(
                imported.inputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY, 0, it.size()) },
            )
            else -> error("model $name is not installed")
        }
        return builder.build()
    }
}
