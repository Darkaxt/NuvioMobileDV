package com.nuvio.app.testing

import android.os.Build
import android.util.AtomicFile
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * Host-test-only shadow (registered in robolectric.properties).
 *
 * Under Robolectric, AtomicFile.rename (API 30+) commits a write with java.io.File.renameTo.
 * On Android that becomes rename(2), which atomically replaces an existing target. On a
 * Windows JVM, renameTo refuses to overwrite an existing file, so AtomicFile logs
 * "Failed to rename" and the second and later writes of a file are silently lost.
 * This shadow gives the host the device's replace-on-rename semantics.
 */
@Implements(AtomicFile::class)
class ShadowPosixRenameAtomicFile {
    companion object {
        @JvmStatic
        @Implementation(minSdk = Build.VERSION_CODES.R)
        fun rename(source: File, target: File) {
            if (target.isDirectory) target.delete()
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        }
    }
}
