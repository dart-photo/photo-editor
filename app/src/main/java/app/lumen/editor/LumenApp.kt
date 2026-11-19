package app.lumen.editor

import android.app.Application
import app.lumen.editor.data.DraftStore

class LumenApp : Application() {
    val drafts: DraftStore by lazy { DraftStore(this) }
}
