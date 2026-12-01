# Auralys Lyrics Overlay (Android)

Aplikasi Android ringan yang membaca lagu yang sedang diputar di **Auralys** (plus Spotify, YouTube Music, Apple Music, SoundCloud, Metrolist, dll.) secara langsung di HP Android — **tanpa perlu PC** — lalu menampilkan lirik sinkron `.lrc` secara melayang dan **100% tembus sentuhan (click-through)** di atas **Starling Launcher**!

## Fitur Utama
- **Auto-detect Auralys & semua pemutar musik Android** lewat `NotificationListenerService` + `MediaSessionManager` (Auralys diprioritaskan otomatis).
- **Lirik sinkron real-time** dari `LRCLIB` + fallback `lyrics.ovh`.
- **100% Click-Through (`FLAG_NOT_TOUCHABLE`)**: tidak pernah menghalangi tombol gerak, inventory, atau hotbar saat main Minecraft di Starling Launcher.
- **Kustomisasi langsung**: posisi vertikal (bisa ditaruh pas di atas hotbar atau di atas layar), ukuran teks, warna putih simpel / cyan / hijau / kuning, preview baris berikutnya, dan timing offset (`±250ms`).

## Cara Build APK

### Opsi 1 — Tanpa Install Android Studio (Gratis lewat GitHub Actions)
1. Upload folder `auralys-lyrics-overlay` ini ke repository GitHub baru milikmu.
2. Buka tab **Actions** → workflow **Build Android APK** berjalan otomatis.
3. Download artifact **`AuralysLyricsOverlay-debug-apk`** (`app-debug.apk`) langsung di HP Android, lalu install!

### Opsi 2 — Build Lokal dengan Android Studio
1. Buka folder `auralys-lyrics-overlay` di **Android Studio**.
2. Klik **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
3. Copy `app/build/outputs/apk/debug/app-debug.apk` ke HP Android dan install.

## Cara Pakai di HP
1. Buka **Auralys Lyrics**, tekan **Aktifkan** pada **Akses Notifikasi** & **Tampil di Atas Aplikasi Lain**.
2. Tekan **Mulai Floating Lyrics**.
3. Putar lagu di **Auralys**, lalu buka **Starling Launcher** — lirik otomatis tampil sinkron di atas game!
