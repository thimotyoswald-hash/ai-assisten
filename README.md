# Teman AI (Android + Vercel Proxy)

Aplikasi Android berbahasa Indonesia (**Teman AI**) yang memungkinkan kamu ngobrol santai dengan AI langsung dari aplikasi maupun langsung dari **bar notifikasi interaktif** (`NotificationCompat.MessagingStyle` + `RemoteInput`), tanpa `AccessibilityService` dan tanpa menyimpan API key di dalam APK.

## Fitur Utama

- **Perintah `111`**: Memunculkan notifikasi interaktif gaya chat milik aplikasi **Teman AI**.
- **Balas Langsung dari Notifikasi (Inline Reply)**: Balas obrolan dari bar notifikasi sambil mempertahankan riwayat percakapan terakhir agar respons AI tetap nyambung.
- **Status `"Sedang mengetik..."` + WorkManager**: `ChatActionReceiver` langsung memperbarui notifikasi dengan status `"Sedang mengetik…"` dan menyerahkan request jaringan ke `AiReplyWorker` (`WorkManager`) agar aman meski respons model Gemini Pro memakan waktu >10 detik.
- **Perintah `222` / Tombol `Tutup (222)`**: Menutup notifikasi dan membersihkan sesi obrolan aktif (baik dari input aplikasi, kolom balas notifikasi, maupun tombol aksi tutup pada notifikasi).
- **Arsitektur Aman**: API key disimpan di Vercel Environment Variables (`VERTEX_API_KEY`), bukan di kode sumber Android.

## Struktur Project

- `api/chat.js` — Serverless function Vercel yang meneruskan percakapan ke Vertex AI Express Mode (`x-goog-api-key`).
- `app/` — Project Android Kotlin + AppCompat XML (`com.temanai.assistant`).
- `.github/workflows/android_build.yml` — Workflow GitHub Actions untuk build `app-debug.apk` di cloud tanpa Android Studio / SDK lokal.

## Cara Deploy Backend ke Vercel

1. Masuk ke folder project dan deploy ke Vercel (atau hubungkan repository GitHub ke Vercel):
   - Set Environment Variables di **Vercel Dashboard → Settings → Environment Variables**:
     - `VERTEX_API_KEY`: API Key Vertex AI Express Mode baru milikmu
     - `GEMINI_MODEL`: `gemini-2.5-pro` (opsional; default sudah `gemini-2.5-pro`)
2. Setelah deploy selesai, salin URL endpoint menjadi:
   `https://<nama-project-anda>.vercel.app/api/chat`
3. Kamu bisa memasukkan URL tersebut di:
   - `app/build.gradle.kts` (`buildConfigField("String", "BACKEND_URL", ...)`), **atau**
   - langsung di dalam aplikasi lewat tombol **Atur URL Backend**.

## Cara Build & Unduh APK lewat GitHub Actions

1. Push repository ini ke GitHub (`main` atau `master`).
2. Buka tab **Actions** di repository GitHub kamu, pilih workflow **Build Android Debug APK**.
3. Setelah selesai (centang hijau), buka run tersebut dan unduh artifact **`teman-ai-debug-apk`** yang berisi `app-debug.apk`.
