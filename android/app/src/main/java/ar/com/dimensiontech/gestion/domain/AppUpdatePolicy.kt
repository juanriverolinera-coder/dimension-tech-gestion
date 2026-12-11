package ar.com.dimensiontech.gestion.domain

import ar.com.dimensiontech.gestion.data.remote.AppVersion
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

object AppUpdatePolicy {
    private const val maxSize = 150L * 1024 * 1024

    fun newerVersion(installed: Int, active: AppVersion?): AppVersion? =
        active?.takeIf {
            it.versionCode > installed && it.sizeBytes in 1..maxSize && it.sha256.matches(Regex("[a-f0-9]{64}"))
        }

    fun copyVerified(input: InputStream, output: OutputStream, version: AppVersion) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            check(total <= version.sizeBytes && total <= maxSize) { "El tamaño del APK no coincide con la versión publicada." }
            digest.update(buffer, 0, read)
            output.write(buffer, 0, read)
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(total == version.sizeBytes && sha256 == version.sha256) { "El APK descargado está incompleto o fue modificado." }
    }
}
