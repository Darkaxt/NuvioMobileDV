package com.nuvio.app.testing

import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * Host-test-only shadow (registered in robolectric.properties).
 *
 * androidx FileProvider decides whether a file lies under a configured root with
 * `file.startsWith(root + '/')`. Canonical paths on a Windows JVM use '\', so every
 * getUriForFile call throws there, although it works on Android where paths use '/'.
 * This shadow compares the paths with '/' separators, matching the device result.
 */
@Implements(className = "androidx.core.content.FileProvider\$SimplePathStrategy", isInAndroidSdk = false)
class ShadowForwardSlashFileProviderPaths {
    @Implementation
    fun belongsToRoot(filePath: String, rootPath: String): Boolean {
        val file = filePath.replace('\\', '/').trimEnd('/')
        val root = rootPath.replace('\\', '/').trimEnd('/')
        return file.startsWith("$root/")
    }
}
