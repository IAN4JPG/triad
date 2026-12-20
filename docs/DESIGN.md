# Catatan desain Triad 0.4.0

## Audit versi 0.1.0

- Header besar memakan ruang dan tidak memberi status yang berguna.
- Warna biru generik, tombol teks saja, dan kartu seragam membuat aplikasi
  terasa seperti template dashboard.
- Tab Koordinasi dibuka dengan peringatan panjang sebelum pekerjaan utama.
- Toolbar akun sempit, status memakai nama profil teknis, dan aksi hapus
  terlalu menonjol untuk tindakan destruktif.
- Tugas belum punya prioritas, filter, progres visual, atau edit.
- Spinner dan toast terasa lama. Belum ada animasi, loading state yang
  dirancang, empty state yang kuat, atau ikon konsisten.
- Mode gelap hanya variasi warna dasar, belum punya hierarki permukaan yang
  benar benar dipoles.

## Arah 0.2.0

Identitasnya adalah duet musikal dewasa: teal untuk Leader, coral untuk
Worker, ivory hangat di mode terang, dan tinta teal pekat di mode gelap.
Motif garis paranada dan dua nada dipakai hemat sebagai tanda visual, bukan
dekorasi ramai. Tidak ada gradient murahan, glassmorphism, emoji ikon, atau
kartu bertumpuk tanpa hierarki.

Prinsip interaksi:

- Status dua akun dan isolasi terlihat sejak layar pertama.
- Navigasi bawah besar untuk jempol dengan indikator pill yang bergerak.
- Leader dan Worker terasa sebagai dua ruang berbeda dalam satu keluarga.
- Koordinasi dimulai dari ringkasan kerja, bukan teks peringatan.
- Prioritas, status, bukti, dan review mudah dipindai.
- Animasi hanya untuk orientasi: perpindahan tab, kartu masuk, progres,
  perubahan status, tekan tombol, dan selesai tugas.
- Animasi menghormati skala animator sistem nol sebagai sinyal reduced motion.
- Target sentuh minimal 48dp, label aksesibilitas eksplisit, kontras dijaga
  di mode terang dan gelap.


## Audit screenshot dan arah 0.3.0

Screenshot pengguna menunjukkan header tertutup status bar, kartu akun
melayang di tengah, garis paranada membelah layar, dan WebView kosong.
Akar masalah layout adalah `StaffLinesView` dengan `MATCH_PARENT` di dalam
hero `FrameLayout` yang ditambahkan tanpa `LayoutParams`, sehingga hero
`WRAP_CONTENT` diukur setinggi ruang tersedia dan WebView berbobot sisa
terjepit hampir nol. Host sudah menunjukkan `muse.ai`, jadi halaman
termuat tetapi tidak punya viewport terlihat. Target SDK 35 juga edge to
edge, sedangkan 0.2.0 belum memasang window insets.

0.3.0 mengunci hero akun 68 sampai 84dp menurut tinggi layar, membuat
dekorasi tidak menentukan ukuran wrap parent, memasang insets status bar,
navigation bar, dan cutout, memuat WebView setelah layout nyata, mendukung
popup login resmi dalam profil sama, dan memberi error state yang bisa
dipulihkan.

Bahasa visualnya hitam pekat seperti rasa aplikasi Muse resmi: bersih,
premium, fokus chat, header ringkas, permukaan charcoal sangat halus,
tipografi modern, tombol pill, kartu lembut, navigasi bawah sederhana,
ruang napas cukup, aksen teal dan coral hemat. Texture grain tipis, glow
terkendali, dan paranada samar hanya di latar. Semua aset dan ikon orisinal,
tidak menyalin aset, logo, ikon, atau materi berhak cipta Muse.


## Audit tes pengguna dan arah 0.4.0

Pengguna menguji 0.3.0 dan hasilnya masih kurang memuaskan. Referensinya
adalah tampilan Muse app yang hitam bersih: header avatar ringkas, bubble
chat besar, composer bawah dari halaman Muse sendiri, dan navigasi ikon
yang tidak mencuri ruang. Audit menemukan 0.3.0 masih menumpuk header
sekitar 58dp, hero akun 68 sampai 84dp, padding dan bingkai WebView, serta
navigasi bawah sekitar 81dp. Total chrome lebih dari 200dp sebelum inset,
sehingga ruang chat terasa sempit dan aplikasi terasa seperti dashboard.

0.4.0 memakai satu baris atas 56dp. Di kiri ada ikon Koordinasi 48dp, lalu
selector layanan kecil Muse, Claude, Gemini, selector Leader dan Worker
dengan label peran dan titik status, dan di kanan tombol aksi akun 48dp.
Target sentuh tetap 48dp walau visual pill ringkas. Tidak ada hero, kartu
akun besar, dekorasi membelah layar, ruang kosong raksasa, atau navigasi
bawah besar. WebView full bleed memenuhi sisa layar. Texture hanya sangat
tipis di latar bar atas. Papan Koordinasi dimulai dari ringkasan kecil,
kartu panduan koordinasi otomatis, notifikasi, lalu tugas.

Enam ruang mempunyai profil WebView sendiri: Muse Leader, Muse Worker,
Claude Leader, Claude Worker, Gemini Leader, dan Gemini Worker. Berpindah
layanan tidak mengubah peran terpilih, dan berpindah peran tidak mengubah
layanan terpilih.

Upload memakai pemilih file sistem dan tangkapan resmi Android di ketiga
layanan. Panduan koordinasi menjelaskan peran Leader dan Worker, review
berputar, tiket aksi berisiko, kirim terbantu satu konfirmasi, dan batas
jujur bahwa aplikasi tidak membaca riwayat chat Muse, Claude, atau Gemini.

## Mode Orkestra 0.5.0

Bar atas 56dp dan WebView penuh layar dari 0.4.0 tidak berubah. Mode
Orkestra hidup di papan Koordinasi: kartu panduan tanpa API key, notifikasi,
lalu bagian Mode Orkestra dengan tombol Buat misi dan kartu misi. Tiap
assignment Worker punya status, tombol Salin brief, Bagikan, Buka ruang, dan
aksi status berikutnya yang kontekstual. Hasil masuk dan keputusan review
diisi manual lewat dialog. Kartu Update tanpa login ulang menunjukkan versi
terpasang dan langkah update menimpa. Tidak ada hero baru dan tidak ada
navigasi bawah.

## Kirim terbantu dan download Blob 0.6.0

Kartu sakelar Kirim terbantu berada di Koordinasi sebelum notifikasi.
Sakelar mulai aktif karena fitur diminta eksplisit pengguna, tetapi tidak ada
pengiriman tanpa preview. Assignment yang siap menampilkan Kirim ke Worker
sebagai aksi utama, dengan Salin brief dan Buka ruang tetap terlihat. Hasil
yang masuk menampilkan Kirim ke Leader. Preview dialog menampilkan layanan,
ruangan, judul misi, peringatan lampiran manual, dan isi pesan lengkap yang
bisa digulir serta dipilih. Tombol konfirmasi tunggal adalah Kirim sekarang;
Salin manual dan Batal tetap tersedia.

Sesudah konfirmasi, ruangan exact dibuka dan proses berjalan fail closed:
halaman chat resmi saja, satu composer kosong, teks hasil isi persis, satu
tombol kirim spesifik yang aktif, satu klik, lalu composer bersih sebagai
bukti. Kegagalan menampilkan dialog alasan dan fallback salin manual. Hasil
tidak pasti tidak menaikkan status dan memperingatkan risiko dobel.

Download Blob tidak mengubah UI. Retensi Blob sejak `createObjectURL` di
frame origin resmi, termasuk iframe, menggantikan fetch async sesudah
`revokeObjectURL` sebagai jalur utama. Nama anchor `download` dipakai bila
content disposition kosong.

## Logo 0.5.1

Logo pilihan pengguna opsi putih 4 dipakai sebagai adaptive icon: huruf M
dua lengkung putih transparan di safe zone, background hitam pekat, dan
monochrome icon memakai bentuk M yang sama. Nama tampil aplikasi menjadi Triad pada rilis ini, package tetap
id.mikuduo.app agar update menimpa dan sesi login tetap utuh.


## Diagnostik download 0.6.1

Bukti HP sesudah 0.6.0 menunjukkan laporan Markdown Muse Worker masih
gagal dengan nama generik. UI download tetap tidak berubah kecuali pesan
kegagalan sekarang membawa kode diagnostik singkat agar pengguna bisa
melaporkan penyebab tanpa membagikan URL atau isi file. Proses pending
tidak lagi dibunuh oleh fallback fetch yang gagal sebelum tenggat. Nama
file dicoba dari metadata kontrol yang diklik dan kandidat respons file
terbaru yang sempit, tetapi nama generik masih mungkin bila Muse tidak
memberi metadata yang terjangkau. Keberhasilan di HP belum diklaim sampai
pengguna menguji laporan yang sama sesudah update menimpa.


## Top bar dan transisi 0.6.1

Screenshot pengguna menunjukkan pill Leader Worker sempit dan teks Worker
berdesakan dengan titik status. Audit lebar 320, 360, 390, 412, dan 430dp
menghasilkan anggaran top bar responsif: ikon 40dp pada 320dp, 44dp pada
360dp, 48dp pada 390dp ke atas, selector tetap 48dp, dan item selector
seimbang. Label memakai auto size terbatas untuk font scale besar. Titik
status dipindah ke bawah label. Indikator aktif memakai inset simetris,
tidak lagi bergeser oleh margin awal, dan animator lama dibatalkan.

Transisi ruangan adalah crossfade 220ms dengan geser 10dp masuk dan 8dp
keluar sesuai arah urutan slot. View lama hanya dilepas sesudah fade selesai,
view baru adalah view ruangan yang sama, dan WebView tidak reload. Reduced
motion langsung menampilkan ruangan tujuan. Window insets mencakup system
bars, cutout, gesture bar, dan IME. Popup login tetap di dalam shell ruangan
dan tidak menutup top bar. Hasil visual HP belum diklaim sempurna sebelum
pengguna menguji update.


## Triad Handoff 0.7.0

Kartu Handoff memakai bahasa visual yang sama dengan screenshot Koordinasi:
hitam pekat, kartu gelap, aksen teal, chip status, dan tombol pill. Kartu
ditempatkan sebelum panduan Mode Orkestra agar file masuk keluar langsung
terlihat tanpa mengubah top bar, selector, enam WebView, kirim terbantu, atau
papan tugas. Baris file menampilkan kode misi dan status di kepala, judul,
pengirim, waktu, ukuran, nama file, hash pendek, catatan bila ada, dan satu
aksi download. Animasi masuk mengikuti DuoMotion dan reduced motion.

Filter daftar Handoff tersedia untuk Semua, Leader, Worker, User, dan status. Teto di chat tidak polling sendiri; Triad memberi notifikasi ke pengguna sekitar tiap 15 menit, lalu pengguna memberi kode misi ke Teto. Refresh manual tetap tersedia.

## Rombak pastel 0.8.0

Arah visual baru adalah pastel ungu, peach, dan biru, permukaan putih krem,
kartu radius besar, bayangan sangat halus, pill selector, ikon dalam lingkaran
lembut, dan spacing lega. Logo aplikasi adalah simbol coretan putih di hitam
dari foto pilihan pengguna, tanpa teks, dipakai pada adaptive icon dan tile
brand Koordinasi serta loading. Tidak ada aset atau karakter dari referensi
UI yang disalin.

Gerak memakai alpha, translasi, dan skala 180 sampai 360ms dengan easing
lembut. Reduced motion mematikan gerak nonesensial. Optimasi terukur pada
jalur UI: indikator selector beranimasi lewat translation dan scale tanpa
layout per frame, warna dicache per mode malam, tekstur pastel statis tanpa
loop grain, typeface dicache, dan progres WebView diperbarui per bucket 5
persen. WebView, profil, data, keamanan, keyboard, dan fitur tidak diubah.

## Dashboard berkelompok dan feed aktivitas 0.8.1

Koordinasi dimulai dari panel gelap Kerja dengan filter pill Semua,
Menunggu, Diproses, dan Selesai. Misi Draf atau Brief siap masuk Menunggu;
status terkirim sampai perlu perbaikan masuk Sedang diproses; Selesai tetap
Selesai. Handoff Brief dan Hasil masuk masuk Menunggu karena menunggu tindak
lanjut; Dikerjakan, Direview, dan Perlu revisi masuk Sedang diproses.
Tugas Draf masuk Menunggu; Diteruskan dan Perlu review masuk Sedang
diproses. Baris dashboard hanya indikator, judul satu baris, metadata, dan
status; detail dibuka per item.

Triad Handoff menjadi alur Upload paket sebagai aksi utama, status proses dan
jumlah tertunda tepat di bawahnya tanpa persen palsu, lalu Refresh, Buka
Handoff, dan Logout sebagai aksi sekunder. Koneksi dan waktu sinkron terakhir
menjadi label kecil. Aktivitas tampil sebagai feed peran, tindakan, kode,
judul satu baris, waktu, dan status. Nama file, ukuran, SHA256 penuh, dan
catatan hanya ada di detail, dengan Download tetap tersedia dari detail.

Logo launcher memakai simbol yang sama dengan foreground diperkecil ke
330 dari kanvas 768, padding kanvas 28,5 persen, agar diagonal simbol masuk
safe zone lingkaran adaptive icon. Preview mask lingkaran dan squircle
memastikan tiga titik dan sapuan lengkung utuh. Tile brand, loading, dan
empty state memakai aset yang sama sehingga tidak ikut kepotong.

## Keyboard dan bar atas minimal 0.8.3

Screenshot 0.8.2 menunjukkan composer Muse tertutup keyboard sedangkan
Claude dan Gemini naik. Akar masalahnya decorFitsSystemWindows false:
jendela edge to edge tidak menyusut oleh adjustResize dan inset IME
diabaikan, sehingga WebView Muse tetap setinggi layar di belakang
keyboard. Halaman Claude dan Gemini menyesuaikan visual viewport sendiri.

Perbaikan menerapkan inset IME tepat sekali sebagai padding bawah absolut
pada kontainer konten, bukan root dan bukan top bar. Padding sama dengan
maksimum inset sistem dan IME karena inset IME sudah mencakup area
navigasi, jadi tidak pernah system tambah IME. WindowInsetsAnimationCompat
memperbarui nilai absolut yang sama tiap frame animasi, sehingga tidak
akumulatif dan tidak melompat. Inset IME dihapus sebelum diteruskan ke
anak view, jadi WebView tidak menerima sinyal keyboard kedua. Fokus tidak
diubah. Ini berbeda dari double resize lama, yaitu padding IME root saat
inset masih diteruskan ke WebView, yang membuat Gemini kehilangan fokus
dan keyboard tertutup sendiri.

Bar atas satu baris 56dp: ikon Koordinasi, grup Muse Claude Gemini, grup
Leader Worker, ikon informasi. Tulisan Model dan Peran serta garis bawah
selektor dihapus. Label aksesibel, tooltip, latar aktif kontras, bobot
teks aktif, outline, jarak antargrup, dan target selector 48dp tetap ada.
Keyboard dan tampilan akhir tetap perlu dibuktikan di HP pengguna.
