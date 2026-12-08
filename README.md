# AoW2 Map Editor (Android)

Edit Map Art of War 2 - Global Liberation (.jar), tambah map baru, dan patch JAR agar map baru terbaca.
<img width="1440" height="1534" alt="Map Editor" src="https://github.com/user-attachments/assets/cb05e7e6-1563-4d64-a796-d05747ad1e91" />



## Pemakaian
1. **Buka JAR** -> pilih file game.
2. Ketuk map untuk mengedit. Baris 1: Inspect / ID / Terrain / Pipette / Bucket (Isi Zona). Baris 2: Object+ / Object- / Build+ / Build- / Edit. Baris 3: Move / Remove / Unit / R-Point (Rally Point) / Route. Baris 4: Script / Zone / Text / Info. Cubit untuk zoom.
3. **Map baru**: pilih **Buat dari awal...** (isi nama, lebar, tinggi 20-120 sel, dan tileset; map kosong yang bisa diedit) atau **Salin dari map...** (salin map yang ada lalu bisa diedit).
4. **Simpan JAR** -> jalankan JAR hasilnya di J2ME Loader.

Tombol layar utama (v1.9.4, urut): **1. Buka JAR**, **2. Edit map langsung (tanpa JAR)**, **3. Custom Campaign (daftar campaign)**, **4. Map baru**, **5. Import map**, **6. Simpan JAR hasil edit**.

## Bangunan dan unit
- **Bangunan** dibaca dari data peta (tipe, posisi, grup AI) dan digambar dengan sprite aslinya. Tipe 0-7 = pemain (kotak ungu; tipe 7 = peluncur rudal), 8-14 = musuh (kotak hijau).
  - **Tembok** (1x1): tipe 15-19 = pemain, 25-29 = musuh. Disimpan di daftar bangunan yang sama dan tidak memakai batas 50 bangunan per pihak.
  - **Build+**: pilih tipe di palet, ketuk peta untuk menaruh (ditolak bila keluar peta, menimpa bangunan lain, atau melewati batas 50 bangunan per pihak).
  - **Build-**: ketuk bangunan untuk menghapus.
  - **Move**: sentuh bangunan lalu seret; hanya bergerak ke posisi yang muat.
  - **Edit**: ketuk bangunan untuk mengubah tipe, X, Y, dan grup AI (0-2), atau menghapusnya.
  - Ketuk sel mana pun di mode Geser untuk melihat info bangunan di sana.
- **Unit**: game tidak menaruh unit secara statis. Unit muncul dari skrip peta (perintah spawn). Tombol **Unit** menampilkan titik spawn itu (ungu = pihak pemain, hijau = pihak musuh); ketuk sel untuk detail (kode, jeda, grup). Bagian ini hanya dibaca.
- Undo ikut membatalkan perubahan bangunan.

## Tampilan gambar game
- Bangunan digambar per lapis seperti di game: lapis dasar, lapis atas (menara, atap, blok batu tembok), dan kepala peluncur rudal. Ini menggantikan versi lama yang hanya menggambar lapis dasar sehingga sprite tampak terpotong.
- Sel peta 30x20 px seperti di game; tile digambar dari sheet `i0` (PNG + mask alpha) lewat tabel `d0` dan `ml` (lihat komentar di `aowtool/Art.java`).
- Zoom jauh: tile dipakai warna rata-rata gambarnya (agar tetap ringan). Zoom dekat: gambar penuh + grid.
- Objek digambar sebagai sprite (urut baris). Pada mode Objek+/Objek- ada titik kuning di sel jangkar tiap objek (objek dihapus berdasarkan sel jangkarnya, yaitu pojok kiri-atas jejaknya).
- Palet: tombol **Semua/Dipakai** di bawah. "Dipakai" = ID yang ada di map pada tileset yang sama; "Semua" = seluruh ID tileset.
- ID tile dalam grup acak (rumput, tanah, air) ditampilkan satu per grup, karena game mengacak ulang variannya saat memuat map.
- Pertama kali membuka map, gambar didekode di latar belakang (beberapa detik di HP); sampai selesai tampil warna biasa.

## Cara kerja patch
- `aow2.startApp`: satu instruksi `crk/canvas.start()` diganti `crk/Maps.run(canvas)` (ukuran sama).
- `crk/Maps` membaca `maps.idx` + `mapN` dan mengisi RMS slot map serta daftar nama (maks 100 slot).
- Map yang tidak diubah ditulis byte-per-byte sama dengan aslinya.

## Batasan
- Yang bisa diedit: terrain, objek dekorasi, bangunan, nama, skrip, Rally Point, Route, teks briefing, Zona AI. Fog tidak diedit langsung; ukuran map tidak bisa diubah.
- Nama resmi tiap tipe bangunan tidak ada di JAR, jadi editor memakai nomor tipe + gambar.
- Ada satu peta bawaan (Op. ke-14 dalam daftar) yang bangunannya sudah saling tumpang 1 sel dari game aslinya; itu dibiarkan.
- Gambar tile/objek diambil dari JAR yang dibuka (tidak ada aset game di dalam APK). Jika JAR tidak punya `i0`/`d0`/`ml` atau gagal didekode, editor kembali memakai warna per ID.
- Map kampanye tidak didukung.
- `tools/` berisi pengujian desktop (opsional): `BuildingTest` (round-trip 15 map + API bangunan), `JarRoundTrip` (edit bangunan di JAR asli), `KindSheet` (contact sheet sprite).

## Bisa dilewati atau tidak (mask blokir)
- Dapat dilewati unit atau tidak ditentukan **bit per sel** di file peta (blok yang dulu disebut "fog"), bukan ID tile. 1 = terblokir, 0 = bebas.
- Saat **Simpan JAR**, editor menyamakan bit itu untuk sel yang kamu ubah: tile air/tebing atau sel di bawah objek = terblokir, selain itu bebas. Sel yang tidak kamu sentuh tidak diubah. Mengembalikan edit juga mengembalikan bit aslinya.
- Aturan ini cocok dengan sekitar 96% sel di 15 peta asli; sisanya blok buatan tangan.

## Zona tembok
- Tembok bawaan game (mis. 5x2 di bawah dua bunker musuh peta Ford) **tidak** ada di daftar bangunan. Tembok itu disimpan sebagai persegi "zona tembok" (x, y, lebar, tinggi) di data setelah daftar bangunan, dan game mengisinya dengan tembok musuh pada sel yang masih kosong.
- Editor sekarang membaca zona itu dan menggambar tembok di tiap selnya (kotak oranye saat mode Bangun/Edit). Mengetuk sel di mode Geser menampilkan info zona. Zona hanya dibaca, tidak bisa diubah; tembok yang kamu taruh lewat Bangun+ tetap tersimpan di daftar bangunan seperti biasa.


## Alat baru (v1.2)
- **Bucket**: pilih tile di palet, ketuk sel; semua sel terrain yang menyambung (4 arah) dengan jenis yang sama ikut terisi. Varian acak dalam satu grup (rumput, tanah, air) dianggap satu jenis.
- **Remove** (dulu bernama Delete): satu alat untuk menghapus bangunan di sel yang diketuk, atau objek yang jejaknya menutupi sel itu bila tidak ada bangunan. Zona tembok bawaan tetap tidak bisa dihapus.
- **Rally Point** (tombol `R-Point`, keterangan "Titik kumpul"; dulu bernama Jalur / Jalur serang): pilih grup AI 0-2, ketuk sel untuk menambah titik kumpul, ketuk titik yang ada untuk menghapusnya. Disimpan di daftar `iJ` peta. **Maksimal 4 titik per grup**: game menyimpannya di `byte[3][10]` dengan jumlah di indeks 8, jadi titik ke-5 akan menimpa jumlahnya. Garis tiap grup digambar berwarna (kuning, cyan, oranye; sengaja bukan ungu/hijau agar tidak tertukar dengan pihak) dengan nomor titik; juga tampil saat tombol **Unit** menyala.
- **Route** (jalur serang AI): pilih grup AI 0-2 dan route (tombol `Route n/m` pindah ke route berikutnya, `+ Route` membuat route baru, `Hapus route`, `Kosongkan grup`), lalu ketuk sel untuk menambah titik ke route terpilih. Titik terakhir = target di dekat base pemain. Ketuk titik di route terpilih untuk menghapusnya; ketuk titik route lain di grup yang sama untuk memilih route itu. Disimpan di `bO` (jumlah route), `bM` (pasangan x,y semua route) dan `bN` (offset awal tiap route di `bM`, panjang `bO+1`), format sama dengan `editor.html`. **Maksimal 10 route per grup dan 100 byte `bM` (50 titik) per grup**, batas loader game. Grup dengan 0 route tidak pernah mengirim gelombang serangan. Garis digambar merah / pink / biru per grup (titik terakhir kotak, titik pertama berlabel `R<nomor route>`); juga tampil saat tombol **Unit** menyala. Undo/redo ikut mencakup route.
- **Urutan event skrip**: bila Urutan yang dipilih di dialog event sudah dipakai event lain, muncul pilihan **Ganti** (event yang diedit dan event di nomor itu saling tukar tempat; untuk event baru, event lama di nomor itu dihapus dan diganti) atau **Geser** (event disisipkan di nomor itu, event lain ikut bergeser +1 / -1). Pilih Batal untuk kembali ke formulir; dialog formulir tidak tertutup bila ada isian yang ditolak.
- **Skrip**: ketuk sel kosong untuk menambah event, ketuk penanda untuk mengubahnya; **Daftar skrip** menampilkan semua event. Event = `{op, x, y, a, jeda, grup}`, **maksimal 100**, dijalankan **berurutan** (tiap event menunggu `jeda x 10` tik setelah event sebelumnya), jadi kolom *Urutan* menentukan kapan event berjalan. Op yang artinya sudah dibaca dari kode game diberi nama: 24 (kamera awal), 27 (spawn unit), 22/23 (label dan ulangan loop), 20/21 (perintah AI per grup). Op 25, 26, 28-39 sudah diberi nama sejak v1.4.3 (lihat bagian bawah). Sejak v1.4.1 Op, A, dan Grup dipilih dari daftar (lihat bagian bawah).
- **Bangunan**: palet dan info menampilkan nama (Indonesia, plus nama Rusia di game bila diketahui) dan HP tiap tipe 0-14. HP dibaca dari resource `a` di JAR game. Nama tipe 12-14 dan nama Rusianya belum terkonfirmasi di game (tipe 14 dinamai Peluncur Rudal karena ukuran dan HP-nya sama dengan tipe 7).
- **Objek+**: tombol **ID 0-95...** untuk memilih tipe objek mentah.
- **Redo**, **Normal** (muat seluruh peta), dan **Export** (menyimpan file map mentah, sama dengan isinya di JAR).
- Judul editor menampilkan hasil uji **round-trip** peta: byte-identik, isi sama (byte beda), atau berbeda. Peta yang baru dibuat di sesi ini (Map baru / salin dari map lain / Impor / Acak) tidak punya file asli untuk dibandingkan, jadi diuji dengan tulis lalu baca ulang dan ditandai "map baru/salinan, tulis ulang sama" (sebelumnya salah ditandai BERBEDA). Di 15 peta asli hanya Encircled (map2) yang menghasilkan byte berbeda (isi sama; game membacanya sama).
- Undo/redo kini ikut mencakup Rally Point, Route, dan skrip.
- Tes desktop baru: `tools/test/ScriptEditTest.java` (15 peta asli) dan `tools/test/JarEditE2E.java` (edit lalu tulis JAR asli).

## Acak peta (v1.3)
Tombol **Random** (baris bawah). Centang yang mau diacak, boleh satu atau semuanya. Satu kali acak = satu langkah Undo. Seed yang sama pada map dan pengaturan yang sama memberi hasil yang sama.
- **Terrain**: rumput muda/tua, tanah, dan air dengan tile peralihan asli (tileset 0 dan 1). Area bangunan, spawn unit, dan zona tembok diratakan; zona basis AI dijaga tanpa air. Tanpa centang Objek, objek lama yang jatuh di air atau menimpa bangunan dihapus.
- **Object**: kumpulan hutan, gunung/batu, dan pohon lepas. "Hapus objek lama" juga mengubah tile dasar hutan/gunung lama menjadi rumput.
- **Bangunan**: pihak, jumlah (maks 50 per pihak), ganti atau tambah. Tanpa pilihan area, bangunan ditaruh di sekitar basis lama; turret cenderung di depan. Barracks/Factory diberi jalan keluar. Tembok dan zona tembok tidak diubah. Zona AI tidak dipindah, jadi basis yang ditaruh jauh dari basis lama bisa berperilaku lain.
- **Rally Point**: mengisi daftar `iJ` (1-4 titik per grup). Menurut kode game (`h.J()`), daftar ini adalah **titik kumpul** unit dari Barracks/Factory musuh grup tersebut, dibagikan bergiliran per bangunan; bukan rute yang dilalui berurutan.
- **Jarak aman musuh dari pemain** (slider, bawaan 20 sel, 0 = tanpa batas): bangunan musuh dan titik kumpul pasukan musuh tidak ditaruh lebih dekat dari jarak ini (garis lurus) ke bangunan atau spawn pemain; saat mengacak bangunan pemain, jarak yang sama dijaga terhadap musuh. Sebelumnya titik kumpul bisa jatuh 1 sel dari pemain dan bangunan musuh 2-4 sel. Kalau areanya terlalu sempit sehingga kurang dari 90% bangunan muat, jarak diturunkan bertahap (selisih 4 sel) sampai muat, tidak pernah di bawah 8 sel; hasil acak melaporkan jarak terdekat yang tercapai. Grup AI yang tidak punya tempat sejauh itu dibiarkan seperti semula. Spawn unit dari skrip peta tidak digeser.
- Titik yang tadinya tersambung lewat darat (spawn unit, bangunan) dijaga tetap tersambung. Skrip spawn, zona AI, gelombang, dan briefing tidak diubah.
- Tes desktop: `tools/test/RandomGenTest <folder hasil ekstrak jar> [jumlah seed]`.



## Warna tim mod GL (v1.3.2): pemain ungu, musuh hijau
JAR mod punya sheet warna baru di `i0`. Nomor `i0_NNN` di bawah = urutan entri PNG yang tidak kosong (sheet k = entri 2k pada `i0`):

| i0_NNN | sheet | isi |
|---|---|---|
| 005 | 5 | bangunan pemain (dulu biru) - ungu |
| 006 | 6 | bangunan "merah" versi pemain - ungu |
| 008 | 8 | infanteri pemain - ungu |
| 009 | 9 | infanteri musuh - hijau (game sendiri menukar 8 -> 9 untuk musuh) |
| 010, 011 | 10, 11 | tank pemain (dulu biru) - ungu |
| 012, 013 | 12, 13 | tank "merah" versi pemain - ungu |
| 059 | 49 | bangunan musuh - hijau (salinan sheet 6) |
| 060, 061 | 50, 51 | tank musuh - hijau (salinan sheet 12, 13) |

- `d0` tidak punya frame yang menunjuk sheet 49-51, jadi `aowtool.Art` mencari pasangannya sendiri: sheet tanpa rujukan di `d0`, nomor di atas 48 (di luar sheet bentuk 45-48), dan ukuran PNG sama dengan satu sheet asli (tepat satu kecocokan). Hasil di JAR mod ini: `6->49, 8->9, 12->50, 13->51`. Bila tidak ketemu, dipakai tabel cadangan yang sama. JAR tanpa sheet ekstra tetap tampil seperti biasa.
- Bangunan musuh (tipe 8-14) dan tembok musuh (25-29) digambar dengan sheet hijau; tipe 0-7 dengan sheet ungu. `Art.kindImage(kind, enemy)` bisa dipanggil dengan `enemy=false` pada tipe 8-14 untuk melihat versi ungu (bangunan "merah" yang kini bisa dibangun pemain).
- Setelah gambar selesai didekode, editor menampilkan toast daftar pasangan sheet yang terbaca.
- Warna penanda (kotak bangunan, titik spawn, event skrip, palet) diganti ungu/hijau.
- Tes desktop baru: `tools/test/TeamSheet.java` (contact sheet pemain vs musuh).
- Unit (infanteri/tank) tetap tidak digambar di peta; hanya titik spawn.

## Nama aplikasi dan paket (v1.3.2)
- Nama aplikasi di HP: **AoW2 GL Mod Editor**. ID paket (applicationId): `com.aowmod.gl.mapeditor` (dulu `com.aowmaps.editor`), jadi bisa terpasang berdampingan dengan versi lama tanpa saling menimpa.
- File APK hasil build: `AoW2-GL-ModEditor-v<versionName>-debug.apk` (nama dari `versionName` di `app/build.gradle`, mis. `AoW2-GL-ModEditor-v1.8.6-debug.apk`).
- Package Java internal tetap `com.aowmaps` (`namespace`); itu tidak terlihat di HP dan tidak bentrok dengan ID paket.

## Bangunan ungu milik pemain (tipe 8-14 versi pemain), v1.3.3
Format peta asli menentukan pemilik dari nomor tipe: pemuat peta game (`e.a(int)`) menghitung `pemilik = tipe / 8`, jadi tipe 8-14 selalu milik musuh. Untuk menaruh bangunan bekas merah yang dimiliki pemain (ungu):
- **Penanda pemilik** = bit 7 pada byte grup (0x80). `pemilik = (tipe / 8) XOR (grup >> 7)` dan `grup = grup & 127`. Peta lama (grup 0-2) dimuat persis seperti sebelumnya.
- **Palet "Build+"**: setelah tipe 14 ada kartu `8 (P)` sampai `14 (P)` (id UI 108-114) berwarna ungu = tipe 8-14 milik pemain. Di dialog Edit, tipe 108-114 dipakai untuk hal yang sama. Dalam berkas peta tersimpan sebagai tipe 8-14 dengan byte grup `128 + grup`.
- **Patch game**: saat menyimpan JAR, `ClassPatcher.patchOwnerFlag` mengubah pemuat peta di `e.class`. Tiga titik (setelah byte grup dibaca, argumen pemilik saat bangunan ditambah, dan tes daftar markas musuh) diganti `goto` 3 byte ke blok yang ditambahkan di akhir kode method, sehingga tidak ada offset, tabel pengecualian atau nomor baris yang bergeser. Satu konstanta penanda `aowmod.ownerflag` ditambahkan ke constant pool supaya patch tidak dipasang dua kali. Bila pola bytecode tidak ditemukan tepat satu kali, patch ditolak dan, jika ada bangunan berpenanda, penyimpanan dibatalkan dengan pesan.
- **Tidak ada penanda = tidak ada perubahan**: JAR yang tidak punya bangunan berpenanda tetap dimuat dengan perilaku lama.
- Penghitungan batas 50 bangunan per pihak, pembangkit acak, dan info bangunan memakai pemilik efektif (`AowMap.ownerOf`).
- Tes: `tools/test/PatchOwnerFlag.java` (menerapkan patch), `tools/test/VerifyClass.java` (analisis aliran data ASM, semua method harus lolos), `tools/test/emu_owner_flag.py` (menjalankan blok pemuat dengan data berpenanda dan tanpa).
- Belum diuji langsung di game/emulator J2ME. Yang sudah diperiksa: disassembly javap, analisis ASM terhadap 131 method (lolos, sebelum dan sesudah patch), emulasi logika pemilik/grup, dan simpan-baca ulang JAR.

## Geser / zoom dua jari tidak mengubah peta (v1.3.4)
Sebelumnya aksi satu jari (membangun, melukis, menghapus, memilih...) langsung jalan saat jari pertama menyentuh layar, sebelum jari kedua sempat menyentuh, sehingga geser/zoom dua jari ikut membangun. Sekarang `MapView.onTouchEvent` menahan aksi itu:
- jari pertama menyentuh: aksi **menunggu**;
- jari diangkat tanpa bergeser = ketukan, aksi dijalankan saat jari diangkat;
- jari bergeser melewati ambang sentuh (touch slop) = aksi dijalankan lalu lanjut seperti biasa (melukis/menyeret bangunan);
- jari kedua menyentuh = aksi **dibatalkan**, hanya geser/zoom yang berlaku, dan tidak ada undo palsu karena `checkpoint()` baru dibuat saat aksi benar-benar jalan.
Setelah gestur dua jari, jari yang tersisa tidak melukis/membangun sampai jari baru menyentuh layar.

## Scrollbar putih dihilangkan (v1.3.5)
Baris palet / tombol grup di bawah menu mode adalah `HorizontalScrollView`; scrollbar horizontalnya (garis putih) menimpa tombol di dalamnya. Scrollbar dimatikan (`setHorizontalScrollBarEnabled(false)`, dan efek over-scroll juga). Baris tetap bisa digeser dengan swipe.

## Penanda posisi geser di bawah menu (v1.3.6)
Scrollbar bawaan sistem dimatikan, lalu diganti penanda sendiri (`ScrollIndicator`) berupa strip tipis 6dp **tepat di bawah baris menu yang terbuka** (palet bangunan/objek/tile atau tombol grup jalur), di luar kotak menu sehingga tidak menutupi tombol. Trek abu-abu muda dengan thumb abu-abu tua; posisi dan panjang thumb mengikuti geseran baris (`PaletteScroll` melaporkan `scrollX`, lebar isi, dan lebar tampak, juga saat menu dibangun ulang). Bila seluruh baris muat di layar, strip kosong tetapi tingginya tetap, agar peta tidak melompat saat berganti menu.


## Map hasil editor tidak terbaca di game (v1.3.7)
Penyebab (jar mod yang sudah banyak diubah, dengan generator map acak):
1. **`crk/Maps.class` ditimpa.** Jar mod punya `crk/Maps` sendiri dengan method tambahan `pre`, `onSave`, `loadMode`, `loadDone` (dipanggil oleh class pemuat map `e`). Versi lama editor selalu menimpanya dengan loader bawaan yang tidak punya method itu, sehingga game error `NoSuchMethodError` begitu map dimuat. Sekarang, bila `e.class` memanggil `crk/Maps`, `crk/Maps.class` milik jar **dibiarkan** (loader itu sudah membaca `maps.idx` juga).
2. **Map baru jatuh di slot 15.** Slot 15 (nomor 16) dipakai generator map acak; loader jar melewati map biasa di slot itu, dan game menimpanya saat main. Map baru sekarang tidak pernah memakai slot 15 bila jar punya `crk/RGen.class`. Map yang terlanjur tersimpan di slot 15 oleh versi lama dipindah ke slot kosong saat Simpan JAR.


## Hapus map dan impor map (v1.3.8)
Di layar daftar map:
- **Hapus map**: tahan lama (long-press) sebuah map. Hanya map baru (nomor 16 ke atas) yang bisa dihapus; map bawaan nomor 1-15 ditolak karena game memasangnya sendiri dari `map1`..`map15`. Map hilang dari `maps.idx` dan file `mapN`-nya tidak ditulis lagi ke JAR hasil simpan. Slot yang kosong dipakai lagi oleh map baru berikutnya (slot 15 tetap disisihkan untuk map acak).
  - Catatan: loader hanya menulis map yang ada di `maps.idx`, jadi map yang **sudah pernah terpasang** di game tetap tersimpan di penyimpanan game (RMS) sampai data game dihapus atau slotnya ditimpa map lain.
- **Import map** (tombol 3): pilih salah satu dari
  - file map mentah (hasil **Ekspor map**, atau resource `mapN` dari JAR): diperiksa dulu, lalu diberi nama dan masuk ke slot kosong;
  - JAR game lain: muncul daftar map di JAR itu, centang yang mau diimpor (boleh banyak).
  File yang bukan map ditolak dengan pesan, tanpa mengubah project.


## Map acak di urutan paling depan (v1.3.9)
Daftar "Select Map" di game disusun dari nomor slot, kecuali misi kampanye (Pucallpa dst.) yang selalu ditaruh paling dulu oleh kode game. Jar mod bisa memindahkan RANDOM MAP ke slot 0 (konstanta `RSLOT` di `crk/Maps.class` = 0; map bawaan bergeser ke slot 1-15). Editor sekarang membaca `RSLOT` dari `crk/Maps.class` milik jar (15 di jar lama, 0 di jar baru) dan tidak pernah memakai slot itu untuk map biasa. Map bawaan dikenali dari ID 1-15, di slot mana pun; map ber-ID 17 ke atas boleh dihapus.


## Aset game ikut di APK + Edit map langsung (v1.4.0)
**Aset dibundel.** Gambar tidak lagi bergantung pada JAR yang dibuka. Dari `AoW2_GL.jar` disalin ke `app/src/main/assets/game/`:
- `i0` (sheet gambar: tile, objek, bangunan, warna tim ungu/hijau), `d0` + `ml` (tabel yang memetakan ID tile/objek/bangunan ke sheet itu, juga ukuran jejak dan jalur blokir);
- `maps/` = 15 map bawaan + `maps.idx`.
Aturan pemakaian (`Session.gameFiles`): bila JAR yang dibuka punya `i0`, `d0`, `ml` sekaligus, yang dipakai milik JAR itu (mod boleh mengganti gambar); bila tidak, yang dibundel. Tabel jalur blokir (`Passability`) mengikuti aturan yang sama, jadi bit blokir map ikut disesuaikan saat Simpan map walau tanpa JAR. Gambar per-PNG hasil ekstrak (sheet mentah, tile, objek, bangunan) bisa dibuat ulang dengan `tools/test/ExtractAssets.java <folder i0/d0/ml> <folder keluar>`.

**Edit map langsung (tanpa JAR).** Tombol di layar utama, di bawah "1. Buka JAR":
- *Buka file map* = file map mentah (hasil **Export map**), atau
- *Map bawaan game* = 15 map di dalam APK.
Editor yang sama terbuka (terrain, objek, bangunan, Rally Point, Route, skrip, Acak, Undo/Redo). Tombol **Export map** menjadi **Simpan map** (menulis file map mentah). Keluar (Selesai atau tombol Kembali) dengan perubahan yang belum disimpan memunculkan konfirmasi. Mode ini terpisah dari JAR yang sedang dibuka (`Session.direct`), jadi daftar map JAR tidak tersentuh. `JarProject.single(...)` membuat proyek satu map tanpa file game; `write()` menolaknya.
- Tes desktop: `tools/test/NoJarTest.java <folder assets> <jar>`.


## Dialog skrip: pilih dari daftar (v1.4.1)
Di dialog event skrip, kolom **Op**, **A**, dan **Grup** tidak lagi diketik: ketuk kolomnya untuk membuka daftar "angka - nama". X, Y, Jeda, dan Urutan tetap angka.
- **Op**: daftar 20-39. Op yang artinya sudah dibaca dari kode game diberi nama (20, 21, 22, 23, 24, 27); sisanya tertulis *arti belum dipastikan*, disertai berapa kali op itu dipakai di 15 peta bawaan sebagai petunjuk.
- **A**: daftar menyesuaikan Op yang dipilih. Op 27: lihat v1.4.2 di bawah. Op 20: kode `tier*30 + unit` (tier 0-2, unit 0-11), label *tier T, unit U (nama unit belum dipastikan)* (bacaan lama, belum dicocokkan ulang). Op 23: 255 = ulang terus, 1-10 = ulang N kali. Op lain: nilai yang dipakai peta bawaan, berlabel *arti belum dipastikan*. Nilai A yang sudah ada di event selalu tampil dan terpilih, walau tidak ada di daftar.
- **Grup**: 0-2 = grup AI musuh, 3 = pemain.
- Entri terakhir **Angka lain (ketik sendiri)** di daftar A dan Grup membuka kotak angka 0-255 untuk nilai di luar daftar. Op hanya bisa dipilih dari 20-39 (batas yang sama seperti sebelumnya).
- Kode baru: `com.aowmaps.ChoiceField` (kolom pilihan) dan daftar nilai di `aowtool.MapScript` (`opMenuLabel`, `aValues`, `aLabel`, `groupLabel`). Tes: `tools/test/ScriptNamesTest.java <folder map>` (cek daftar terhadap 15 peta bawaan).
- Belum dicoba langsung di HP: tidak ada Android SDK di lingkungan kerja, jadi tampilan dialog baru hanya diperiksa lewat kompilasi dengan stub Android; logika daftar diuji di desktop.


## Kode unit op 27 punya nama (v1.4.2)
Di dialog event skrip, daftar **A** untuk op 27 (spawn) sekarang menampilkan unit yang benar-benar muncul, mis. `11 - 10x {Penyerbu, Penyerbu berat, Flamethrower} + 6x {varian TM-40, T-21 Palu, varian T-22, MLRS Grad}`. Isinya berubah menurut kolom **Grup** (grup 0-2 = musuh, 3 ke atas = pemain), jadi ganti Grup lalu lihat daftar A lagi.
- Cara membaca A (dari rutin spawn game `g.A()`, dipindahkan dari editor lain "Art of War 2 Map Editor GlobalC 1.7"): `n2 = A % 3` memilih jumlah dasar tiap tier (tier 0: 3/6/10 pemain, tier 1: 2/4/6; musuh sama), `n3 = (A % 30) / 3` memilih rentang jenis unit (hanya 0-3 sah), `n4 = A / 30` memilih tier aktif (0 = kedua tier, 1 = tier 0 saja, 2 = tier 1 saja, 3+ = tidak spawn). Jenis tiap unit dipilih game **acak** dari rentang itu, jadi label menulis semua kemungkinan jenis. Jumlah di label adalah jumlah dasar; di kesulitan di atas 0 game mengalikannya dengan pengali dari op 33.
- Ini mengoreksi bacaan sebelumnya ("tier T, unit U") untuk op 27: `A / 30` ternyata memilih tier mana yang aktif, bukan nomor tier.
- Kode A yang sah: `A % 30 < 12` dan `A < 90` (0-11, 30-41, 60-71), itu yang muncul di daftar. Kode lain bisa diketik lewat *Angka lain* dan diberi label peringatan: `A >= 90` tidak men-spawn apa pun; beberapa kode (12-14, 18-20, 24-26, 42-44, 48-50, 54-56 untuk musuh; 21-23, 51-53 untuk pemain) **membuat game crash**; sisanya "zona rusak" (hasil tidak terprediksi).
- Nama unit: Infanteri, Penyerbu, Grenadier, Penyerbu berat, Sniper, Flamethrower, Coyote, Armadillo, T-21 Palu, Badak, Landak, MLRS Grad; game tidak punya nama sendiri untuk dua tipe, ditulis *varian TM-40* dan *varian T-22*.
- Teks kolom pilihan sekarang turun ke baris berikutnya (sebelumnya terpotong di tepi kanan).
- Tes: `ScriptNamesTest` memeriksa semua event spawn di 15 peta bawaan terbaca sah. Terjemahan ke Java dicocokkan dengan kode JS aslinya untuk 512 kombinasi (A 0-255 x musuh/pemain): identik, termasuk 24 kombinasi crash.
- Op 20 sengaja belum diubah: editor lain menyebutnya "set timer", bertentangan dengan bacaan kita (lihat perbandingan op).


## Semua op skrip punya nama (v1.4.3)
Dibaca dari `h.A()` dan handler B-E di JAR game. Daftar op dan kolom A di dialog skrip kini memakai nama ini; "arti belum dipastikan" tidak lagi muncul untuk op 20-39.
- **20** AI: atur jenis unit produksi grup. `A/30` memilih tier (0 = kedua tier, 1 = tier 0, 2 = tier 1), `A%30` = jenis unit. Koreksi: label lama "tier*30 + unit" salah di bagian tier.
- **25** Kredit awal: pemain = X*10, musuh = Y*10 (bawaan game 1000). `A` = aturan kalah: 0 kalah bila semua unit dan bangunan habis, 1 kalah langsung (perkiraan), nilai lain (mis. 52) tidak kalah karena kehabisan.
- **26** AI: titik kumpul ke-`A` (0-3) grup di (X,Y); sama dengan alat Rally Point.
- **28** Tampilkan pesan nomor `A + dasar misi` (dasar misi 1, 11, 15, 18, 20, 26, 28, 32). **34** sama, tapi sebagai teks kemenangan. **39** sama, hanya bila flag tutorial aktif (kesimpulan dari konteks, belum dibuktikan). **29** pesan baku #50, `A` diabaikan.
- **30** AI: hapus jenis unit produksi (kebalikan op 20). **31** AI: hapus mode grup (kebalikan op 21). **32** AI: pilih gelombang serang `A`.
- **33** sub-perintah menurut `A`: 0-1 aktifkan AI grup (1 juga menandai zona); 2-9 pengali pasukan **pemain** (`gv`); 10-19 pengali pasukan **musuh** (`gw = A+1`); 20-28 tingkat teknologi (21, 22, 23 membuka paket unit); 29 flag `iK` (perilaku belum dirinci); 30 ke atas = tebar objek acak (tile 121-123) di zona grup sebanyak `A` percobaan.
- **35** gerakkan semua unit grup ke (X,Y). **36** pindah kursor dan kamera ke (X,Y). **37** buka kabut melingkar radius `A` di (X,Y).
- **38** syarat spawn berikutnya: op 27 selanjutnya hanya jalan bila unit pemain + `A` <= 50, lalu event sesudahnya dilewati; bila gagal event sesudahnya tetap jalan.
- Belum dipetakan: isi teks pesan (nomor pesan ke baris `0/t0` dibangun saat game jalan), arti pasti op 29 dan flag `iK`.
- Tes: `ScriptNamesTest` kini juga memeriksa tidak ada op 20-39 yang masih tanpa nama.


## Tombol ID: tampilkan ID yang terpasang (v1.4.4)
Tombol **ID** (baris 2, setelah **Unit**) menyalakan atau mematikan label ID di atas peta. Hijau = aktif, ketuk lagi untuk mematikan. Bisa dipakai bersama mode apa pun.
- **Bangunan**: nomor tipe seperti di palet (0-14, tembok 15-19 / 25-29), tampil di tengah bangunan pada zoom berapa pun. Huruf **P** (mis. `8P`) = bangunan tipe merah yang dimiliki pemain. Latar ungu = pemain, hijau = musuh.
- **Object**: ID tipe objek di sel jangkarnya (kotak abu-abu), muncul mulai zoom sedang agar tidak menumpuk.
- **Tile medan**: ID tile di tiap sel, hanya saat zoom dekat. ID dalam grup acak (rumput, tanah, air) tampil apa adanya dari file peta; game mengacak variannya saat memuat.
- Hanya tampilan: tidak mengubah peta dan tidak ikut Undo/Redo.



## v1.4.5
- **Biuld-** sekarang juga menghapus zona tembok bawaan: ketuk satu sel tembok oranye, hanya sel itu yang terhapus (zona dipecah jadi persegi lebih kecil), bisa di-Undo. Alat **Delete** juga begitu.
- **Inspect**: palet terrain disembunyikan; ketukan dengan jari sedikit bergeser tetap menampilkan info sel.

## v1.4.6
- **Map kampanye bisa diedit langsung.** Tujuh misi (Pucallpa ... The Last Battle) tampil paling atas di daftar dengan label `K1`..`K7` dan `[kampanye]`. Ketuk untuk mengedit dengan semua alat. Saat **Simpan JAR**, hasilnya ditulis kembali ke file kampanye aslinya, bukan salinan Custom.
- Misi n = `mi(n-1)` (byte basis, bangunan, zona AI, skrip, briefing) + terrain `m(basis)` (ukuran, tileset, terrain, objek, fog). Editor menggabungkannya saat dibuka dan memecahnya lagi saat menyimpan. Misi 7 "The Last Battle" = `mi6` + `m5`.
- Misi yang tidak diubah tertulis byte-identik. Outpost dan Slaughter memakai `m3` bersama: bila terrain salah satunya diubah, misi itu dapat file `m` baru (basis baru) agar misi satunya tidak ikut berubah.
- Misi kampanye tidak masuk `maps.idx` dan tidak bisa dihapus.

## v1.4.7
- Tombol **ID** dipindah dari baris 2 ke baris 3 (setelah Script), agar baris atas tidak sempit.

## v1.4.8
- Tidak ada perubahan lain; paket ini memuat edit kampanye langsung (v1.4.6) dan tombol ID di baris 3 (v1.4.7).

## v1.4.9
- **Tampilan penuh tidak berat lagi.** Selama seluruh peta muat (sampai sekitar 4,5 juta piksel), terrain + objek digambar sekali ke satu bitmap cache; menggeser peta hanya menggeser bitmap itu, dan cubit zoom menskalakannya lalu dibangun ulang saat jari dilepas. Cache dibangun ulang otomatis bila terrain/objek berubah. Zoom dekat memakai gambar langsung seperti sebelumnya (hanya sel yang terlihat). Bangunan dan overlay tetap digambar langsung agar selalu terkini.

## v1.5.0: spawn unit merah milik pemain (op 27)
- Di dialog event skrip op 27, pilihan **Grup** punya nilai baru **131 = pemain, unit MERAH (jenis musuh)**. Pasukan yang muncul milik pemain (ungu), tetapi jenisnya dari daftar unit musuh (Infanteri, Grenadier, Sniper, Coyote, Armadillo, Badak, Landak). Label daftar **A** ikut menampilkan unit yang benar-benar muncul.
- Cara kerja: bit 7 pada byte grup event (128) menukar *daftar unit* yang dipakai, sedangkan pemilik tetap dari grup (`(grup & 127) >= 3` = pemain). Jadi 131 = pemain + daftar musuh, 128 = musuh + daftar pemain (unit biru untuk musuh; bisa diketik lewat *Angka lain*). Grup di bawah 128 berperilaku persis seperti sebelumnya.
- Game perlu dipatch: saat **Simpan JAR**, `h.class` (pemroses skrip, metode `C`, op 27) dipatch otomatis, memakai teknik yang sama dengan flag pemilik bangunan (goto ke blok di akhir kode, tidak ada offset yang bergeser, satu variabel lokal baru). Bila pola tidak ditemukan dan ada spawn bergrup 128+, penyimpanan ditolak dengan pesan jelas; selain itu JAR disimpan tanpa patch.
- Titik spawn bergrup 131 tampil ungu di tombol **Unit** dan di mode Skrip.

## v1.5.1: Menu Route (jalur serang AI) ditambahkan, menu Jalur diganti nama jadi Rally Point
- **Jalur -> Rally Point.** Menu lama "Jalur" sebenarnya mengedit daftar `iJ`, yaitu **titik kumpul** unit baru dari Barrack/Factory musuh (maks 4 titik per grup), bukan jalur serang. Namanya jadi **Rally Point** (tombol `R-Point`, keterangan "Titik kumpul"); cara kerjanya tidak berubah. Teks info, pesan, dan kotak centang di dialog Acak ikut memakai nama Rally Point.
- **Route (baru)**, tepat setelah Rally Point: mengedit **jalur serang AI** yang sebenarnya. Ini data yang berbeda dari Rally Point. Sebelum v1.5.1 editor hanya membaca `iJ`, sehingga jalur serang peta bawaan (mis. 3 route x 3 titik di Ford) tidak kelihatan dan tidak bisa diedit.
- **Menu ID** dipindah ke baris 4, di bawah Bucket (Isi Zona), supaya baris atas tidak sempit.
- Cara pakai Route:
  - Pilih Grup 0/1/2, lalu ketuk sel di peta untuk menambah titik ke route terpilih. Kalau grup belum punya route, route pertama dibuat otomatis.
  - Titik terakhir adalah target di dekat base pemain.
  - Ketuk titik di route terpilih untuk menghapusnya. Ketuk titik route lain di grup yang sama untuk memilih route itu.
  - Tombol di palet: `Route n/m` (pindah ke route berikutnya), `+ Route`, `Hapus route`, `Kosongkan grup`.
  - Batasnya **10 route dan 50 titik (100 byte) per grup**, sama dengan editor.html. Titik ke-51 ditolak dengan pesan.
  - Garis digambar merah, pink, dan biru per grup. Titik terakhir berbentuk kotak, titik pertama berlabel R1, R2, dan seterusnya. Route juga tampil saat tombol Unit menyala. Ketuk sel di mode Inspect menampilkan "Route serang grup g route n titik #k".
  - Undo dan redo ikut mencakup Route.
- Data: `bO` (jumlah route), `bM` (pasangan x,y semua route), `bN` (offset awal tiap route di `bM`, panjang `bO+1`), format sama dengan editor.html (diverifikasi dari `g.h`). Grup tanpa route tidak akan pernah menyerang menurut editor.html.
- Tes desktop: `tools/test/RouteTest.java` (baca-tulis route di 15 peta asli: tanpa edit byte-identik, tambah route tidak mengubah Rally Point, skrip, dan grup lain).

## v1.5.2: Pilihan Ganti atau Geser saat mengatur Urutan event Script
- Di dialog event Script, bila **Urutan** yang dipilih sudah dipakai event lain (mis. event 24 dipindah ke 7), muncul dialog "Urutan N sudah dipakai" dengan pilihan:
  - **Geser**: event disisipkan di nomor itu, event lain ikut bergeser. Dipindah ke nomor lebih kecil: #7 jadi #8 dan seterusnya sampai #23 jadi #24. Dipindah ke nomor lebih besar: event di antaranya maju satu nomor.
  - **Ganti**: dua event saling **tukar tempat** (event 7 pindah ke 24, event yang diedit jadi 7), nomor lain tidak berubah. Untuk event **baru** yang dipasang di nomor terisi, event lama di nomor itu dihapus dan diganti event baru.
  - **Batal**: kembali ke formulir tanpa kehilangan isian.
- Urutan yang kosong (atau tidak diubah) langsung diterapkan tanpa tanya.
- Dialog event tidak lagi tertutup sendiri bila ada isian yang ditolak (Op di luar 20-39, nilai di luar 0-255, posisi di luar peta, Urutan di luar rentang); pesannya muncul dan formulir tetap terbuka.
- Undo/redo ikut mencakup perubahan urutan.

## v1.6.2: Acak peta terencana (seperti peta buatan tangan)
Sebelumnya Acak hanya memotong tiga noise yang tidak saling berkaitan (rumput gelap, tanah, air; hutan dan batu juga noise), jadi hasilnya gumpalan tersebar tanpa tata letak: hanya sekitar 29% sel terblokir, padahal map bawaan 40-66%, hutan berupa garis tipis, danau menempel di sudut. Sekarang ada mode **Tata letak terencana** (kotak centang di dialog Acak, aktif bawaan; matikan untuk perilaku lama persis). Peta direncanakan dulu, baru dilukis:
- **Pusat basis** diambil dari kelompok bangunan yang berdekatan (musuh per grup AI, bit 7 grup diabaikan); bila satu pihak tak punya bangunan dipakai zona AI atau spawn skrip (`MapScript.isPlayerGroup`).
- **Sungai** melintang di antara dua pihak, berkelok, dengan 1-3 **vadum** (tempat menyeberang). **Danau** kecil dengan sisa jatah air, dan **kolam** di tengah rumpun hutan besar.
- **Jalan tanah** menghubungkan semua basis (pohon rentang minimum), dilengkungkan, melewati vadum, lebar 3-5 sel. Tanah cokelat di bawah basis dibuat bernoda, dengan cincin rumput terang agar rumput gelap tidak menempel.
- **Hutan** berupa rumpun dengan tepi membulat, bingkai hutan di tepi map, hutan di kedua sisi sungai, dan jalur terbuka di sekitar jalan dan basis. Rumpun kecil (kurang dari 10 sel) dibuang. Pohon tunggal hanya muncul di tepi hutan, tidak di jalan.
- **Batu**: punggung batu di sisi jalan utama (ada celah lewat), tebing menerus di tepi sungai dan danau (tidak di vadum), dan singkapan di tepi rumpun hutan.
- **Kantong terbuka yang terkurung** (lahan kosong yang tak bisa dijangkau dan tanpa titik penting) ditanami pohon, seperti semua map bawaan yang hanya punya satu wilayah terbuka.
- **Bangunan** memilih sel pada kisi 5x4 yang berpangkal di sudut area, sehingga berbaris, dengan menara di sisi yang menghadap pemain. Titik kumpul pasukan lebih sedikit acaknya.
- Bila hanya **Objek** yang dicentang, jalur terbuka mengikuti tanah yang ada.
- Nilai bawaan baru: Air 12, Tanah 15, Hutan 55 (slider sampai 80), Batu 10.

Ukuran (15 map bawaan, tileset 0-1, 6 seed per map, Terrain + Objek, nilai bawaan; `tools/test/Quality.java`): sel terblokir rata-rata stock 45%, mode lama 41%, **terencana 46%**; jumlah wilayah terbuka >= 20 sel stock 1, mode lama 1-9, **terencana selalu 1**.

Tes: `RandomGenTest <folder aset> <jumlah seed> [legacy]` lolos "ALL OK" untuk mode terencana (810 proses acak pada 6 seed) maupun lama; mode lama menghasilkan keluaran yang sama persis dengan versi sebelumnya (bangunan ditaruh 2469/2521). Tes itu sebelumnya salah menghitung pemilik bangunan ungu (memakai `AowMap.owner`, bukan `ownerOf` yang memperhitungkan penanda pemilik) dan grup spawn (`e[5] >= 3`, bukan `isPlayerGroup`), sehingga kombinasi "tambah bangunan pemain" gagal pada map yang punya bangunan tipe musuh milik pemain; itu diperbaiki di tes, generatornya tidak berubah untuk kasus itu. `tools/test/GenRender.java <folder aset> mapN keluar.png seed opsi=nilai ...` menghasilkan gambar hasil acak untuk dilihat.

## v1.6.3: Peta salinan / hasil Acak tidak lagi salah ditandai round-trip BERBEDA
- Editor kini menguji peta tanpa file asli (hasil Map baru, salin, Impor, Acak) dengan tulis lalu baca ulang, jadi peringatan palsu hilang.

## v1.6.4: Menu Text (teks briefing)
- Tombol **Text** (baris 4, setelah **ID**) membuka editor teks briefing, sama seperti tab Teks di editor.html: satu kotak per string (`String 0` dst., map bawaan punya 17).
- Encoding **Windows-1251**; karakter di luar itu disimpan sebagai `?`. `;&` = baris baru; Enter yang diketik otomatis diubah menjadi `;&`. Karakter `|` ditolak karena pemisah antar string. Jumlah string tidak bisa ditambah atau dikurangi.
- Teks yang membuat file map melewati 20.000 byte (buffer RecordStore game) ditolak.
- String yang tidak diubah ditulis byte-per-byte sama. Undo/Redo mencakup perubahan teks. Ikut tersimpan lewat Simpan JAR, Simpan map, dan Ekspor map.
- Tes desktop: `tools/test/TextTest.java <folder map>`.

## v1.6.5: Menu Info (ringkasan map dan status error)
- Tombol **Info** (baris 4, setelah **Text**) menampilkan File, Dimensi, Set terrain, Run RLE, Objek, Bangunan, Event skrip, Titik spawn, Jalur serang, String briefing, Ukuran encode, Round-trip, dan Status (sudah/belum diedit).
- **Validasi loader** ukuran file (batas 20.000 byte), maks 50 bangunan per pihak, maks 100 event, spawn op 27 yang membuat crash / rusak / kosong, bangunan, objek, dan titik jalur di luar peta, grup musuh tanpa jalur serang, jalur kurang dari 2 titik, cakupan RLE. Error tampil paling atas (merah), lalu peringatan (kuning), lalu OK (hijau).
- Dihitung dari keadaan map saat tombol ditekan; tidak mengubah map. Logikanya di `aowtool.MapInfo`; tes: `tools/test/InfoTest.java <folder map>`.

## v1.6.6: Ikon aplikasi
- Ikon baru (`@mipmap/ic_launcher`): PNG mdpi-xxxhdpi untuk Android 5-7, dan adaptive icon (Android 8+) dengan latar putih; bentuk luar mengikuti mask launcher HP.
- Sumber gambar 182x182 px. Bagian dalam yang tembus pandang diberi alas putih agar tampilannya sama di wallpaper apa pun.

## v1.6.8: Tanda tangan APK tetap lewat GitHub Secrets
- Build di GitHub Actions menandatangani APK dengan satu kunci tetap (alias `aow2mod`), jadi APK baru bisa langsung menimpa yang lama.

## v1.6.9: Menu pilihan tipe bangunan
- Di dialog **Edit** bangunan, isian Tipe tidak lagi diketik. Ketuk kolomnya untuk memilih dari daftar nomor, nama, pihak, ukuran, dan HP.
- Isi daftar sama dengan palet Build+. Tipe di luar palet yang sudah ada di peta tetap tampil dan tidak berubah bila tidak diganti.

## v1.6.10: Icon memakai gambar asli
- Icon aplikasi adalah file gambar asli tanpa diubah: warna dan transparansi sama persis (`res/mipmap-xxxhdpi/app_icon.png`).
- Lapisan putih, latar putih, dan adaptive icon dari v1.6.6 dihapus. Tampilan bingkai atau latar tambahan, bila ada, berasal dari launcher.

## v1.6.11: Celah kosong di atas judul map dihapus
- Layar editor tidak lagi memakai jarak atas tetap 20dp. Jarak atas kini mengikuti tinggi status bar yang menutupi layar, jadi judul map (nama, ukuran, tileset, round-trip) rapat di bawah status bar. Di HP yang tampilannya edge-to-edge jarak tetap diberikan agar judul tidak tertutup.

## v1.7.0: Mode Zone (zona AI)
Dibaca dari `AoW2_GL_Final_v2.jar` (kelas `h`, `h.F()` dan `h.D()`), bukan tebakan. Hasil bedah:
- **Zona AI = tempat AI membangun.** Tiap grup AI (0-2) punya daftar bangunan yang dipelihara. Op skrip 32 (`h.D()`, case 32) mengisi daftar itu dari tabel di game (`d0`), bukan dari map. `h.F()` memeriksa tiap tipe di daftar: bila tidak ada bangunan hidup dengan tipe dan grup itu, AI mencoba sampai 20 kali memilih persegi zona secara acak lalu sel acak di dalamnya, dan memasang bangunan bila jejaknya muat di sel kosong. Jadi Tower yang hancur dibangun ulang di dalam zona grupnya, bukan di tempat lama, dan hanya bila tipe Tower ada di daftar grup itu.
- **Waktu.** Jendela 10 tik per siklus: grup 0 di tik 10-19, grup 1 di 20-29, grup 2 di 30-39, satu bangunan per tik. Siklus 200 tik sampai grup pernah melengkapi daftarnya; sesudah itu 800 tik (kesulitan 0) atau `zd.skill()` (500, 300, 200, 50 untuk K=1-4). Tidak ada pengecekan uang dan tidak ada waktu konstruksi.
- **Syarat.** Grup masih punya bangunan "inti" hidup (penghitung `iH`; kesimpulan dari kode, belum diuji di game).
- **Dua set zona.** `hC` = 2 set x 3 grup, tiap daftar maksimal **5** persegi (array `byte[21]`, jumlah di byte ke-20; persegi keenam membuat game gagal memuat). Set dipilih menurut kategori tipe bangunan (tabel di `d0`, belum didekode, jadi tipe mana masuk set mana belum diketahui). Peta bawaan: set 0 satu persegi per grup aktif, set 1 satu sampai tiga persegi. Grup 2 tidak punya zona di semua peta kecuali map11, map1 dan map2 hanya punya zona grup 0, dan map13 tidak punya zona sama sekali.
- **Risiko crash (dari kode, belum diuji).** Memilih persegi memakai sisa bagi, jadi persegi lebar atau tinggi 0, atau daftar kosong untuk kategori yang dibutuhkan grup yang aktif, bisa membagi dengan nol.
- **Yang belum dipetakan.** `hD` (3 daftar) dan arti pasti `iH`. `h.G()` memakai zona tembok (`hE`) dengan jendela 200 tik, kemungkinan mengisi ulang tembok (dugaan).

Fitur:
- Tombol **Zone** (baris 4). Zona digambar sebagai persegi berwarna per grup (merah / kuning / biru = grup 0 / 1 / 2); garis penuh = set 0, putus-putus = set 1; label `S set G grup #nomor`.
- Ketuk sel di luar zona = dialog zona baru (set, grup, X, Y, lebar, tinggi; bawaan 8x8 dan terpotong di tepi peta). Ketuk sel di dalam zona = daftar zona di sel itu plus "+ Zona baru di sini"; pilih zona untuk mengubah atau **Hapus**. Palet: **Daftar zona** (semua zona) dan **Tambah zona**.
- Aturan simpan: zona di dalam peta, minimal 1x1, maks 5 per set dan grup, ukuran file maks 20.000 byte. Bila ditolak, map tidak berubah. Bisa di-Undo/Redo.
- Tab **Info** memuat baris "Zona AI (hC)" dan peringatan: >5 persegi (ERROR), lebar/tinggi 0 dan zona di luar peta (peringatan).
- Bagian lain data (zona tembok, Rally Point, Route, skrip, briefing) tidak disentuh. Tes desktop: `tools/test/ZoneTest.java <folder map>` (15 peta: edit tanpa perubahan byte-identik, tambah/ubah/hapus, semua batas, penolakan 20.000 byte di map12). Tampilan dialog baru belum dicoba di HP karena tidak ada Android SDK di lingkungan kerja.

## v1.7.2: Random sekarang ikut membuat ulang Route, jadi Route tidak lagi tertinggal di tempat lama setelah peta diacak.
Cara kerjanya
- Centang "Rally Point + Route musuh" (sebelumnya hanya "Rally Point musuh"). Route dibuat setelah terrain, objek, dan bangunan baru selesai, jadi sesuai peta hasil acak.
- Tiap grup yang punya Barracks/Factory mendapat route baru dengan pola seperti map bawaan. Route mulai agak jauh dari base grup itu, punya 1–2 titik tengah, dan berakhir dekat bangunan pemain. Semua titik dan jalur antartitiknya hanya melewati sel yang benar-benar bisa dilalui (bukan air, objek, atau bangunan).
- Jumlah route per grup dipertahankan, maksimal 4. Grup yang sebelumnya tidak punya route diberi 2.
- Route antar-route dibuat melewati jalur yang berbeda-beda supaya tidak menumpuk.
- Kalau sebuah grup tidak menemukan jalan yang cocok, route lamanya dibiarkan. Hasil acak menampilkan baris laporan, misalnya "Route serang (jalur gelombang): grup 0: 3 route".
Kalau Rally Point/Route tidak dicentang tetapi terrain, objek, atau bangunan diacak, titik Route lama sekarang dijaga: tidak tertimpa air atau objek dan tetap tersambung. Ini juga berlaku untuk titik-titik Route lama pada peta yang sama.

## v1.7.3: Acak bangunan menjaga listrik, bangunan musuh tidak lagi kekurangan daya
- Aturan game (dibaca dari kode game): tiap Generator / Power Plant menghasilkan 6 poin listrik. Pemakai: Infantry Center / Barracks 2, Vehicle Factory / Factory 3, Tech Research / Laboratory 2, Battle Bunker / Bunker 1, Spy Satellite / Tower 1, Missile Turret 2. Bangunan yang tidak muat dalam listrik sisinya tampil dengan ikon petir dan tidak bekerja.
- Sebelumnya Acak Bangunan memilih Power Plant hanya lewat bobot acak, jadi sekitar 39% map hasil Acak punya bangunan musuh kekurangan listrik.
- Sekarang daftar bangunan yang direncanakan diseimbangkan dulu (pemakai listrik diganti Power Plant sampai cukup; bangunan penting yang cuma satu tidak diganti), Power Plant ditaruh lebih dulu daripada bangunan sejenis ukuran, lalu setelah penempatan listrik dicek lagi: kurang -> Power Plant ditambah; tidak ada tempat -> bangunan pemakai listrik terbanyak yang baru ditaruh dibuang. Bobot Power Plant di campuran acak musuh turun dari 24 ke 14.
- Laporan Acak Bangunan menampilkan "listrik X untuk Y" (dengan "(masih kurang)" bila tetap kurang).
- Berlaku untuk sisi musuh (Power Plant, tipe 9) dan sisi pemain (Generator, tipe 1), mode ganti maupun tambah. Bangunan yang sudah ada ikut dihitung.
- JAR mod: kelas `aowtool/RandomGen*` di dalam JAR adalah salinan dari file ini. JAR v4 sudah memakai versi ini.
- Tes: `tools/test/PowerTest.java <jar>` (semua map bawaan, kedua sisi, ganti/tambah; harus 0 pengecualian dan 0 kekurangan listrik).

## v1.7.4: Tata letak terencana punya dua pilihan, River dan Mountain
Di dialog Acak, di bawah kotak centang **Tata letak terencana**, sekarang ada pilihan **River** (yang lama, tidak berubah) dan **Mountain**. Pilihan hanya aktif selama tata letak terencana dicentang dan diingat sampai Acak berikutnya.
- Mountain meniru peta "Mountain": bingkai gunung tebal di tepi peta, beberapa punggung gunung panjang (inti batu, kulit hutan) di tengah satu lembah terbuka yang menyambung, danau dengan punggung gunung berbentuk bulan sabit di sekelilingnya (terbuka ke arah basis terdekat), basis di kantong terbuka, dan jalan tanah yang rapi lewat di tengah lembah antar basis.
- Slider tetap berlaku: Hutan + Gunung/batu menentukan seberapa banyak bingkai dan punggung gunung yang terisi, Gunung/batu menentukan porsi batu terhadap hutan, Air menentukan jumlah danau (tanpa sungai), Tanah menentukan bercak tanah di lembah.
- Peta kecil yang penuh bangunan hasilnya lebih lapang karena ruang untuk gunung terbatas.
- River dan mode lama tidak berubah: keluaran identik byte demi byte dengan v1.7.3 untuk seed yang sama (dites pada 15 map bawaan).
- Tes: `tools/test/RandomGenTest.java <folder aset> <jumlah seed> mountain`, ukuran kualitas: `java -Dlayout=1 Quality <folder aset> <seed>`, gambar: `GenRender ... layout=1`.
- JAR mod: kelas `aowtool/RandomGen*` di dalam JAR adalah salinan dari file ini; JAR perlu dibuat ulang untuk ikut memakai Mountain.

## v1.7.5: Tata letak terencana: ditambah pilihan Forest
Pilihan di dialog Acak sekarang **River**, **Mountain**, dan **Forest**.
- Forest meniru peta "Forest": daratan seperti pulau dengan laut dan teluk bergerigi di dua atau tiga tepi, beberapa danau di dalam, hutan lebat berupa banyak rumpun dengan celah berkelok, padang terbuka di sekitar basis, satu sampai tiga padang kecil dengan bercak tanah (kadang dengan singkapan batu), dan jalan setapak sempit antar basis ditambah beberapa jalur hewan di dalam hutan supaya celahnya tetap tersambung.
- Slider: Hutan menentukan seberapa lebat hutan, Air menentukan jumlah laut + danau (sekitar dua pertiganya menjadi laut/teluk), Gunung/batu menentukan jumlah singkapan batu, Tanah menentukan bercak tanah.
- Daratan yang terpotong air dari semua basis dan kecil diubah menjadi air; jalur darat antar titik penting tetap dijaga seperti biasa.
- River, Mountain, dan mode lama tidak berubah (River dan mode lama identik byte demi byte dengan v1.7.3).
- Tes: `RandomGenTest <folder aset> <jumlah seed> forest`, `java -Dlayout=2 Quality <folder aset> <seed>`, gambar: `GenRender ... layout=2`.

## v1.7.7: Forest lebih mirip peta Forest asli
Layout **Forest** diubah supaya hasilnya seperti peta "Forest" buatan tangan: serba hijau, rumpun pohon kecil yang jarang dengan celah rumput berkelok, jalan sempit yang dikelilingi pohon (bukan hutan tebal), laut dan danau di tepi.
- Hutan dibuat dari banyak rumpun kecil yang dipisah celah 1-2 sel (sebelumnya satu massa lebat). Pohon yang berdiri sendiri dikurangi. Slider Hutan menentukan seberapa banyak lahan tertutup pohon (konstanta `FOREST_COVER`).
- Jalan setapak tetap ada tetapi tidak lagi dicat tanah coklat; hanya celah rumput sempit. Bercak tanah dikurangi (slider Tanah berpengaruh sekitar sepertiganya) dan tanah di bawah basis lebih sedikit; rumput hijau tua lebih banyak.
- River, Mountain, dan mode lama tidak berubah.
- JAR mod: `aowtool/RandomGen*` di dalam JAR adalah salinan dari file ini (jar `AoW2_GL_Final_v4_rm6` sudah memakai versi ini).
- Tes: `RandomGenTest <folder aset> <jumlah seed> forest` lulus semua.

## v1.7.8: Menyesuaikan dengan AoW2_GL terbaru
Memperbaiki galat saat **Simpan JAR**: "Peta berisi bangunan ungu versi pemain (tipe 8-14) tetapi pemuat peta game tidak bisa dipatch ... map loader pattern not found (0)".
- Penyebab: di JAR v7 kelas `e` (pemuat peta) dan `h` (runner skrip) sudah dipatch langsung dengan aturan yang sama persis (bit 7 byte grup = flag pemilik bangunan / tukar daftar unit spawn). Patch itu tidak memakai penanda `aowmod.ownerflag` / `aowmod.spawnflag` milik editor, dan titik aslinya sudah diganti `goto`, jadi pola patch editor tidak ketemu lagi.
- Perbaikan: `ClassPatcher.hasOwnerFlag` / `hasSpawnFlag` kini juga mengenali patch bawaan JAR itu dari blok bytecode yang ditambahkan (`hasNativeOwnerFlag`, `hasNativeSpawnFlag`). Bila sudah ada, kelas dibiarkan apa adanya. JAR lama (stok) tetap dipatch seperti sebelumnya.
- Map stok bawaan editor (`assets/game/maps`, dipakai mode **Edit map langsung**) disamakan dengan map1-15 dan `maps.idx` di JAR v7. `d0`, `i0`, `ml` sudah identik dengan JAR.
- Dites pada JAR v7: 37 map terbaca (30 map + 7 kampanye), 30 file map ditulis ulang byte-identik, simpan berhasil, hanya `maps.idx` yang berubah (nomor versi +1), `e.class`/`h.class` tidak diubah; map baru berisi bangunan ungu versi pemain tersimpan dan terbaca ulang sama.


## v1.7.9: Map baru dari awal, pilihan ukuran, dan celah atas dihapus
- **Map baru** (menu 3) sekarang menampilkan dua pilihan:
  - **Buat dari awal...**: isi nama, lebar, tinggi (20-120 sel), dan tileset (0 atau 1). Map kosong dibuat dengan tile 0 di semua sel, semua sel bisa dilewati, dan tanpa bangunan, objek, zona AI, jalur serang, rally point, atau skrip. Teks briefing mengikuti jumlah baris map contoh dengan isi kosong. Map langsung terbuka di editor. Kalau isian salah, dialog tetap terbuka.
  - **Salin dari map...**: seperti sebelumnya, menyalin map yang sudah ada.
- Batas 20-120 sel adalah pilihan editor, belum diuji sebagai batas game.
- Celah kosong di atas daftar map (layar utama) dihapus.
- Tes desktop: `AowMap.blank()` diuji dengan map contoh bawaan, ukuran 20x20 sampai 120x120 dan kedua tileset. Hasil dibaca ulang dengan benar dan bisa diedit lagi. Build APK dan uji di game belum dilakukan untuk versi ini.

## v1.8.0: Notifikasi listrik per pihak
- **Notifikasi** muncul saat listrik sebuah pihak habis, yaitu Generator + Power Plant lebih kecil dari pemakaian bangunannya (tembok tidak dihitung). Pemain = sisi 0, Musuh = sisi 1.
  - Pesan singkat (toast) muncul sekali saat status berubah: habis, lalu cukup lagi.
  - Baris judul menampilkan peringatan selama listrik masih kurang, misalnya `⚠ Listrik Pemain habis (kurang 2)`, dan hilang sendiri begitu listrik cukup.
  - Peringatan dihitung ulang setelah setiap sentuhan di peta, Undo/Redo, Acak, dan edit atau hapus bangunan lewat dialog. Map yang dibuka sudah kekurangan listrik langsung diberi tahu.
- **Hanya notifikasi.** Bangunan tetap bisa dipasang, dipindah, dan diedit. Tidak ada yang dikunci.
- Perhitungan listrik dipindah ke `aowtool/Power.java` dan dipakai bersama oleh notifikasi dan pengacak (`RandomGen`), sehingga keduanya selalu memakai angka yang sama: 6 listrik per Generator/Power Plant, pemakaian per tipe seperti di tabel resource game.
- Build APK dan uji di perangkat belum dilakukan untuk versi ini.

## v1.8.1: Nama OP 20, OP 21, dan OP 22 pada dialog Script

### OP 20 (AI: atur unit produksi grup)
- Semua nilai **A** pada OP 20 sekarang punya nama. Tulisan "nama unit belum dipastikan" dihapus. Contoh: `32 - Barracks: Infantry | Infantry Center: Assault Ranger | 10 unit`.
- Dibaca dari bytecode `h.B()` (OP 20 menyimpan `iw[kelas][grup]`) dan `h.J()` (loop produksi AI), serta tabel di resource `a` (blob 110-115) pada JAR Global Liberation EN. Bukan dari editor lain.
- Cara baca **A = kelas x 30 + kode** (kode 0-11):
  - **Kelas**: 0 = kedua kelas sekaligus (kode yang sama untuk keduanya), 1 = Barracks / Infantry Center, 2 = Factory / Vehicle Factory. Sebelumnya disebut "tier", padahal di game ini kelas bangunan produksi, bukan tingkat teknologi. OP 30 memakai kelas yang sama (A = 0 hapus keduanya).
  - **Kode / 3** memilih rentang unit, dan unit tiap gelombang dipilih acak dari rentang itu:
    - Barracks: 0 = Infantry, 1 = Grenadier, 2 = Sniper, 3 = acak ketiganya.
    - Factory: 0 = Coyote / Ironclad, 1 = Ironclad / Rhino, 2 = Rhino / Porcupine, 3 = acak keempatnya.
  - **Kode % 3** memilih jumlah unit per gelombang: Barracks 3 / 6 / 10, Factory 2 / 4 / 6 (dikali faktor kesulitan / 10).
  - Infantry Center / Vehicle Factory milik musuh (patch produksi AI di bawah) memakai urutan menu yang sama untuk unit pemain: Assault Ranger / Heavy Assault / Flamethrower, dan TM-40 Fortress / T-21 Hammer / T-22 Zeus / Missile Launcher. Nama keduanya ditulis di label.
- Kode di atas 11 atau kelas di atas 2 tetap ditandai "di luar pola".
- Kode (A) yang dipakai 15 peta bawaan: 1-7, 9-11, 31-41, dan 60-71. Semuanya cocok dengan pola ini.

### OP 21 (AI: mulai serangan berkala grup lewat Route)
- Sebelumnya hanya bernama "AI: atur mode grup (a)". Dibaca dari `h.B()` (OP 21 menyimpan `ix[grup] = A` dan `iy[grup] = sekarang`), `h.K()` (dijalankan tiap frame) dan `h.h(int)` (aksi berkalanya).
- **A** adalah selang antar serangan: tiap **A x 200 sampai A x 200 + 199 tik** (acak), setara A x 20 sampai A x 20 + 19 satuan Jeda. Serangan pertama langsung berjalan saat event ini dieksekusi. Contoh: A = 1 berarti tiap 200-399 tik. Nilai yang dipakai peta bawaan: 1-4.
- Pada tiap serangan, unit grup yang menganggur (hidup, belum punya jalur, tidak sedang sibuk) dikirim menyusuri **Route** (menu Route, bukan Rally Point). Grup besar dipecah menjadi regu sekitar 12 unit, dan tiap regu memilih satu Route secara acak. **Grup tanpa Route tidak pernah bergerak**, berapa pun nilai A-nya.
- A di atas 127 dibaca game sebagai angka negatif, sehingga tidak pernah menyerang (sama seperti OP 31).
- Game hanya memeriksa grup AI 0-2. 15 peta bawaan memakai OP 21 hanya untuk grup 0-2.
- **OP 31** adalah pasangannya: menyetel `ix[grup] = -1` sehingga serangan berkala berhenti. Namanya diubah dari "AI: hapus mode grup" menjadi "AI: hentikan serangan berkala grup (kebalikan op 21)". OP 31 tidak dipakai di peta bawaan.

### OP 22 (Label awal loop)
- OP 22 **tidak melakukan apa-apa** (`h.B()` kasus 22 langsung `return`). Fungsinya hanya sebagai penanda: OP 23 mundur mencari OP 22 terdekat sebelumnya, lalu melanjutkan dari event sesudah penanda itu (OP 22 sendiri tidak dijalankan ulang).
- **A pada OP 22 tidak pernah dibaca**. Nilai 0, 2, dan 255 yang tampak di peta bawaan (27x, 1x, 1x) tidak berpengaruh. Labelnya menjadi "diabaikan game".
- Jeda OP 22 hanya berlaku pada putaran pertama, karena sesudah itu penanda dilewati.
- Kalau OP 23 tidak menemukan OP 22 sebelumnya, ia mundur sampai event pertama.

### Tes
- Paket `aowtool` dikompilasi dengan javac JDK 21, nilai OP 20 / 21 / 22 pada 15 peta bawaan semuanya cocok dengan pola di atas, dan `PowerTest` pada JAR GL EN lolos (528 run, 0 pengecualian). Bagian Android (`EditorActivity`, `MapView`) belum dikompilasi, dan uji di perangkat belum dilakukan untuk versi ini.

## Produksi AI untuk bangunan tipe pemain milik musuh (Infantry Center / Vehicle Factory)
- Game asli hanya membuat AI musuh memproduksi unit dari Barracks / Factory merah (tipe 10 / 11). Patch `ClassPatcher.patchEnemyProduction` (class `h`, tiga titik: `h.J` dua kali, `h.p`, `h.q`; teknik goto ke blok di akhir kode, tidak ada offset yang bergeser) membuat Infantry Center (tipe 2) dan Vehicle Factory (tipe 3) berflag musuh (id UI 102 / 103) ikut memproduksi. Sisi musuh memakai tech level 1 tetap untuk kategori itu (Infantry Center: unit 0-2, Vehicle Factory: unit 3-6); pemain tidak berubah.
- Penanda: konstanta `aowmod.enemyprod`. `hasEnemyProduction` juga mengenali JAR yang sudah dipatch dengan teknik yang sama tanpa penanda (`hasNativeEnemyProduction`). Pola byte dicari tepat sekali per titik dan field `gE`, `a`, `a.fh`, `b`, `e.bm` dicek lewat constant pool; kalau tidak cocok `IOException` dan class tidak diubah.
- `JarProject.write` memasang patch ini di `h.class` setelah patch spawn. Kegagalan hanya jadi error kalau ada peta dengan tipe 2 / 3 berflag musuh (`hasEnemyProducers`).
- Random Generator: kotak centang "Campur bangunan tipe pemain untuk musuh" (sisi Musuh) menambah id 101, 102, 103, 105, 107 ke campuran. HQ (100), Tech Research (104) dan Spy Satellite (106) sengaja tidak dicampur. Generator musuh dihitung sebagai pembangkit di `balancePower` / `powerBalance`. Rally Point dan Route menganggap Barracks / Factory merah **dan** Infantry Center / Vehicle Factory berflag musuh sebagai pabrik grup. Byte grup tidak lagi membawa bit 0x80 ke bangunan baru (`AowMap.groupOf`).
- Info peta (`MapInfo`): peringatan bila ada bangunan produksi musuh tipe pemain, dan bila grupnya tidak punya event op 20 ("AI: atur jenis unit produksi grup") karena produksi digerakkan oleh `iw[kelas][grup]` dari event itu (bukan op 27; op 27 = spawn unit). Produksi juga butuh listrik musuh cukup.
- Tes: `tools/test4/` (`T.java` patcher byte-per-byte, `RT.java` RandomGen, `RC.java` regresi, `JT.java` JarProject end-to-end, `unpatch.py` rekonstruksi h.class asli).

## v1.8.6: Tata letak terencana: ditambah pilihan Desert
Pilihan di dialog Acak sekarang **River**, **Mountain**, **Forest**, dan **Desert**.
- Desert: gurun pasir coklat dengan bercak rumput semak (slider Tanah menentukan banyaknya), beberapa oasis kecil berbingkai rumput (slider Air, jumlahnya sekitar sepertiga dari budget air), mesa batu bulat yang dijauhkan dari jalan, basis, dan oasis (slider Gunung/batu), pohon mati yang jarang tanpa tanah hutan (objek 87-94 di tileset 1, 88-95 di tileset 0), jalan antar basis, dan basis di area terbuka. Kantong terbuka yang tidak terjangkau diisi batu, bukan pohon.
- Slider Hutan menentukan seberapa luas area pohon mati; di dalam area itu hanya 7% sel yang berisi pohon mati (`DEAD_DENSITY`), supaya peta ringan dan tetap terbuka.
- **Pindah tileset**: tanah coklat besar hanya ada di tileset 1. Di dialog Acak ada kotak centang **Desert: pindah peta ke tileset 1 (tanah coklat besar)**, bawaan aktif dan diingat sampai dialog berikutnya. Kotak ini hanya aktif bila Desert dipilih dan Terrain, Objek, dan "Hapus objek lama dulu" semuanya dicentang (ID objek berbeda antar tileset, jadi objek lama harus dibuang). Bila tidak aktif atau tidak dicentang, tileset peta tidak diubah; pada peta bertileset 0 tanah Desert memakai warna zaitun-coklat yang lebih pucat tetapi tetap berfungsi.
- Saat tileset berpindah, palet tile/objek dan gambar ikut berganti (`EditorActivity.syncTileset`) dan muncul toast. Tileset ikut disimpan di langkah Undo/Redo (`MapView.Snap`), jadi Undo mengembalikan tileset lama beserta paletnya; tombol Buang juga mengembalikannya. Tileset baru ikut tertulis saat Simpan JAR.
- API: `RandomGen.Options.DESERT = 3` dan `Options.switchTileset` (bawaan mati; `generate()` menulis tileset baru kembali ke peta, jadi pemanggil harus menyegarkan hal yang bergantung padanya). Tanpa terrain + objek + hapus objek lama, `switchTileset` diabaikan.
- River, Mountain, Forest, dan mode lama tidak berubah: keluaran identik byte demi byte dengan v1.8.5 untuk seed yang sama (dites pada 150 seed per layout lewat `RPost`).
- Tes: `RandomGenTest <folder aset> <jumlah seed> desert` (tileset tetap, seperti editor) dan `desertsw` (pindah ke tileset 1, seperti game); `tools/test/DesertSwitchTest.java` (kapan tileset berpindah dan kapan tidak, tileset tetap tersimpan di `toBytes`); gambar: `GenRender ... layout=3 switch=1`. Kegagalan "spawns got disconnected" di map2 pada kombinasi bangunan muncul sama di semua layout (bukan khas Desert). `PowerTest` pada JAR GL EN lolos (528 run, 0 pengecualian).
- JAR mod: kelas `aowtool/RandomGen*` (dan `Power`, yang kini dipakai `RandomGen`) di dalam JAR adalah salinan dari file ini; JAR perlu dibuat ulang untuk ikut memakai Desert. Di game, menu MAP SETTINGS baris Layout menjadi OFF > RIVER > MOUNTAIN > FOREST > DESERT dan peta Desert selalu dipindah ke tileset 1.
- Bagian Android (`EditorActivity`, `MapView`) hanya diperiksa sintaksnya dan belum dikompilasi; uji di perangkat (terutama Undo/Redo dan toast pindah tileset) belum dilakukan.

## Perbaikan: Random menghasilkan peta polos / kebesaran
- Terrain hasil `RandomGen` memilih satu varian tile acak per sel, jadi hampir tiap sel menjadi satu run di file (~2 byte/sel). Peta besar (mis. 80x100 sampai 100x100) bisa melewati batas buffer game (20000 byte; `RPost.MAX_BYTES` = 19900). Di game, `RPost` dulu menurunkan dekorasi sampai 0% (peta polos tanpa pohon/batu) atau jatuh ke peta RGen; mengurangi dekorasi hampir tidak menolong karena yang besar adalah jumlah run.
- `RandomGen.mergeVariants(map, pass, persen)` dan `Options.compactTiles`: sel menyalin tile sebelumnya bila keduanya varian satu keluarga (rumput terang, rumput gelap, air, tanah, isi hutan/batu) dan sama-sama bisa/tidak bisa dilewati. Tile transisi tidak diubah, sel terblokir tidak berubah, RNG tidak terpakai (deterministik per peta). Ukuran rata-rata turun ~13,2 KB -> ~8,9 KB.
- Game (`RPost`): urutan percobaan 100%, 100% + dipadatkan, 45% + dipadatkan, 0% + dipadatkan. Peta yang sudah muat pada percobaan pertama tidak berubah. Uji 200 seed dari 5 layout: 0 peta tanpa objek (sebelumnya 7).
- Editor (`EditorActivity.runRandom`): bila hasil melewati 20000 byte, acak ulang seed yang sama dengan `compactTiles` dan tampilkan catatan; bila masih lewat, tampil PERINGATAN berisi ukuran. Uji pada 15 peta bawaan x 4 layout x 4 seed: 16 dari 240 kebesaran, semuanya muat setelah dipadatkan. Bagian Android hanya diperiksa sintaksnya (belum dikompilasi/diuji di perangkat).



## Custom Campaign (v1.9.0, Editor Stage 1)
Tombol **3. Custom Campaign** di layar utama membuka editor kampanye kustom untuk `AoW_2_GL_cc9.jar`. Penulisan ke JAR lewat tombol 6 dikerjakan di Editor Stage 2 (lihat bagian di bawah).
- **Format** (identik dengan JAR): `cc/c` = `u8 versi(1)`, `u8 N(1..20)`, `UTF intro`, N x (`UTF judul`, `UTF briefing`, `UTF "cc/m"+k`); `cc/m1..mN` = `[u16 panjang][byte peta]`, panjang data <= 19900 B (file <= 19902 B).
- **Buka JAR** (tombol 1) otomatis membaca `cc/c` + `cc/mK` bila ada (toast "Custom Campaign terdeteksi"). JAR tanpa campaign tidak mengubah campaign yang sedang diedit.
- **Tab Intro**: kolom Intro Story + pratinjau layar J2ME (15 huruf/baris, 6 baris/layar, digulir 3 baris per ketukan seperti game).
- **Tab Daftar Misi** (maks. 20): `Misi k - judul`, ukuran peta `n/19900 B` (merah + tanda peringatan bila melebihi batas atau peta hilang). Ketuk misi untuk: Edit judul & briefing (pratinjau kartu misi), **Edit map di canvas**, Geser atas/bawah, Duplikasi, Ganti map, Hapus.
- **+ Misi**: impor file map lokal (atau pilih dari JAR lokal), ambil dari map di JAR yang dibuka (termasuk misi kampanye bawaan), buat map kosong baru, atau map bawaan APK.
- **Edit map di canvas**: peta misi dibuka di editor yang sama dengan "Edit map langsung". Tombol bawah **Simpan Misi** dan **Done** menulis byte peta kembali ke misi (Done otomatis menyimpan; Back bertanya Simpan/Buang). Ukuran di atas 19900 B tetap tersimpan tetapi ditandai merah dan ditolak saat penulisan ke JAR.
- **Proyek lokal**: Proyek... > Simpan/Muat `.aowcc` (ZIP berisi `cc/c`, `cc/m1..mN`, bisa juga `.zip` atau JAR berisi campaign), Muat ulang dari JAR yang dibuka, Campaign baru.
- **Aturan teks game** (port persis `crk.CCamp.san/wrap`, diuji 20000 kasus acak): huruf besar, hanya `A-Z 0-9 spasi .,!?:-'/()`, lainnya jadi spasi; `&` atau baris baru = pecah baris; judul maks. 2 baris; kartu misi menampilkan judul + 1 baris kosong + (6 - baris judul - 1) baris briefing.
- Kode: `aowtool.CustomCampaign`, `aowtool.CampaignMission`, `com.aowmaps.CampaignActivity`, `com.aowmaps.TextPreview`, `Session.campaign`, `JarProject.WriteHook` (titik sambung Stage 2). Tes desktop: `tools/test/CampaignTest.java`.


## Custom Campaign ke JAR (v1.9.1, Editor Stage 2)
Tombol **6. Simpan JAR hasil edit** kini menanamkan Custom Campaign ke JAR bila `Session.campaign` punya minimal satu misi. Tanpa campaign (atau tanpa misi) JAR ditulis persis seperti sebelumnya.
- **Sebelum menyimpan**: `CustomCampaign.errors()` dicek saat tombol ditekan (dan sekali lagi saat berkas tujuan dipilih). Bila ada kesalahan (peta > 19900 B, misi tanpa peta, header peta tidak cocok, dst.) muncul dialog berbahasa Indonesia dan penyimpanan dibatalkan; peringatan (`warnings()`) tidak memblokir, jumlahnya ditampilkan di toast sukses. Dengan campaign, JAR dirakit di memori dulu sehingga kegagalan patch tidak meninggalkan berkas setengah jadi.
- **`aowtool.CustomCampaignPatcher`** (pure Java, dipasang lewat `JarProject.WriteHook`; byte `rmn.class` dan `crk/CCamp.class` diberikan `MainActivity` dari `assets/rmn.class` dan `assets/crk/CCamp.class`, Java v49 tanpa StackMapTable, identik dengan isi `AoW_2_GL_cc9.jar`):
  1. buang semua `cc/*` lama, tulis `cc/c` + `cc/m1..mN` (`CustomCampaign.toResources()`), timpa `rmn.class` dan `crk/CCamp.class`;
  2. `e.class`: `al()V`, `c(B)V`, `a(I)V`, `j()V`, `aj()V` jadi public; awal `dm(Ld;IIII)V` disisipi 13 byte `if (id < 0) id &= 255` (`code_length` dan panjang atribut Code +13);
  3. `0/s0`: tambah `Random Map|Custom Campaign|Record|` (id 128..130);
  4. `a`: potongan 80..83 (menu CUSTOM GAME = SELECT MAP, RANDOM MAP, CUSTOM CAMPAIGN, RECORD).
  Semua langkah **idempoten** (JAR yang sudah dipatch tidak berubah; patch kedua = patch pertama, termasuk urutan entri ZIP) dan mengikuti `JarProject.write`: `e.class` yang dipatch hook adalah hasil `patchOwnerFlag` (patch pemuat peta dan patch dm tidak saling mengganggu). Bila e.class / `0/s0` / `a` tidak dikenali, `IOException` berbahasa Indonesia dan JAR tidak ditulis.
- Port dari `tools/pubflag.py`, `tools/fixdm.py`, `tools/patch_res.py` (AoW_2_GL_CC_src9): hasil `e.class`, `a`, `0/s0`, `rmn.class` identik byte dengan keluaran skrip Python dan dengan `AoW_2_GL_cc9.jar`.
- Tes: `tools/test/PatcherTest.java`. Jalankan setelah mengompilasi `aowtool/`:
  `java -cp <kelas aowtool>:<kelas tes> PatcherTest AoW_2_GL.jar AoW_2_GL_cc9.jar app/src/main/assets/rmn.class app/src/main/assets/crk/CCamp.class app/src/main/assets/Maps.class keluaran1.jar keluaran2.jar`
  (argumen: JAR mentah tanpa campaign, JAR referensi cc9, tiga berkas aset, dua berkas keluaran). Hasil terakhir (JAR mentah `AoW_2_GL.jar` asli): semua lulus; `e.class`, `a`, `0/s0`, `rmn.class`, `crk/CCamp.class`, `cc/*` identik byte dengan `AoW_2_GL_cc9.jar` (selisih hanya `maps.idx`), dan `e`, `rmn`, `crk.CCamp` lolos `java -Xverify:all`. Memeriksa identik-dengan-cc9, idempoten (2x patch, patch pada cc9), campaign null/kosong/tak valid, misi berkurang (cc/m* lama terhapus), alur `JarProject.write` dua putaran.
- Catatan: `Session.campaign` kosong (0 misi) berarti tidak ada perubahan; `cc/*` yang sudah ada di JAR yang dibuka dibiarkan. Untuk melepas campaign dari JAR, pakai JAR asli.
- Status: `aowtool/` dan `MainActivity` dikompilasi tanpa error terhadap stub Android; build Gradle/GitHub Actions dan uji di perangkat atau emulator belum dilakukan.

## Perbaikan HANG Custom Campaign (v1.9.2)
- **Gejala:** JAR yang disimpan dari Map Editor (dengan Custom Campaign) HANG lagi: CUSTOM CAMPAIGN -> NEW CAMPAIGN kembali ke CUSTOM GAME lalu tombol tidak merespons.
- **Penyebab:** `assets/rmn.class` dan `assets/crk/CCamp.class` masih versi `AoW_2_GL_cc9` / `AoW_2_GL_Custom.jar` (sebelum perbaikan). `CustomCampaignPatcher` menimpa kedua class itu ke setiap JAR hasil simpan, sehingga perbaikan di game ikut tertimpa. Pada versi lama, `CCamp.difficulty()` mengubah `sel` menjadi 0..4 (kesulitan terakhir dari RMS), sedangkan kotak ASK hanya punya 2 item: `ArrayIndexOutOfBoundsException` di thread game, DIFFICULTY tak terpasang, tombol ditelan.
- **Perbaikan:** kedua aset diganti dengan class dari `AoW_2_GL_Custom_fix.jar` (`CCamp.difficulty()` tidak lagi mengubah `sel`; `rmn.ccBox(ASK)` menjepit indeks ke 0/1). Kode Java editor tidak berubah.
- **Uji:** `PatcherTest` dengan `AoW_2_GL_Custom_fix.jar` sebagai masukan: `e.class`, `a`, `0/s0`, `rmn.class`, `crk/CCamp.class`, `cc/*` hasil patch identik byte dengan jar fix; patch kedua tidak mengubah apa pun; `JarProject.write` dua putaran identik. Catatan: 4 butir uji yang mengasumsikan JAR mentah dan referensi 3 misi tidak relevan untuk masukan ini (jar fix sudah terpatch dan berisi 10 misi).
- JAR lama yang sudah terlanjur disimpan dari editor v1.9.1 atau lebih lama perlu disimpan ulang dari v1.9.2 (class lama tertanam di dalamnya).


## Multi Custom Campaign (v1.9.3, Editor Stage 5)
Pasangan game Stage 4 (`AoW_2_GL_Custom_multi.jar`): satu JAR bisa berisi 1..8 campaign dan game menampilkan layar daftar di CUSTOM GAME > CUSTOM CAMPAIGN.
- Tombol **3. Custom Campaign** kini membuka **daftar campaign** (`CampaignListActivity`). Ketuk campaign = layar edit intro + misi yang lama (`CampaignActivity`, header "Campaign k/n: NAMA"). Tahan lama = menu: Edit, Ganti nama, Geser atas/bawah, Duplikasi, Ekspor (.aowcc satu campaign), Hapus.
- **+ Campaign**: kosong, impor dari berkas (.aowcc/.zip/.jar; kalau berisi banyak campaign, pilih satu atau semua), atau ambil dari JAR yang dibuka. Maks. 8.
- **Proyek...** (di daftar): Simpan semua campaign (.aowcc multi), Muat semua (ganti daftar), Muat ulang semua dari JAR. Proyek multi = ZIP dengan susunan resource yang sama dengan JAR (`cc/i`, `cc/c`, `cc/m*`, `cc/c2`, `cc/m2_*`); editor lama membacanya sebagai campaign 1. Menu Proyek... di layar edit misi tetap bekerja untuk campaign yang sedang dibuka saja.
- **Buka JAR** membaca `cc/i` + semua campaign (tanpa `cc/i` = satu campaign dari `cc/c`). **Simpan JAR** (tombol 6) menulis SEMUA campaign: `cc/i` (hanya bila >= 2 campaign), campaign 1 = `cc/c` + `cc/m<j>`, campaign k >= 2 = `cc/c<k>` + `cc/m<k>_<j>`. Semua resource campaign lama di JAR diganti, jadi campaign yang dihapus di editor ikut hilang dari JAR. Satu campaign saja = keluaran identik dengan Stage 2..4 (tanpa `cc/i`).
- Nama campaign: huruf besar, maks. 15 huruf, hanya A-Z 0-9 spasi . , ! ? : - ' / ( ) (aturan sama dengan game; pratinjau nama di dialog Ganti nama).
- **Progres pemain terikat pada nomor urut** (RMS `aow2cc`, `aow2cc2`, ...). Menggeser atau menghapus campaign yang sudah pernah dimainkan memindahkan progresnya ke campaign lain; daftar menampilkan nama store progres tiap campaign.
- Kode: `aowtool.CampaignSet` (BARU, pure Java), `aowtool.CustomCampaignPatcher` (konstruktor baru `(CampaignSet, rmn, CCamp)`; yang lama tetap ada), `CustomCampaign.toResources(meta, prefix)` / `parse(src, meta)`, `com.aowmaps.CampaignListActivity` (BARU), `Session.campaigns` + `Session.campaign` (selalu campaign yang dipilih). Tes desktop: `tools/test/CampaignSetTest.java`.

## Penyesuaian ke game Stage 5.1 (v1.9.4)
Pasangan game: `AoW_2_GL_RestartFix2.jar` (Stage 5 save terpisah per menu + perbaikan Restart Custom Campaign).
- **Aset**: `assets/rmn.class` dan `assets/crk/CCamp.class` diganti dengan class Stage 5.1 (identik byte dengan isi `AoW_2_GL_RestartFix2.jar`). Perbaikan Restart (kartu MISSION saat Pause > Restart > OK, `J[99]` tak pernah null) dan save terpisah per menu ikut tertanam di setiap JAR yang disimpan editor.
- **`CustomCampaignPatcher.patchEClass`** kini juga menerapkan patch save terpisah (port Java `tools/savesplit.py`): `e.an()` / `e.ao()` memanggil `rmn.svn` / `rmn.ldn`. Tanpa ini, `rmn.class` baru bertemu `e.class` lama: save tidak terpisah per menu. `e.class` baru dengan `rmn.class` lama = `NoSuchMethodError` saat SAVE; patcher selalu mengganti ketiganya bersama. Idempoten.
- **`patchS0`**: id 40 "Delete Map" -> "Random Map" (judul layar CONTINUE / NEW GAME RANDOM MAP), idempoten.
- JAR Stage 4 (`AoW_2_GL_Custom_multi.jar`) dan JAR Stage 5 / 5.1 sama-sama bisa dibuka dan disimpan; hasilnya identik byte untuk `e.class`, `a`, `0/s0`, `rmn.class`, `crk/CCamp.class`, `cc/*`.
- **Uji desktop** (`tools/test/`): `Stage5Test` (8 butir), `Stage5JarTest` (4 butir), `CampaignSetTest`; semua lulus. Pakai:
  `java -cp <aowtool>:<test> Stage5Test <e.class sebelum Stage 5> AoW_2_GL_RestartFix2.jar`
  `java -cp <aowtool>:<test> Stage5JarTest AoW_2_GL_RestartFix2.jar <e.class sebelum Stage 5> app/src/main/assets/rmn.class app/src/main/assets/crk/CCamp.class [hasil.jar]`
  (`PatcherTest` dibutuhkan sebagai pustaka oleh `Stage5JarTest`; perbaikan kecil: konstruktor `null` ambigu.)
- Belum diuji: build APK (tanpa Android SDK di lingkungan ini), dan simpan JAR dari editor di perangkat.

## Penyesuaian ke game Stage 8 (v1.9.5)
Pasangan game: `AoW_2_GL.jar` terbaru (Stage 6 sampai 8: save SELECT MAP / RANDOM MAP hilang saat menang, statistik pertempuran Custom Campaign, CONTINUE memuat save per judul Custom Campaign, perbaikan tombol Back dan blink).
- **Aset**: `assets/rmn.class` dan `assets/crk/CCamp.class` diganti dengan class dari JAR Stage 8 (identik byte). Tanpa penggantian ini, Simpan JAR dengan Custom Campaign menimpa dua class itu dengan versi lama dan perbaikan Stage 6-8 hilang dari JAR hasil.
- **`CustomCampaignPatcher.patchEClass`**: `e.ao()V` kini ikut dijadikan public (Stage 8: `rmn.ccGo` memanggilnya untuk memuat save Custom Campaign; game membangun dengan `PUBFLAG_EXTRA="j()V,aj()V,ao()V"`). Idempoten; JAR Stage 5-7 yang `ao()`-nya belum public ikut diperbaiki.
- **Aset game untuk Edit map langsung**: `assets/game/i0`, `assets/game/maps/map1..15` dan `maps.idx` disamakan dengan JAR terbaru (`d0` dan `ml` sudah identik).
- **Uji desktop** (JAR Stage 8, 37 map + 2 campaign): semua map terbaca dan ditulis ulang byte-identik, 0 error pada Info untuk 37 map; Simpan JAR dengan hook menghasilkan JAR yang identik byte dengan masukan (selisih hanya nomor versi `maps.idx`); `AoFlagTest` (baru): `e.class` dengan `ao()` non-public dipulihkan identik dengan `e.class` JAR; semua tile/objek `i0` terdekode (0 null).
- Belum diuji: build APK (tanpa Android SDK di lingkungan ini) dan simpan JAR di perangkat.

## v1.9.5 (tambahan): aset `rmn.class` Stage 9
`assets/rmn.class` diganti dengan class game yang menampilkan Units Lost dan Total Score di layar RECORD (hanya `rmn.class` yang berbeda dari JAR Stage 8). Format Custom Campaign dan patcher tidak berubah.

## v1.9.6: Editor tabel pesan (dialog op 28) dan pembicara
- Buka **Text** (Text briefing), lalu tekan **Pesan & pembicara**. Terapkan dulu ketikan di Text briefing; yang belum diterapkan tidak ikut terbawa.
- Tiap pesan = satu nilai A pada op 28. Tiap baris punya teks dan pembicara: General William Norman (0), Senator Heinrich Seiler (1), Captain Steve Roger (2), Assistant Natalie (3).
- **Naik/Turun** menukar urutan baris di dalam satu pesan. **+ Baris / Hapus** mengubah jumlah dialog (minimal 1 baris per pesan). **+ Pesan / Hapus pesan akhir** mengubah jumlah pesan.
- Batas per peta: **10 pesan** dan total **20 baris** (dihitung dari ukuran array game). Ukuran file map tetap dibatasi 20.000 byte.
- Menambah atau menghapus baris di tengah menggeser nomor `String` di Text briefing.
- Tabel di-set per peta. Field 2 byte sebelum tabel dibaca lalu dibuang oleh game, jadi dibiarkan.
- Tes desktop: `tools/test/MessageTest.java <file map>` (diuji pada `map1`: tulis ulang tanpa perubahan byte-identik, pesan 4 dijadikan 8 baris). Dialog baru belum di-build sebagai APK dan belum diuji di game.

## v1.9.7: Menu PNG (export gambar map)
- Tombol **PNG** ada di baris menu ke-4, setelah **Info**. Menyimpan SELURUH gambar map sesuai tampilan aktif ke file PNG (pilih lokasi lewat dialog simpan sistem).
- Lapisan yang sedang menyala ikut tergambar: ID, Unit, Route, R-Point, Zone, Script (sesuai mode aktif). Zoom dan geser layar tidak memengaruhi hasil.
- Ukuran: 30 px per sel (sprite asli), margin 3 sel agar sprite di tepi tidak terpotong. Bila gambar melebihi 12 juta piksel, ukuran sel dikecilkan otomatis.
- Tidak mengubah map. Belum di-build sebagai APK (tanpa Android SDK di lingkungan ini); perlu dicoba di perangkat.
