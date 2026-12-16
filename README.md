# AoW2 Map Editor (Android)

Edit Map Art of War 2 - Global Liberation (.jar), tambah map baru, dan patch JAR agar map baru terbaca.
<img width="1440" height="1534" alt="Map Editor" src="https://github.com/user-attachments/assets/cb05e7e6-1563-4d64-a796-d05747ad1e91" />





## Fitur Utama
 * Editor Peta & Visual Asli: Edit terrain, objek dekorasi, bangunan, tembok, hingga 7 misi kampanye bawaan (K1–K7). Merender sprite berlapis sesuai aslinya (termasuk warna tim ungu/hijau), dilengkapi alat Bucket, Pipette, tampilan overlay ID, Undo/Redo, serta validasi status melalui menu Info.
 * Kontrol AI & Editor Skrip:
   * Rally Point & Route: Atur titik kumpul pabrik AI dan jalur gelombang serangan (route).
   * Zone AI: Tentukan area persegi tempat AI membangun ulang struktur yang hancur.
   * Script & Text: Edit hingga 100 event skrip dengan daftar perintah (Op 20–39) dan daftar unit yang sudah diterjemahkan, serta edit teks briefing (encoding Windows-1251) dan dialog pembicara.
 * Generator Peta Acak (Random): Buat peta secara instan dengan pilihan tata letak terencana (River, Mountain, Forest, Desert) atau mode klasik. Otomatis menjaga jarak aman musuh, menyeimbangkan kebutuhan daya listrik bangunan, dan memadatkan ukuran file peta.
 * Multi Custom Campaign: Buat dan kelola hingga 8 campaign (masing-masing maksimal 20 misi) dalam satu JAR, lengkap dengan pratinjau layar teks J2ME dan dukungan impor/ekspor proyek .aowcc.
 * Edit Tanpa JAR & Ekspor PNG: Edit file peta mentah atau peta bawaan aplikasi tanpa memerlukan file .jar game, serta simpan seluruh tampilan peta beserta lapisan aktifnya menjadi gambar .png.
 * Auto-Patch JAR: Memodifikasi bytecode game secara otomatis saat menyimpan JAR untuk mendukung hingga 100 slot peta, kepemilikan bangunan/unit silang antar pihak, produksi unit AI pada bangunan kustom, dan sistem save terpisah untuk Custom Campaign.

## Cara Pemakaian
 * Buka File: Pilih Buka JAR untuk memuat file game .jar, atau Edit map langsung untuk mengedit file peta tunggal.
 * Edit Peta: Ketuk sel peta untuk mengedit menggunakan toolbar 4 baris (Terrain, Object, Build, Move/Remove, Unit, R-Point, Route, Script, Zone, Text, Info, PNG). Gunakan dua jari untuk zoom dan menggeser layar.
 * Buat Konten Baru: Gunakan Map baru (buat peta kosong ukuran 20–120 sel atau salin peta yang ada) atau Custom Campaign untuk menyusun rangkaian misi kustom.
 * Simpan & Mainkan: Tekan Simpan JAR hasil edit untuk mem-patch dan mengekspor file .jar, lalu jalankan hasilnya di J2ME Loader.

## Batasan & Catatan
 * Ukuran Peta: Maksimal 20.000 byte per peta (batas buffer RecordStore game). Gunakan tombol Info sebelum menyimpan untuk memastikan tidak ada error validasi.
 * Batas Entitas Game: Maksimal 50 bangunan per pihak (di luar tembok), 100 event skrip, 10 route (total 50 titik) per grup AI, dan 4 rally point per grup.
 * Aset & Kompatibilitas: APK sudah membawa aset grafis bawaan (i0, d0, ml), tetapi akan otomatis memprioritaskan aset dari dalam JAR jika tersedia (mendukung mod tekstur). Aplikasi menggunakan ID paket com.aowmod.gl.mapeditor.
<details>
<summary><b>Detail Teknis & Pengujian (Developer)</b></summary>
 * Arsitektur: Logika pemrosesan peta, patcher, dan generator acak berada di paket Java murni aowtool.*, terpisah dari UI Android (com.aowmaps.*).
 * Bytecode Patching: ClassPatcher dan CustomCampaignPatcher menyisipkan instruksi menggunakan lompatan goto di akhir metode pada aow2, e.class, dan h.class sehingga tidak menggeser offset maupun tabel eksepsi, serta bersifat idempoten (aman dijalankan berulang kali pada JAR yang sudah di-patch).
 * Pengujian Desktop: Berbagai skrip verifikasi round-trip, emulasi flag pemilik, analisis aliran data ASM, dan uji generator acak tersedia di direktori tools/test/.
</details>

Fitur Utama
 * Editor Peta & Visual Asli: Edit terrain, objek dekorasi, bangunan, tembok, hingga 7 misi kampanye bawaan (K1–K7). Merender sprite berlapis sesuai aslinya (termasuk warna tim ungu/hijau), dilengkapi alat Bucket, Pipette, tampilan overlay ID, Undo/Redo, serta validasi status melalui menu Info.
 * Kontrol AI & Editor Skrip:
   * Rally Point & Route: Atur titik kumpul pabrik AI dan jalur gelombang serangan (route).
   * Zone AI: Tentukan area persegi tempat AI membangun ulang struktur yang hancur.
   * Script & Text: Edit hingga 100 event skrip dengan daftar perintah (Op 20–39) dan daftar unit yang sudah diterjemahkan, serta edit teks briefing (encoding Windows-1251) dan dialog pembicara.
 * Generator Peta Acak (Random): Buat peta secara instan dengan pilihan tata letak terencana (River, Mountain, Forest, Desert) atau mode klasik. Otomatis menjaga jarak aman musuh, menyeimbangkan kebutuhan daya listrik bangunan, dan memadatkan ukuran file peta.
 * Multi Custom Campaign: Buat dan kelola hingga 8 campaign (masing-masing maksimal 20 misi) dalam satu JAR, lengkap dengan pratinjau layar teks J2ME dan dukungan impor/ekspor proyek .aowcc.
 * Edit Tanpa JAR & Ekspor PNG: Edit file peta mentah atau peta bawaan aplikasi tanpa memerlukan file .jar game, serta simpan seluruh tampilan peta beserta lapisan aktifnya menjadi gambar .png.
 * Auto-Patch JAR: Memodifikasi bytecode game secara otomatis saat menyimpan JAR untuk mendukung hingga 100 slot peta, kepemilikan bangunan/unit silang antar pihak, produksi unit AI pada bangunan kustom, dan sistem save terpisah untuk Custom Campaign.
 
 
## Cara Pemakaian
 * Buka File: Pilih Buka JAR untuk memuat file game .jar, atau Edit map langsung untuk mengedit file peta tunggal.
 * Edit Peta: Ketuk sel peta untuk mengedit menggunakan toolbar 4 baris (Terrain, Object, Build, Move/Remove, Unit, R-Point, Route, Script, Zone, Text, Info, PNG). Gunakan dua jari untuk zoom dan menggeser layar.
 * Buat Konten Baru: Gunakan Map baru (buat peta kosong ukuran 20–120 sel atau salin peta yang ada) atau Custom Campaign untuk menyusun rangkaian misi kustom.
 * Simpan & Mainkan: Tekan Simpan JAR hasil edit untuk mem-patch dan mengekspor file .jar, lalu jalankan hasilnya di J2ME Loader.
Batasan & Catatan
 * Ukuran Peta: Maksimal 20.000 byte per peta (batas buffer RecordStore game). Gunakan tombol Info sebelum menyimpan untuk memastikan tidak ada error validasi.
 * Batas Entitas Game: Maksimal 50 bangunan per pihak (di luar tembok), 100 event skrip, 10 route (total 50 titik) per grup AI, dan 4 rally point per grup.
 * Aset & Kompatibilitas: APK sudah membawa aset grafis bawaan (i0, d0, ml), tetapi akan otomatis memprioritaskan aset dari dalam JAR jika tersedia (mendukung mod tekstur). Aplikasi menggunakan ID paket com.aowmod.gl.mapeditor.

<details>
<summary><b>Detail Teknis & Pengujian (Developer)</b></summary>
 * Arsitektur: Logika pemrosesan peta, patcher, dan generator acak berada di paket Java murni aowtool.*, terpisah dari UI Android (com.aowmaps.*).
 * Bytecode Patching: ClassPatcher dan CustomCampaignPatcher menyisipkan instruksi menggunakan lompatan goto di akhir metode pada aow2, e.class, dan h.class sehingga tidak menggeser offset maupun tabel eksepsi, serta bersifat idempoten (aman dijalankan berulang kali pada JAR yang sudah di-patch).
 * Pengujian Desktop: Berbagai skrip verifikasi round-trip, emulasi flag pemilik, analisis aliran data ASM, dan uji generator acak tersedia di direktori tools/test/.
</details>
