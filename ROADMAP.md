# ROADMAP — Disco Launcher Mobile

Açık konuşmalı yol haritası. Her aşamanın neyi doğruladığı ve neyin eksik
olduğu aşağıda.

## ✅ Aşama 0 — İskelet ve yönetim (0.1.0)

- [x] Kotlin + Jetpack Compose uygulaması, Prism-minimal koyu tema, 8 vurgu rengi
- [x] Çevrimdışı hesaplar (vanilla uyumlu offline UUID)
- [x] Microsoft hesapları: device code → XBL → XSTS → Minecraft profile
- [x] Vanilla kurulum: client jar, kütüphaneler (rule filtreli), asset index + nesneler
- [x] Instance yönetimi, sunucu adresi/RAM ayarları
- [x] Modrinth mağaza: arama + .mrpack kurulumu (downloads + overrides)
- [x] Runtime yönetici: .zip/.tar.xz JRE paketleri (Pojav openjdk kataloğu, `bin/java`)
- [x] JVM komut zinciri + process başlatma + canlı günlük
- [x] Arka plan indirmeleri (DownloadManager + ön plan servisi + wake lock + bildirim + durdur)
- [x] GitHub Actions CI (debug APK artifact)

## ✅ Aşama A — Disco Glass yeniden tasarım (0.2.0)

- [x] **Yatay öncelikli kabuk**: sol sidebar (marka, navigasyon, hesap çipi) + üst bar (sayfa başlığı, indirme çipi, hesap çipi, saat)
- [x] Dikey/dar ekranlar için alt navigasyon çubuğu (uyarlanabilir)
- [x] **Cam bileşen kütüphanesi** (`ui/components/Glass.kt`): DiscoBackground (degrade + ışıma), `Modifier.glass`, GlassCard, GradientButton, GlassButton, GlassChip, Eyebrow, SectionTitle
- [x] Disco paleti korunarak yeni tema (`#7C8CF8` / `#A5B4FC` / `#C4B5FD`), Material3 renk şeması
- [x] **Ana Sayfa**: hero kartı (karşılama + "Minecraft Java" degrade başlık + hızlı eylemler), "Minecraft Sürümü" kartı (en son kararlı sürüm, tek tuşla indir), indirme paneli, "Sürümleriniz" ızgarası (hızlı başlat ▶), Hesap + Runtime kartı
- [x] **Sürümler**: Kararlı / Snapshot / Tümü filtreleri, arka plan indirme durumu
- [x] **İndir**: Modrinth keşfi, ikonlu cam kartlar, arama
- [x] **Hesaplar / Runtime / Ayarlar** yeni görünümle
- [x] GPL-3.0 lisansı + NOTICE atıfları (Zalith Launcher 2, PojavLauncher, LWJGL)
- [x] Mojang manifest önbelleği (10 dk) — ekranlar/diyaloglar gereksiz istek atmaz

## 🚧 Aşama B — Oyunu gerçekten çalıştırmak (0.3.x)

Hedef: 1.16+ vanilla'nın Android'de açılıp ana menüyü göstermesi.

**Neden mevcut yaklaşım yetmiyor:** vanilla LWJGL jar'ları masaüstü Linux
kütüphaneleri içerir; Android'de LWJGL'nin Android derlemesi + EGL/SDL köprüsü
+ input köprüsü + JNI ile JVM başlatma gerekir. Bu nedenle runtime,
**GPL-3.0** lisanslı Zalith Launcher 2 / PojavLauncher C katmanından türetilecek.

- [x] **JNI katmanı projeye dahil ve NPK ile derleniyor**: Zalith/Pojav `jni/` kaynakları (`jre_launcher`, `egl_bridge`,
      `input_bridge_v3`, `sdl_hook`, `awt_bridge`, ctxbridges, jsound, flite…) → `libpojavexec.so`, `libexithook.so`,
      `libpojavexec_awt.so`, `libdriver_helper.so`, `libvulkan_check.so`, `liblinkerhook.so`, `libjsound.so`, `libbytehook.so`
      (paket adı `com_discocock_launcher`'a uyarlandı, NDK 27 + bytehook prefab)
- [ ] Java köprü sınıfları (`ZLBridge`, `LoggerBridge`, `ZLNativeInvoker`, `SdlBridge`, `VulkanChecker`, `FliteTts`)
      ve JNI çağrı sarmalayıcıları
- [ ] LWJGL-Android: Zalith LWJGL fork'unun jar'ları + native kütüphaneleri assets'e ekle
- [ ] Runtime bileşenleri: JRE 17/21 (caciocavallo, JNA, authlib-injector) paketleme
- [ ] Yeni başlatma akışı: `JNI_CreateJavaVM` ile aynı süreçte JVM + GL surface
- [ ] Renderer seçimi (GL4ES / NGGL4ES / LTW) ve oyun içi ekran
- [ ] Dokunmatik kontroller + sanal fare/klavye + gamepad
- [ ] `targetSdk` yükseltmesi (process exec bağımlılığı kalkınca)

## ⏳ Aşama C — Masaüstü ile parite (0.4.x)

- [ ] Fabric/Forge/NeoForge kurulumu (inheritsFrom zinciri)
- [ ] CurseForge desteği (kullanıcının kendi API anahtarı)
- [ ] Kaplama & pelerin yönetimi (yerel yggdrasil ucu ile çevrimdışı skin)
- [ ] instance dışa/içe aktarma, i18n

## Bilinen sınırlar (0.2.0)

- Oyun JVM'i başlar ama GL init'inde durur: LWJGL-Android köprüsü Aşama B'de.
- **1.20.5+ Java 21 gerektirir**; katalogda henüz JRE 21 yok (Pojav
  depolarında sadece jre17/jre8 var). JRE 17 ile 1.17–1.20.4 hedeflenir.
- `targetSdk` bilinçli olarak 28: exec() izni için. Aşama B'de JNI ile yükselir.
- JRE, exec izni olan **dahili depoda** tutulur (harici depolama `noexec`).
- SHA1 doğrulaması atlanıyor (indirmeler boyut kontrolüyle).
- Microsoft client_id varsayılan boş — Ayarlar'dan girilmeli.
