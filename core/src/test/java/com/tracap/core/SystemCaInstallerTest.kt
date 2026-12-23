package com.tracap.core

import com.tracap.core.root.SystemCaInstaller
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemCaInstallerTest {

    /**
     * Authoritative vector from `openssl x509 -subject_hash_old` for a certificate with subject
     * "CN=Tracap Root CA, O=Tracap, OU=Debug Proxy". The bytes below are that subject's DER
     * encoding; OpenSSL reports the hash as 688ed64b. Android uses exactly this name to find a
     * system CA, so the installer must produce the same value.
     */
    @Test fun subjectHashOldMatchesOpenssl() {
        val subjectDerHex =
            "30403117301506035504030c0e54726163617020526f6f74204341310f300d06035504" +
                "0a0c0654726163617031143012060355040b0c0b44656275672050726f7879"
        val der = subjectDerHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertEquals("688ed64b", SystemCaInstaller.subjectHashOld(der))
    }
}
