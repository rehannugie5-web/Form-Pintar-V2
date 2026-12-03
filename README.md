# FormPintar (Android)

Aplikasi Android untuk membaca Google Form, menjawab dengan OpenAI/ChatGPT, Gemini, atau Claude, dan mengisinya setelah kamu periksa. Menyediakan tombol floating overlay.

## Build APK
1. Pasang Android Studio (Koala atau lebih baru) di komputer.
2. File > Open, pilih folder FormPintar ini. Tunggu Gradle sync selesai.
3. Build > Build Bundle(s) / APK(s) > Build APK(s).
4. APK ada di app/build/outputs/apk/debug/app-debug.apk. Kirim ke HP dan pasang (izinkan "Install unknown apps").

Atau sambungkan HP (USB debugging aktif) dan tekan Run.

## Pakai
1. Ketuk Atur, pilih OpenAI, Gemini, atau Claude, lalu isi API key dari penyedia yang dipilih. API key disimpan terenkripsi menggunakan Android Keystore.
2. Tempel link form lalu Buka. Bisa juga Bagikan link form dari Chrome ke FormPintar.
3. Jawab dengan AI, periksa jawaban, Isi ke form. Tombol Kirim kamu tekan sendiri.
4. Ketuk Aktifkan Floating App dan izinkan tampil di atas aplikasi lain. Gelembung FP dapat digeser dan diketuk untuk membuka aplikasi.

## Batasan
- Form yang mewajibkan login Google tidak bisa dibuka: Google memblokir login di WebView.
- Form multi-halaman: ketuk Berikutnya, lalu jalankan lagi per halaman.
- Grid, tanggal, jam, dan unggah file dilewati. Pertanyaan gambar tidak terbaca.
- Floating overlay memerlukan izin “Tampil di atas aplikasi lain” dan menampilkan notifikasi selama aktif.

## Build APK tanpa komputer (GitHub Actions)
1. Buat repo baru di github.com (boleh dari HP), unggah semua isi folder ini termasuk .github/workflows/build.yml.
2. Buka tab Actions, jalankan "Build APK" (Run workflow). Tunggu sekitar 3-5 menit.
3. Buka hasil run, unduh artifact FormPintar-apk (zip berisi app-debug.apk), ekstrak, lalu pasang.
