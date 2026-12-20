# Daftar izin

Triad meminta izin Android berikut:

| Izin | Alasan |
| --- | --- |
| `android.permission.INTERNET` | Memuat halaman resmi Muse, Claude, dan Gemini di WebView, unduhan HTTPS resmi, dan API Triad Handoff. |
| `android.permission.POST_NOTIFICATIONS` | Notifikasi lokal opsional saat hasil masuk, perlu perbaikan, review selesai, misi selesai, atau file Handoff baru. Diminta hanya saat pengguna mengaktifkan toggle terkait di Android 13 ke atas. |
| `android.permission.CAMERA` | Hanya bila halaman resmi layanan terpilih meminta kamera untuk upload atau panggilan dan pengguna menyetujui dialog aplikasi lalu izin sistem. |
| `android.permission.RECORD_AUDIO` | Hanya bila halaman resmi layanan terpilih meminta mikrofon dan pengguna menyetujui dialog aplikasi lalu izin sistem. |

Upload foto, dokumen, audio, video, dan file lain memakai pemilih file
sistem `ACTION_OPEN_DOCUMENT`, termasuk pilihan banyak file bila halaman
memintanya. Bila halaman meminta capture, aplikasi menawarkan kamera,
perekam video, atau perekam suara sistem lewat FileProvider privat.
Aplikasi tidak meminta izin penyimpanan atau media permanen.

Unduhan HTTPS resmi memakai DownloadManager ke folder Download tanpa izin
penyimpanan luas. File eksternal HTTPS meminta konfirmasi. Blob resmi
diretensi sejak dibuat di frame origin resmi sebelum revoke, termasuk iframe
resmi, lalu diambil exact sesudah pengguna mengetuk Download. Kandidat file
terbaru dari fetch atau XHR hanya ditahan bila respons tampak seperti
unduhan file dan hanya dipakai sebagai fallback segar yang cocok tipe atau
nama. Blob dan data URL sampai 50 MB disimpan lewat MediaStore Downloads
pada Android 10 ke atas. Diagnostik download lokal tidak menambah izin dan
tidak menyimpan URL, token, cookie, nama file, atau isi file.
Untuk unduhan resmi yang membutuhkan sesi login, cookie profil
terpilih hanya diteruskan kembali ke host resmi layanan yang sama untuk URL
yang pengguna ketuk. Nilai cookie tidak disimpan aplikasi, dicatat,
ditampilkan, disinkronkan, atau dikirim ke host eksternal. APK hasil
unduhan tidak dipasang otomatis dan tidak butuh izin install packages.

Tidak diminta:

- Accessibility
- Overlay
- Contacts
- Storage atau media permanen
- Location
- Bluetooth
- Phone atau SMS
- Install packages (update memakai pemasang paket sistem Android, bukan izin aplikasi)
- Query all packages

APK hasil build juga memuat `id.mikuduo.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`,
izin signature yang dihasilkan AndroidX untuk receiver internal. Izin itu
bukan izin berbahaya dan tidak memberi akses data pengguna.

Kirim terbantu 0.6.0 dan perbaikan download 0.6.1 tidak menambah izin Android. Fitur itu memakai
JavaScript sempit di WebView sesudah preview lengkap dan konfirmasi pengguna,
hanya untuk memeriksa composer kosong atau terisi persis dan tombol kirim
spesifik layanan. Ia tidak membaca riwayat chat, cookie, atau storage, dan
bisa dimatikan lewat sakelar di Koordinasi.

Notifikasi tugas bersifat lokal. Tidak ada Firebase, server push, analytics,
atau telemetri. Aplikasi tidak tahu sendiri bila kerja di dalam Muse, Claude,
atau Gemini selesai. Khusus Triad Handoff, toggle terpisah mengizinkan
JobScheduler memeriksa daftar file sekitar tiap 15 menit sesudah login. Itu
bukan polling kuota atau halaman layanan, berhenti bila logout atau toggle
mati, dan tidak menambah izin Android. Job tidak persisten sesudah reboot.
