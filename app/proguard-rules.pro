# ALKANG ProGuard rules (release minify + shrink enabled).

# JNI bindings must keep exact names (hev-socks5-tunnel registers natives
# to hev.htproxy.TProxyService; Arti loads its native library by name).
-keep class hev.** { *; }
-keep class org.torproject.** { *; }
-keep class libv2ray.** { *; }
-keep class go.** { *; }

# Go/JNI bridges reference classes not present on every ABI.
-dontwarn libv2ray.**
-dontwarn go.**
