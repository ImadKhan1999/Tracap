<div align="center">

<img src="docs/logo.svg" alt="Tracap logo" width="120">

# Tracap

**HTTP(S) traffic capture and debugging for Android 7 to 17, no root required.**

[![Latest release](https://img.shields.io/github/v/release/ImadKhan1999/Tracap?color=0066FF)](https://github.com/ImadKhan1999/Tracap/releases/latest)
[![Build](https://github.com/ImadKhan1999/Tracap/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/ImadKhan1999/Tracap/actions/workflows/android.yml)
![Android 7 to 17](https://img.shields.io/badge/Android-7%20to%2017-00D285)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF)

[Download](https://github.com/ImadKhan1999/Tracap/releases/latest) ·
[Getting started](#getting-started) ·
[Limitations](#limitations) ·
[Building](#building-from-source) ·
[Report a bug](https://github.com/ImadKhan1999/Tracap/issues)

</div>

Tracap records the HTTP and HTTPS requests that apps make and lets you inspect, resend and compare
them on the phone itself. It captures through Android's own VPN interface and a proxy that runs on
the device, so there is no computer or external proxy to set up.

> [!IMPORTANT]
> Use Tracap only on devices and apps you own or are authorized to test.

## Features

- **Capture without root.** One tap starts a local VPN that records requests from the apps on the device.
- **HTTPS decryption.** Certificates are generated on the device from a CA that is unique to your
  installation. Apps that do not trust it are passed through undecrypted, so they keep working.
- **Request details.** Headers, bodies, timing, cookies and your own notes, with formatted JSON, XML
  and form data, image previews, and a hex view for binary data.
- **Search and filters.** Search by text or regular expression, filter by method or error status, and
  pin requests to the top.
- **Repeater and Composer.** Edit and resend requests, or write new ones with Basic, Bearer or API key authentication.
- **Diff.** Compare the responses of two captured requests.
- **DNS and QUIC.** See DNS lookups and which connections use HTTP/3.
- **Sessions.** Group captures under a name.
- **In-app updates.** Tracap offers new releases when you open it.

## Getting started

1. Download the APK from the [latest release](https://github.com/ImadKhan1999/Tracap/releases/latest)
   on your phone, open it, and allow installs from your browser when asked.
2. Open Tracap, press **Start capture**, and accept Android's VPN request.
3. Use the app you want to inspect, then open the **Traffic** tab.

HTTP requests are recorded in full straight away. HTTPS connections show only their host and size
until you install the Tracap certificate.

### Decrypting HTTPS

1. In Tracap, open **Settings** and press **Save CA certificate**.
2. In Android's settings, search for "CA certificate" and install the saved file.
3. Stop and start capture.

To stop trusting the certificate later, remove it from the user certificates in Android's security settings.

## Limitations

These apply to version 1.0.0. The [release notes](.github/release-notes/1.0.0.md) have the full list.

- Most apps do not trust user-installed certificates, so their HTTPS traffic stays encrypted. Such an
  app's first connection can fail once before Tracap passes it through.
- HTTPS is decoded as HTTP/1.1. HTTP/3 is refused so that apps fall back, and connections that accept
  only HTTP/2, such as gRPC, are passed through.
- Only IPv4 traffic is captured.
- Breakpoints, rewrite rules, mock responses, scripting and per-app filtering are not usable from the
  app yet. Neither are certificate pinning bypass and root-based capture.
- Tracap is tested on emulators for Android 7 to 17, not yet on a physical phone.

Work on several of these is in progress for 1.2.0 in
[pull request #3](https://github.com/ImadKhan1999/Tracap/pull/3).

## Building from source

You need JDK 17 and the Android SDK with platform 35.

```bash
git clone https://github.com/ImadKhan1999/Tracap.git
cd Tracap
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest   # unit tests
```

### Project structure

| Module | Contents |
|--------|----------|
| [`app`](app) | Jetpack Compose screens, navigation and in-app updates |
| [`core`](core) | VPN capture, proxy, TLS and certificates, protocol parsers, rules and root features |
| [`data`](data) | Room database, repositories, exporters and shared models |

Tracap is written in Kotlin with Jetpack Compose, Hilt, Room and coroutines. It uses Bouncy Castle for
TLS and Mozilla Rhino for scripting.

## Root features

Root features are optional and off by default. They are designed to be reversible:

- Shell commands are limited to a fixed list, and changes are logged in the app.
- System certificates are added through an overlay, never by writing to the `/system` partition.
- The bootloader, recovery, kernel and SELinux policy are never touched.

## Releasing

GitHub Actions builds every pull request and tests it on emulators for Android 7 to 17. To publish a version:

1. Raise `versionCode` and `versionName` in [`app/build.gradle.kts`](app/build.gradle.kts).
2. Add release notes as `.github/release-notes/<version>.md`.
3. Merge to `main`. The workflow signs the APK and creates the GitHub release.

Signing uses the `SIGNING_KEY` repository secret, in the format `<password>:<base64 PKCS12 keystore>`.
Keep a backup of the key, because Android only installs updates signed with the same one.

## Contributing

Bug reports and pull requests are welcome. For a bug, open an
[issue](https://github.com/ImadKhan1999/Tracap/issues) with your Android version, your Tracap version
and the steps to reproduce it. Remove tokens and personal data from any captured traffic you attach.

## License

No open-source license has been chosen yet, so all rights are reserved by the author.

---

<div align="center">

Made by **ImadLabs** · [Telegram](https://t.me/ImadLabs)

</div>
