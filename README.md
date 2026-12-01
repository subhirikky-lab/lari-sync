# LariSync ⚡

**GPS dari HP Android, HR & cadence dari Redmi Watch → satu aktivitas rapi di Strava.**

Masalahnya: GPS Redmi Watch 5 Lite sering telat dapat sinyal atau hilang di tengah lari, jadi rute, jarak, dan pace di Strava ngaco.
Solusinya: HP Android (mis. Samsung Note 10, tanpa SIM juga bisa) jadi "antena GPS", jam tetap merekam HR, cadence, dan langkah. Setelah lari, LariSync menggabungkan keduanya berdasarkan waktu dan meng-upload ke Strava.

| Data | Sumber |
|---|---|
| Rute, jarak, pace, split | GPS HP Android |
| HR, cadence, langkah | Redmi Watch (lewat Mi Fitness → Strava) |
| Stride | Langkah jam ÷ jarak GPS |

---

## 1. Download & install APK

1. Di HP Android, buka: **https://github.com/subhirikky-lab/lari-sync/releases/download/latest/LariSync.apk**
2. Kalau muncul peringatan "install dari sumber tidak dikenal", izinkan untuk browser yang dipakai.
3. Install → buka **LariSync**.

APK dibuat otomatis oleh GitHub Actions setiap ada perubahan kode (tab **Actions** di repo ini).

## 2. Bikin kunci Strava API (sekali saja, gratis)

1. Buka **https://www.strava.com/settings/api** (login akun Strava kamu).
2. Isi:
   - **Application Name**: `LariSync`
   - **Category**: `Training`
   - **Website**: `https://github.com/subhirikky-lab/lari-sync`
   - **Authorization Callback Domain**: `localhost`  ← wajib persis begini
3. Upload ikon apa saja, setujui syaratnya, lalu **Create**.
4. Catat **Client ID** dan **Client Secret**.

## 3. Hubungkan di aplikasi

1. Di LariSync tap ⚙️ (**Setup**).
2. Isi Client ID & Client Secret → **Hubungkan Strava** → login → **Authorize**.
3. Tap **Matikan optimasi baterai** supaya Samsung tidak mematikan GPS saat layar mati.

> Client ID/Secret hanya disimpan di HP kamu, tidak ada di kode (repo ini publik).

## 4. Cara pakai tiap lari

1. **Sebelum lari:** buka LariSync, tunggu tulisan **"GPS siap, gas! ✅"**, tap **GAS!** — lalu start lari di jam.
2. **Selesai:** stop lari di jam, tap **STOP** di HP.
3. **Di rumah (WiFi):** biarkan jam sync ke Mi Fitness (iPhone) → otomatis masuk Strava.
4. **Buka rekaman di LariSync:**
   1. **Cari & gabung** → cek peta, jarak, pace, HR, cadence, split.
   2. **Buka aktivitas Mi Fitness di Strava → ⋯ → Delete** (Strava menolak 2 aktivitas di jam yang sama).
   3. **Upload ke Strava 🚀** → selesai.

## Cara kerja pengolahan GPS

- Titik GPS yang meloncat (lebih cepat dari pace 2:30/km) dibuang dan diganti interpolasi waktu.
- Rute dihaluskan dengan filter Kalman maju-mundur, getaran < 1 m tidak dihitung jarak.
- Lebih lambat dari 25:00/km dianggap berhenti (tidak masuk waktu bergerak).
- Hanya rentang waktu yang terekam oleh **kedua** alat yang dipakai; selisih start beberapa detik disesuaikan otomatis.
- Uji simulasi (lari 5,19 km, GPS jam ngaco + hilang 2 menit): jarak hasil gabungan 5,21 km (selisih 0,4%).

## Build sendiri

Tidak perlu Android Studio: setiap push ke `main` menjalankan `.github/workflows/build.yml` (Gradle 8.7, JDK 17) dan menerbitkan `LariSync.apk` ke Release `latest`.

Kotlin + Jetpack Compose · minSdk 26 · targetSdk 34.
