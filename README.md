# Teman AI (Android + Google AI Studio)

Aplikasi Android berbahasa Indonesia (**Teman AI**) yang langsung siap dipakai begitu terpasang — pengguna tidak perlu menempelkan API key di dalam aplikasi. Pengguna cukup mengetik **`111`** untuk memunculkan notifikasi chat interaktif (`NotificationCompat.MessagingStyle` + `RemoteInput`), mengobrol santai langsung dari bar notifikasi, dan mengetik **`222`** atau menekan **Tutup (222)** untuk menutup notifikasi serta membersihkan sesi.

## Fitur Utama

- **Langsung Pakai (Zero Input Key di HP)**: Token dari `https://aistudio.google.com/api-keys` disuntikkan secara otomatis saat proses build cloud di GitHub Actions melalui `secrets.GEMINI_API_KEY`, tanpa menulis API key di kode sumber GitHub.
- **Perintah `111`**: Memunculkan notifikasi interaktif gaya chat milik aplikasi **Teman AI** sendiri (tanpa `AccessibilityService`).
- **Balas Langsung dari Notifikasi (Inline Reply)**: Menjaga riwayat percakapan terakhir agar respons AI tetap nyambung.
- **Status `"Sedang mengetik..."` + WorkManager**: `ChatActionReceiver` langsung memperbarui notifikasi dengan status `"Sedang mengetik…"` dan menyerahkan request API ke `AiReplyWorker` (`WorkManager`) agar aman meski respons model Gemini Pro memakan waktu >10 detik.
- **Perintah `222` / Tombol `Tutup (222)`**: Menutup notifikasi dan membersihkan sesi obrolan aktif (baik dari input aplikasi, kolom balas notifikasi, maupun tombol aksi tutup pada notifikasi).

## Cara Setup & Build APK di GitHub Actions

1. Buat API key di **https://aistudio.google.com/api-keys**.
2. Push project ini ke repository GitHub (disarankan repository **Private** karena APK hasil build akan menyertakan token untuk pemakaian pribadi).
3. Di repository GitHub kamu, buka **Settings → Secrets and variables → Actions**:
   - Di tab **Secrets**, klik **New repository secret**:
     - Name: `GEMINI_API_KEY`
     - Secret: tempel API key Google AI Studio kamu.
   - *(Opsional)* Di tab **Variables**, tambahkan `GEMINI_MODEL` jika ingin memakai model lain (default: `gemini-2.5-pro`, atau mis. `gemini-3-pro-preview` / `gemini-2.5-flash`).
4. Buka tab **Actions** → pilih workflow **Build Android Debug APK** → klik **Run workflow** (atau trigger otomatis via push ke `main`/`master`).
5. Setelah selesai, unduh artifact **`teman-ai-debug-apk`** (`app-debug.apk`) dan install di HP Android kamu.
6. Buka **Teman AI**, langsung ketik **`111`** (dan izinkan notifikasi saat diminta) untuk mulai mengobrol!
