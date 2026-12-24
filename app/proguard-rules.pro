# 米车助手 ProGuard 规则
-keep class com.ldstudio.micarassistant.** { *; }
-keep class com.amap.api.** { *; }
-keep class com.autonavi.** { *; }
-keep class org.osmdroid.** { *; }
-dontwarn com.amap.api.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.osmdroid.**
