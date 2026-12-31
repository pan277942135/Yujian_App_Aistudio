package com.yujian.ai

import java.io.File
import java.security.KeyStore
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/** Instrumentation process only. Ephemeral loopback mTLS over ADB. No cloud identity on the device. */
internal fun <T> withPrivateTransport(dir: File, run: () -> T): T {
    val peer = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
        load(null)
        File(dir, "peer.crt").inputStream().use {
            setCertificateEntry("peer", CertificateFactory.getInstance("X.509").generateCertificate(it))
        }
    }
    val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(peer) }
    val store = KeyStore.getInstance("PKCS12")
    val password = CharArray(0)
    File(dir, "probe.p12").inputStream().use { store.load(it, password) }
    val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, password) }
    val context = SSLContext.getInstance("TLS").apply { init(keys.keyManagers, trust.trustManagers, null) }
    val previous = HttpsURLConnection.getDefaultSSLSocketFactory()
    val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
    HttpsURLConnection.setDefaultSSLSocketFactory(context.socketFactory)
    HttpsURLConnection.setDefaultHostnameVerifier { host, session ->
        host == "127.0.0.1" && session.peerCertificates.firstOrNull() == peer.getCertificate("peer")
    }
    return try { run() } finally {
        HttpsURLConnection.setDefaultSSLSocketFactory(previous)
        HttpsURLConnection.setDefaultHostnameVerifier(verifier)
    }
}
