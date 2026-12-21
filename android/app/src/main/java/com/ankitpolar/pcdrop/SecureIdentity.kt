package com.ankitpolar.pcdrop

import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocketFactory

internal class SecureIdentity {
    companion object { init { System.loadLibrary("justdrop") } }
    private external fun generate(): String
    val certificate: String
    val code: String
    val sockets: SSLServerSocketFactory

    init {
        fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val (cert, key) = generate().split(':')
        certificate = cert
        val der = bytes(cert)
        code = MessageDigest.getInstance("SHA-256").digest(der).take(6)
            .joinToString("") { "%02X".format(it) }.chunked(4).joinToString(" ")
        val leaf = CertificateFactory.getInstance("X.509").generateCertificate(der.inputStream())
        val privateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes(key)))
        val store = KeyStore.getInstance("PKCS12")
        val password = CharArray(0)
        store.load(null, password)
        store.setKeyEntry("transfer", privateKey, password, arrayOf(leaf))
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        managers.init(store, password)
        sockets = SSLContext.getInstance("TLS").apply {
            init(managers.keyManagers, null, null)
        }.serverSocketFactory
    }
}
