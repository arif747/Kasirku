# KasirKu

**KasirKu** adalah aplikasi kasir (*Point of Sale*) Android modern berbasis **Kotlin** dan **Jetpack Compose** untuk membantu pengelolaan transaksi eceran maupun grosir secara cepat, rapi, dan real-time.

## Fitur Utama

- **Kasir Eceran & Menu Grosir** — Hitung transaksi cepat dengan dukungan harga bertingkat grosir, pilihan variasi produk, pajak/PPN, serta diskon per item maupun diskon transaksi.
- **Katalog Produk & Variasi** — Kelola stok otomatis, harga modal (HPP), harga eceran, harga grosir dengan minimal pembelian, kategori kustom, serta SKU/barcode.
- **Scan Resi Otomatis** — Pindai resi pengiriman atau struk belanja melalui kamera, galeri, maupun file PDF menggunakan pengenalan teks (*OCR*) dan barcode.
- **Struk Digital & Printer Termal Bluetooth** — Cetak struk ke printer termal Bluetooth (58mm / 80mm) dengan dukungan *auto-cut*, atau bagikan struk digital langsung ke pelanggan.
- **Riwayat Transaksi & Laporan Keuangan** — Pantau omzet harian, rincian metode pembayaran (Tunai, QRIS, Transfer, Belum Dibayar), pengeluaran operasional, serta laporan laba kotor dan laba bersih.
- **Backup & Pemulihan Data** — Ekspor dan pulihkan seluruh data toko, produk, riwayat transaksi, dan pengeluaran dalam format `.json`, dengan dukungan mode lokal maupun sinkronisasi akun Google.

## Teknologi

- **Bahasa & UI:** Kotlin, Jetpack Compose, Material Design 3
- **Database Lokal & Cloud:** Room Database, Cloud Firestore, Firebase Authentication (Google Sign-In)
- **Kamera & Pemindaian:** CameraX, ML Kit Barcode Scanning & Text Recognition
- **Serialisasi:** Moshi (KSP Codegen)

## Rilis APK & AAB (GitHub Releases)

Repository ini dilengkapi workflow otomatis (`.github/workflows/publish-apk.yml`) untuk memvalidasi dan memublikasikan APK serta AAB prebuilt ke halaman **GitHub Releases** setiap kali berkas distribusi di folder `apk-distribution/` diperbarui.

- **Application ID:** `com.arifraider.kasirku.rxmpaz`
- **Unduhan Debug APK Terbaru:** `https://github.com/<username>/<repo>/releases/latest/download/app-debug.apk`
- **Unduhan Debug AAB Terbaru:** `https://github.com/<username>/<repo>/releases/latest/download/app-debug.aab`
- **Unduhan Release AAB (Unsigned / Signed):** `https://github.com/<username>/<repo>/releases/latest/download/app-release-unsigned.aab` (otomatis menjadi `app-release.aab` bertanda tangan jika **GitHub Secrets** sudah diisi)

### Menandatangani Release AAB di GitHub Actions

Demi keamanan, file keystore rilis (`*.jks` / `*.keystore`) diabaikan oleh `.gitignore` dan tidak disimpan di repositori. Untuk menghasilkan `app-release.aab` bertanda tangan otomatis di GitHub Releases:

1. Buat upload keystore di perangkat Anda:
   `keytool -genkey -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload`
2. Encode keystore ke base64 (mis. `base64 -w 0 my-upload-key.jks`).
3. Tambahkan **Repository Secrets** di GitHub (**Settings → Secrets and variables → Actions**):
   - `RELEASE_KEYSTORE_BASE64` — isi base64 keystore
   - `RELEASE_STORE_PASSWORD` — password keystore
   - `RELEASE_KEY_ALIAS` — alias key (default: `upload`)
   - `RELEASE_KEY_PASSWORD` — password key
