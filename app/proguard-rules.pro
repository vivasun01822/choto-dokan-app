# Project-specific R8 rules. AndroidX and Material ship their own consumer rules.

# Screens are created by name from the navigation graph (res/navigation). AAPT and the Fragment
# library already keep them; this rule makes it explicit so a shrunk release build can never
# fail to open a screen (checked by the release smoke test on CI, M11).
-keep class com.chotodokan.app.ui.** extends androidx.fragment.app.Fragment { <init>(); }

# Readable crash reports from the release build.
-keepattributes SourceFile,LineNumberTable
