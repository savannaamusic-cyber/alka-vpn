# ALKA VPN ProGuard rules (release minify currently disabled).

# JNI bindings must keep exact names (hev-socks5-tunnel registers natives
# to hev.htproxy.TProxyService; Arti loads its native library by name).
-keep class hev.htproxy.TProxyService { *; }
-keep class org.torproject.arti.** { *; }
-keep class libv2ray.** { *; }
-keep class go.** { *; }
