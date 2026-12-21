package com.vitranslate.models

import android.content.Context
import java.io.File

/** Where model packs live on the phone: filesDir/models/<id>/, with a marker once complete. */
class ModelStore(context: Context) {
    private val root = File(context.filesDir, "models")

    fun dirFor(spec: ModelSpec): File = File(root, spec.id)

    fun path(spec: ModelSpec, file: String): String = File(dirFor(spec), file).absolutePath

    fun isInstalled(spec: ModelSpec): Boolean =
        File(dirFor(spec), COMPLETE_MARKER).exists() &&
            spec.files.all { File(dirFor(spec), it).length() > 0 } &&
            spec.dirs.all { File(dirFor(spec), it).list()?.isNotEmpty() == true }

    fun markInstalled(spec: ModelSpec) {
        File(dirFor(spec), COMPLETE_MARKER).writeText(spec.files.joinToString("\n"))
    }

    fun delete(spec: ModelSpec) {
        dirFor(spec).deleteRecursively()
    }

    companion object {
        const val COMPLETE_MARKER = ".complete"
    }
}
