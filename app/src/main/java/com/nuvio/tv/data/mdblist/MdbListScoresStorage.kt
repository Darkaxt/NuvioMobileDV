package com.nuvio.tv.data.mdblist

import android.content.Context
import android.util.AtomicFile
import java.io.File

internal const val SCORES_LOG_TAG = "MdbListScores"

/** Small documents by name, shared by all profiles. Called from background threads only. */
internal interface MdbListScoresStorage {
    fun read(name: String): String?
    fun write(name: String, value: String)

    /** Only for the owner of [name], under the lock of its writes, so that none of them comes after it. */
    fun clear(name: String)

    companion object {
        const val TITLES = "nuvio_mdblist_scores"
        const val QUOTA = "nuvio_mdblist_quota"
        const val SERVER_TITLES = "nuvio_server_title_numbers"
    }
}

/** One file per document; an interrupted write leaves the one before. */
internal class FileMdbListScoresStorage(private val context: Context) : MdbListScoresStorage {
    private val directory by lazy {
        File(context.filesDir, "mdblist_cache").also {
            // The ratings of versions before 1.1.1.5, which had no account and no age rating.
            File(it, "ratings_v1.json").delete()
        }
    }

    override fun read(name: String): String? {
        val file = file(name)
        return if (file.baseFile.exists()) file.readFully().decodeToString() else null
    }

    override fun write(name: String, value: String) {
        directory.mkdirs()
        val file = file(name)
        val stream = file.startWrite()
        try {
            stream.write(value.encodeToByteArray())
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    override fun clear(name: String) = file(name).delete()

    private fun file(name: String) = AtomicFile(File(directory, "$name.json"))
}
