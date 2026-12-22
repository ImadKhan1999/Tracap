package com.tracap.core.cert

import android.content.Context
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

/**
 * Manages the root CA lifecycle and generates/caches per-host leaf certificates
 * on the fly for TLS interception. The CA private key is stored in an app-private
 * [KeyStore]; it never leaves the device.
 */
class CertificateManager(
    private val context: Context,
    private val authority: CertificateAuthority = CertificateAuthority(),
) {
    private val keystoreFile: File get() = File(context.filesDir, "tracap-ca.p12")
    private val keystorePassword = "tracap-local".toCharArray()
    private val leafCache = ConcurrentHashMap<String, CertificateAuthority.CaMaterial>()

    @Volatile private var ca: CertificateAuthority.CaMaterial? = null

    /** Loads the existing CA from disk or generates and persists a new one. */
    @Synchronized
    fun ensureCa(): CertificateAuthority.CaMaterial {
        ca?.let { return it }
        val loaded = runCatching { loadCa() }.getOrNull()
        val material = loaded ?: authority.generate().also { persistCa(it) }
        ca = material
        return material
    }

    val caCertificate: X509Certificate get() = ensureCa().certificate

    /** Returns the CA certificate encoded as PEM for user install. */
    fun caCertificatePem(): String {
        val der = caCertificate.encoded
        val b64 = android.util.Base64.encodeToString(der, android.util.Base64.NO_WRAP)
        return "-----BEGIN CERTIFICATE-----\n" + b64.chunked(64).joinToString("\n") +
            "\n-----END CERTIFICATE-----\n"
    }

    /** Generate (or return cached) a leaf certificate for [host], signed by the root CA. */
    fun leafFor(host: String): CertificateAuthority.CaMaterial = leafCache.getOrPut(host) {
        val root = ensureCa()
        val keyPair: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val now = System.currentTimeMillis()
        val builder = JcaX509v3CertificateBuilder(
            X500Name(root.certificate.subjectX500Principal.name),
            BigInteger.valueOf(now).add(BigInteger.valueOf(host.hashCode().toLong() and 0xFFFF)),
            Date(now - 24L * 60 * 60 * 1000),
            Date(now + 397L * 24 * 60 * 60 * 1000),
            X500Name("CN=$host"),
            keyPair.public,
        )
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        builder.addExtension(Extension.keyUsage, true, KeyUsage(KeyUsage.digitalSignature or KeyUsage.keyEncipherment))
        builder.addExtension(Extension.extendedKeyUsage, false, ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth))
        builder.addExtension(Extension.subjectAlternativeName, false, GeneralNames(sanFor(host)))

        val signer = JcaContentSignerBuilder("SHA256withRSA")
            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
            .build(root.keyPair.private)
        val cert = JcaX509CertificateConverter()
            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
            .getCertificate(builder.build(signer))
        CertificateAuthority.CaMaterial(keyPair, cert)
    }

    private fun sanFor(host: String): GeneralName {
        val isIp = host.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
        return GeneralName(if (isIp) GeneralName.iPAddress else GeneralName.dNSName, host)
    }

    private fun persistCa(material: CertificateAuthority.CaMaterial) {
        val ks = KeyStore.getInstance("PKCS12")
        ks.load(null, null)
        ks.setKeyEntry("ca", material.keyPair.private, keystorePassword, arrayOf(material.certificate))
        keystoreFile.outputStream().use { ks.store(it, keystorePassword) }
    }

    private fun loadCa(): CertificateAuthority.CaMaterial? {
        if (!keystoreFile.exists()) return null
        val ks = KeyStore.getInstance("PKCS12")
        keystoreFile.inputStream().use { ks.load(it, keystorePassword) }
        val key = ks.getKey("ca", keystorePassword) as? java.security.PrivateKey ?: return null
        val cert = ks.getCertificate("ca") as? X509Certificate ?: return null
        return CertificateAuthority.CaMaterial(KeyPair(cert.publicKey, key), cert)
    }

    fun clearLeafCache() = leafCache.clear()
}
