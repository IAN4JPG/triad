# Build dan verifikasi

## Kebutuhan

- JDK 17
- Android SDK Platform 35
- Android SDK Build Tools 35.0.0
- Gradle 8.9 atau wrapper proyek
- Koneksi ke Google Maven dan Maven Central untuk dependensi AndroidX,
  Material, Kotlin, dan JUnit

Toolchain lokal yang dipakai untuk build awal berada di
`~/apps/android-toolchain` pada VM Miku. Script `build.sh` memakai lokasi itu
bila tersedia, atau menghormati `JAVA_HOME` dan `ANDROID_HOME` yang sudah
diatur.

## Build debug

```bash
cd ~/workspace/triad
./build.sh
```

Script menjalankan:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Hasil debug biasanya berada di:

```text
app/build/outputs/apk/debug/app-debug.apk
```

APK debug ditandatangani kunci debug lokal Gradle. Itu cocok untuk uji manual,
bukan distribusi publik.

## Signing stabil dan update menimpa

Update menimpa tanpa uninstall dan tanpa login ulang hanya bisa bila package
sama (`id.mikuduo.app`), version code lebih tinggi, dan sertifikat
penandatangan sama. Debug keystore bawaan Gradle berada di `~/.android` dan
bisa hilang atau berbeda antar mesin, jadi keystore yang menandatangani
0.2.0 sampai 0.4.0 disalin ke lokasi persisten di luar repo:

```text
~/.local/share/triad/signing/debug.keystore        (mode 600)
~/.local/share/triad/signing/signing.properties    (mode 600)
```

`app/build.gradle.kts` membaca lokasi dan password dari file properties itu
atau dari environment variable `MIKU_DUO_KEYSTORE`,
`MIKU_DUO_KEYSTORE_PASSWORD`, `MIKU_DUO_KEY_ALIAS`, `MIKU_DUO_KEY_PASSWORD`,
dan `TRIAD_SIGNING_PROPERTIES`. Keystore dan password tidak pernah masuk
repo; `.gitignore` memblokir `*.keystore`, `*.jks`, dan `signing.properties`.

Peringatan 0.6.0: Gradle daemon bisa berjalan dengan `user.home` berbeda,
sehingga path bawaan signing properties tidak ditemukan dan build diam diam
jatuh ke debug keystore lain dengan sertifikat berbeda. Karena itu build
rilis di VM ini wajib memakai path eksplisit, misalnya
`TRIAD_SIGNING_PROPERTIES="$HOME/.local/share/triad/signing/signing.properties" ./build.sh`,
lalu fingerprint APK hasil wajib diverifikasi sebelum disalin ke `release`.
APK dengan fingerprint selain yang tercatat di bawah tidak boleh dirilis
sebagai update.

Fingerprint sertifikat SHA-256 0.2.0 sampai 0.7.0 harus sama:
`c9f44930852b815e1e599a091aa1d11bf9753732e4b8ba9ed75b6ebc27280b8e`.
0.1.0 memakai sertifikat berbeda, jadi jalur update menimpa yang terjaga
adalah dari 0.2.0 ke atas, termasuk 0.6.1 ke 0.7.0. Rilis 0.7.0 memakai
version code 9 dan package tetap `id.mikuduo.app`.

Pemulihan: bila VM atau mesin build berganti, salin kembali folder signing
itu dari cadangan aman pengguna sebelum build rilis berikutnya. Bila keystore
hilang, APK baru akan bertanda tangan berbeda dan Android menolak update
menimpa; pengguna terpaksa uninstall dan login ulang. Karena itu jangan
pernah mengganti signing key diam diam.

Jangan menaikkan version name tanpa menaikkan version code. Nama profil
WebView enam ruang juga tidak boleh berubah antar versi, karena sesi login
terikat pada nama profil di data aplikasi.

## Verifikasi APK

```bash
sha256sum release/triad-0.7.0-debug.apk
~/apps/android-toolchain/sdk/build-tools/35.0.0/apksigner verify --verbose --print-certs release/triad-0.7.0-debug.apk
~/apps/android-toolchain/sdk/build-tools/35.0.0/aapt2 dump permissions release/triad-0.7.0-debug.apk
~/apps/android-toolchain/sdk/build-tools/35.0.0/aapt2 dump badging release/triad-0.7.0-debug.apk
```

Daftar izin sistem yang diharapkan hanya INTERNET, POST_NOTIFICATIONS, CAMERA, dan RECORD_AUDIO. APK juga memuat izin
signature internal AndroidX `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.

## Update menimpa tanpa login ulang

1. Unduh APK versi baru dan bandingkan SHA256 dengan file `.sha256`.
2. Ketuk file APK, lalu pilih Update atau Install. Android memasangnya
   menimpa versi lama.
3. Jangan uninstall versi lama dan jangan pilih Hapus data.
4. Buka Triad. Enam sesi Muse, Claude, dan Gemini Leader Worker, data
   koordinasi, misi Orkestra, preferensi notifikasi, dan sakelar kirim
   terbantu tetap utuh.
5. Bila Android menolak karena tanda tangan berbeda, berhenti. Jangan
   uninstall dulu; laporkan fingerprint sertifikat kedua APK.

## Install pertama

1. Salin APK ke HP.
2. Bandingkan SHA256 dengan file `.sha256` di folder `release`.
3. Buka APK dari file manager.
4. Izinkan install dari sumber itu hanya untuk proses install ini bila Android
   memintanya.
5. Buka Triad.
6. Periksa selector Muse, Claude, Gemini dan Leader, Worker. Bila
   MULTI_PROFILE tidak didukung, aplikasi harus menolak mode multi akun.
7. Login manual hanya bila domain yang tampil adalah domain resmi layanan
   terpilih dan kamu memahami risiko akunnya.

Jangan install APK dari sumber lain dengan nama sama tanpa membandingkan hash
dan sertifikat.
