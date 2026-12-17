# 保留POI等第三方库的默认规则（proguard-android-optimize.txt已包含基础规则）
-keep class org.apache.poi.** { *; }
-dontwarn org.apache.poi.**
