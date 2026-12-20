# Threat model Triad

## Aset yang dilindungi

- Sesi login enam akun Muse, Claude, dan Gemini Leader Worker.
- Cookie dan storage WebView tiap profil.
- Label akun, peran, status manual, catatan koordinasi, dan antrean tugas.
- Kepercayaan pengguna bahwa aplikasi tidak membaca riwayat chat atau
  mengirim pesan diam diam. Kirim terbantu hanya berjalan sesudah preview
  lengkap dan konfirmasi eksplisit pengguna.

## Batas kepercayaan

- Halaman resmi Muse, Claude, dan Gemini adalah pihak resmi untuk login dan chat.
- Android System WebView mengelola cookie dan storage tiap profil.
- Triad hanya membuat profil, membatasi navigasi utama, dan menyimpan
  catatan koordinasi lokal.
- Browser sistem menangani link eksternal setelah konfirmasi pengguna.

## Ancaman dan mitigasi

### Cookie enam akun tercampur

Mitigasi: AndroidX WebKit `MULTI_PROFILE`, enam nama profil berbeda untuk
Muse, Claude, dan Gemini Leader Worker, dan penolakan mode multi akun bila
fitur tidak didukung.

Sisa risiko: bug Android System WebView atau perubahan perilaku provider
dapat memengaruhi isolasi. Hapus data profil tersedia untuk pemulihan.

### Pencurian cookie oleh aplikasi

Mitigasi: kode aplikasi tidak mengimpor atau mengekspor cookie, tidak
mencatat URL lengkap, dan tidak menyinkronkan sesi. Satu pengecualian sempit
untuk unduhan terautentikasi: saat pengguna mengetuk unduhan HTTPS pada
domain resmi layanan terpilih, cookie profil itu untuk URL tersebut
diteruskan sebagai header hanya kembali ke host resmi yang sama agar
DownloadManager dapat mengambil file hasil generate. Nilai cookie tidak
disimpan, dicatat, ditampilkan, atau dikirim ke host eksternal. Unduhan
eksternal tidak membawa cookie.

Sisa risiko: malware dengan akses root, perangkat tidak terkunci, atau
kerentanan WebView tetap dapat membahayakan sesi.

### Phishing dan domain mirip

Mitigasi: URL awal tetap `https://muse.ai/`, `https://claude.ai/`, atau
`https://gemini.google.com/` sesuai layanan. Navigasi utama hanya HTTPS dan
terikat layanan. Muse memakai domain Muse dan Meta tertentu plus host exact
`accounts.google.com` dan `appleid.apple.com`. Claude memakai `claude.ai`,
host exact Google dan Apple, dan `hcaptcha.com` untuk cek browser login yang
disebut dokumentasi resmi Claude. Gemini hanya memakai host exact
`gemini.google.com` dan `accounts.google.com`. Domain layanan lain, domain
mirip, dan Console Anthropic diarahkan keluar dengan konfirmasi. Popup login
dibuka sebagai WebView anak dalam profil yang sama dan melewati policy yang
sama. Skema non HTTPS diblokir dan error TLS membatalkan koneksi.

Sisa risiko: subdomain resmi yang disusupi atau halaman resmi yang berubah
tetap berada di luar kendali aplikasi.

### Otomasi yang terlihat tidak wajar

Mitigasi: tidak ada proxy, rotasi IP, polling kuota, keep alive agresif,
protokol tidak resmi, atau auto send diam diam. Dua pengecualian JavaScript
sempit diizinkan. Pertama, script document start di frame origin resmi
layanan terpilih menahan Blob yang dibuat halaman dan nama anchor download
agar unduhan pengguna tidak gagal sesudah `revokeObjectURL`. Kedua, kirim
terbantu yang diminta eksplisit pengguna hanya berjalan sesudah preview
lengkap dan ketuk Kirim sekarang. Pemeriksaan DOM dibatasi composer kosong
atau terisi persis dengan pesan yang disetujui dan tombol kirim spesifik
layanan. Script tidak membaca riwayat chat, cookie, storage, token, atau teks
halaman lain. Composer berisi draf, elemen ambigu, domain bukan halaman chat
resmi, teks berubah, atau tombol tidak jelas berarti berhenti tanpa klik.
Klik kirim hanya satu kali dan tidak ada retry otomatis. Status terkirim
hanya dipakai bila composer terbukti bersih sesudah klik. Sakelar Kirim
terbantu dapat dimatikan; default aktif hanya karena pengguna eksplisit
meminta fitur ini, bukan karena pengiriman boleh berjalan tanpa konfirmasi.

Sisa risiko: kirim terbantu adalah otomasi WebView, bukan jalur resmi.
Perubahan UI Muse, Claude, atau Gemini dapat membuat selector gagal atau,
dalam kasus terburuk, mengarahkan interaksi ke elemen yang salah meski
selector spesifik dan fail closed. Provider dapat tetap membatasi atau
meninjau akun karena WebView pihak ketiga, pola multi akun, otomasi, atau
kebijakan yang berubah. Tidak ada jaminan bebas ban. Lampiran file tidak
otomatis terkirim.

### Kebocoran catatan koordinasi

Mitigasi: catatan disimpan dalam file privat aplikasi dan dienkripsi AES-GCM
dengan kunci non-exportable Android Keystore. Backup cloud dan transfer
perangkat dikecualikan. Clipboard hanya diisi setelah pengguna menekan Salin opsional.

Sisa risiko: aplikasi lain dapat membaca clipboard pada kondisi tertentu,
perangkat root dapat mengakses data, dan pengguna dapat menempel pesan ke
tempat yang salah.

### Izin berlebihan

Mitigasi: manifest hanya meminta `INTERNET`, `POST_NOTIFICATIONS`,
`CAMERA`, dan `RECORD_AUDIO`. Izin notifikasi diminta hanya saat pengguna
mengaktifkan toggle. Kamera dan mikrofon hanya diteruskan ke halaman resmi
setelah dialog aplikasi dan izin Android disetujui pengguna. Upload memakai
pemilih file sistem tanpa izin penyimpanan luas. Unduhan memakai
DownloadManager atau MediaStore Downloads tanpa izin penyimpanan luas.
Lokasi tetap ditolak. Notifikasi lokal hanya
berasal dari status tugas yang eksplisit, tanpa Firebase, push server,
polling, atau pembacaan halaman layanan.

Sisa risiko: halaman resmi tetap dapat meminta data yang pengguna ketik
sendiri. Periksa domain dan isi pesan sebelum mengirim.

## Non-goals

- Membypass login, captcha, rate limit, kuota, atau kebijakan provider.
- Mengambil token, cookie, password, atau data akun.
- Menjalankan agent otomatis di latar belakang.
- Mengakses file secara luas, shell, accessibility, overlay, kontak, atau
  lokasi. Kamera dan mikrofon hanya atas permintaan halaman resmi dan
  persetujuan pengguna.
- Menyinkronkan akun antarperangkat.


### File upload dan unduhan

Mitigasi: file chooser hanya dibuka untuk halaman HTTPS resmi yang sedang
aktif. Pengguna memilih file lewat pemilih sistem atau aplikasi tangkapan
sistem. Aplikasi tidak meminta akses penyimpanan luas, tidak membaca isi
file pilihan, dan hanya meneruskan URI pilihan pengguna ke WebView. Hasil
tangkapan ditulis ke cache privat dan dibagikan lewat FileProvider tidak
terexport. Unduhan HTTPS resmi memakai DownloadManager. Header cookie hanya
diteruskan kembali ke host resmi layanan terpilih untuk URL unduhan yang
pengguna ketuk, tidak disimpan atau dicatat, dan tidak pernah dikirim ke
host eksternal. Link file HTTPS eksternal meminta konfirmasi Download atau
Buka browser dan tidak membawa cookie. Blob dari origin resmi dan data URL
dibatasi 50 MB. Script document start AndroidX WebKit di semua frame origin
resmi layanan terpilih menahan referensi Blob sejak `URL.createObjectURL`,
termasuk sebelum `revokeObjectURL`, dengan batas jumlah, total byte, dan TTL.
Saat native download listener menerima URL Blob exact yang pengguna ketuk,
token acak satu kali meminta potongan Blob itu dari frame pemiliknya,
termasuk iframe resmi. Registrasi frame memakai secret per WebView, origin
dan source WebView divalidasi, chunk dan total byte divalidasi, dan bridge
tidak memberi halaman kemampuan membaca file atau data lain. Fetch URL Blob
hanya fallback sekunder bila retensi tidak tersedia. Kegagalan fallback
tidak membunuh pending sebelum tenggat; hanya file terlalu besar yang
terminal segera. Frame mengirim heartbeat registrasi dan native memping
serta menawarkan ulang pending exact, dengan chunk tervalidasi dan klaim
finishing agar satu token tidak menyimpan file dobel. Injeksi terlambat
hanya dicoba di main frame dan iframe same origin yang terjangkau. Kandidat
file terbaru dari fetch atau XHR hanya ditahan bila respons tampak seperti
unduhan file, lalu hanya dipakai bila Blob exact miss, kandidat masih
segar, terbatas 50 MB, dan tipe atau nama cocok. Nama file memakai content
disposition, atribut `download`, `data-filename`, `aria-label`, atau
`title` kontrol yang diklik, lalu disanitasi dari path traversal. Diagnostik
lokal terbatas tidak menyimpan URL, token, cookie, nama file, atau isi file.
Duplikat diberi nomor, skema berbahaya diblokir, dan APK tidak dipasang
otomatis.

Sisa risiko: pengguna tetap bertanggung jawab atas file yang dipilih untuk
diupload dan file eksternal yang diunduh. File dari host eksternal yang
membutuhkan sesi login pihak ketiga dapat gagal karena cookie tidak
dibagikan ke host itu. Artifact di iframe sandbox opaque, srcdoc dengan
origin tidak cocok, worker tanpa respons file yang terlihat frame resmi,
atau origin di luar policy dapat tetap tidak terjangkau aman; diagnostik
harus menunjukkan `no-frame`, `no-retained`, `fetch-failed`, atau
`origin-blocked`, bukan membuka domain baru. Aplikasi tangkapan pihak
ketiga yang dipilih pengguna berada di luar kendali Triad.

### Brief Orkestra dan clipboard

Mitigasi: brief hanya dibuat dari misi yang ditulis pengguna dan disimpan
terenkripsi lokal. Clipboard hanya diisi setelah pengguna menekan Salin
brief, Salin brief review, atau Salin manual. Bagikan memakai pemilih sistem
Android atas ketukan pengguna. Kirim terbantu menampilkan isi lengkap,
layanan, ruangan, dan judul misi sebelum konfirmasi, membuka ruangan exact,
menolak composer berisi draf, dan berhenti bila selector ambigu. Aplikasi
tidak membaca riwayat chat dan tidak mengirim pesan diam diam. Brief selalu
memuat larangan aksi berisiko tanpa tiket eksplisit pengguna.

Sisa risiko: brief bisa berisi konteks sensitif yang ditulis pengguna.
Periksa isi brief dan tujuan bagikan sebelum mengirim.

### Update menimpa dan signing

Mitigasi: package tetap `id.mikuduo.app`, version code naik tiap rilis, dan
APK ditandatangani keystore persisten yang sama di luar repo dengan mode
600. Update menimpa mempertahankan data aplikasi dan enam profil WebView,
jadi pengguna tidak dipaksa login ulang. Nama profil WebView tidak berubah
antar versi dan migrasi data koordinasi bersifat aditif: kunci misi baru
boleh tidak ada di data lama.

Sisa risiko: bila keystore persisten hilang, APK berikutnya bertanda tangan
berbeda dan Android menolak update menimpa. Cadangan folder signing adalah
tanggung jawab pemulihan build, bukan data pengguna di HP.


### Triad Handoff

Mitigasi: aplikasi hanya menghubungi host tetap
`your-handoff.example.invalid` lewat HTTPS. Passphrase dan token sesi
disimpan dalam file terenkripsi AES-GCM dengan kunci Android Keystore terpisah,
tidak masuk log, clipboard, URL, atau WebView. Token dikirim sebagai bearer
header hanya ke API Handoff. Upload wajib dari pemilih file sistem sesudah
pengguna mengisi metadata dan memilih file, dibatasi 20 MB, dan nama file
disanitasi. Download ditulis ke MediaStore Downloads pada Android 10 ke atas.
Logout menghapus sesi lokal dan menghentikan polling. Polling JobScheduler
sekitar 15 menit hanya berjalan bila sudah login dan toggle notifikasi aktif,
dengan baseline pertama tanpa notifikasi.

Sisa risiko: Handoff MVP memakai satu passphrase bersama dan file disimpan di
Cloudflare KV, bukan enkripsi end to end. Siapa pun yang memperoleh passphrase
dapat membaca dan mengunggah paket. Jangan unggah password, cookie, token,
private key, atau data yang tidak boleh berada di Cloudflare. Passphrase yang
tersimpan lokal memudahkan login ulang dan polling, jadi keamanan kunci layar
HP tetap penting.
