package com.ldstudio.micarassistant.core

import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

open class BackupException(message: String) : Exception(message)

/** ZIP 已加密但未输入密码 */
class BackupPasswordRequiredException : BackupException("压缩包已加密，请输入解压密码")

/** ZIP 密码错误 */
class BackupWrongPasswordException : BackupException("解压密码错误，请重试")

/** ZIP 内容损坏、为空或不支持 */
class BackupFormatException(message: String) : BackupException(message)

/**
 * 备份包编解码：
 * - 导出：把与网页版兼容的 JSON 压缩为 zip；密码非空时使用 AES-256 加密，留空仅普通压缩。
 * - 导入：兼容旧版纯 JSON 与 zip；加密 zip 需要密码，错误密码给出明确异常。
 */
object BackupArchive {
    private const val JSON_ENTRY = "micar-backup.json"
    private const val MAX_UNPACK_BYTES = 64 * 1024 * 1024
    private const val ZIP_MAGIC_1 = 0x50
    private const val ZIP_MAGIC_2 = 0x4B

    fun isZip(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        if ((bytes[0].toInt() and 0xFF) != ZIP_MAGIC_1 || (bytes[1].toInt() and 0xFF) != ZIP_MAGIC_2) return false
        val third = bytes[2].toInt() and 0xFF
        // local file header(3)、empty archive(5)、spanned(7)
        return third == 3 || third == 5 || third == 7
    }

    fun pack(json: String, password: String? = null): ByteArray {
        val pwd = password?.takeIf { it.isNotBlank() }
        val params = ZipParameters().apply {
            fileNameInZip = JSON_ENTRY
            compressionMethod = CompressionMethod.DEFLATE
            if (pwd != null) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, pwd?.toCharArray()).use { zos ->
            zos.putNextEntry(params)
            zos.write(json.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    fun unpack(bytes: ByteArray, password: String? = null): String {
        if (!isZip(bytes)) {
            if (bytes.isEmpty()) throw BackupFormatException("备份文件为空")
            return bytes.toString(Charsets.UTF_8)
        }
        val tmp = File.createTempFile("micar-backup-", ".zip")
        try {
            tmp.writeBytes(bytes)
            val probe = ZipFile(tmp)
            if (!probe.isValidZipFile) throw BackupFormatException("压缩包损坏或格式不受支持")
            val encrypted = probe.isEncrypted
            val pwd = password?.takeIf { it.isNotBlank() }
            if (encrypted && pwd == null) throw BackupPasswordRequiredException()
            val headers = probe.fileHeaders.filter { !it.isDirectory }
            if (headers.isEmpty()) throw BackupFormatException("压缩包内没有备份文件")
            val header = headers.firstOrNull { it.fileName.endsWith(".json", ignoreCase = true) } ?: headers.first()
            val zip = if (encrypted) ZipFile(tmp, pwd!!.toCharArray()) else probe
            val text = try {
                zip.getInputStream(header).use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_UNPACK_BYTES) throw BackupFormatException("备份解压后内容过大")
                        out.write(buf, 0, n)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            } catch (e: ZipException) {
                if (encrypted && isWrongPassword(e)) throw BackupWrongPasswordException()
                throw BackupFormatException("解压失败：${e.message ?: "压缩包损坏"}")
            } catch (e: IOException) {
                if (encrypted && isWrongPassword(e)) throw BackupWrongPasswordException()
                throw BackupFormatException("解压失败：${e.message ?: "压缩包损坏"}")
            }
            return text
        } finally {
            tmp.delete()
        }
    }

    private fun isWrongPassword(e: Throwable): Boolean {
        var cur: Throwable? = e
        while (cur != null) {
            if (cur is ZipException && cur.type == ZipException.Type.WRONG_PASSWORD) return true
            val msg = cur.message?.lowercase().orEmpty()
            if (msg.contains("password") || msg.contains("mac check") || msg.contains("bad padding")) return true
            cur = cur.cause
        }
        return false
    }
}
