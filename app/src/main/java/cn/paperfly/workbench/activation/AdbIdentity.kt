package cn.paperfly.workbench.activation

import android.content.Context
import android.util.AtomicFile
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Arrays

/** One application-private identity, atomically stored with no backup or external export. */
internal class AdbIdentity private constructor(
    @JvmField val key: PrivateKey,
    @JvmField val certificate: X509Certificate,
) {
    companion object {
        @JvmStatic
        @Synchronized
        @Throws(Exception::class)
        fun load(context: Context): AdbIdentity {
            val file = AtomicFile(File(context.noBackupFilesDir, "wireless-adb-identity.bin"))
            if (file.baseFile.exists()) {
                DataInputStream(file.openRead()).use { input ->
                    if (input.readInt() != 1) throw IOException("无线激活密钥格式不支持")
                    val encodedKey = read(input)
                    val encodedCertificate = read(input)
                    try {
                        return AdbIdentity(
                            KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(encodedKey)),
                            CertificateFactory.getInstance("X.509")
                                .generateCertificate(ByteArrayInputStream(encodedCertificate)) as X509Certificate,
                        )
                    } finally {
                        Arrays.fill(encodedKey, 0.toByte())
                    }
                }
            }
            val generator = KeyPairGenerator.getInstance("RSA")
            generator.initialize(2048, SecureRandom())
            val pair = generator.generateKeyPair()
            val now = System.currentTimeMillis()
            val name = X500Name("CN=OpenWorkbench")
            val cert = JcaX509v3CertificateBuilder(
                name, BigInteger(128, SecureRandom()).setBit(0),
                Date(now - 86400000L), Date(now + 10L * 365 * 86400000), name, pair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private)).encoded
            val privateBytes = pair.private.encoded
            var out: FileOutputStream? = null
            try {
                out = file.startWrite()
                DataOutputStream(out).apply {
                    writeInt(1)
                    writeInt(privateBytes.size)
                    write(privateBytes)
                    writeInt(cert.size)
                    write(cert)
                    flush()
                }
                file.finishWrite(out)
                out = null
            } finally {
                if (out != null) file.failWrite(out)
                Arrays.fill(privateBytes, 0.toByte())
            }
            return AdbIdentity(
                pair.private,
                CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(cert)) as X509Certificate,
            )
        }

        @Throws(IOException::class)
        private fun read(input: DataInputStream): ByteArray {
            val size = input.readInt()
            if (size < 1 || size > 16384) throw IOException("无线激活密钥文件损坏，请保留文件并重新安装修复版本")
            val bytes = ByteArray(size)
            input.readFully(bytes)
            return bytes
        }
    }
}
