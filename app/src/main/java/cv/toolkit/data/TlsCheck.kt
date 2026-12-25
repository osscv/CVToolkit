package cv.toolkit.data

import android.annotation.SuppressLint
import android.net.http.X509TrustManagerExtensions
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PublicKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

data class CertificateDetails(
    val name: String,
    val organization: String?,
    val issuer: String,
    val subjectLine: String,
    val issuerLine: String,
    val validFrom: Long,
    val validUntil: Long,
    val version: Int,
    val serial: String,
    val signatureAlgorithm: String,
    val keyType: String,
    val keyBits: Int?,
    val names: List<String>,
    val sha256: String,
    val sha1: String,
) {
    val isSelfSigned: Boolean get() = subjectLine == issuerLine

    val hasWeakSignature: Boolean
        get() = !isSelfSigned && signatureAlgorithm.uppercase().let { it.startsWith("SHA1") || it.startsWith("MD5") }

    val hasWeakKey: Boolean
        get() = when {
            keyBits == null -> false
            keyType == "RSA" -> keyBits < 2048
            else -> keyBits < 224
        }
}

class TlsResult(
    val host: String,
    val port: Int,
    val address: String,
    val protocol: String,
    val cipher: String,
    val millis: Long,
    val isTrusted: Boolean,
    val isNameValid: Boolean,
    val chain: List<CertificateDetails>,
)

/**
 * Connects like a browser would, but keeps going when the certificate is bad, so that the tool can
 * show what is wrong with it. Nothing is sent over the connection.
 */
suspend fun inspectTls(host: String, port: Int): TlsResult = withSocket(Socket()) { socket ->
    val start = System.nanoTime()
    socket.connect(InetSocketAddress(host, port), 10_000)
    socket.soTimeout = 10_000
    val trust = ObservingTrustManager(host)
    val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }
    val tls = context.socketFactory.createSocket(socket, host, port, true) as SSLSocket
    tls.startHandshake()
    val session = tls.session
    val sent = session.peerCertificates.filterIsInstance<X509Certificate>()
    if (sent.isEmpty()) throw IOException("No certificate")
    TlsResult(
        host = host,
        port = port,
        address = socket.inetAddress?.hostAddress.orEmpty(),
        protocol = session.protocol,
        cipher = session.cipherSuite,
        millis = (System.nanoTime() - start) / 1_000_000,
        isTrusted = trust.isTrusted,
        isNameValid = HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session),
        // The verified chain also has the root, which servers usually leave out.
        chain = (trust.verified.takeIf { it.isNotEmpty() } ?: sent).map(::certificateDetails),
    )
}

@SuppressLint("CustomX509TrustManager")
private class ObservingTrustManager(private val host: String) : X509TrustManager {
    private val system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }
        .trustManagers.filterIsInstance<X509TrustManager>().first()

    var isTrusted = false
        private set
    var verified: List<X509Certificate> = emptyList()
        private set

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        try {
            verified = X509TrustManagerExtensions(system).checkServerTrusted(chain, authType, host)
            isTrusted = true
        } catch (_: CertificateException) {
            isTrusted = false
        }
    }

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        throw CertificateException("Only servers are checked")
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
}

fun certificateDetails(certificate: X509Certificate): CertificateDetails {
    val subject = certificate.subjectX500Principal.name
    val issuer = certificate.issuerX500Principal.name
    fun fingerprint(algorithm: String) = hexEncode(MessageDigest.getInstance(algorithm).digest(certificate.encoded), HexStyle.COLON)
    return CertificateDetails(
        name = nameIn(subject, "CN") ?: nameIn(subject, "O") ?: subject,
        organization = nameIn(subject, "O"),
        issuer = nameIn(issuer, "CN") ?: nameIn(issuer, "O") ?: issuer,
        subjectLine = subject,
        issuerLine = issuer,
        validFrom = certificate.notBefore.time,
        validUntil = certificate.notAfter.time,
        version = certificate.version,
        serial = hexEncode(certificate.serialNumber.toByteArray(), HexStyle.COLON),
        signatureAlgorithm = certificate.sigAlgName,
        keyType = certificate.publicKey.algorithm,
        keyBits = keyBits(certificate.publicKey),
        // 2 is a host name, 7 an IP address.
        names = runCatching { certificate.subjectAlternativeNames.orEmpty() }.getOrDefault(emptyList())
            .filter { it.size >= 2 && (it[0] == 2 || it[0] == 7) }.map { it[1].toString() },
        sha256 = fingerprint("SHA-256"),
        sha1 = fingerprint("SHA-1"),
    )
}

private fun keyBits(key: PublicKey): Int? = when (key) {
    is RSAPublicKey -> key.modulus.bitLength()
    is ECPublicKey -> key.params.curve.field.fieldSize
    else -> null
}

/** One part of a distinguished name such as "CN=example.com,O=Example\, Inc.,C=US". */
fun nameIn(distinguishedName: String, part: String): String? {
    val value = Regex("(?:^|[,+])\\s*$part=((?:\\\\.|[^,+\\\\])*)", RegexOption.IGNORE_CASE).find(distinguishedName)?.groupValues?.get(1)
    return value?.replace(Regex("\\\\(.)"), "$1")?.trim('"', ' ')?.takeIf { it.isNotEmpty() }
}
