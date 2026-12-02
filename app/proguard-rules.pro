# Keep PdfBox-Android classes & resources
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# Keep RevenueCat & Play Billing
-keep class com.revenuecat.purchases.** { *; }

# Keep AdMob
-keep class com.google.android.gms.ads.** { *; }
