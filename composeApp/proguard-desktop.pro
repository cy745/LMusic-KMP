-dontusemixedcaseclassnames                 # 基本配置：关闭大小写混合（避免Windows系统问题）
-dontskipnonpubliclibraryclasses            # 不跳过非公共的库类（确保第三方库能被正确处理）
-dontskipnonpubliclibraryclassmembers       # 不跳过非公共的库类成员
-verbose                                    # 输出ProGuard的日志信息
-keepattributes *Annotation*                # 保留注解信息
-keepattributes SourceFile,LineNumberTable  # 保留源文件和行号信息（便于崩溃时回溯）

-dontnote **
-ignorewarnings

# JNI related
# SQLite registers native methods by name, including nativeThreadSafeMode.
-keep class androidx.sqlite.driver.bundled.** { *; }
-keep interface androidx.sqlite.SQLiteConnection { *; }
-keep class com.lalilu.lmedia.TaglibWrapper { *; }
# Taglib JNI 按完整类名和构造器签名创建元数据。
-keep class com.lalilu.lmedia.domain.model.Metadata { *; }

-keep class org.koin.** { *; }
-keep class org.koin.core.annotation.** { *; }
-keep @org.koin.core.annotation.* class * { *; }

# kotlin reflect related
-keep class kotlin.reflect.** { *; }

# platform related
-keep class uk.co.caprica.vlcj.** { *; }
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.** { *; }
-keep class org.rococoa.cocoa.** { *; }
-keep class * extends org.rococoa.cocoa.** { *; }
# Rococoa creates macOS menu proxies via Byte Buddy's reflective dispatchers.
-keep @net.bytebuddy.utility.dispatcher.JavaDispatcher$Proxied interface ** { *; }
# Cocoa invokes these selectors by name. A missing seek action crashes addTarget:action:.
-keepclassmembers class com.lalilu.lplayer.notification.MacOSNotification {
    public *** handleCommand(...);
    public *** onPositionChange(...);
}
-keep interface com.lalilu.lplayer.menu.MenuClickCallback { *; }
-keepclassmembers class * implements com.lalilu.lplayer.menu.MenuClickCallback { *; }
-keep class * extends coil3.util.FetcherServiceLoaderTarget { *; }
-keep class * extends coil3.util.DecoderServiceLoaderTarget { *; }
-keep class io.netty.util.internal.logging.** { *; }
-keep class okio.** { *; }

# Ktor CIO engine (ServiceLoader-based HTTP client)
-keep class io.ktor.client.engine.cio.** { *; }
-keep class * implements io.ktor.client.engine.HttpClientEngineContainer { *; }
-keep class io.ktor.client.engine.HttpClientEngineContainer { *; }

# Room3 KSP generated implementations (accessed reflectively via @ConstructedBy)
-keep class * extends androidx.room3.RoomDatabase { *; }
-keep class **.*DatabaseConstructor { *; }
-keep class **.*_Impl { *; }
-keep @androidx.room3.Database class * { *; }
