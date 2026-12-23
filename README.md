# Niagram for Android

[فارسی](README.fa.md) · [Build guide](BUILDING.md) · [Contributing](CONTRIBUTING.md)

Niagram is an unofficial Android client derived from [Telegram for Android](https://github.com/TelegramMessenger/Telegram-Android). It is independent of Telegram and has no endorsement or sponsorship from Telegram.

This development snapshot targets ARM64 devices running Android 6 or later. The source includes wide channel posts, contact file parsing (CSV, text, VCF and XLSX), speech recognition and video caption controls. See [implementation details](FEATURES.md) for scope and limitations.

## Getting started

Clone the repository with Git. Install JDK 17, Android SDK 36, NDK 27.2.12479018, CMake 3.22.1 and Rust. Register your own app at [my.telegram.org](https://my.telegram.org). Keep your API ID, API hash and Firebase configuration outside Git. Follow the [Windows build and installation steps](BUILDING.md).

Review the [Telegram API terms](https://core.telegram.org/api/terms) before connecting or distributing a client. This source snapshot does not certify service compliance or device compatibility.

## Licensing

Read the [GNU GPL v2 text](LICENSE), individual source headers and [dependency notices](THIRD_PARTY_NOTICES.md). Report vulnerabilities [privately](SECURITY.md).
