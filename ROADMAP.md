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

- [x] **JNI katmanı projeye dahil ve NDK ile derleniyor**: Zalith/Pojav `jni/` kaynakları (`jre_launcher`, `egl_bridge`,
      `input_bridge_v3`, `sdl_hook`, `awt_bridge`, ctxbridges, jsound, flite…) → `libpojavexec.so`, `libexithook.so`,
      `libpojavexec_awt.so`, `libdriver_helper.so`, `libvulkan_check.so`, `liblinkerhook.so`, `libjsound.so`, `libbytehook.so`
      (paket adı `com_discocock_launcher`'a uyarlandı, NDK 27 + bytehook prefab)
- [x] Java köprü sınıfları (`ZLBridge`, `LoggerBridge`, `ZLNativeInvoker`, `SdlBridge`, `VulkanChecker`, `FliteTts`,
      `CriticalNativeTest`, `VMLauncher`) + Dalvik tarafı `org.lwjgl.glfw.CallbackBridge` shim'i (9 input native'i)
- [x] LWJGL-Android: Zalith LWJGL 3.3.3 fork jar'ları + native AAR'ları (lwjgl natives, SDL, openal) + gl4es/ANGLE/OSMesa jniLibs
- [x] Runtime bileşenleri: gömülü JRE 17 + JRE 21 (Zalith repack), caciocavallo 17, JNA; stub `libawt_xawt.so`/`libjsound.so`
      JRE lib klasörüne kopyalanıyor
- [x] Yeni başlatma akışı: `EngineLauncher` (env + `dlopen` zinciri + JVM/oyun argümanları + `VMLauncher.launchJVM`),
      `GameActivity` ayrı `:game` sürecinde (TextureView surface → EGL köprüsü), `LoggerBridge` ile canlı JVM logu
- [x] **1.20.4 vanilla telefonda açıldı** (Galaxy A57, Android 17): ses motoru, atlas'lar, render thread çalışıyor
- [x] `LD_LIBRARY_PATH` tuzağı: env değişkenine JRE lib dizinleri konmuyor (OpenJDK `RequiresSetenv` re-exec'i engellendi);
      linker yolu `android_update_LD_LIBRARY_PATH` ile veriliyor
- [x] Paralel sürüm indirme (8 eşzamanlı, hash tekilleştirmeli, kaldığı yerden devam)
- [x] **Dokunmatik kontroller + oyun içi HUD**: sanal joystick (W/A/S/D), aksiyon tuşları (Zıpla, Eğil, Kaz = sol tık,
      Kullan = sağ tık, Env = E), **Dokunmatik: Fare ↔ Bakış** modları, sohbet diyaloğu (T + karakter olayları), FPS,
      oyun menüsü (devam, kontrolleri gizle/göster, mod değiştir, sohbet, oyundan çık)
- [x] **Renderer seçimi** (Ayarlar → Oyun Renderer'ı): GL4ES (varsayılan, A57'de ~55 FPS), Krypton (NG-GL4ES),
      MobileGlues — son ikisi açılıyor ancak A57'de ~1-2 FPS (deneysel)
- [x] **Fiziksel klavye + gamepad** (`HardwareKeymap`/`HardwareInput`): Android→GLFW tuş eşlemesi, karakter olayları,
      gamepad (A=Zıpla, B=Env, X=Kaz, Y=Kullan, R1=Eğil, START=Esc, SELECT=Tab, D-pad, sol analog=WASD, sağ analog=imleç)
- [x] **Java 21 doğrulandı**: 1.21.1 cihazda açıldı (jre-21). Bu sırada bulunan ve düzeltilen hata: classpath paylaşılan
      `libraries/` klasörünün tamamından kuruluyordu (eski DataFixerUpper yenisini gölgeliyordu) → artık `disco-version.json`
      içindeki sürüme özel `libraries` listesi kullanılıyor; eski kurulumlar açılışta otomatik yenileniyor
- [x] **Fabric yükleyici** (`FabricInstaller`): meta.fabricmc.net'ten loader + profil, Maven kütüphaneleri, `inheritsFrom`
      profili, oluşturma diyaloğunda "Fabric yükleyici" anahtarı; 1.20.4 + Fabric Loader 0.20.1 cihazda açıldı (FPS 57)
- [x] **Fabric API + mod yönetimi** (Aşama C'de tamamlandı: `ModsManager`, `ModsDialog`)
- [ ] Forge / NeoForge kurulumu
- [ ] LWJGL 3.4.1+ isteyen yeni sürümler (26.x) için sürüme göre LWJGL bileşeni seçimi
- [ ] `targetSdk` yükseltmesi ve 16 KB sayfa hizalı native kütüphaneler

## ⏳ Aşama C — Masaüstü ile parite (0.4.x)

- [x] Fabric yükleyici kurulumu (Aşama B'de tamamlandı — `inheritsFrom` zinciri, oluşturma diyaloğu)
- [x] **Mod yönetimi** (`ModsManager` + `ModsDialog`, iki panelli): Fabric API tek tuşla indirme, Modrinth mod arama
      (`searchMods`, sürüm + fabric filtreli) ve kurma, cihazdan `.jar` ekleme (SAF), aç/kapat (`.jar` ↔ `.jar.disabled`),
      silme; Fabric instance'ında 1.20.4 + Fabric API 0.97.3 + Lithium ile cihazda açıldı (FPS 51)
- [ ] CurseForge mod arama (Modrinth hazır)
- [ ] Forge / NeoForge kurulumu
- [ ] CurseForge desteği (kullanıcının kendi API anahtarı)
- [ ] Kaplama & pelerin yönetimi (yerel yggdrasil ucu ile çevrimdışı skin)
- [x] **instance dışa/içe aktarma** (`InstanceTransfer`): zip arşivi (`disco-instance.json` + instance klasörü, `logs`/`crash-reports`
      hariç), dışa aktarma SAF `CreateDocument` ile, içe aktarma `OpenDocument` + zip-slip koruması; cihazda doğrulandı
      (dışa aktar → içe aktar → iki modlu Fabric instance açıldı)
- [ ] i18n (şu an yalnızca Türkçe)

## Bilinen sınırlar (0.4.0)

- Dokunmatik kontroller temel seviyede (sabit joystick + tuşlar); düzenleyici yok. Klavye ve gamepad destekleniyor.
- Mod yönetimi yalnızca Fabric instance'ları için (Modrinth + cihazdan `.jar`); Forge/NeoForge ve CurseForge yok.
- 26.x sürümleri **Java 25** ve LWJGL `3.4.3-mojang` (SDL) ister; gömülü JRE 17/21 ve LWJGL 3.3.3 ile açılmaz.
- 1.20.5+ sürümleri Java 21 ister; gömülü `jre-21` ile 1.21.1 cihazda açıldı.
- Dışa aktarma yalnızca instance klasörünü (`saves`, `mods`, `config`…) taşır; sürüm kütüphaneleri/JRE hedef cihazda ayrıca kurulur.
- Renderer'lar: GL4ES varsayılan ve akıcı; Krypton (NG-GL4ES) ve MobileGlues açılıyor ama bu cihazda yavaş.
- `targetSdk` bilinçli olarak 28: JRE binary'lerinin `exec`'i ve eski davranışlar için; yükseltme ayrı iş.
- JRE ve LWJGL bileşenleri APK'ya gömülüdür (APK ~132 MB); ileride isteğe bağlı indirmeye taşınabilir.
- Native kütüphaneler 4 KB sayfa hizalı (debug derlemede Samsung 16 KB uyarısı gösterir; cihaz 4 KB).
- SHA1 doğrulaması atlanıyor (indirmeler boyut kontrolüyle).
- Microsoft client_id varsayılan boş — Ayarlar'dan girilmeli.
