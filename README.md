<div align="center">

<img src="docs/images/logo.png" alt="Disco Launcher Mobile" width="120"/>

# Disco Launcher Mobile

**Disco Launcher'ın Android portu — cam arayüzlü, hızlı ve gizlilik dostu Minecraft başlatıcısı**

*Android port of [Disco Launcher](https://github.com/Discoheadmc/Disco-Launcher) (an XMCL-based desktop launcher)*

[![Build](https://github.com/Discoheadmc/Disco-Launcher-Mobile/actions/workflows/build.yml/badge.svg)](https://github.com/Discoheadmc/Disco-Launcher-Mobile/actions/workflows/build.yml)
[![License: GPL v3](https://img.shields.io/badge/license-GPLv3-34D399.svg)](LICENSE)
[![Platform: Android](https://img.shields.io/badge/platform-Android-38BDF8.svg)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0%20%7C%20Compose-7C8CF8.svg)](https://kotlinlang.org)
[![Telemetri: yok](https://img.shields.io/badge/telemetri-yok-A5B4FC.svg)](#)

[Özellikler](#-özellikler) · [Ekranlar](#-ekranlar) · [Kurulum](#-kurulum) · [Geliştirme](#-geliştirme) · [Yol Haritası](ROADMAP.md)

</div>

---

> ✅ **Durum (0.6.0):** Oyun **telefonda çalışıyor** — GPL-3.0 runtime (Zalith/Pojav JNI katmanı + LWJGL-Android + EGL
> köprüsü + gömülü JRE 17/21/25 + **26.x için SDL3 host katmanı**) ile 1.20.4, 1.21.1 (Java 21), Fabric, **Forge 1.20.4**,
> NeoForge kurulumu ve **26.4.1 (Java 25 + LWJGL 3.4.1 + SDL3, 60 FPS)**; mod yönetimi (Modrinth + CurseForge + Fabric API),
> kaplama/pelerin + **3D skin görüntüleyici**, dışa/içe aktarma, Türkçe/İngilizce arayüz, **Cryogenic tarzı dokunmatik HUD
> + IME ile açılan sanal fare**. Bilinen: bu Samsung cihazda ≤1.21.1 (GLFW/EGL yolu) satıcı sürücüsündeki `glTexSubImage2D`
> yavaşlığı nedeniyle düşük FPS veriyor; 26.4.1 60 FPS — bkz. [ROADMAP](ROADMAP.md).

## ✨ Özellikler

| | |
| --- | --- |
| 🪟 **Disco Glass arayüz** | Yatay öncelikli kabuk: sol sidebar + üst bar; cam kartlar, degrade vurgular; Disco paleti (`#7C8CF8` / `#A5B4FC`) + 8 vurgu rengi + özel "Başlat" butonu rengi |
| 🏠 **Ana ekran** | Karşılama hero'su · en son Minecraft sürümü kartı (tek tuşla indir) · sürümleriniz ızgarası (hızlı başlat) · hesap & runtime kartı · arka plan indirme paneli |
| 🔐 **Hesaplar** | Microsoft (WebView'siz cihaz kodu akışı: MSA → XBL → XSTS → Minecraft) + çevrimdışı (vanilla uyumlu UUID) |
| 🗂 **Çoklu instance** | Sürüm seçimi, RAM kaydırıcısı, sunucu adresi, per-instance ayarlar |
| ⬇️ **Zorunlu kurulum** | Instance oluşturunca sürüm + cihazına uygun Java runtime **otomatik** iner |
| 🌊 **Arka plan indirmeleri** | Ekran kapalıyken bile iner (ön plan servisi + wake lock + bildirim); her indirmeyi tek tuşla **durdur** |
| 🎮 **Oyun içi** | Cryogenic tarzı dokunmatik HUD (üst-sol Esc/F3/F5 · Tab/T/IME · Ctrl/Alt ızgarası, joystick, PRI/SEC paneli, E, Zıpla/Eğil, FPS çipi + GUI; uzun basış menüsü) · fiziksel klavye + gamepad · renderer seçimi (GL4ES / Krypton / MobileGlues) |
| 🧩 **Modlar & yükleyiciler** | Fabric, **Forge, NeoForge** kurulumu (resmi installer headless) · Fabric API tek tuşla · Modrinth + **CurseForge** (kendi API anahtarın) mod arama/kurma · cihazdan `.jar` · aç/kapat/sil |
| 🎨 **Kaplama & pelerin** | Çevrimdışı hesap için PNG skin/cape + Slim model · **3D skin görüntüleyici** (sürükleyerek döndür, otomatik dönüş, klasik/slim + pelerin, 64×32 desteği) · yerel loopback Yggdrasil sunucusuyla oyuna verilir |
| 🌍 **Diller** | Türkçe + English (Sistem / Türkçe / English; Ayarlar → Dil, üst barda hızlı TR/EN) |
| 📦 **Dışa/içe aktarma** | Instance'ı zip olarak yedekle (`disco-instance.json` + `saves`, `mods`, `config`…) ve başka cihaza taşı |
| 🛒 **İndir (Mağaza)** | Modrinth mod paketleri — ikonlar, rozetler, popüler listesi, anahtar gerekmez |
| ☕ **Runtime yöneticisi** | PojavLauncherTeam openjdk JRE'leri (`.tar.xz`/`.zip`), cihaz mimarisi otomatik algılanır, özel URL desteği |
| 🚀 **JVM başlatma zinciri** | Classpath, `-Xmx`, ek JVM argümanları, ortam değişkenleri, asset/oyun argümanları; canlı oyun günlüğü |
| 🪶 **Gizlilik** | Telemetri yok, reklam yok; yalnızca Mojang / Modrinth / Microsoft uçlarına bağlanır |

## 📱 Ekranlar

| Ekran | Ne yapar |
| --- | --- |
| **Ana Sayfa** | Hero + "Minecraft Sürümü" kartı + sürümleriniz + hesap/runtime kartı + indirme paneli |
| **Sürümler** | Mojang manifest'i (kararlı/snapshot/tümü) · tek dokunuşla arka plan kurulumu |
| **İndir** | Modrinth keşfi — ikonlu kartlar, arama, popüler mod paketleri |
| **Hesaplar** | Çevrimdışı ekleme · Microsoft cihaz kodu girişi · aktif hesap seçimi |
| **Runtime** | JRE kataloğu + özel URL kurulumu · indirme/durdur · kurulu listesi |
| **Ayarlar** | Varsayılan RAM, ek JVM argümanları, runtime seçimi, pil muafiyeti, 8 renk, Başlat butonu rengi, Microsoft client_id |

## 📦 Kurulum

1. **[Actions](https://github.com/Discoheadmc/Disco-Launcher-Mobile/actions)** → son yeşil `Build` koşusu → `DiscoLauncher-Mobile-debug` APK'sını indir
2. Eski kurulumu **kaldır** (debug imzaları build'ler arası farklıdır), yeni APK'yı kur
3. **Hesaplar** → hesap ekle (Microsoft için Ayarlar'a ücretsiz bir Azure `client_id` gir)
4. **Ana Sayfa** → `+ Yeni Instance` → sürüm seç — kurulum ve JRE otomatik başlar
5. Karttaki ▶ → **Başlat**

> ℹ️ Oyun JVM'i başlatır ve günlüğü uygulamada gösterir. Grafik katmanı
> (LWJGL-Android + EGL köprüsü) GPL-3.0 runtime entegrasyonuyla geliyor —
> bkz. [ROADMAP](ROADMAP.md#-aşama-1--oyunu-gerçekten-çalıştırmak-02x)

## 🛠 Geliştirme

**Stack:** Kotlin 2.0 · Jetpack Compose (BOM) · AGP 8.7 · Gradle 8.9 · minSdk 26 · NDK 27 (runtime için)

```bash
git clone https://github.com/Discoheadmc/Disco-Launcher-Mobile
cd Disco-Launcher-Mobile
./gradlew assembleDebug     # app/build/outputs/apk/debug/
./gradlew installDebug      # bağlı cihaza kur
```

- `targetSdk` 34 (`android:allowNativeHeapPointerTagging="false"` JVM için zorunlu; `exec` gerektiren JRE yardımcıları jniLibs'e executable kopyalanır ve symlink'lenir)
- Her push'ta CI debug APK üretir ve artifact olarak yayınlar

<details>
<summary><b>Mimari</b></summary>

```
app/src/main/java/com/discocock/launcher/
├── data/      # Hesaplar, instance'lar, ayarlar (DataStore + JSON)
├── di/        # AppContainer (manuel DI)
├── download/  # DownloadService (ön plan servisi + wake lock + bildirim)
├── game/      # DownloadManager, GameInstaller (vanilla), MrpackInstaller,
│              # RuntimeManager (JRE), JvmCommandBuilder, GameLauncher
├── net/       # MojangApi (önbellekli), ModrinthApi, MicrosoftAuth
├── ui/        # Compose: tema (Disco paleti), components/Glass (cam kütüphanesi),
│              # DiscoLauncherApp (sidebar + top bar kabuğu), 6 ekran
└── util/      # LauncherPaths, NetFiles (iptal edilebilir indirme), JsonFiles
app/src/main/jni/   # GPL-3.0 runtime native katmanı (Zalith Launcher 2 / PojavLauncher türevi, NDK ndkBuild)
```
</details>

## 🗺 Yol Haritası

| Aşama | İçerik | Durum |
| --- | --- | --- |
| **0** | Tema, hesaplar, sürüm/instance/mağaza, arka plan indirmeler, JVM zinciri | ✅ Tamamlandı |
| **A** | Disco Glass yeniden tasarım (yatay sidebar kabuğu, yeni ana ekran) | ✅ 0.2.0 |
| **B** | Oyun runtime'ı: GPL-3.0 JNI + LWJGL-Android + EGL köprüsü, HUD, klavye/gamepad, JRE 17/21/25, Fabric/Forge/NeoForge, targetSdk 34 | ✅ 0.5.x |
| **C** | Masaüstü paritesi: mod yönetimi (Modrinth/CurseForge), kaplama/pelerin, dışa/içe aktarma, i18n — kalan: 26.x SDL katmanı | ✅/🚧 |

Ayrıntılar: [`ROADMAP.md`](ROADMAP.md)

## 📄 Lisans

[GPL-3.0](LICENSE) © 2026 Discoheadmc — runtime entegrasyonu nedeniyle GPL-3.0.
Üçüncü taraf atıfları: [`NOTICE`](NOTICE) (Zalith Launcher 2, PojavLauncher, LWJGL).
