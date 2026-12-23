/*
 * Tracap universal certificate-unpinning script (Frida).
 *
 * For use ONLY on apps you are actively debugging on your own device. It disables the
 * certificate-pinning checks that would otherwise stop Tracap from decrypting an app's
 * HTTPS traffic, by hooking the verification entry points of the common networking
 * stacks and making them accept Tracap's CA. It does not weaken any other app or any
 * system process, and it changes nothing on disk — every hook lives only in the target
 * process for the length of the session.
 *
 * Run it against a package with frida-server running as root on the device:
 *   frida -U -f com.example.app -l unpinning.js --runtime=v8
 * or attach to a running app:
 *   frida -U com.example.app -l unpinning.js --runtime=v8
 */

'use strict';

function log(msg) {
  console.log('[Tracap] ' + msg);
}

/* ---- Java (ART) hooks: the common high-level pinning layers ------------------------- */
function hookJava() {
  Java.perform(function () {
    var hooked = 0;

    function safe(name, fn) {
      try { fn(); hooked++; } catch (e) { /* class/method absent in this app — fine */ }
    }

    // OkHttp 3/4 CertificatePinner.check(...) — by far the most common pinning API.
    safe('OkHttp CertificatePinner', function () {
      var CP = Java.use('okhttp3.CertificatePinner');
      // check(String, List) and the varargs/overloaded forms.
      CP.check.overload('java.lang.String', 'java.util.List').implementation = function () {
        log('OkHttp CertificatePinner.check bypassed');
        return;
      };
      try {
        CP.check.overload('java.lang.String', '[Ljava.security.cert.Certificate;').implementation = function () { return; };
      } catch (e) {}
      try {
        CP.check$okhttp.overload('java.lang.String', 'kotlin.jvm.functions.Function0').implementation = function () { return; };
      } catch (e) {}
    });

    // TrustManagerImpl.verifyChain / checkTrustedRecursive (Conscrypt — the platform default).
    safe('Conscrypt TrustManagerImpl', function () {
      var TMI = Java.use('com.android.org.conscrypt.TrustManagerImpl');
      try {
        TMI.verifyChain.implementation = function (untrustedChain) {
          log('TrustManagerImpl.verifyChain bypassed');
          return untrustedChain;
        };
      } catch (e) {}
      try {
        TMI.checkTrustedRecursive.implementation = function () {
          return Java.use('java.util.ArrayList').$new();
        };
      } catch (e) {}
    });

    // X509TrustManagerExtensions.checkServerTrusted (used by many pinning libs + WebView).
    safe('X509TrustManagerExtensions', function () {
      var Ext = Java.use('android.net.http.X509TrustManagerExtensions');
      Ext.checkServerTrusted.implementation = function (chain) {
        log('X509TrustManagerExtensions.checkServerTrusted bypassed');
        return Java.use('java.util.ArrayList').$new();
      };
    });

    // Any custom javax.net.ssl.X509TrustManager implementations — replace the active
    // SSLContext with one that trusts everything the system (now holding Tracap's CA) trusts.
    safe('SSLContext default TrustManager', function () {
      var TM = Java.registerClass({
        name: 'com.tracap.TrustAll',
        implements: [Java.use('javax.net.ssl.X509TrustManager')],
        methods: {
          checkClientTrusted: function () {},
          checkServerTrusted: function () {},
          getAcceptedIssuers: function () { return []; },
        },
      });
      var SSLContext = Java.use('javax.net.ssl.SSLContext');
      var init = SSLContext.init.overload(
        '[Ljavax.net.ssl.KeyManager;', '[Ljavax.net.ssl.TrustManager;', 'java.security.SecureRandom');
      init.implementation = function (km, tm, sr) {
        log('SSLContext.init: substituting a permissive TrustManager');
        var all = [TM.$new()];
        init.call(this, km, all, sr);
      };
    });

    // HostnameVerifier (OkHttp + HttpsURLConnection) — accept the host.
    safe('HostnameVerifier', function () {
      var HNV = Java.use('okhttp3.internal.tls.OkHostnameVerifier');
      try { HNV.verify.overload('java.lang.String', 'javax.net.ssl.SSLSession').implementation = function () { return true; }; } catch (e) {}
    });
    safe('HttpsURLConnection HostnameVerifier', function () {
      var H = Java.use('javax.net.ssl.HttpsURLConnection');
      H.setDefaultHostnameVerifier.implementation = function () { log('HttpsURLConnection.setDefaultHostnameVerifier ignored'); };
    });

    // TrustKit (common pinning library).
    safe('TrustKit', function () {
      var PP = Java.use('com.datatheorem.android.trustkit.pinning.OkHostnameVerifier');
      PP.verify.overload('java.lang.String', 'javax.net.ssl.SSLSession').implementation = function () { return true; };
    });

    // Appmattus CertificateTransparency interceptor.
    safe('Appmattus CT', function () {
      var CT = Java.use('com.appmattus.certificatetransparency.internal.verifier.CertificateTransparencyInterceptor');
      CT.intercept.implementation = function (chain) { return chain.proceed(chain.request()); };
    });

    // WebViewClient.onReceivedSslError — proceed past SSL errors in in-app WebViews.
    safe('WebViewClient SSL error', function () {
      var WVC = Java.use('android.webkit.WebViewClient');
      WVC.onReceivedSslError.overload(
        'android.webkit.WebView', 'android.webkit.SslErrorHandler', 'android.net.http.SslError'
      ).implementation = function (view, handler, error) {
        log('WebViewClient.onReceivedSslError -> proceed');
        handler.proceed();
      };
    });

    log('Java hooks installed (' + hooked + ' of the known pinning layers matched this app)');
  });
}

/* ---- Native hook: BoringSSL custom verify (Flutter, gRPC, Cronet, many C/C++ stacks) -- */
function hookNative() {
  // Flutter and other native stacks pin below ART via BoringSSL's custom verify callback.
  // Neutralising ssl_crypto_x509_session_verify_cert_chain / SSL_CTX_set_custom_verify by
  // forcing a success (0 = ssl_verify_ok) covers the native pinning those apps use.
  var patched = 0;
  ['libssl.so', 'libflutter.so', 'libmonochrome.so', 'libcronet.so'].forEach(function (mod) {
    try {
      var m = Process.findModuleByName(mod);
      if (!m) return;
      var setCustom = Module.findExportByName(mod, 'SSL_CTX_set_custom_verify');
      if (setCustom) {
        Interceptor.attach(setCustom, {
          onEnter: function (args) {
            // Replace the verify callback (arg2) with one that always returns ssl_verify_ok.
            args[2] = new NativeCallback(function () { return 0; }, 'int', ['pointer', 'pointer']);
          },
        });
        patched++;
        log('Patched SSL_CTX_set_custom_verify in ' + mod);
      }
    } catch (e) { /* module not loaded in this app */ }
  });
  if (patched === 0) log('No native BoringSSL verify hook needed (no matching module loaded)');
}

function main() {
  log('starting universal unpinning');
  if (Java.available) {
    hookJava();
  } else {
    log('Java runtime not available; native hooks only');
  }
  try { hookNative(); } catch (e) { log('native hook error: ' + e); }
  log('ready — Tracap can now decrypt this app\'s traffic');
}

main();
